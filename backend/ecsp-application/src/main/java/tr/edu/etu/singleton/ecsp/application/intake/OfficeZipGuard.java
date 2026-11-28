package tr.edu.etu.singleton.ecsp.application.intake;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Enumeration;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import tr.edu.etu.singleton.ecsp.port.DocumentKind;

/**
 * The zip safety pre-guard of DEC-INPUT-FORMATS (intake check 4b, 8.2.5): runs BEFORE any parser sees a DOCX/ODT
 * package. The upload is copied to one private temporary file (owner-only permissions, deleted in finally) and opened
 * with java.util.zip.ZipFile, i.e. through the central directory the parser will use. Entry count, per-XML-entry and
 * total inflated bytes are measured by actually inflating through a counting read (declared sizes are
 * attacker-controlled); every XML part is scanned for a DTD ({@code <!DOCTYPE}, {@code <!ENTITY}); a DOCX macro part and ODT
 * encryption are refused. JDK only; not a pattern participant. Never throws for content.
 */
final class OfficeZipGuard {

  static final int MAX_ENTRIES = 1_000;
  static final long MAX_XML_ENTRY_BYTES = 50L * 1024 * 1024;
  static final long MAX_TOTAL_BYTES = 200L * 1024 * 1024;
  private static final byte[] DOCTYPE = "<!DOCTYPE".getBytes(StandardCharsets.US_ASCII);
  private static final byte[] ENTITY = "<!ENTITY".getBytes(StandardCharsets.US_ASCII);
  private static final byte[] ENCRYPTION = "encryption-data".getBytes(StandardCharsets.US_ASCII);

  enum Outcome {
    SAFE,
    ENCRYPTED,
    UNSAFE
  }

  OfficeZipGuard() {}

  /** SAFE, ENCRYPTED (ODT manifest encryption-data) or UNSAFE (caps, a DTD, a macro part, not a readable zip). */
  Outcome check(byte[] content, DocumentKind kind) {
    if (!kind.isOfficePackage())
      throw new IllegalArgumentException("OfficeZipGuard reads DOCX/ODT only");
    Path file = null;
    try {
      file =
          FileSystems.getDefault().supportedFileAttributeViews().contains("posix")
              ? Files.createTempFile(
                  "ecsp-zip-",
                  ".bin",
                  PosixFilePermissions.asFileAttribute(
                      PosixFilePermissions.fromString("rw-------")))
              : Files.createTempFile("ecsp-zip-", ".bin");
      Files.write(file, content);
      return inspect(file, kind);
    } catch (IOException | RuntimeException e) {
      return Outcome.UNSAFE;
    } finally {
      if (file != null)
        try {
          Files.deleteIfExists(file);
        } catch (IOException ignored) {
          /* best effort; tmp is private */
        }
    }
  }

  private static Outcome inspect(Path file, DocumentKind kind) {
    try (ZipFile zip = new ZipFile(file.toFile())) { // central directory: what the parser will read
      int entries = 0;
      long total = 0;
      boolean encrypted = false;
      Enumeration<? extends ZipEntry> all = zip.entries();
      while (all.hasMoreElements()) {
        ZipEntry e = all.nextElement();
        if (++entries > MAX_ENTRIES) return Outcome.UNSAFE;
        String name = e.getName();
        if (kind == DocumentKind.DOCX && name.equalsIgnoreCase("word/vbaProject.bin"))
          return Outcome.UNSAFE;
        boolean xml = name.endsWith(".xml") || name.endsWith(".rels");
        Scan scan = new Scan(xml, name.equals("META-INF/manifest.xml"));
        try (InputStream in = zip.getInputStream(e)) {
          long limit =
              xml
                  ? Math.min(MAX_XML_ENTRY_BYTES, MAX_TOTAL_BYTES - total)
                  : MAX_TOTAL_BYTES - total;
          long n = scan.read(in, limit);
          if (n < 0) return Outcome.UNSAFE; // over a cap
          total += n;
        }
        if (scan.dtd) return Outcome.UNSAFE;
        encrypted |= scan.encryption;
      }
      return kind == DocumentKind.ODT && encrypted ? Outcome.ENCRYPTED : Outcome.SAFE;
    } catch (IOException | RuntimeException e) { // not a zip, truncated, bad CRC, zip64 trickery
      return Outcome.UNSAFE;
    }
  }

  /** Counting read with a streaming search for the DTD markers (XML parts) and the ODF encryption marker (manifest). */
  private static final class Scan {
    private final boolean xml, manifest;
    private int doctype, entity, encryptionMatch;
    boolean dtd, encryption;

    Scan(boolean xml, boolean manifest) {
      this.xml = xml;
      this.manifest = manifest;
    }

    /** Bytes inflated, or -1 as soon as more than limit bytes come out. */
    long read(InputStream in, long limit) throws IOException {
      byte[] buf = new byte[64 * 1024];
      long n = 0;
      for (int r; (r = in.read(buf)) > 0; ) {
        n += r;
        if (n > limit) return -1;
        for (int i = 0; i < r && (xml || manifest); i++) {
          byte b = buf[i];
          doctype = step(DOCTYPE, doctype, b);
          entity = step(ENTITY, entity, b);
          if (doctype == DOCTYPE.length || entity == ENTITY.length) dtd = true;
          if (manifest) {
            encryptionMatch = step(ENCRYPTION, encryptionMatch, b);
            if (encryptionMatch == ENCRYPTION.length) encryption = true;
          }
        }
      }
      return n;
    }

    /** Naive matcher state step (the markers have no proper self-overlap that matters for a boolean answer). */
    private static int step(byte[] needle, int state, byte b) {
      if (state == needle.length) return state;
      if (needle[state] == b) return state + 1;
      return needle[0] == b ? 1 : 0;
    }
  }
}
