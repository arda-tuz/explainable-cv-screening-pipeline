package tr.edu.etu.singleton.ecsp.e2e.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.microsoft.playwright.APIResponse;
import com.microsoft.playwright.Request;
import com.microsoft.playwright.assertions.PlaywrightAssertions;
import com.microsoft.playwright.options.FilePayload;
import com.microsoft.playwright.options.FormData;
import com.microsoft.playwright.options.RequestOptions;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryMXBean;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tr.edu.etu.singleton.ecsp.e2e.E2ETestBase;
import tr.edu.etu.singleton.ecsp.e2e.support.ImportResponse;
import tr.edu.etu.singleton.ecsp.e2e.support.LogCapture;
import tr.edu.etu.singleton.ecsp.e2e.support.Samples;
import tr.edu.etu.singleton.ecsp.e2e.support.TestNames;
import tr.edu.etu.singleton.ecsp.e2e.support.UiPages;

/**
 * DEC-INPUT-FORMATS at API level (18.5.6 E2E-105, E2E-106; AC-8-11, AC-8-12, AC-8-14, FE-AC-16): the rejected-type
 * matrix and the boundaries of the content-based {@code FileTypeDetector} (8.2.3), and the zip safety pre-guard that
 * refuses a zip bomb before any parser runs. Every fixture travels together with a valid CV in one request, so a
 * refused part never stops the batch (FR-01.6).
 */
class InputFormatMatrixTest extends E2ETestBase {

  private static final String UNSUPPORTED = "ERR-UPLOAD-UNSUPPORTED-TYPE";
  private static final String ENCRYPTED = "ERR-UPLOAD-ENCRYPTED";
  private static final String CORRUPT = "ERR-UPLOAD-CORRUPT";
  private static final String NO_TEXT = "ERR-NO-TEXT";

  /** 8.2.5 / 15.3.3 table C, verbatim. */
  private static final String UNSUPPORTED_MESSAGE =
      "This file type is not supported. Upload a PDF, DOCX or ODT file.";

  private static final String ENCRYPTED_MESSAGE =
      "The document is password-protected. Remove the password (for example save or print it to a"
          + " new file) and upload it again.";
  private static final String CORRUPT_MESSAGE =
      "The file is damaged and cannot be opened. Export it again from the original program and"
          + " upload it.";
  private static final String NO_TEXT_MESSAGE =
      "The document contains no extractable text. If it is a DOCX or ODT made of pictures, export"
          + " it as PDF and upload it again; if it is a PDF, upload a version with sharper pages.";

  /** FE-AC-16: {@code UPLOAD_ACCEPT} of 16.4.5 on the hidden file input. */
  private static final String UPLOAD_ACCEPT =
      ".pdf,.docx,.odt,application/pdf,"
          + "application/vnd.openxmlformats-officedocument.wordprocessingml.document,"
          + "application/vnd.oasis.opendocument.text";

  /** 16.12.3.2 {@code help.uploadFormats} and the {@code wrongType} client rejection (P8). */
  private static final String HELP_FORMATS = "PDF, DOCX or ODT; image-only PDFs are read with OCR.";

  private static final String CLIENT_WRONG_TYPE = "Not a PDF, DOCX or ODT file.";

  /** E2E-106 A1 and A2. */
  private static final long BOMB_RESPONSE_MILLIS = 10_000;

  private static final long HEAP_TOLERANCE_BYTES = 64L * 1024 * 1024;

  /** E2E-106 A5: the prefixes of the product's private temporary copies (OfficeZipGuard, OfficeTempFile). */
  private static final List<String> TEMP_PREFIXES = List.of("ecsp-zip-", "ecsp-office-");

  private static final JsonMapper JSON = JsonMapper.builder().build();

  @Autowired JdbcClient jdbc;
  @Autowired LogCapture logs;

  @TempDir Path tmp;

  /**
   * One row of E2E-105. {@code errorCode} null = imported cleanly; {@code created} with an {@code errorCode} =
   * created and failed in the pipeline (5b). {@code ui}: the row that also runs the browser part (A6), once.
   */
  record Case(
      String name,
      Function<Path, Path> fixture,
      boolean created,
      String errorCode,
      String message,
      String documentKind,
      String extractionMethod,
      boolean ui) {
    @Override
    public String toString() {
      return name;
    }

    static Case rejected(String name, Function<Path, Path> fixture, String code, String message) {
      return new Case(name, fixture, false, code, message, null, null, false);
    }
  }

  static Stream<Arguments> matrix() {
    return Stream.of(
            new Case(
                "negative/cv.png",
                dir -> Samples.negative("cv.png"),
                false,
                UNSUPPORTED,
                UNSUPPORTED_MESSAGE,
                null,
                null,
                true),
            Case.rejected(
                "negative/legacy.doc",
                dir -> Samples.negative("legacy.doc"),
                UNSUPPORTED,
                UNSUPPORTED_MESSAGE),
            Case.rejected(
                "negative/password-protected.docx (OLE2)",
                dir -> Samples.negative("password-protected.docx"),
                UNSUPPORTED,
                UNSUPPORTED_MESSAGE),
            Case.rejected(
                "negative/macro.docm",
                dir -> Samples.negative("macro.docm"),
                UNSUPPORTED,
                UNSUPPORTED_MESSAGE),
            Case.rejected(
                "negative/template.dotx",
                dir -> Samples.negative("template.dotx"),
                UNSUPPORTED,
                UNSUPPORTED_MESSAGE),
            Case.rejected(
                "negative/cv.txt",
                dir -> Samples.negative("cv.txt"),
                UNSUPPORTED,
                UNSUPPORTED_MESSAGE),
            Case.rejected(
                "negative/cv.rtf",
                dir -> Samples.negative("cv.rtf"),
                UNSUPPORTED,
                UNSUPPORTED_MESSAGE),
            Case.rejected(
                "negative/encrypted.odt",
                dir -> Samples.negative("encrypted.odt"),
                ENCRYPTED,
                ENCRYPTED_MESSAGE),
            Case.rejected(
                "Samples.withDoctype(CV12.docx)",
                dir -> Samples.withDoctype(Samples.cv("CV12"), dir),
                CORRUPT,
                CORRUPT_MESSAGE),
            Case.rejected(
                "Samples.junkPrefix(CV01.pdf, 1100)",
                dir -> Samples.junkPrefix(Samples.cv("CV01"), 1100, dir),
                UNSUPPORTED,
                UNSUPPORTED_MESSAGE),
            new Case(
                "negative/image-only.docx",
                dir -> Samples.negative("image-only.docx"),
                true,
                NO_TEXT,
                NO_TEXT_MESSAGE,
                "DOCX",
                null,
                false),
            new Case(
                "negative/docx-renamed.pdf",
                dir -> Samples.negative("docx-renamed.pdf"),
                true,
                null,
                null,
                "DOCX",
                "OFFICE_TEXT",
                false),
            new Case(
                "negative/junk-before-header.pdf",
                dir -> Samples.negative("junk-before-header.pdf"),
                true,
                null,
                null,
                "PDF",
                "PDF_TEXT_LAYER",
                false))
        .map(Arguments::of);
  }

  // ---- E2E-105 ------------------------------------------------------------------------------

  @ParameterizedTest(name = "{0}")
  @MethodSource("matrix")
  void rejectedTypesAndDetectionBoundaries(Case c) {
    long postingId = newPosting("P01");
    Path fixture = c.fixture().apply(tmp);
    long applicationsBefore = db.count("application");
    long parsingBefore = parsingRecords();

    ImportResponse response = api.upload(postingId, fixture, Samples.cv("CV05"));

    assertThat(response.status()).as(response.body().toString()).isEqualTo(200);
    JsonNode items = response.body().path("items");
    assertThat(items).hasSize(2);
    JsonNode item = items.get(0);
    assertThat(item.path("index").asInt()).isEqualTo(0);

    // A2: CV05 of the same request is imported every time
    JsonNode cv05 = items.get(1);
    assertThat(cv05.path("created").asBoolean()).as(cv05.toString()).isTrue();
    assertThat(cv05.path("errorCode").isNull()).as(cv05.toString()).isTrue();
    assertThat(cv05.path("documentKind").asString()).isEqualTo("PDF");

    if (!c.created()) {
      // A1: refused at intake with the expected code; the message lists PDF, DOCX and ODT
      assertThat(item.path("created").asBoolean()).as(item.toString()).isFalse();
      assertThat(item.path("errorCode").asString()).isEqualTo(c.errorCode());
      assertThat(item.path("message").asString()).isEqualTo(c.message());
      if (UNSUPPORTED.equals(c.errorCode()))
        assertThat(item.path("message").asString()).contains("PDF", "DOCX", "ODT");
      assertThat(item.path("applicationId").isNull()).as(item.toString()).isTrue();
      assertThat(item.path("documentKind").isNull()).as(item.toString()).isTrue();
      // A2: no application row and no PARSING record for the refused part
      assertThat(db.count("application") - applicationsBefore)
          .as("only CV05 has an application row")
          .isEqualTo(1);
      assertThat(parsingRecords() - parsingBefore)
          .as("only CV05 has a PARSING record")
          .isEqualTo(1);
      // A1 (client name and Content-Type never decide) and A5 (no name or content leaks)
      sameDecisionUnderAMisleadingName(postingId, fixture, c);
    } else {
      assertThat(item.path("created").asBoolean()).as(item.toString()).isTrue();
      assertThat(item.path("documentKind").asString()).isEqualTo(c.documentKind());
      long id = item.path("applicationId").asLong();
      assertThat(db.count("application") - applicationsBefore).isEqualTo(2);
      assertThat(parsingRecords() - parsingBefore).isEqualTo(2);
      if (c.errorCode() != null) {
        // A3: image-only DOCX -> REJECTED_UNPARSEABLE, PARSING record FAILED with ERR-NO-TEXT
        assertThat(item.path("status").asString()).isEqualTo("REJECTED_UNPARSEABLE");
        assertThat(item.path("errorCode").asString()).isEqualTo(c.errorCode());
        assertThat(item.path("message").asString()).isEqualTo(c.message());
        assertThat(item.path("message").asString())
            .contains("contains no extractable text")
            .contains("export it as PDF");
        List<String[]> parsing =
            jdbc.sql(
                    "SELECT status, error_code FROM stage_record WHERE application_id = ? AND"
                        + " stage = 'PARSING'")
                .params(id)
                .query((rs, i) -> new String[] {rs.getString(1), rs.getString(2)})
                .list();
        assertThat(parsing).hasSize(1);
        assertThat(parsing.get(0)).containsExactly("FAILED", c.errorCode());
      } else {
        // A4: content wins over the extension; junk before the header stays a PDF
        assertThat(item.path("errorCode").isNull()).as(item.toString()).isTrue();
        assertThat(item.path("extractionMethod").asString()).isEqualTo(c.extractionMethod());
      }
    }

    if (c.ui()) dropzoneRejectsWithoutSending(postingId);
  }

  // ---- E2E-106 ------------------------------------------------------------------------------

  @Test
  void zipBombIsRefusedBeforeParsing() {
    MemoryMXBean memory = ManagementFactory.getMemoryMXBean();
    // CR #193: more than 1,000 central-directory entries are refused by the type detection (8.2.3)
    // before the pre-guard runs; the inflating bomb reaches the pre-guard and is corrupt
    Map<Path, List<String>> bombs = new LinkedHashMap<>();
    bombs.put(Samples.zipBomb(tmp), List.of(CORRUPT, CORRUPT_MESSAGE));
    bombs.put(Samples.manyEntries(tmp), List.of(UNSUPPORTED, UNSUPPORTED_MESSAGE));
    for (Map.Entry<Path, List<String>> b : bombs.entrySet()) {
      Path bomb = b.getKey();
      String label = bomb.getFileName().toString();
      long postingId = newPosting("P01");
      long parsingBefore = parsingRecords();
      Set<String> tempBefore = productTempFiles();
      memory.gc();
      long heapBefore = memory.getHeapMemoryUsage().getUsed();
      logs.clear();

      long start = System.nanoTime();
      ImportResponse response = api.upload(postingId, bomb, Samples.cv("CV01"));
      long millis = (System.nanoTime() - start) / 1_000_000;

      // A1: refused before parsing, quickly
      assertThat(response.status()).as(response.body().toString()).isEqualTo(200);
      JsonNode items = response.body().path("items");
      assertThat(items).as(label).hasSize(2);
      JsonNode refused = items.get(0);
      assertThat(refused.path("created").asBoolean()).as(refused.toString()).isFalse();
      assertThat(refused.path("errorCode").asString()).as(label).isEqualTo(b.getValue().get(0));
      assertThat(refused.path("message").asString()).isEqualTo(b.getValue().get(1));
      assertThat(millis)
          .as("response time of the %s request (ms)", label)
          .isLessThan(BOMB_RESPONSE_MILLIS);

      // A2: the pre-guard bounded what was inflated, so the heap did not grow with the bomb
      memory.gc();
      long heapAfter = memory.getHeapMemoryUsage().getUsed();
      assertThat(heapAfter - heapBefore)
          .as("heap growth after a full GC (%s)", label)
          .isLessThanOrEqualTo(HEAP_TOLERANCE_BYTES);

      // A3: no extractor ran for the bomb: no PARSING record, no office extraction log line
      assertThat(parsingRecords() - parsingBefore)
          .as("only CV01 has a PARSING record (%s)", label)
          .isEqualTo(1);
      List<String> lines = logs.rawLines().toList();
      assertThat(lines)
          .as("the importer logged the refusal of part 0 (%s)", label)
          .anyMatch(
              l ->
                  l.contains("event=import.file index=0 ")
                      && l.contains("outcome=REJECTED")
                      && l.contains("code=" + b.getValue().get(0)));
      assertThat(lines)
          .as("no extraction log line for the bomb (the only office part) (%s)", label)
          .noneMatch(l -> l.contains("event=extract") && l.contains("kind=OFFICE"))
          .noneMatch(l -> l.contains("event=extract") && l.contains("kind=DOCX"));

      // A4: CV01 of the same request is imported
      JsonNode cv01 = items.get(1);
      assertThat(cv01.path("created").asBoolean()).as(cv01.toString()).isTrue();
      assertThat(cv01.path("status").asString()).isEqualTo("ANONYMIZED");

      // A5: the private temporary copy of the bomb is gone
      assertThat(productTempFiles()).as("temporary files after %s", label).isEqualTo(tempBefore);
    }
  }

  // ---- helpers ------------------------------------------------------------------------------

  /**
   * E2E-105 A1 and A5: the same refused bytes as a part named like a PDF and declared {@code application/pdf} get the
   * same code and message; the unique part name and the file's content appear in no response, log line or column.
   */
  private void sameDecisionUnderAMisleadingName(long postingId, Path fixture, Case c) {
    String partName = "matrix-" + TestNames.unique() + ".pdf";
    byte[] bytes = bytes(fixture);
    logs.clear();
    APIResponse r =
        page.request()
            .post(
                "/api/postings/" + postingId + "/applications",
                RequestOptions.create()
                    .setHeader("Authorization", "Bearer " + TOKEN)
                    .setMultipart(
                        FormData.create()
                            .append("files", new FilePayload(partName, "application/pdf", bytes))));
    String body = r.text();
    assertThat(r.status()).as(body).isEqualTo(200);
    JsonNode item = parse(body).path("items").get(0);
    assertThat(item.path("created").asBoolean()).as(item.toString()).isFalse();
    assertThat(item.path("errorCode").asString())
        .as("the decision ignores the part name and Content-Type")
        .isEqualTo(c.errorCode());
    assertThat(item.path("message").asString()).isEqualTo(c.message());

    List<String> probes = new ArrayList<>();
    probes.add(partName);
    String content = contentProbe(bytes);
    if (content != null) probes.add(content);
    List<String> lines = logs.rawLines().toList();
    List<String> columns = db.allTextColumnValues();
    for (String probe : probes) {
      String what = probe.equals(partName) ? "the part file name" : "the file content";
      assertThat(body).as("%s in the response", what).doesNotContain(probe);
      assertThat(lines).as("%s in a log line", what).noneMatch(l -> l.contains(probe));
      assertThat(columns).as("%s in a column", what).noneMatch(v -> v.contains(probe));
    }
  }

  /** E2E-105 A6, FE-AC-16: the Dropzone keeps PNG, TXT and legacy .doc back and sends nothing. */
  private void dropzoneRejectsWithoutSending(long postingId) {
    List<String> uploads = new ArrayList<>();
    page.onRequest(
        (Request rq) -> {
          if (rq.method().equals("POST") && rq.url().endsWith("/applications"))
            uploads.add(rq.url());
        });
    page.navigate("/postings/" + postingId + "/upload");
    UiPages.UploadPage upload = new UiPages.UploadPage(page);
    PlaywrightAssertions.assertThat(upload.browseButton()).isVisible();
    PlaywrightAssertions.assertThat(upload.input()).hasAttribute("accept", UPLOAD_ACCEPT);
    PlaywrightAssertions.assertThat(page.getByText(HELP_FORMATS)).isVisible();

    upload
        .input()
        .setInputFiles(
            new Path[] {
              Samples.negative("cv.png"), Samples.negative("cv.txt"), Samples.negative("legacy.doc")
            });
    for (int n = 1; n <= 3; n++)
      PlaywrightAssertions.assertThat(upload.row(n)).containsText(CLIENT_WRONG_TYPE);
    PlaywrightAssertions.assertThat(upload.row(4)).hasCount(0);
    assertThat(uploads).as("nothing is sent for client-rejected files").isEmpty();
  }

  private long parsingRecords() {
    return jdbc.sql("SELECT COUNT(*) FROM stage_record WHERE stage = 'PARSING'")
        .query(Long.class)
        .single();
  }

  /** The product's temporary copies in {@code java.io.tmpdir} (E2E-106 A5). */
  private static Set<String> productTempFiles() {
    Path dir = Path.of(System.getProperty("java.io.tmpdir"));
    try (Stream<Path> files = Files.list(dir)) {
      Set<String> names = new TreeSet<>();
      files
          .map(p -> p.getFileName().toString())
          .filter(n -> TEMP_PREFIXES.stream().anyMatch(n::startsWith))
          .forEach(names::add);
      return names;
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /**
   * The first text line of a file that starts as plain text (TXT, RTF, the junk-prefixed PDF), stripped, cut to 40
   * characters; null for binary content or a line shorter than 8 characters.
   */
  private static String contentProbe(byte[] bytes) {
    int n = Math.min(bytes.length, 4096);
    String head = new String(bytes, 0, n, StandardCharsets.ISO_8859_1);
    for (String line : head.split("\r?\n")) {
      String s = line.strip();
      if (s.isEmpty()) continue;
      if (s.chars().anyMatch(ch -> ch < 0x20 || ch > 0x7e)) return null;
      if (s.length() < 8) return null;
      return s.length() > 40 ? s.substring(0, 40) : s;
    }
    return null;
  }

  private static byte[] bytes(Path file) {
    try {
      return Files.readAllBytes(file);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private static JsonNode parse(String text) {
    return JSON.readTree(text);
  }
}
