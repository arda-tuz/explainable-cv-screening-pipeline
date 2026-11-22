package tr.edu.etu.singleton.ecsp.application.intake;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;
import tr.edu.etu.singleton.ecsp.port.DocumentKind;

/**
 * Content-based type detection (DEC-INPUT-FORMATS, DEC-EXT-01). JDK only, in memory, no inflation except of the one
 * small [Content_Types].xml part (bounded). PDF: "%PDF-" within the first 1024 bytes. OLE2/CFB (legacy .doc, every
 * password-protected DOCX): never accepted. ZIP: ODT iff the first entry is "mimetype", STORED, without extra field,
 * with exactly the ODT media type; DOCX iff [Content_Types].xml declares the word-processing main part and the
 * package has no macro part. Anything else: empty (ERR-UPLOAD-UNSUPPORTED-TYPE). The file name and the declared
 * content type are never used here.
 */
final class FileTypeDetector {

  static final int PDF_MARKER_WINDOW = 1024;
  static final int MAX_CONTENT_TYPES_BYTES = 1 << 20;
  static final int MAX_DIRECTORY_ENTRIES = OfficeZipGuard.MAX_ENTRIES;
  private static final byte[] PDF = "%PDF-".getBytes(StandardCharsets.US_ASCII);
  private static final byte[] OLE2 = {
    (byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0, (byte) 0xA1, (byte) 0xB1, 0x1A, (byte) 0xE1
  };
  private static final byte[] ZIP = {0x50, 0x4B, 0x03, 0x04};
  static final String ODT_TYPE = "application/vnd.oasis.opendocument.text";
  static final String DOCX_MAIN =
      "application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml";

  Optional<DocumentKind> detect(byte[] b) {
    if (indexOf(b, PDF, PDF_MARKER_WINDOW) >= 0) return Optional.of(DocumentKind.PDF);
    if (startsWith(b, OLE2) || !startsWith(b, ZIP)) return Optional.empty();
    if (isOdt(b)) return Optional.of(DocumentKind.ODT);
    return isDocx(b) ? Optional.of(DocumentKind.DOCX) : Optional.empty();
  }

  /** First local header: name "mimetype", method 0 (STORED), extra length 0, stored bytes = the ODT media type. */
  private static boolean isOdt(byte[] b) {
    if (b.length < 30) return false;
    int method = u16(b, 8), nameLength = u16(b, 26), extraLength = u16(b, 28);
    long size = u32(b, 18); // unsigned 32 bits: kept as long so a huge value cannot wrap negative
    if (method != 0 || extraLength != 0 || nameLength != 8 || 30 + nameLength + size > b.length)
      return false;
    if (!"mimetype".equals(new String(b, 30, 8, StandardCharsets.US_ASCII))) return false;
    return ODT_TYPE.equals(new String(b, 38, (int) size, StandardCharsets.US_ASCII));
  }

  /** Central directory: [Content_Types].xml with the main part override, no word/vbaProject.bin. */
  private static boolean isDocx(byte[] b) {
    List<Entry> entries = centralDirectory(b);
    if (entries == null) return false;
    Entry types = null;
    for (Entry e : entries) {
      if (e.name.equalsIgnoreCase("word/vbaProject.bin")) return false; // macro-enabled (.docm)
      if (e.name.equals("[Content_Types].xml")) types = e;
    }
    if (types == null) return false;
    String xml = read(b, types);
    return xml != null
        && xml.contains("ContentType=\"" + DOCX_MAIN + "\"")
        && !xml.contains("macroEnabled");
  }

  private record Entry(String name, int method, long compressedSize, long size, long localOffset) {}

  /** End-of-central-directory record searched in the last 65,557 bytes; null if not a well-formed small zip. */
  private static List<Entry> centralDirectory(byte[] b) {
    int eocd = -1;
    for (int i = b.length - 22; i >= Math.max(0, b.length - 65_557); i--)
      if (u32(b, i) == 0x06054b50L) {
        eocd = i;
        break;
      }
    if (eocd < 0) return null;
    int count = u16(b, eocd + 10);
    long offset = u32(b, eocd + 16);
    if (count > MAX_DIRECTORY_ENTRIES || offset >= b.length) return null;
    List<Entry> out = new ArrayList<>(count);
    int p = (int) offset;
    for (int i = 0; i < count; i++) {
      if (p + 46 > b.length || u32(b, p) != 0x02014b50L) return null;
      int n = u16(b, p + 28), x = u16(b, p + 30), c = u16(b, p + 32);
      if (p + 46 + n > b.length) return null;
      out.add(
          new Entry(
              new String(b, p + 46, n, StandardCharsets.UTF_8),
              u16(b, p + 10),
              u32(b, p + 20),
              u32(b, p + 24),
              u32(b, p + 42)));
      p += 46 + n + x + c;
    }
    return out;
  }

  /** The bytes of one small entry (STORED or DEFLATED), at most MAX_CONTENT_TYPES_BYTES; null on any problem. */
  private static String read(byte[] b, Entry e) {
    if (e.size > MAX_CONTENT_TYPES_BYTES || e.localOffset + 30 > b.length) return null;
    int lo = (int) e.localOffset;
    if (u32(b, lo) != 0x04034b50L) return null;
    int start = lo + 30 + u16(b, lo + 26) + u16(b, lo + 28);
    if (start + e.compressedSize > b.length) return null;
    if (e.method == 0) return new String(b, start, (int) e.compressedSize, StandardCharsets.UTF_8);
    if (e.method != 8) return null;
    Inflater inflater = new Inflater(true);
    try {
      inflater.setInput(b, start, (int) e.compressedSize);
      ByteArrayOutputStream out = new ByteArrayOutputStream();
      byte[] buf = new byte[8192];
      while (!inflater.finished()) {
        int n = inflater.inflate(buf);
        if (n == 0 && (inflater.needsInput() || inflater.needsDictionary())) break;
        out.write(buf, 0, n);
        if (out.size() > MAX_CONTENT_TYPES_BYTES) return null; // declared sizes may lie
      }
      return out.toString(StandardCharsets.UTF_8);
    } catch (DataFormatException ex) {
      return null;
    } finally {
      inflater.end();
    }
  }

  private static int u16(byte[] b, int i) {
    return i + 1 < b.length ? (b[i] & 0xFF) | (b[i + 1] & 0xFF) << 8 : -1;
  }

  private static long u32(byte[] b, int i) {
    return i + 3 < b.length ? (u16(b, i) & 0xFFFFL) | (long) u16(b, i + 2) << 16 : -1;
  }

  private static boolean startsWith(byte[] b, byte[] prefix) {
    if (b.length < prefix.length) return false;
    for (int i = 0; i < prefix.length; i++) if (b[i] != prefix[i]) return false;
    return true;
  }

  private static int indexOf(byte[] b, byte[] needle, int window) {
    int last = Math.min(b.length, window) - needle.length;
    outer:
    for (int i = 0; i <= last; i++) {
      for (int j = 0; j < needle.length; j++) if (b[i + j] != needle[j]) continue outer;
      return i;
    }
    return -1;
  }
}
