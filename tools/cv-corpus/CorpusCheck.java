import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.tika.Tika;
import org.apache.tika.metadata.Metadata;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Checks the test CV corpus with the application's own libraries (spec 18.10.7, QA-AC-11): the content type
 * FileTypeDetector decides (8.2.3; a built-in mirror of its rules while the class is not on the class path), the
 * PDFBox text layer with sort by position off (as Samples.text and the page chain read it), the Tika body text of
 * DOCX and ODT, every planted value present in its text row and every mustExtract skill in the extracted text.
 *
 * <p>Run from {@code backend/} inside the dev container (see tools/cv-corpus/README.md):
 * {@code java -cp "$CP" ../tools/cv-corpus/CorpusCheck.java ../data/samples/manifest.json}. Exit code 1 on any failure.
 */
public final class CorpusCheck {

  private static final String DETECTOR = "tr.edu.etu.singleton.ecsp.application.intake.FileTypeDetector";
  private static final List<String> TEXT_PII =
      List.of("fullName", "email", "phone", "address", "birthDateDisplay", "nationalId");
  private static final List<String> failures = new ArrayList<>();
  private static final Tika TIKA = new Tika();

  public static void main(String[] args) throws Exception {
    if (args.length != 1) {
      System.err.println("usage: CorpusCheck <data/samples/manifest.json>");
      System.exit(2);
    }
    Path manifestPath = Path.of(args[0]).toAbsolutePath().normalize();
    Path root = manifestPath.getParent().getParent(); // entries name files relative to data/
    JsonNode manifest = JsonMapper.builder().build().readTree(Files.readString(manifestPath));
    TIKA.setMaxStringLength(-1);
    Detector detector = Detector.load();
    System.out.println("content type: " + detector.description());

    int checked = 0;
    for (JsonNode cv : manifest.get("cvs")) {
      checkPerson(root, cv, detector);
      checked++;
    }
    for (JsonNode fx : manifest.get("fixtures")) {
      checkFixture(root, fx, detector);
      if (fx.has("pii")) checkPerson(root, fx, detector);
      checked++;
    }
    if (!failures.isEmpty()) {
      failures.forEach(f -> System.out.println("FAIL " + f));
      System.out.println(failures.size() + " check(s) failed");
      System.exit(1);
    }
    System.out.println("CorpusCheck OK: " + checked + " files");
  }

  private static void checkPerson(Path root, JsonNode e, Detector detector) throws Exception {
    String id = e.get("id").asString();
    Path file = root.resolve(e.get("file").asString());
    byte[] bytes = Files.readAllBytes(file);
    if (!sha256(bytes).equals(e.get("sha256").asString()))
      failures.add("fixture " + id + " changed; regenerate the manifest");
    String format = e.get("format").asString().toUpperCase(Locale.ROOT);
    Optional<String> kind = detector.detect(bytes);
    if (!kind.equals(Optional.of(format)))
      failures.add(id + ": detected as " + kind.orElse("unsupported") + ", expected " + format);

    String text;
    String meta = "";
    if (format.equals("PDF")) {
      try (PDDocument doc = Loader.loadPDF(bytes)) {
        PDFTextStripper stripper = new PDFTextStripper();
        stripper.setSortByPosition(false);
        text = stripper.getText(doc);
        meta = nullToEmpty(doc.getDocumentInformation().getAuthor())
            + " " + nullToEmpty(doc.getDocumentInformation().getTitle());
      }
      if (!e.get("textLayer").asString().equals("yes")) {
        if (!text.isBlank()) failures.add(id + ": image-only PDF has a text layer");
        return;
      }
      if (text.length() <= 100) failures.add(id + ": text layer has only " + text.length() + " characters");
    } else {
      Metadata metadata = new Metadata();
      try (var in = Files.newInputStream(file)) {
        text = TIKA.parseToString(in, metadata);
      }
      StringBuilder m = new StringBuilder();
      for (String name : metadata.names()) m.append(' ').append(String.join(" ", metadata.getValues(name)));
      meta = m.toString();
    }

    String body = fold(text);
    String all = fold(text + " " + meta);
    JsonNode pii = e.get("pii");
    for (String key : TEXT_PII) {
      JsonNode v = pii.get(key);
      if (v != null && !v.isNull() && !all.contains(fold(v.asString())))
        failures.add(id + ": planted " + key + " not found by " + (format.equals("PDF") ? "PDFBox" : "Tika"));
    }
    for (JsonNode url : pii.get("urls"))
      if (!all.contains(fold(url.asString()))) failures.add(id + ": planted URL not found");
    for (JsonNode skill : e.get("skills")) {
      if (!skill.get("mustExtract").asBoolean()) continue;
      boolean found = body.contains(fold(skill.get("canonical").asString()));
      for (JsonNode alias : skill.get("aliases")) found |= body.contains(fold(alias.asString()));
      if (!found) failures.add(id + ": mustExtract skill " + skill.get("canonical").asString() + " not extracted");
    }
  }

  private static void checkFixture(Path root, JsonNode fx, Detector detector) throws Exception {
    String id = fx.get("id").asString();
    byte[] bytes = Files.readAllBytes(root.resolve(fx.get("file").asString()));
    if (!sha256(bytes).equals(fx.get("sha256").asString()))
      failures.add("fixture " + id + " changed; regenerate the manifest");
    JsonNode expected = fx.get("expected");
    String outcome = expected.path("outcome").asString("");
    Optional<String> kind = detector.detect(bytes);
    if (outcome.equals("rejected:ERR-UPLOAD-UNSUPPORTED-TYPE") && kind.isPresent())
      failures.add(id + ": detected as " + kind.get() + ", must be unsupported");
    if (outcome.equals("rejected:ERR-UPLOAD-ENCRYPTED") && !kind.equals(Optional.of("ODT")))
      failures.add(id + ": an encrypted ODT must still be detected as ODT, got " + kind);
    if (expected.has("detectedAs") && !kind.equals(Optional.of(expected.get("detectedAs").asString())))
      failures.add(id + ": detected as " + kind.orElse("unsupported") + ", expected " + expected.get("detectedAs").asString());
    if (fx.get("folder").asString().equals("gate") && !kind.equals(Optional.of("PDF")))
      failures.add(id + ": a gate fixture must be a PDF");
    if (id.equals("image-only") && !kind.equals(Optional.of("DOCX")))
      failures.add(id + ": must be a DOCX (rejected later for having no text)");
  }

  /** FileTypeDetector of the application when on the class path, else the same rules (8.2.3) written out here. */
  private interface Detector {
    Optional<String> detect(byte[] bytes) throws Exception;

    String description();

    static Detector load() {
      try {
        Class<?> type = Class.forName(DETECTOR);
        var constructor = type.getDeclaredConstructor();
        constructor.setAccessible(true);
        Object instance = constructor.newInstance();
        Method detect = type.getDeclaredMethod("detect", byte[].class);
        detect.setAccessible(true);
        return new Detector() {
          @Override
          public Optional<String> detect(byte[] bytes) throws Exception {
            return ((Optional<?>) detect.invoke(instance, (Object) bytes)).map(Object::toString);
          }

          @Override
          public String description() {
            return "application FileTypeDetector";
          }
        };
      } catch (ReflectiveOperationException absent) {
        return new Detector() {
          @Override
          public Optional<String> detect(byte[] bytes) throws Exception {
            return mirror(bytes);
          }

          @Override
          public String description() {
            return "built-in mirror of FileTypeDetector (8.2.3); " + DETECTOR + " is not on the class path";
          }
        };
      }
    }
  }

  private static Optional<String> mirror(byte[] b) throws Exception {
    byte[] pdf = "%PDF-".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
    for (int i = 0; i < 1024 && i + pdf.length <= b.length; i++)
      if (java.util.Arrays.equals(b, i, i + pdf.length, pdf, 0, pdf.length)) return Optional.of("PDF");
    if (b.length < 30 || b[0] != 0x50 || b[1] != 0x4B || b[2] != 0x03 || b[3] != 0x04) return Optional.empty();
    int method = u16(b, 8), size = (int) u32(b, 18), nameLength = u16(b, 26), extraLength = u16(b, 28);
    if (method == 0 && extraLength == 0 && nameLength == 8 && 38 + size <= b.length
        && new String(b, 30, 8, java.nio.charset.StandardCharsets.US_ASCII).equals("mimetype")
        && new String(b, 38, size, java.nio.charset.StandardCharsets.US_ASCII)
            .equals("application/vnd.oasis.opendocument.text")) return Optional.of("ODT");
    String types = null;
    try (ZipInputStream zip = new ZipInputStream(new java.io.ByteArrayInputStream(b))) {
      for (ZipEntry entry; (entry = zip.getNextEntry()) != null; ) {
        if (entry.getName().equalsIgnoreCase("word/vbaProject.bin")) return Optional.empty();
        if (entry.getName().equals("[Content_Types].xml"))
          types = new String(zip.readNBytes(1 << 20), java.nio.charset.StandardCharsets.UTF_8);
      }
    }
    boolean docx = types != null
        && types.contains("ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"")
        && !types.contains("macroEnabled");
    return docx ? Optional.of("DOCX") : Optional.empty();
  }

  private static int u16(byte[] b, int i) {
    return (b[i] & 0xFF) | (b[i + 1] & 0xFF) << 8;
  }

  private static long u32(byte[] b, int i) {
    return (u16(b, i) | (long) u16(b, i + 2) << 16) & 0xFFFFFFFFL;
  }

  /** PiiAssertions.fold of 18.10.3: NFKD, drop combining marks, lower case (ROOT), letters and digits only. */
  private static String fold(String s) {
    String n = Normalizer.normalize(s, Normalizer.Form.NFKD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    return n.replaceAll("[^\\p{L}\\p{N}]", "");
  }

  private static String sha256(byte[] bytes) throws Exception {
    return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
  }

  private static String nullToEmpty(String s) {
    return s == null ? "" : s;
  }
}
