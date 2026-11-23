package tr.edu.etu.singleton.ecsp.e2e.support;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.multipdf.PDFMergerUtility;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import tools.jackson.databind.JsonNode;

/**
 * Fixture paths under {@code -Decsp.e2e.data-dir} (2.9) with the MF-2 hash check at first use, and every fixture
 * generated at test time (18.10.6, DEC-TEST-17); nothing generated is committed. Not pattern code.
 */
public final class Samples {
  static final String DATA_DIR_PROPERTY = "ecsp.e2e.data-dir";
  static final long OVERSIZED_BYTES = 10_485_761L;
  static final long REQUEST_TOO_LARGE_BYTES = 27_262_976L;
  static final String OVERSIZE_LINE = "ECSP oversize fixture\n";
  static final String DOCX_MAIN_TYPE =
      "application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml";
  static final String DOCTYPE = "<!DOCTYPE w:document [<!ENTITY x \"x\">]>";
  static final long BOMB_LETTERS = 400L * 1024 * 1024;
  static final int MANY_ENTRIES = 1_001;

  private static final Set<String> CHECKED = ConcurrentHashMap.newKeySet();
  private static volatile JsonNode manifest;

  private Samples() {}

  /** The repository's {@code data/} directory. */
  static Path dataDir() {
    String dir = System.getProperty(DATA_DIR_PROPERTY);
    if (dir == null || dir.isBlank())
      throw new IllegalStateException(
          "system property " + DATA_DIR_PROPERTY + " is not set (Surefire sets it, 2.9)");
    return Path.of(dir).toAbsolutePath().normalize();
  }

  /** {@code "CV01"} -> {@code data/samples/CV01.pdf}; extension from the manifest; hash checked (MF-2). */
  public static Path cv(String id) {
    JsonNode entry = manifestEntry(id);
    Path p = dataDir().resolve(entry.path("file").asString());
    if (CHECKED.add(id) && !sha256(p).equals(entry.path("sha256").asString("")))
      throw new IllegalStateException("fixture " + id + " changed; regenerate the manifest");
    return p;
  }

  public static Path gate(String name) {
    return fixture("samples/gate/" + name);
  }

  public static Path negative(String name) {
    return fixture("samples/negative/" + name);
  }

  public static Path adversarial(String name) {
    return fixture("samples/adversarial/" + name);
  }

  public static JsonNode manifestEntry(String id) {
    for (JsonNode cv : manifest().path("cvs")) if (cv.path("id").asString("").equals(id)) return cv;
    throw new IllegalArgumentException("no CV " + id + " in the manifest");
  }

  /** PDFBox text of a text-layer CV (CV01..CV06), {@code setSortByPosition(false)}. */
  public static String text(String id) {
    try (PDDocument d = Loader.loadPDF(cv(id).toFile())) {
      PDFTextStripper stripper = new PDFTextStripper();
      stripper.setSortByPosition(false);
      return stripper.getText(d);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /** Minimal DOCX: one paragraph per line of {@code content}, XML-escaped; no docProps, no media (DEC-TEST-17). */
  public static Path textDocx(Path dir, String name, String content) {
    Path out = dir.resolve(name.endsWith(".docx") ? name : name + ".docx");
    StringBuilder body = new StringBuilder();
    for (String line : content.split("\r?\n", -1))
      body.append("<w:p><w:r><w:t xml:space=\"preserve\">")
          .append(xmlEscape(line))
          .append("</w:t></w:r></w:p>");
    String document =
        "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><w:document"
            + " xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\"><w:body>"
            + body
            + "</w:body></w:document>";
    try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(out))) {
      writeDocxSkeleton(zip);
      put(zip, "word/document.xml", document);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    return out;
  }

  /** Same extracted text, different SHA-256: a PDF Info key {@code ECSP-Variant}, or an extra archive entry. */
  public static Path byteVariant(Path source, Path dir) {
    String name = source.getFileName().toString();
    Path out = dir.resolve("variant-" + UUID.randomUUID() + "-" + name);
    try {
      if (name.toLowerCase(java.util.Locale.ROOT).endsWith(".pdf")) {
        try (PDDocument d = Loader.loadPDF(source.toFile())) {
          d.getDocumentInformation()
              .setCustomMetadataValue("ECSP-Variant", UUID.randomUUID().toString());
          d.save(out.toFile());
        }
      } else {
        try (ZipFile in = new ZipFile(source.toFile());
            ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(out))) {
          copyEntries(in, zip, null);
          put(
              zip,
              "customXml/ecsp-variant.xml",
              "<?xml version=\"1.0\" encoding=\"UTF-8\"?><variant>"
                  + UUID.randomUUID()
                  + "</variant>");
        }
      }
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    return out;
  }

  public static Path tempCopy(Path source, String fileName, Path dir) {
    try {
      return Files.copy(source, dir.resolve(fileName), StandardCopyOption.REPLACE_EXISTING);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /** {@code oversized.pdf}: exactly 10,485,761 bytes, CV01 followed by the oversize line repeated. */
  public static Path oversized(Path dir) {
    return padded(dir.resolve("oversized.pdf"), OVERSIZED_BYTES);
  }

  /** One PDF-named file of exactly 27,262,976 bytes (26 MiB), above the 25 MB container part limit. */
  public static Path requestTooLarge(Path dir) {
    return padded(dir.resolve("request-too-large.pdf"), REQUEST_TOO_LARGE_BYTES);
  }

  /** The first {@code bytes} bytes of {@code source}. */
  public static Path truncated(Path source, int bytes, Path dir) {
    try (InputStream in = Files.newInputStream(source)) {
      Path out = dir.resolve("truncated-" + source.getFileName());
      Files.write(out, in.readNBytes(bytes));
      return out;
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /** CV06's pages repeated to 11 pages (PDFMergerUtility). */
  public static Path elevenPages(Path dir) {
    Path out = dir.resolve("eleven-pages.pdf");
    Path source = cv("CV06");
    try (PDDocument target = new PDDocument()) {
      PDFMergerUtility merger = new PDFMergerUtility();
      while (target.getNumberOfPages() < 11) {
        try (PDDocument src = Loader.loadPDF(source.toFile())) {
          merger.appendDocument(target, src);
        }
      }
      while (target.getNumberOfPages() > 11) target.removePage(target.getNumberOfPages() - 1);
      target.save(out.toFile());
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    return out;
  }

  /** {@code bomb.docx}: a valid skeleton and a {@code word/document.xml} of 400 MB of {@code a}, streamed. */
  public static Path zipBomb(Path dir) {
    Path out = dir.resolve("bomb.docx");
    try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(out))) {
      zip.setLevel(Deflater.BEST_COMPRESSION);
      writeDocxSkeleton(zip);
      zip.putNextEntry(new ZipEntry("word/document.xml"));
      zip.write("<?xml version=\"1.0\" encoding=\"UTF-8\"?>".getBytes(StandardCharsets.US_ASCII));
      byte[] chunk = new byte[1 << 20];
      java.util.Arrays.fill(chunk, (byte) 'a');
      for (long written = 0; written < BOMB_LETTERS; written += chunk.length) zip.write(chunk);
      zip.closeEntry();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    return out;
  }

  /** {@code many-entries.docx}: a valid DOCX plus 1,001 empty entries. */
  public static Path manyEntries(Path dir) {
    Path out = dir.resolve("many-entries.docx");
    Path base = textDocx(dir, "many-entries-base.docx", "Experienced software engineer.");
    try (ZipFile in = new ZipFile(base.toFile());
        ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(out))) {
      copyEntries(in, zip, null);
      for (int i = 1; i <= MANY_ENTRIES; i++) {
        zip.putNextEntry(new ZipEntry("extra/empty-" + i + ".txt"));
        zip.closeEntry();
      }
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    return out;
  }

  /** Copy of a DOCX whose {@code word/document.xml} has a document type declaration after the XML prolog. */
  public static Path withDoctype(Path docx, Path dir) {
    Path out = dir.resolve("doctype-" + docx.getFileName());
    try (ZipFile in = new ZipFile(docx.toFile());
        ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(out))) {
      copyEntries(in, zip, "word/document.xml");
      String xml;
      try (InputStream s = in.getInputStream(in.getEntry("word/document.xml"))) {
        xml = new String(s.readAllBytes(), StandardCharsets.UTF_8);
      }
      int prologEnd = xml.startsWith("<?xml") ? xml.indexOf("?>") + 2 : 0;
      put(
          zip,
          "word/document.xml",
          xml.substring(0, prologEnd) + DOCTYPE + xml.substring(prologEnd));
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    return out;
  }

  /** {@code bytes} bytes of 0x20 followed by the PDF. */
  public static Path junkPrefix(Path pdf, int bytes, Path dir) {
    Path out = dir.resolve("junk-" + pdf.getFileName());
    try (OutputStream o = Files.newOutputStream(out)) {
      byte[] junk = new byte[bytes];
      java.util.Arrays.fill(junk, (byte) 0x20);
      o.write(junk);
      Files.copy(pdf, o);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    return out;
  }

  // ---- helpers -------------------------------------------------------------------------------

  private static JsonNode manifest() {
    JsonNode m = manifest;
    if (m == null) {
      try {
        m =
            FakeClaudeTransformer.MAPPER.readTree(
                Files.readString(dataDir().resolve("samples/manifest.json")));
      } catch (IOException e) {
        throw new UncheckedIOException(e);
      }
      manifest = m;
    }
    return m;
  }

  /** A file of the manifest's {@code fixtures} list, hash checked at first use (MF-2). */
  private static Path fixture(String file) {
    for (JsonNode f : manifest().path("fixtures"))
      if (f.path("file").asString("").equals(file)) {
        Path p = dataDir().resolve(file);
        if (!Files.isRegularFile(p)) throw new IllegalArgumentException("no fixture " + p);
        if (CHECKED.add(file) && !sha256(p).equals(f.path("sha256").asString("")))
          throw new IllegalStateException(
              "fixture " + f.path("id").asString("") + " changed; regenerate the manifest");
        return p;
      }
    throw new IllegalArgumentException("no manifest entry for " + file);
  }

  private static Path padded(Path out, long size) {
    byte[] head;
    try {
      head = Files.readAllBytes(cv("CV01"));
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    byte[] line = OVERSIZE_LINE.getBytes(StandardCharsets.US_ASCII);
    try (OutputStream o = new java.io.BufferedOutputStream(Files.newOutputStream(out))) {
      long written = Math.min(head.length, size);
      o.write(head, 0, (int) written);
      while (written < size) {
        int n = (int) Math.min(line.length, size - written);
        o.write(line, 0, n);
        written += n;
      }
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    return out;
  }

  private static void writeDocxSkeleton(ZipOutputStream zip) throws IOException {
    put(
        zip,
        "[Content_Types].xml",
        "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><Types"
            + " xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\"><Default"
            + " Extension=\"rels\""
            + " ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default"
            + " Extension=\"xml\" ContentType=\"application/xml\"/><Override"
            + " PartName=\"/word/document.xml\" ContentType=\""
            + DOCX_MAIN_TYPE
            + "\"/></Types>");
    put(
        zip,
        "_rels/.rels",
        "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><Relationships"
            + " xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship"
            + " Id=\"rId1\""
            + " Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\""
            + " Target=\"word/document.xml\"/></Relationships>");
  }

  private static void put(ZipOutputStream zip, String name, String content) throws IOException {
    zip.putNextEntry(new ZipEntry(name));
    zip.write(content.getBytes(StandardCharsets.UTF_8));
    zip.closeEntry();
  }

  private static void copyEntries(ZipFile in, ZipOutputStream zip, String skip) throws IOException {
    var entries = in.entries();
    while (entries.hasMoreElements()) {
      ZipEntry e = entries.nextElement();
      if (e.getName().equals(skip)) continue;
      ZipEntry copy = new ZipEntry(e.getName());
      if (e.getMethod() == ZipEntry.STORED) { // ODT: "mimetype" stays the first, STORED entry
        copy.setMethod(ZipEntry.STORED);
        copy.setSize(e.getSize());
        copy.setCompressedSize(e.getSize());
        copy.setCrc(e.getCrc());
      }
      zip.putNextEntry(copy);
      try (InputStream s = in.getInputStream(e)) {
        s.transferTo(zip);
      }
      zip.closeEntry();
    }
  }

  private static String xmlEscape(String s) {
    return s.replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;");
  }

  static String sha256(Path p) {
    try {
      return HexFormat.of()
          .formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(p)));
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }
}
