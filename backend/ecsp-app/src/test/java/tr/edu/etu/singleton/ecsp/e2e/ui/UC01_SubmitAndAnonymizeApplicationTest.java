package tr.edu.etu.singleton.ecsp.e2e.ui;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.microsoft.playwright.APIResponse;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Response;
import com.microsoft.playwright.assertions.LocatorAssertions;
import com.microsoft.playwright.assertions.PlaywrightAssertions;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.RequestOptions;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipFile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import tr.edu.etu.singleton.ecsp.e2e.E2ETestBase;
import tr.edu.etu.singleton.ecsp.e2e.support.Canary;
import tr.edu.etu.singleton.ecsp.e2e.support.CanaryRegistry;
import tr.edu.etu.singleton.ecsp.e2e.support.DbPiiScanner;
import tr.edu.etu.singleton.ecsp.e2e.support.ImportResponse;
import tr.edu.etu.singleton.ecsp.e2e.support.JobAwaiter;
import tr.edu.etu.singleton.ecsp.e2e.support.JobRef;
import tr.edu.etu.singleton.ecsp.e2e.support.Journal;
import tr.edu.etu.singleton.ecsp.e2e.support.LogCapture;
import tr.edu.etu.singleton.ecsp.e2e.support.PiiAssertions;
import tr.edu.etu.singleton.ecsp.e2e.support.Samples;
import tr.edu.etu.singleton.ecsp.e2e.support.UiPages;

/**
 * UC-01 Submit and anonymize an application, through the Upload page and the API (18.4, 18.5): the acceptance scenarios
 * E2E-01, E2E-02 and E2E-04 and the UC-01 scenarios E2E-11, E2E-13, E2E-14, E2E-17..E2E-19, E2E-97, E2E-103, E2E-104 and
 * E2E-107.
 */
class UC01_SubmitAndAnonymizeApplicationTest extends E2ETestBase {
  /** The import answers after OCR of an image-only PDF, not within the 10 s default (EB-4, change request #220). */
  private static final Page.WaitForResponseOptions IMPORT_WAIT =
      new Page.WaitForResponseOptions().setTimeout(60_000);

  private static final Pattern DISPLAY_ID = Pattern.compile("^APP-\\d{6,}$");
  private static final Pattern OCR_CONFIDENCE = Pattern.compile("OCR, confidence (\\d+) %");

  /**
   * Chromium gives Playwright no body for a multipart request with files, so the page records what the client appends
   * to its FormData: the part name, the file name of a file part and the value of any other field.
   */
  private static final String PART_RECORDER =
      """
      (() => {
        const parts = [];
        window.__uploadParts = parts;
        const append = FormData.prototype.append;
        FormData.prototype.append = function (name, value, fileName) {
          const isFile = value instanceof Blob;
          parts.push({
            name: String(name),
            fileName: isFile ? String(fileName ?? value.name ?? '') : null,
            value: isFile ? null : String(value),
          });
          return append.apply(this, arguments);
        };
      })();
      """;

  private static final JsonMapper JSON = JsonMapper.builder().build();

  /** A neutral line that brings a short test document above the 40-letter minimum (AC-8-15). */
  private static final String FILLER =
      "Built reporting services for regional retail clients over several years.";

  private static final Pattern PLACEHOLDER =
      Pattern.compile(
          "\\[(CANDIDATE|PERSON|EMAIL|PHONE|ADDRESS|DATE_OF_BIRTH|AGE|URL|ID_NUMBER|REDACTED)]");

  /** The rule groups of 9.7.4 in the fixture pack (18.10.5). */
  private static final List<String> CASE_GROUPS =
      List.of(
          "email",
          "phone",
          "id-iban",
          "dob-age",
          "address",
          "url",
          "protected-fields",
          "gendered-terms",
          "pronouns",
          "references",
          "names");

  @TempDir Path tmp;
  @Autowired LogCapture logs;
  @Autowired JdbcClient jdbc;

  // ---- E2E-01 -------------------------------------------------------------------------------

  @Test
  void AT01_textPdfWithoutOcr() {
    long ocrPagesBefore = api.systemInfo().path("ocrPagesTotal").asLong();
    long postingId = newPosting("P01");
    UiPages.UploadPage upload = openUpload(postingId);

    upload.input().setInputFiles(Samples.cv("CV01"));
    Response response = importFiles(upload, "Import 1 file");
    Locator row = upload.row(1);
    ui(row.getByTestId("status-badge")).hasAttribute("data-status", "ANONYMIZED");

    // A1: what the row shows, and that the file name never leaves the browser (FE-AC-04, R-FE-6)
    ui(row).containsText("PDF text");
    ui(row.getByText(DISPLAY_ID)).isVisible();
    ui(page.getByText("CV01.pdf", new Page.GetByTextOptions().setExact(true))).hasCount(1);
    ui(row.getByRole(AriaRole.CELL).nth(1)).hasText("CV01.pdf");
    assertThat(response.request().method()).isEqualTo("POST");
    assertThat(fileParts()).containsExactly("file-1.pdf");
    assertThat((String) page.evaluate("() => JSON.stringify(window.__uploadParts)"))
        .doesNotContain("CV01.pdf");
    assertThat(response.text()).doesNotContain("CV01.pdf");

    // A2: the import item
    JsonNode item = items(response).get(0);
    assertThat(item.path("created").asBoolean()).isTrue();
    assertThat(item.path("status").asString()).isEqualTo("ANONYMIZED");
    assertThat(item.path("extractionMethod").asString()).isEqualTo("PDF_TEXT_LAYER");
    assertThat(item.path("ocrConfidence").isNull()).isTrue();
    assertThat(item.path("errorCode").isNull()).isTrue();
    assertThat(strings(item.path("allowedActions"))).containsExactly("SCREEN", "EXPLAIN");
    long id = item.path("applicationId").asLong();

    // A3: the stored application
    JsonNode application = api.application(id);
    assertThat(application.path("anonymizedText").asString("")).isNotBlank();
    assertThat(strings(application.path("reviewReasons"))).isEmpty();

    // A5, A6: no OCR page counted and nothing sent to the LLM
    assertThat(api.systemInfo().path("ocrPagesTotal").asLong()).isEqualTo(ocrPagesBefore);
    assertThat(Journal.calls(claude)).isEmpty();

    // A4: the PARSING record and the redacted snapshot before ANONYMIZATION
    JsonNode explanation = api.explanation(id);
    JsonNode parsing = stage(explanation, "PARSING");
    assertThat(parsing.path("record").path("status").asString()).isEqualTo("COMPLETED");
    assertThat(parsing.path("record").path("facts").path("pagesTextLayer").asString())
        .isEqualTo("1");
    assertThat(parsing.path("record").path("facts").path("pagesOcr").asString()).isEqualTo("0");
    JsonNode beforeAnonymization = stage(explanation, "ANONYMIZATION").path("snapshotBefore");
    assertThat(beforeAnonymization.path("redacted").asBoolean()).isTrue();
    assertThat(strings(beforeAnonymization.path("redactedSummary").path("presentSections")))
        .contains("CONTACT", "EDUCATION", "EXPERIENCE", "SKILLS");
  }

  // ---- E2E-02 -------------------------------------------------------------------------------

  @Test
  void AT02_imageOnlyPdfUsesOcr() {
    long ocrPagesBefore = api.systemInfo().path("ocrPagesTotal").asLong();
    long postingId = newPosting("P02");
    UiPages.UploadPage upload = openUpload(postingId);

    upload
        .input()
        .setInputFiles(
            new Path[] {Samples.cv("CV07"), Samples.cv("CV08"), Samples.gate("gate-mixed.pdf")});
    Response response = importFiles(upload, "Import 3 files");
    for (int n = 1; n <= 3; n++)
      ui(upload.row(n).getByTestId("status-badge")).hasAttribute("data-status", "NEEDS_REVIEW");

    // A1: rows 1 and 2 show the OCR confidence as a whole percentage
    for (int n = 1; n <= 2; n++) {
      Matcher m = OCR_CONFIDENCE.matcher(upload.row(n).innerText());
      assertThat(m.find()).as("row %d shows the OCR confidence", n).isTrue();
      assertThat(Integer.parseInt(m.group(1))).isBetween(1, 100);
    }

    // A2: extraction method and confidence per item
    List<JsonNode> items = items(response);
    assertThat(items).hasSize(3);
    assertThat(items.get(0).path("extractionMethod").asString()).isEqualTo("OCR");
    assertThat(items.get(1).path("extractionMethod").asString()).isEqualTo("OCR");
    assertThat(items.get(2).path("extractionMethod").asString()).isEqualTo("MIXED");
    assertThat(items.get(0).path("ocrConfidence").asDouble()).isBetween(80.0, 100.0);
    assertThat(items.get(1).path("ocrConfidence").isNull()).isFalse();

    // A3: CV08 (UK, photo in the raster) is read by OCR and its personal data is redacted
    JsonNode cv08 = api.application(items.get(1).path("applicationId").asLong());
    String cv08Text = cv08.path("anonymizedText").asString("");
    String folded = ocrFold(cv08Text);
    for (JsonNode snippet : Samples.manifestEntry("CV08").path("ocr").path("groundTruthSnippets"))
      assertThat(folded)
          .as("OCR found a ground-truth snippet")
          .contains(ocrFold(snippet.asString()));
    List<Canary> ukFormats =
        CanaryRegistry.load().forCv("CV08").stream()
            .filter(
                c ->
                    c.kind() == Canary.Kind.PHONE
                        || c.kind() == Canary.Kind.ADDRESS
                        || c.kind() == Canary.Kind.ID_NUMBER)
            .toList();
    assertThat(ukFormats).isNotEmpty();
    PiiAssertions.assertNoLeak("anonymizedText of CV08", cv08Text, ukFormats);

    // A4: the skills of CV07 survive OCR (token check only, ST-3)
    String cv07Text =
        api.application(items.get(0).path("applicationId").asLong())
            .path("anonymizedText")
            .asString("");
    assertThat(tokens(cv07Text)).contains("Kotlin", "Compose");

    // A5: OCR-origin text is reviewed once; the gate passed CV07 and CV08. The OCR page of the
    // mixed PDF has about 50 words, right at the floor, so OCR_LOW_CONFIDENCE is not asserted
    // (ST-3).
    for (JsonNode item : items) {
      JsonNode application = api.application(item.path("applicationId").asLong());
      assertThat(strings(application.path("reviewDetails"))).contains("OCR_ORIGIN");
      assertThat(strings(application.path("reviewReasons"))).contains("ANONYMIZATION_UNCERTAIN");
      if (item.path("index").asInt() < 2)
        assertThat(strings(application.path("reviewReasons")))
            .containsExactly("ANONYMIZATION_UNCERTAIN");
    }

    // A6, A8: one OCR page per file, nothing sent to the LLM
    assertThat(api.systemInfo().path("ocrPagesTotal").asLong()).isEqualTo(ocrPagesBefore + 3);
    assertThat(Journal.calls(claude)).isEmpty();

    // A5 (PARSING facts of the mixed PDF), A7 (NFR-02: under 5 s per OCR page)
    JsonNode mixedParsing =
        stage(api.explanation(items.get(2).path("applicationId").asLong()), "PARSING");
    assertThat(mixedParsing.path("record").path("facts").path("pagesTextLayer").asString())
        .isEqualTo("1");
    assertThat(mixedParsing.path("record").path("facts").path("pagesOcr").asString())
        .isEqualTo("1");
    for (JsonNode item : items) {
      JsonNode record =
          stage(api.explanation(item.path("applicationId").asLong()), "PARSING").path("record");
      long pagesOcr = Long.parseLong(record.path("facts").path("pagesOcr").asString("0"));
      assertThat(record.path("durationMs").asLong() / Math.max(1, pagesOcr)).isLessThan(5_000);
    }
  }

  @Test
  void AT02_lowConfidenceOcrNeedsReview() {
    long postingId = newPosting("P02");
    UiPages.UploadPage upload = openUpload(postingId);

    upload
        .input()
        .setInputFiles(
            new Path[] {
              Samples.gate("gate-lowdpi-7pt.pdf"), Samples.gate("gate-borderline-72dpi-10pt.pdf")
            });
    Response response = importFiles(upload, "Import 2 files");

    // A1: both are flagged for review
    for (int n = 1; n <= 2; n++)
      ui(upload.row(n).getByTestId("status-badge")).hasAttribute("data-status", "NEEDS_REVIEW");

    // A2: row 1 offers Review and View details only
    Locator row1 = upload.row(1);
    ui(row1.getByRole(AriaRole.BUTTON)).hasCount(1);
    ui(row1.getByRole(
            AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Review").setExact(true)))
        .isVisible();
    ui(row1.getByRole(AriaRole.LINK)).hasCount(1);
    ui(row1.getByRole(
            AriaRole.LINK, new Locator.GetByRoleOptions().setName("View details").setExact(true)))
        .isVisible();

    // A3: the low-DPI page fails the OCR gate, the borderline page passes it
    List<JsonNode> items = items(response);
    long lowId = items.get(0).path("applicationId").asLong();
    long borderlineId = items.get(1).path("applicationId").asLong();
    JsonNode low = api.application(lowId);
    assertThat(strings(low.path("reviewReasons")))
        .contains("OCR_LOW_CONFIDENCE", "ANONYMIZATION_UNCERTAIN");
    assertThat(strings(low.path("reviewDetails"))).contains("OCR_CONFIDENCE_BELOW_THRESHOLD");
    assertThat(strings(low.path("allowedActions"))).containsExactly("REVIEW", "EXPLAIN");
    JsonNode borderline = api.application(borderlineId);
    assertThat(strings(borderline.path("reviewReasons"))).doesNotContain("OCR_LOW_CONFIDENCE");
    assertThat(strings(borderline.path("reviewDetails"))).contains("OCR_ORIGIN");
    String lowDisplayId = low.path("displayId").asString();
    String borderlineDisplayId = borderline.path("displayId").asString();

    // A5: the ranking page offers no Screen action for them
    page.navigate("/postings/" + postingId + "/ranking");
    UiPages.RankingPage ranking = new UiPages.RankingPage(page);
    ui(ranking.row(lowDisplayId)).isVisible();
    ui(ranking.screenButton(lowDisplayId)).hasCount(0);
    ui(ranking.screenButton(borderlineDisplayId)).hasCount(0);

    // A6: the review drawer shows the anonymized text and no planted value; confirming makes it
    // screenable
    page.navigate("/postings/" + postingId + "/upload?review=" + lowId);
    UiPages.ReviewDrawer drawer = new UiPages.ReviewDrawer(page, lowDisplayId);
    ui(drawer.dialog()).isVisible();
    ui(drawer.anonymizedText()).isVisible();
    List<Canary> failClass =
        CanaryRegistry.load().forCv("gate-lowdpi-7pt").stream().filter(Canary::failOnLeak).toList();
    PiiAssertions.assertNoLeak("review drawer", drawer.dialog().innerText(), failClass);
    drawer.confirmButton().click();
    ui(drawer.dialog()).isHidden();
    assertThat(strings(api.application(lowId).path("allowedActions")))
        .containsExactly("SCREEN", "EXPLAIN");
    assertThat(api.application(lowId).path("status").asString()).isEqualTo("ANONYMIZED");

    // A4: the gate flags, it does not fail the PARSING stage
    for (long id : new long[] {lowId, borderlineId})
      assertThat(stage(api.explanation(id), "PARSING").path("record").path("status").asString())
          .isEqualTo("COMPLETED");
  }

  // ---- E2E-04 -------------------------------------------------------------------------------

  @Test
  void AT04_batchWithBadFilesContinues() {
    long postingId = newPosting("P01");
    long applicationsBefore = db.count("application");
    UiPages.UploadPage upload = openUpload(postingId);

    Path[] files = {
      Samples.cv("CV01"),
      Samples.truncated(Samples.cv("CV01"), 256, tmp),
      Samples.oversized(tmp),
      Samples.negative("cv.rtf"),
      Samples.elevenPages(tmp),
      Samples.cv("CV05")
    };
    upload.input().setInputFiles(files);

    // the Dropzone keeps two files back; they are never sent and get no display id
    ui(upload.row(3)).containsText("Larger than 10 MB.");
    ui(upload.row(4)).containsText("Not a PDF, DOCX or ODT file.");
    Response response = importFiles(upload, "Import 4 files");
    ui(upload.row(6).getByTestId("status-badge")).hasAttribute("data-status", "ANONYMIZED");
    for (int n : new int[] {3, 4}) {
      ui(upload.row(n)).containsText("Not sent");
      ui(upload.row(n).getByText(DISPLAY_ID)).hasCount(0);
    }
    assertThat(fileParts()).hasSize(4);

    // A1-A3: 200 with the four sent files in submission order
    assertThat(response.status()).isEqualTo(200);
    List<JsonNode> items = items(response);
    assertThat(items).hasSize(4);
    for (int i : new int[] {0, 3}) {
      assertThat(items.get(i).path("created").asBoolean()).isTrue();
      assertThat(items.get(i).path("status").asString()).isEqualTo("ANONYMIZED");
    }
    assertThat(items.get(1).path("created").asBoolean()).isFalse();
    assertThat(items.get(1).path("errorCode").asString()).isEqualTo("ERR-UPLOAD-CORRUPT");
    assertThat(items.get(2).path("created").asBoolean()).isFalse();
    assertThat(items.get(2).path("errorCode").asString()).isEqualTo("ERR-UPLOAD-TOO-MANY-PAGES");

    // A4: each server-rejected row says so with the server's message and has no display id
    for (int n : new int[] {2, 5}) {
      Locator row = upload.row(n);
      ui(row).containsText("Not imported");
      ui(row).containsText(items.get(n == 2 ? 1 : 2).path("message").asString());
      ui(row.getByText(DISPLAY_ID)).hasCount(0);
    }

    // A5, A6: exactly the two good files are stored, nothing sent to the LLM
    assertThat(db.count("application") - applicationsBefore).isEqualTo(2);
    assertThat(Journal.calls(claude)).isEmpty();
  }

  @Test
  void requestAboveContainerLimitIsRejected() {
    long postingId = newPosting("P01");
    long applicationsBefore = db.count("application");

    ImportResponse response = api.upload(postingId, Samples.requestTooLarge(tmp));

    assertThat(response.status()).isEqualTo(413);
    assertThat(response.body().path("errorCode").asString())
        .isEqualTo("ERR-UPLOAD-REQUEST-TOO-LARGE");
    assertThat(db.count("application")).isEqualTo(applicationsBefore);
  }

  // ---- E2E-11 -------------------------------------------------------------------------------

  @Test
  void AT01_importIsSilent() {
    long postingId = newPosting("P01");
    long jobsBefore = db.count("screening_job");

    JsonNode item = importItem(postingId, Samples.cv("CV01"));

    // the response already carries the final status: no job, no event loop, no LLM call
    assertThat(item.path("status").asString()).isEqualTo("ANONYMIZED");
    assertThat(api.application(item.path("applicationId").asLong()).path("status").asString())
        .isEqualTo("ANONYMIZED");
    assertThat(db.count("screening_job")).isEqualTo(jobsBefore);
    assertThat(Journal.calls(claude)).isEmpty();
  }

  // ---- E2E-13 -------------------------------------------------------------------------------

  @Test
  void unreadableImageOnlyPdfIsNotAnonymized() {
    long postingId = newPosting("P01");
    ImportResponse response =
        api.upload(
            postingId, Samples.gate("gate-near-blank.pdf"), Samples.gate("gate-photo-only.pdf"));
    assertThat(response.status()).isEqualTo(200);

    for (JsonNode item : response.body().path("items")) {
      assertThat(item.path("created").asBoolean()).as(item.toString()).isTrue();
      long id = item.path("applicationId").asLong();
      JsonNode application = api.application(id);
      String status = application.path("status").asString();
      assertThat(status).as(item.toString()).isIn("REJECTED_UNPARSEABLE", "NEEDS_REVIEW");
      if (status.equals("NEEDS_REVIEW")) {
        assertThat(strings(application.path("reviewReasons"))).contains("OCR_LOW_CONFIDENCE");
        continue;
      }
      assertThat(item.path("errorCode").asString()).isEqualTo("ERR-NO-TEXT");
      assertThat(strings(application.path("allowedActions"))).containsExactly("EXPLAIN");
      assertThat(db.applicationColumn(id, "anonymized_cv_json")).isNull();
      JsonNode record = stage(api.explanation(id), "PARSING").path("record");
      assertThat(record.path("status").asString()).isEqualTo("FAILED");
      assertThat(record.path("errorCode").asString()).isEqualTo("ERR-NO-TEXT");
      assertThat(record.path("facts").isEmpty()).as(record.toString()).isTrue();
    }
  }

  // ---- E2E-14 -------------------------------------------------------------------------------

  @Test
  void reviewTwiceIsConflict() {
    long postingId = newPosting("P01");
    long id =
        importItem(postingId, Samples.gate("gate-lowdpi-7pt.pdf")).path("applicationId").asLong();
    String confirm =
        "{\"kind\":\"CONFIRM\",\"extraTermsToRedact\":[],\"acknowledgedFindingKeys\":[]}";

    APIResponse first = api.review(id, confirm);
    assertThat(first.status()).as(first.text()).isEqualTo(200);
    assertThat(parse(first.text()).path("status").asString()).isEqualTo("ANONYMIZED");
    String version = db.applicationColumn(id, "version");
    String updatedAt = db.applicationColumn(id, "updated_at");

    APIResponse second = api.review(id, confirm);
    assertThat(second.status()).isEqualTo(409);
    assertThat(second.headers().get("content-type")).startsWith("application/problem+json");
    assertThat(parse(second.text()).path("errorCode").asString()).isEqualTo("ERR-INVALID-STATE");
    assertThat(db.applicationColumn(id, "version")).isEqualTo(version);
    assertThat(db.applicationColumn(id, "updated_at")).isEqualTo(updatedAt);
    assertThat(api.application(id).path("status").asString()).isEqualTo("ANONYMIZED");
  }

  // ---- E2E-17, E2E-18 -----------------------------------------------------------------------

  @Test
  void pronounsAreNeutralized() {
    long postingId = newPosting("P01");
    Path docx =
        Samples.textDocx(
            tmp,
            "pronouns",
            "She led her team.\nGrew the HE (Higher Education) sector accounts.\n" + FILLER);

    String text = anonymizedText(importItem(postingId, docx));

    assertThat(text).contains("They led their team.");
    assertThat(lines(text)).contains("Grew the HE (Higher Education) sector accounts.");
  }

  @Test
  void tier2RedactedByDefault() {
    long postingId = newPosting("P02");
    Path docx = Samples.textDocx(tmp, "marital", "Marital status: Married\n" + FILLER);

    String text = anonymizedText(importItem(postingId, docx));

    // marital-line replaces the whole line, label included (9.7.1: "[REDACTED]" for the line)
    assertThat(lines(text)).contains("[REDACTED]");
    assertThat(text).doesNotContain("Married").doesNotContain("Marital status");
  }

  // ---- E2E-19 -------------------------------------------------------------------------------

  @Test
  void mustSurviveFixtures() throws Exception {
    long postingId = newPosting("P01");

    // possessives.odt, uploaded as it is (ODT path, AC-ANON-03)
    String possessives = anonymizedText(importItem(postingId, resource("possessives.odt")));
    assertThat(possessives).contains("[CANDIDATE]'s", "[PERSON]'s");
    assertThat(possessives).doesNotContain("Smith", "Hopper");

    // every rule group of 9.7.4, one text DOCX per document of the pack
    int documents = 0;
    for (String group : CASE_GROUPS) {
      for (CaseDocument doc : caseDocuments(resource(group + ".txt"))) {
        documents++;
        String name = group + "-" + documents;
        String text =
            anonymizedText(importItem(postingId, Samples.textDocx(tmp, name, doc.content())));
        List<String> out = lines(text);
        for (String[] c : doc.cases()) {
          switch (c[0]) {
            case "KEEP" -> assertThat(out).as("%s: KEEP %s", name, c[1]).contains(c[1]);
            case "MATCH" -> {
              if (c.length > 2) assertThat(out).as("%s: MATCH %s", name, c[1]).contains(c[2]);
              else {
                assertThat(text).as("%s: MATCH %s", name, c[1]).doesNotContain(c[1]);
                assertThat(text).as("%s: a token for %s", name, c[1]).contains("[");
              }
            }
            default -> {
              // CONTEXT lines are placed, not asserted
            }
          }
        }
      }
    }
    assertThat(documents).isGreaterThanOrEqualTo(CASE_GROUPS.size());

    // the worked documents of 9.21: the output equals the expected file
    for (String d : List.of("D1", "D2")) {
      String input = Files.readString(resource(d + ".txt"));
      String expected = Files.readString(resource(d + ".expected.txt"));
      String text = anonymizedText(importItem(postingId, Samples.textDocx(tmp, d, input.strip())));
      assertThat(text.strip()).as(d).isEqualTo(expected.strip());
    }
  }

  // ---- E2E-97 -------------------------------------------------------------------------------

  @Test
  void uploadButtonDisabledAbove60Files() {
    long postingId = newPosting("P01");
    List<String> imports = new ArrayList<>();
    page.onRequest(
        r -> {
          if (r.method().equals("POST") && r.url().endsWith("/applications")) imports.add(r.url());
        });
    UiPages.UploadPage upload = openUpload(postingId);
    Path[] files = new Path[61];
    for (int i = 0; i < files.length; i++)
      files[i] = Samples.tempCopy(Samples.cv("CV01"), String.format("cv-%02d.pdf", i + 1), tmp);

    upload.input().setInputFiles(files);

    ui(upload.importButton()).hasText("Import 61 files");
    ui(upload.importButton()).isDisabled();
    ui(page.getByText(
            "Upload at most 60 files and 200 MB at a time. Remove some files from the list."))
        .isVisible();
    page.getByRole(
            AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Clear list").setExact(true))
        .click();
    ui(upload.importButton()).hasText("Import 0 files");
    ui(upload.importButton()).isDisabled();
    assertThat(imports).isEmpty();
  }

  // ---- E2E-103 ------------------------------------------------------------------------------

  @Test
  void docxImportsWithHeaderFooterAndTextBox() {
    long ocrPagesBefore = api.systemInfo().path("ocrPagesTotal").asLong();
    long postingId = newPosting("P01");
    UiPages.UploadPage upload = openUpload(postingId);
    List<String> cvs = List.of("CV12", "CV15", "CV16");

    upload
        .input()
        .setInputFiles(
            new Path[] {
              Samples.cv("CV12"),
              Samples.cv("CV15"),
              Samples.cv("CV16"),
              Samples.adversarial("testWORD_sdtInTextBox.docx")
            });
    Response response = importFiles(upload, "Import 4 files");
    for (int n = 1; n <= 4; n++) ui(upload.row(n).getByTestId("status-badge")).isVisible();
    List<JsonNode> items = items(response);
    assertThat(items).hasSize(4);

    // A1: the three CVs are imported from their document text
    List<Long> ids = new ArrayList<>();
    for (int i = 0; i < cvs.size(); i++) {
      JsonNode item = items.get(i);
      assertThat(item.path("created").asBoolean()).as(cvs.get(i)).isTrue();
      assertThat(item.path("status").asString())
          .as(cvs.get(i))
          .isEqualTo(Samples.manifestEntry(cvs.get(i)).path("expected").path("status").asString());
      assertThat(item.path("extractionMethod").asString()).isEqualTo("OFFICE_TEXT");
      assertThat(item.path("ocrConfidence").isNull()).isTrue();
      ui(upload.row(i + 1)).containsText("Document text");
      ids.add(item.path("applicationId").asLong());
    }
    Map<String, String> texts = new LinkedHashMap<>();
    for (int i = 0; i < cvs.size(); i++)
      texts.put(cvs.get(i), api.application(ids.get(i)).path("anonymizedText").asString(""));

    // A2: CV15's skills live in a DrawingML text box that Word stores twice (mc:Choice and
    // mc:Fallback); every line of it is read exactly once, and every mustExtract skill is there
    List<String> textBox = textBoxLines(Samples.cv("CV15"));
    assertThat(textBox).isNotEmpty();
    for (String line : textBox)
      assertThat(lines(texts.get("CV15")).stream().filter(line::equals).count())
          .as("CV15 text box line %s", line)
          .isEqualTo(1);
    for (JsonNode skill : Samples.manifestEntry("CV15").path("skills"))
      if (skill.path("mustExtract").asBoolean())
        assertThat(occurrences(String.join("\n", textBox), skill.path("canonical").asString()))
            .as("CV15 skill %s in the text box", skill.path("canonical").asString())
            .isPositive();
    String wordText =
        api.application(items.get(3).path("applicationId").asLong())
            .path("anonymizedText")
            .asString("");
    assertThat(occurrences(wordText, "rich-text-content-control_inside-text-box")).isEqualTo(1);

    // A3, A5: the header lines were read and no planted or metadata value is left
    CanaryRegistry canaries = CanaryRegistry.load();
    for (String cv : cvs) {
      JsonNode entry = Samples.manifestEntry(cv);
      String text = texts.get(cv);
      for (JsonNode probe : entry.path("readingOrderProbes"))
        assertThat(text).as("%s probe", cv).contains(probe.asString());
      PiiAssertions.assertNoLeak(
          "anonymizedText of " + cv,
          text,
          canaries.forCv(cv).stream().filter(Canary::failOnLeak).toList());
      assertThat(text)
          .doesNotContain(entry.path("pii").path("metadataAuthor").asString())
          .doesNotContain(entry.path("pii").path("metadataTitle").asString());
    }

    // A4: the photo alt text of CV12 (wp:docPr descr and title) holds the name; the Tika text of
    // the body leaves it out, and where it is read the name is a token
    String altText = Samples.manifestEntry("CV12").path("photo").path("altText").asString();
    String altPrefix = altText.substring(0, altText.indexOf(" of ") + 4);
    assertThat(texts.get("CV12")).doesNotContain(altText);
    if (texts.get("CV12").contains(altPrefix))
      assertThat(texts.get("CV12")).contains(altPrefix + "[");

    // A6, A7: document text, no OCR page; CV12 and CV15 contain images
    for (int i = 0; i < cvs.size(); i++) {
      JsonNode facts = stage(api.explanation(ids.get(i)), "PARSING").path("record").path("facts");
      assertThat(facts.path("pagesOcr").asString()).as(cvs.get(i)).isEqualTo("0");
      if (i < 2)
        assertThat(Integer.parseInt(facts.path("imageCount").asString("0")))
            .as("%s images", cvs.get(i))
            .isGreaterThanOrEqualTo(1);
    }
    assertThat(api.systemInfo().path("ocrPagesTotal").asLong()).isEqualTo(ocrPagesBefore);

    // A5: screening CV12 sends neither a metadata value, a planted value nor an image block
    long cv12 = ids.get(0);
    awaitJob(api.screen(postingId, cv12));
    assertThat(api.application(cv12).path("status").asString()).isEqualTo("SCORED");
    List<Canary> cv12Canaries = canaries.forCv("CV12").stream().filter(Canary::failOnLeak).toList();
    JsonNode cv12Pii = Samples.manifestEntry("CV12").path("pii");
    assertThat(Journal.calls(claude)).isNotEmpty();
    for (Journal.CapturedCall call : Journal.calls(claude)) {
      String body = call.body().toString();
      // the CV-derived user turn; the fixed prompt text names pronouns in its own rules
      PiiAssertions.assertNoLeak("LLM request " + call, call.userText(), cv12Canaries);
      assertThat(body)
          .doesNotContain(cv12Pii.path("metadataAuthor").asString())
          .doesNotContain(cv12Pii.path("metadataTitle").asString())
          .doesNotContain("\"type\":\"image\"");
    }

    // A8: no name of the three CVs in any response, log line or column
    for (String cv : cvs) {
      List<Canary> names = canaries.nameVariants(cv);
      for (long id : ids)
        PiiAssertions.assertNoLeak("application response", api.application(id).toString(), names);
      PiiAssertions.assertNoLeak("log", String.join("\n", logs.rawLines().toList()), names);
      assertThat(new DbPiiScanner().scan(db, names)).as("%s names in a column", cv).isEmpty();
    }

    // A9: every placeholder has a stored redaction span with at least one detector
    for (int i = 0; i < cvs.size(); i++) {
      List<JsonNode> spans = new ArrayList<>();
      parse(db.applicationColumn(ids.get(i), "redactions_json")).forEach(spans::add);
      Matcher token = PLACEHOLDER.matcher(texts.get(cvs.get(i)));
      while (token.find()) {
        int at = token.start();
        assertThat(spans)
            .as("%s: span of the token at %d", cvs.get(i), at)
            .anyMatch(s -> s.path("start").asInt() == at && !s.path("detectors").isEmpty());
      }
    }
  }

  // ---- E2E-104 ------------------------------------------------------------------------------

  @Test
  void odtImportsAndSparseCvStillScreens() {
    long p04 = newPosting("P04");
    long p02 = newPosting("P02");
    long p05 = newPosting("P05");

    // A1: the three ODT files are imported from their document text
    JsonNode cv17 = importItem(p04, Samples.cv("CV17"));
    JsonNode cv19 = importItem(p02, Samples.cv("CV19"));
    JsonNode cv20 = importItem(p05, Samples.cv("CV20"));
    for (JsonNode item : List.of(cv17, cv19, cv20)) {
      assertThat(item.path("extractionMethod").asString()).isEqualTo("OFFICE_TEXT");
      assertThat(item.path("documentKind").asString()).isEqualTo("ODT");
    }

    // A2: CV19's sidebar cell comes first, then the main column, in document order
    String cv19Text = anonymizedText(cv19);
    int from = -1;
    for (JsonNode probe : Samples.manifestEntry("CV19").path("readingOrderProbes")) {
      int at = cv19Text.indexOf(probe.asString(), from + 1);
      assertThat(at).as("probe %s after offset %d", probe.asString(), from).isGreaterThan(from);
      from = at;
    }

    // A3: the header values of CV19 (styles.xml) and its meta.xml creator are not in the text
    JsonNode cv19Pii = Samples.manifestEntry("CV19").path("pii");
    PiiAssertions.assertNoLeak(
        "anonymizedText of CV19",
        cv19Text,
        CanaryRegistry.load().forCv("CV19").stream().filter(Canary::failOnLeak).toList());
    assertThat(cv19Text).doesNotContain(cv19Pii.path("metadataAuthor").asString());

    // A4: the sparse junior CV is screened with the four LLM requests
    long cv20Id = cv20.path("applicationId").asLong();
    confirmIfNeeded(cv20Id);
    claude.resetRequests();
    awaitJob(api.screen(p05, cv20Id));
    assertThat(api.application(cv20Id).path("status").asString()).isEqualTo("SCORED");
    assertThat(Journal.calls(claude)).hasSize(4);
    assertThat(api.explanation(cv20Id).path("score").path("value").isMissingNode()).isFalse();

    // A5: the accented words of CV17 are intact
    String cv17Text = anonymizedText(cv17);
    for (JsonNode word : Samples.manifestEntry("CV17").path("accentedWords"))
      assertThat(cv17Text).contains(word.asString());
  }

  // ---- E2E-107 ------------------------------------------------------------------------------

  @Test
  void duplicateUploadIsRefused() throws Exception {
    long postingId = newPosting("P01");
    Path[] firstThree = {Samples.cv("CV01"), Samples.cv("CV12"), Samples.cv("CV17")};

    // (1) three created applications, each holding the SHA-256 of its bytes (DB-AC-17)
    ImportResponse first = api.upload(postingId, firstThree);
    assertThat(first.status()).isEqualTo(200);
    List<JsonNode> originals = new ArrayList<>();
    first.body().path("items").forEach(originals::add);
    assertThat(originals)
        .extracting(i -> i.path("documentKind").asString())
        .containsExactly("PDF", "DOCX", "ODT");
    for (int i = 0; i < 3; i++) {
      assertThat(originals.get(i).path("created").asBoolean()).isTrue();
      assertThat(
              db.applicationColumn(
                  originals.get(i).path("applicationId").asLong(), "source_sha256"))
          .isEqualTo(sha256(firstThree[i]));
    }
    long cv01 = originals.get(0).path("applicationId").asLong();
    awaitJob(api.screen(postingId, cv01));
    assertThat(api.application(cv01).path("status").asString()).isEqualTo("SCORED");
    Map<Long, String> before = new LinkedHashMap<>();
    for (JsonNode o : originals)
      before.put(o.path("applicationId").asLong(), state(o.path("applicationId").asLong()));

    // (2), (3) the same bytes again, under their own and under other names: refused, nothing runs
    claude.resetRequests();
    Map<String, Long> counts = db.counts("application", "stage_record", "profile_snapshot");
    assertDuplicates(api.upload(postingId, firstThree), originals, 0);
    for (int i = 0; i < 3; i++)
      assertDuplicates(
          api.uploadWithFileName(
              postingId, firstThree[i], "renamed-" + i + extension(firstThree[i])),
          originals,
          i);
    assertThat(db.counts("application", "stage_record", "profile_snapshot")).isEqualTo(counts);
    assertThat(Journal.calls(claude)).isEmpty();
    ImportResponse mixed =
        api.upload(postingId, firstThree[0], firstThree[1], firstThree[2], Samples.cv("CV05"));
    List<JsonNode> mixedItems = new ArrayList<>();
    mixed.body().path("items").forEach(mixedItems::add);
    assertThat(mixedItems).hasSize(4);
    for (int i = 0; i < 3; i++) assertDuplicate(mixedItems.get(i), originals.get(i));
    assertThat(mixedItems.get(3).path("created").asBoolean()).isTrue();
    assertThat(db.count("application")).isEqualTo(counts.get("application") + 1);
    assertThat(Journal.calls(claude)).isEmpty();
    for (Map.Entry<Long, String> e : before.entrySet())
      assertThat(state(e.getKey()))
          .as("application %d unchanged", e.getKey())
          .isEqualTo(e.getValue());

    // (4) the Upload page shows the duplicate with the server message and a link to the original
    UiPages.UploadPage upload = openUpload(postingId);
    upload.input().setInputFiles(Samples.cv("CV01"));
    importFiles(upload, "Import 1 file");
    ui(upload.row(1)).hasAttribute("data-error-code", "ERR-UPLOAD-DUPLICATE");
    ui(upload.row(1)).containsText("Not imported");
    ui(upload.row(1)).containsText(originals.get(0).path("displayId").asString());
    ui(upload.viewExisting(1)).hasAttribute("href", "/applications/" + cv01);

    // (5) the guard is per posting
    long second = newPosting("P01");
    for (JsonNode item : itemsOf(api.upload(second, firstThree)))
      assertThat(item.path("created").asBoolean()).as(item.toString()).isTrue();

    // (6) a byte variant with the same text is a different file
    assertThat(
            importItem(postingId, Samples.byteVariant(Samples.cv("CV01"), tmp))
                .path("created")
                .asBoolean())
        .isTrue();

    // (7) the unique constraint holds against a direct insert of a copy of the CV01 row
    assertThatThrownBy(() -> insertCopyOf(cv01))
        .satisfies(
            e -> {
              SQLException sql = sqlException(e);
              assertThat(sql.getSQLState()).isEqualTo("23505");
              assertThat(sql.getMessage().toUpperCase(Locale.ROOT))
                  .contains("UQ_APPLICATION_SOURCE");
            });

    // (8) a rejected import does not hold the guard
    JsonNode blank = importItem(postingId, Samples.gate("gate-near-blank.pdf"));
    long blankId = blank.path("applicationId").asLong();
    assertThat(api.application(blankId).path("status").asString())
        .isEqualTo("REJECTED_UNPARSEABLE");
    assertThat(blank.path("errorCode").asString()).isEqualTo("ERR-NO-TEXT");
    assertThat(db.applicationColumn(blankId, "source_sha256")).isNull();
    assertThat(
            importItem(postingId, Samples.gate("gate-near-blank.pdf"))
                .path("applicationId")
                .asLong())
        .isNotEqualTo(blankId);

    // (9) a REQUIRED requirement added to the posting releases the guard of its scored applications
    String scoredVersion = db.applicationColumn(cv01, "version");
    ObjectNode update = postingUpdate(postingId);
    ObjectNode requirement = ((ArrayNode) update.path("requirements")).addObject();
    requirement.putNull("id");
    requirement.put("text", "Experience with payment card industry compliance");
    requirement.put("kind", "REQUIRED");
    APIResponse put = putPosting(postingId, update);
    assertThat(put.status()).as(put.text()).isEqualTo(200);
    assertThat(db.applicationColumn(cv01, "source_sha256")).isNull();
    assertThat(db.applicationColumn(cv01, "version")).isEqualTo(scoredVersion);
    JsonNode again = importItem(postingId, Samples.cv("CV01"));
    assertThat(again.path("applicationId").asLong()).isNotEqualTo(cv01);
  }

  // ---- helpers ------------------------------------------------------------------------------

  /** Imports one file through the API and returns its created item. */
  private JsonNode importItem(long postingId, Path file) {
    ImportResponse response = api.upload(postingId, file);
    assertThat(response.status()).as(response.body().toString()).isEqualTo(200);
    JsonNode item = response.body().path("items").get(0);
    assertThat(item.path("created").asBoolean()).as(item.toString()).isTrue();
    return item;
  }

  private String anonymizedText(JsonNode item) {
    return api.application(item.path("applicationId").asLong()).path("anonymizedText").asString("");
  }

  private static List<String> lines(String text) {
    return List.of(text.split("\\R", -1));
  }

  /** Word-bounded occurrences of {@code phrase} in {@code text}. */
  private static int occurrences(String text, String phrase) {
    Matcher m =
        Pattern.compile("(?<![\\p{L}\\p{N}])" + Pattern.quote(phrase) + "(?![\\p{L}\\p{N}])")
            .matcher(text);
    int n = 0;
    while (m.find()) n++;
    return n;
  }

  private void awaitJob(JobRef ref) {
    assertThat(ref.status()).as(ref.body().toString()).isEqualTo(202);
    JobAwaiter.awaitTerminal(api, ref.jobId());
  }

  /** CONFIRM with every finding acknowledged, when the application waits for review. */
  private void confirmIfNeeded(long id) {
    JsonNode application = api.application(id);
    if (!"NEEDS_REVIEW".equals(application.path("status").asString())) return;
    ObjectNode body = JSON.createObjectNode();
    body.put("kind", "CONFIRM");
    body.putArray("extraTermsToRedact");
    ArrayNode keys = body.putArray("acknowledgedFindingKeys");
    application.path("piiFindings").forEach(f -> keys.add(f.path("key").asString()));
    APIResponse r = api.review(id, body.toString());
    assertThat(r.status()).as("CONFIRM: %s", r.text()).isEqualTo(200);
  }

  /** The columns a refused duplicate must not touch. */
  private String state(long id) {
    return db.applicationColumn(id, "status")
        + "|"
        + db.applicationColumn(id, "version")
        + "|"
        + db.applicationColumn(id, "official_run_id")
        + "|"
        + db.applicationColumn(id, "source_sha256");
  }

  private static List<JsonNode> itemsOf(ImportResponse response) {
    assertThat(response.status()).as(response.body().toString()).isEqualTo(200);
    List<JsonNode> items = new ArrayList<>();
    response.body().path("items").forEach(items::add);
    return items;
  }

  private static void assertDuplicates(
      ImportResponse response, List<JsonNode> originals, int first) {
    List<JsonNode> items = itemsOf(response);
    for (int k = 0; k < items.size(); k++) assertDuplicate(items.get(k), originals.get(first + k));
  }

  private static void assertDuplicate(JsonNode item, JsonNode original) {
    String displayId = original.path("displayId").asString();
    assertThat(item.path("created").asBoolean()).as(item.toString()).isFalse();
    assertThat(item.path("errorCode").asString()).isEqualTo("ERR-UPLOAD-DUPLICATE");
    assertThat(item.path("applicationId").isNull()).isTrue();
    assertThat(item.path("documentKind").asString())
        .isEqualTo(original.path("documentKind").asString());
    assertThat(item.path("duplicateOfId").asLong())
        .isEqualTo(original.path("applicationId").asLong());
    assertThat(item.path("duplicateOfDisplayId").asString()).isEqualTo(displayId);
    assertThat(item.path("message").asString()).contains(displayId);
  }

  private static String extension(Path file) {
    String name = file.getFileName().toString();
    return name.substring(name.lastIndexOf('.'));
  }

  private static String sha256(Path file) throws Exception {
    return HexFormat.of()
        .formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file)));
  }

  /** DB-AC-17 (7): a copy of the row with a new id and the same (posting_id, source_sha256). */
  private void insertCopyOf(long id) {
    List<String> columns =
        jdbc.sql(
                "SELECT COLUMN_NAME FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_NAME ="
                    + " 'APPLICATION' ORDER BY ORDINAL_POSITION")
            .query(String.class)
            .list();
    String names = String.join(", ", columns);
    String values =
        String.join(
            ", ",
            columns.stream()
                .map(c -> c.equalsIgnoreCase("ID") ? "(SELECT MAX(id) + 1000 FROM application)" : c)
                .toList());
    jdbc.sql(
            "INSERT INTO application ("
                + names
                + ") SELECT "
                + values
                + " FROM application WHERE id = ?")
        .param(id)
        .update();
  }

  private static SQLException sqlException(Throwable e) {
    for (Throwable t = e; t != null; t = t.getCause()) if (t instanceof SQLException s) return s;
    throw new AssertionError("no SQLException in " + e);
  }

  /** The update body of {@code PUT /api/postings/{id}} with the posting's current fields. */
  private ObjectNode postingUpdate(long postingId) {
    APIResponse r =
        page.request()
            .get(
                "/api/postings/" + postingId,
                RequestOptions.create().setHeader("Authorization", "Bearer " + TOKEN));
    assertThat(r.status()).isEqualTo(200);
    JsonNode posting = parse(r.text());
    ObjectNode body = JSON.createObjectNode();
    body.put("title", posting.path("title").asString());
    body.put("description", posting.path("description").asString());
    body.put("minYearsExperience", posting.path("minYearsExperience").asDouble());
    ArrayNode requirements = body.putArray("requirements");
    for (JsonNode req : posting.path("requirements")) {
      ObjectNode o = requirements.addObject();
      o.put("id", req.path("id").asString());
      o.put("text", req.path("text").asString());
      o.put("kind", req.path("kind").asString());
    }
    return body;
  }

  private APIResponse putPosting(long postingId, ObjectNode body) {
    return page.request()
        .put(
            "/api/postings/" + postingId,
            RequestOptions.create()
                .setHeader("Authorization", "Bearer " + TOKEN)
                .setHeader("Content-Type", "application/json")
                .setData(body.toString()));
  }

  /** The paragraphs of the first DrawingML text box of a DOCX (the copy in mc:Fallback is the same text). */
  private static List<String> textBoxLines(Path docx) {
    try (ZipFile zip = new ZipFile(docx.toFile())) {
      String xml =
          new String(
              zip.getInputStream(zip.getEntry("word/document.xml")).readAllBytes(),
              StandardCharsets.UTF_8);
      Matcher box =
          Pattern.compile("<w:txbxContent>(.*?)</w:txbxContent>", Pattern.DOTALL).matcher(xml);
      List<String> lines = new ArrayList<>();
      if (!box.find()) return lines;
      Matcher paragraph =
          Pattern.compile("<w:p[ >].*?</w:p>", Pattern.DOTALL).matcher(box.group(1));
      while (paragraph.find()) {
        StringBuilder line = new StringBuilder();
        Matcher run = Pattern.compile("<w:t[^>]*>([^<]*)</w:t>").matcher(paragraph.group());
        while (run.find()) line.append(run.group(1));
        if (!line.isEmpty()) lines.add(line.toString());
      }
      return lines;
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /** A file of the fixture pack {@code anonymization-cases} (18.10.5). */
  private static Path resource(String name) throws Exception {
    URL url =
        UC01_SubmitAndAnonymizeApplicationTest.class.getResource(
            "/e2e/anonymization-cases/" + name);
    assertThat(url).as(name).isNotNull();
    return Path.of(url.toURI());
  }

  /** One document of the pack and its cases ({@code {kind, text[, expected]}}). */
  private record CaseDocument(String content, List<String[]> cases) {}

  /** The pack grammar of change request #167: a {@code CANDIDATE} line starts a new document. */
  private static List<CaseDocument> caseDocuments(Path file) throws Exception {
    List<CaseDocument> documents = new ArrayList<>();
    List<String> content = new ArrayList<>();
    List<String[]> cases = new ArrayList<>();
    boolean candidate = false;
    for (String line : Files.readAllLines(file)) {
      if (line.isBlank() || line.startsWith("#")) continue;
      String[] c = line.split("\t", -1);
      if (c[0].equals("CANDIDATE") && !content.isEmpty()) {
        documents.add(caseDocument(content, cases, candidate));
        content = new ArrayList<>();
        cases = new ArrayList<>();
      }
      if (content.isEmpty()) candidate = c[0].equals("CANDIDATE");
      content.add(c[1]);
      if (c[0].equals("MATCH") || c[0].equals("KEEP")) cases.add(c);
    }
    if (!content.isEmpty()) documents.add(caseDocument(content, cases, candidate));
    return documents;
  }

  /**
   * The cases are body lines as in a CV: a section heading follows the candidate line (or opens a document without one),
   * because before the first heading the whole text is the header zone, where two list names side by side are taken for
   * the candidate (9.22.3). A neutral filler line is added when the document has fewer than 40 letters (AC-8-15 note).
   */
  private static CaseDocument caseDocument(
      List<String> content, List<String[]> cases, boolean candidate) {
    List<String> lines = new ArrayList<>(content);
    lines.add(candidate ? 1 : 0, "Experience");
    String text = String.join("\n", lines);
    if (text.codePoints().filter(Character::isLetter).count() < 40) text += "\n" + FILLER;
    return new CaseDocument(text, List.copyOf(cases));
  }

  private UiPages.UploadPage openUpload(long postingId) {
    page.addInitScript(PART_RECORDER);
    page.navigate("/postings/" + postingId + "/upload");
    UiPages.UploadPage upload = new UiPages.UploadPage(page);
    ui(upload.browseButton()).isVisible();
    return upload;
  }

  /** Clicks the import button (its exact name is part of the scenario) and returns the import response. */
  private Response importFiles(UiPages.UploadPage upload, String buttonName) {
    ui(upload.importButton()).hasText(buttonName);
    return page.waitForResponse(
        r -> r.url().endsWith("/applications") && r.request().method().equals("POST"),
        IMPORT_WAIT,
        () -> upload.importButton().click());
  }

  private static LocatorAssertions ui(Locator locator) {
    return PlaywrightAssertions.assertThat(locator);
  }

  private static List<JsonNode> items(Response response) {
    JsonNode body = parse(response.text());
    List<JsonNode> items = new ArrayList<>();
    body.path("items").forEach(items::add);
    for (int i = 0; i < items.size(); i++)
      assertThat(items.get(i).path("index").asInt()).isEqualTo(i);
    return items;
  }

  /** The file names of the parts named {@code files} that the page sent (see {@link #PART_RECORDER}). */
  @SuppressWarnings("unchecked")
  private List<String> fileParts() {
    return (List<String>)
        page.evaluate(
            "() => window.__uploadParts.filter(p => p.name === 'files').map(p => p.fileName)");
  }

  private static JsonNode stage(JsonNode explanation, String stage) {
    for (JsonNode s : explanation.path("stages"))
      if (stage.equals(s.path("stage").asString())) return s;
    throw new AssertionError("no stage " + stage + " in the explanation");
  }

  private static List<String> strings(JsonNode array) {
    List<String> values = new ArrayList<>();
    array.forEach(v -> values.add(v.asString()));
    return values;
  }

  /**
   * The diacritic fold of the manifest compare, with capital I and lower-case l as one letter: in the sans-serif raster
   * of the corpus they are the same glyph, and Tesseract 5.5 reads "SwiftUI" as "SwiftUl" (ST-3).
   */
  private static String ocrFold(String text) {
    return PiiAssertions.fold(text).replace('l', 'i');
  }

  private static List<String> tokens(String text) {
    return List.of(text.split("[^\\p{L}\\p{N}+#.]+"));
  }

  private static JsonNode parse(String json) {
    return JSON.readTree(json);
  }
}
