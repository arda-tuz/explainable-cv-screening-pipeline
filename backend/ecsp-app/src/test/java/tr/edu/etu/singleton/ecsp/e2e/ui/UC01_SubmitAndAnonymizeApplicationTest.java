package tr.edu.etu.singleton.ecsp.e2e.ui;

import static org.assertj.core.api.Assertions.assertThat;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Response;
import com.microsoft.playwright.assertions.LocatorAssertions;
import com.microsoft.playwright.assertions.PlaywrightAssertions;
import com.microsoft.playwright.options.AriaRole;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tr.edu.etu.singleton.ecsp.e2e.E2ETestBase;
import tr.edu.etu.singleton.ecsp.e2e.support.Canary;
import tr.edu.etu.singleton.ecsp.e2e.support.CanaryRegistry;
import tr.edu.etu.singleton.ecsp.e2e.support.ImportResponse;
import tr.edu.etu.singleton.ecsp.e2e.support.Journal;
import tr.edu.etu.singleton.ecsp.e2e.support.PiiAssertions;
import tr.edu.etu.singleton.ecsp.e2e.support.Samples;
import tr.edu.etu.singleton.ecsp.e2e.support.UiPages;

/**
 * UC-01 Submit and anonymize an application, through the Upload page (18.4, 18.5). This class has the acceptance
 * scenarios E2E-01, E2E-02 and E2E-04; the other UC-01 scenarios are added by AR4-E2E.
 */
@Tag("locale-sensitive")
@Disabled("#52: pending S4 integration")
class UC01_SubmitAndAnonymizeApplicationTest extends E2ETestBase {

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

  @TempDir Path tmp;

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

  // ---- helpers ------------------------------------------------------------------------------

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
