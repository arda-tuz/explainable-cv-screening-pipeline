package tr.edu.etu.singleton.ecsp.e2e.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.stubbing.ServeEvent;
import com.microsoft.playwright.APIResponse;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Response;
import com.microsoft.playwright.assertions.LocatorAssertions;
import com.microsoft.playwright.assertions.PlaywrightAssertions;
import com.microsoft.playwright.options.AriaRole;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.boot.health.contributor.Status;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;
import tr.edu.etu.singleton.ecsp.e2e.E2ETestBase;
import tr.edu.etu.singleton.ecsp.e2e.support.A11y;
import tr.edu.etu.singleton.ecsp.e2e.support.Canary;
import tr.edu.etu.singleton.ecsp.e2e.support.CanaryRegistry;
import tr.edu.etu.singleton.ecsp.e2e.support.JobAwaiter;
import tr.edu.etu.singleton.ecsp.e2e.support.JobRef;
import tr.edu.etu.singleton.ecsp.e2e.support.Journal;
import tr.edu.etu.singleton.ecsp.e2e.support.JsonStrings;
import tr.edu.etu.singleton.ecsp.e2e.support.LogCapture;
import tr.edu.etu.singleton.ecsp.e2e.support.PiiAssertions;
import tr.edu.etu.singleton.ecsp.e2e.support.Samples;
import tr.edu.etu.singleton.ecsp.e2e.support.UiPages;

/**
 * Degraded anonymization in its own context (18.2.2 "NER models missing"; 18.5.8 E2E-110; DEC-ANON-ENSEMBLE fallback,
 * Null Object idiom {@code UnavailableDetector}, AC-ANON-12, AC-13-24 degraded half, AC-6-12, FE-AC-18, HLT-AC-02):
 * with an empty models directory the application still starts, every imported CV is forced to NEEDS_REVIEW with
 * {@code DETECTOR_UNAVAILABLE}, the global and the per-document banners are shown, and the remaining detectors still
 * keep every planted value away from the LLM.
 */
// the startup WARNING of A5 is written while Spring sets Logback up, before any appender of the
// test
// exists; the extension captures the console from before the context starts
@ExtendWith(OutputCaptureExtension.class)
@TestPropertySource(
    properties =
        "spring.datasource.url=jdbc:h2:mem:ecsp-AnonymizationDegradedModeTest;DB_CLOSE_DELAY=-1")
class AnonymizationDegradedModeTest extends E2ETestBase {

  /** 18.10.6: the empty models directory, created once in the static initializer. */
  private static final Path NO_MODELS = emptyModelsDir();

  private static final String[] CV_IDS = {"CV01", "CV12", "CV17"};
  private static final Pattern DISPLAY_ID = Pattern.compile("^APP-\\d{6,}$");

  // texts of 16.10.2 and 16.12.3.4 (frontend/src/i18n/en.json)
  private static final String NER_TITLE = "Name detection (NER) unavailable";
  private static final String GLOBAL_BANNER_TEXT =
      "Every new upload needs a manual review before screening.";
  private static final String GLOBAL_BANNER_DETECTORS = "Unavailable: NER";
  private static final String DRAWER_ALERT_TEXT =
      "The local name-detection models are not available on this server, so names may be missed."
          + " Read the whole text carefully before confirming.";
  private static final String DETECTOR_UNAVAILABLE_LINE =
      "A name-detection model was not available, so the automatic redaction may have missed"
          + " names. Check the whole text.";
  private static final String NEEDS_REVIEW_LABEL = "Needs review";
  private static final String ANONYMIZATION_UNCERTAIN_LABEL =
      "Possible personal data left in the text";

  /** 9.22.10: the one startup line of the missing model. */
  private static final String NER_UNAVAILABLE_EVENT =
      "event=ner.unavailable detector=NER cause=missing";

  private static final JsonMapper JSON = JsonMapper.builder().build();

  @DynamicPropertySource
  static void modelsDirProperty(DynamicPropertyRegistry r) {
    r.add("ecsp.anonymization.ner.models-dir", NO_MODELS::toString);
  }

  @Autowired LogCapture logs;

  @Autowired
  @Qualifier("nerHealthIndicator")
  HealthIndicator nerHealth;

  // ---- E2E-110 ------------------------------------------------------------------------------

  @Test
  void missingModelsForceReview(CapturedOutput startup) throws IOException {
    // A1: the application started; health UP, the ner component UP with the model UNAVAILABLE
    // ecsp.data-dir of profile test (17.1.7) is only read by the disk-space health check, which
    // reports DOWN while the directory does not exist
    Files.createDirectories(Path.of(System.getProperty("java.io.tmpdir"), "ecsp-test"));
    APIResponse healthResponse = page.request().get("/actuator/health");
    assertThat(healthResponse.status()).as(healthResponse.text()).isEqualTo(200);
    JsonNode health = JSON.readTree(healthResponse.text());
    assertThat(health.path("status").asString()).isEqualTo("UP");
    assertThat(health.path("components").path("ner").path("status").asString())
        .as("ner is never DOWN")
        .isEqualTo("UP");
    // details are hidden outside dev (17.4), so the model detail is read from the contributor
    Health ner = nerHealth.health();
    assertThat(ner.getStatus()).isEqualTo(Status.UP);
    assertThat(ner.getDetails()).containsEntry("model", "UNAVAILABLE");
    JsonNode info = api.systemInfo();
    assertThat(info.path("nerAvailable").asBoolean(true)).isFalse();
    assertThat(strings(info.path("unavailableDetectors"))).containsExactly("NER");

    // A2: import CV01.pdf, CV12.docx, CV17.odt through the upload page
    long postingId = newPosting("P01");
    page.navigate("/postings/" + postingId + "/upload");
    UiPages.UploadPage upload = new UiPages.UploadPage(page);
    ui(upload.browseButton()).isVisible();

    // A3 (global banner): below the header on every page while nerAvailable is false
    Locator globalBanner =
        page.getByRole(AriaRole.ALERT, new Page.GetByRoleOptions().setName(NER_TITLE));
    ui(globalBanner).hasCount(1);
    ui(globalBanner).isVisible();
    ui(globalBanner).containsText(GLOBAL_BANNER_TEXT);
    ui(globalBanner).containsText(GLOBAL_BANNER_DETECTORS);

    Path[] files = new Path[CV_IDS.length];
    for (int i = 0; i < CV_IDS.length; i++) files[i] = Samples.cv(CV_IDS[i]);
    upload.input().setInputFiles(files);
    ui(upload.importButton()).hasText("Import 3 files");
    Response response =
        page.waitForResponse(
            r -> r.url().endsWith("/applications") && r.request().method().equals("POST"),
            () -> upload.importButton().click());
    assertThat(response.status()).isEqualTo(200);

    List<JsonNode> items = new ArrayList<>();
    JSON.readTree(response.text()).path("items").forEach(items::add);
    assertThat(items).hasSize(CV_IDS.length);
    List<Long> ids = new ArrayList<>();
    for (int i = 0; i < items.size(); i++) {
      JsonNode item = items.get(i);
      assertThat(item.path("index").asInt()).isEqualTo(i);
      assertThat(item.path("created").asBoolean()).as(CV_IDS[i]).isTrue();
      assertThat(item.path("status").asString())
          .as("%s is never a silent ANONYMIZED", CV_IDS[i])
          .isEqualTo("NEEDS_REVIEW");
      long id = item.path("applicationId").asLong();
      ids.add(id);
      JsonNode application = api.application(id);
      assertThat(application.path("status").asString()).as(CV_IDS[i]).isEqualTo("NEEDS_REVIEW");
      assertThat(strings(application.path("reviewReasons")))
          .as(CV_IDS[i])
          .contains("ANONYMIZATION_UNCERTAIN");
      assertThat(strings(application.path("reviewDetails")))
          .as(CV_IDS[i])
          .contains("DETECTOR_UNAVAILABLE");
    }
    assertThat(Journal.calls(claude)).as("no LLM request in UC-01 (AC-6-12)").isEmpty();

    // A3 (upload rows): "Needs review" with the reason
    for (int n = 1; n <= CV_IDS.length; n++) {
      Locator row = upload.row(n);
      ui(row.getByTestId("status-badge")).hasAttribute("data-status", "NEEDS_REVIEW");
      ui(row.getByTestId("status-badge")).containsText(NEEDS_REVIEW_LABEL);
      ui(row).containsText(ANONYMIZATION_UNCERTAIN_LABEL);
    }

    // A3 (review drawer): its own alert inside the dialog, the DETECTOR_UNAVAILABLE line and the
    // redaction spans with their provenance, none from NER
    String displayId = items.get(0).path("displayId").asString();
    assertThat(displayId).matches(DISPLAY_ID);
    upload
        .row(1)
        .getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Review").setExact(true))
        .click();
    UiPages.ReviewDrawer drawer = new UiPages.ReviewDrawer(page, displayId);
    ui(drawer.dialog()).isVisible();
    ui(drawer.nerUnavailableAlert()).isVisible();
    ui(drawer.nerUnavailableAlert()).containsText(DRAWER_ALERT_TEXT);
    ui(drawer.dialog()).containsText(DETECTOR_UNAVAILABLE_LINE);
    ui(drawer.anonymizedText()).isVisible();
    ui(drawer.redactions().first()).isVisible();
    List<Locator> spans = drawer.redactions().all();
    assertThat(spans).isNotEmpty();
    for (Locator span : spans) {
      String detectors = span.getAttribute("data-detectors");
      assertThat(detectors).as("data-detectors of a redaction").isNotBlank();
      assertThat(List.of(detectors.split(","))).doesNotContain("NER");
    }
    A11y.assertNoViolations(page, "review-drawer-degraded"); // 18.12.1

    // A4: CONFIRM acknowledging every finding, then screening; no FAIL-class canary of the three
    // CVs in any captured request
    for (long id : ids) confirm(id);
    JobRef job = api.screen(postingId, ids.toArray(Long[]::new));
    assertThat(job.status()).as(job.body().toString()).isEqualTo(202);
    JobAwaiter.awaitTerminal(api, job.jobId());
    assertThat(Journal.calls(claude)).as("the screening reached the LLM").isNotEmpty();
    CanaryRegistry registry = CanaryRegistry.load();
    List<Canary> canaries = new ArrayList<>();
    for (String cv : CV_IDS)
      registry.forCv(cv).stream().filter(Canary::failOnLeak).forEach(canaries::add);
    assertThat(canaries).isNotEmpty();
    List<ServeEvent> events = claude.getAllServeEvents();
    for (ServeEvent e : events) {
      String channel = "WireMock request " + e.getRequest().getUrl();
      JsonNode parsed = parseOrNull(e.getRequest().getBodyAsString());
      assertThat(parsed).as("JSON body of %s", channel).isNotNull();
      // the static system block is the released prompt, not candidate data; justification.v1 itself
      // names "he, she, his or her" in its own rule, so only the rest of the body is scanned (CR
      // #207)
      if (parsed instanceof ObjectNode o) o.remove("system");
      PiiAssertions.assertNoLeak(channel + " (body without system)", parsed.toString(), canaries);
      for (String value : JsonStrings.allTextValues(parsed))
        PiiAssertions.assertNoLeak(channel + " (string value)", value, canaries);
    }

    // A5: one WARNING line for the missing model at startup, no stack trace above WARNING
    List<String> console = startup.getAll().lines().toList();
    List<String> unavailable =
        console.stream().filter(l -> l.contains("event=ner.unavailable")).toList();
    assertThat(unavailable).hasSize(1);
    assertThat(unavailable.get(0)).contains(" WARN ").contains(NER_UNAVAILABLE_EVENT);
    int at = console.indexOf(unavailable.get(0));
    assertThat(at + 1 < console.size() ? console.get(at + 1) : "")
        .as("no stack trace after the line")
        .doesNotStartWith("\tat ")
        .doesNotStartWith("java.");
    List<String> lines = logs.rawLines().toList();
    assertThat(lines)
        .filteredOn(l -> l.startsWith("ERROR "))
        .as("no error about the missing model")
        .noneMatch(
            l ->
                l.contains(".infrastructure.ner.")
                    || l.contains("event=ner.")
                    || l.contains("Onnx")
                    || l.contains(NO_MODELS.toString()));
  }

  // ---- helpers ------------------------------------------------------------------------------

  private static Path emptyModelsDir() {
    try {
      Path dir = Files.createTempDirectory("ecsp-no-models");
      dir.toFile().deleteOnExit();
      return dir;
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /** CONFIRM with no extra terms, acknowledging every finding (E2E-03 step 3). */
  private void confirm(long id) {
    StringBuilder keys = new StringBuilder();
    for (JsonNode finding : api.application(id).path("piiFindings"))
      keys.append(keys.isEmpty() ? "" : ",")
          .append('"')
          .append(finding.path("key").asString())
          .append('"');
    APIResponse r =
        api.review(
            id,
            "{\"kind\":\"CONFIRM\",\"extraTermsToRedact\":[],\"acknowledgedFindingKeys\":["
                + keys
                + "]}");
    assertThat(r.status()).as("CONFIRM of %d: %s", id, r.text()).isEqualTo(200);
  }

  private static JsonNode parseOrNull(String body) {
    if (body == null || body.isBlank()) return null;
    try {
      return JSON.readTree(body);
    } catch (JacksonException e) {
      return null;
    }
  }

  private static LocatorAssertions ui(Locator locator) {
    return PlaywrightAssertions.assertThat(locator);
  }

  private static List<String> strings(JsonNode array) {
    List<String> values = new ArrayList<>();
    array.forEach(v -> values.add(v.asString()));
    return values;
  }
}
