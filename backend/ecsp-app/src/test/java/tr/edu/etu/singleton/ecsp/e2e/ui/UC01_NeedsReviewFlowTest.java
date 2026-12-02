package tr.edu.etu.singleton.ecsp.e2e.ui;

import static org.assertj.core.api.Assertions.assertThat;

import com.microsoft.playwright.APIResponse;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Response;
import com.microsoft.playwright.assertions.LocatorAssertions;
import com.microsoft.playwright.assertions.PlaywrightAssertions;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;
import tr.edu.etu.singleton.ecsp.anonymization.rules.TextNormalizer;
import tr.edu.etu.singleton.ecsp.e2e.E2ETestBase;
import tr.edu.etu.singleton.ecsp.e2e.support.ImportResponse;
import tr.edu.etu.singleton.ecsp.e2e.support.JobAwaiter;
import tr.edu.etu.singleton.ecsp.e2e.support.JobRef;
import tr.edu.etu.singleton.ecsp.e2e.support.Journal;
import tr.edu.etu.singleton.ecsp.e2e.support.LogCapture;
import tr.edu.etu.singleton.ecsp.e2e.support.Samples;
import tr.edu.etu.singleton.ecsp.e2e.support.UiPages;

/**
 * UC-01 5a/8a: the NEEDS_REVIEW loop through the review drawer and the review API (18.5.1): confirm with an extra term,
 * reject, the review triggers, stored-text offsets, form validation and the review details (AC-ANON-06/07/11/13,
 * AC-13-04b, AC-13-21, DEC-APP-08/09, DEC-ANON-25, FE-AC-06).
 */
class UC01_NeedsReviewFlowTest extends E2ETestBase {

  private static final String NAME_NOT_FOUND_LINE =
      "The candidate's name was not recognized. Check the text and add the name under Additional"
          + " terms to redact.";
  private static final Pattern PLACEHOLDER = Pattern.compile("\\[[A-Z_]+\\]");
  private static final String REDACTED = "[REDACTED]";
  private static final String OWN_EMPLOYER = "Example Broadcast Platform Ltd";
  private static final JsonMapper JSON = JsonMapper.builder().build();

  @Autowired LogCapture logs;

  @TempDir Path tmp;

  // ---- E2E-15 -------------------------------------------------------------------------------

  @Test
  void confirmClosesTheLoop() {
    logs.clear();
    // other scenarios import CV04 and keep its employers in their rows, so the term of this one is
    // an employer of its own, or step (4) would find it in their text
    String employer = Samples.manifestEntry("CV04").path("employers").get(0).asString();
    String term = OWN_EMPLOYER;
    String text = personalLinesRemoved("CV04", true);
    assertThat(text).contains(employer);
    long postingId = newPosting("P01");
    long id =
        importOne(
            postingId,
            Samples.textDocx(tmp, "cv04-own-employer.docx", text.replace(employer, term)));

    // (1) waits for review without a HARD finding
    JsonNode before = api.application(id);
    assertThat(before.path("status").asString()).isEqualTo("NEEDS_REVIEW");
    assertThat(strings(before.path("reviewReasons"))).containsExactly("ANONYMIZATION_UNCERTAIN");
    assertThat(before.path("piiFindings")).isEmpty();
    String textBefore = before.path("anonymizedText").asString();
    int occurrences = occurrences(textBefore, term);
    assertThat(occurrences).as("the employer is in the text").isPositive();
    int countsBefore = sum(before.path("replacementCounts"));

    // (2) + (6) the drawer: why it needs review, no findings, then confirm with the extra term
    UiPages.ReviewDrawer drawer = openDrawer(postingId, before.path("displayId").asString());
    ui(drawer.anonymizedText()).isVisible();
    Locator why = drawer.dialog().getByText(NAME_NOT_FOUND_LINE);
    ui(why).hasCount(1);
    ui(drawer.dialog().getByText("Personal data found")).hasCount(0); // none here (E2E-74 has some)
    extraTerms(drawer).fill(term);
    extraTerms(drawer).press("Enter");
    Response reviewResponse =
        page.waitForResponse(
            r -> r.url().endsWith("/applications/" + id + "/review"),
            () -> drawer.confirmButton().click());

    // (3) redacted everywhere, counts grew by the occurrences
    JsonNode after = api.application(id);
    assertThat(after.path("status").asString())
        .as(
            "after CONFIRM: %s %s findings %s; review answer %s",
            after.path("reviewReasons"),
            after.path("reviewDetails"),
            after.path("piiFindings").size(),
            reviewResponse.status())
        .isEqualTo("ANONYMIZED");
    assertThat(after.path("anonymizedText").asString()).doesNotContain(term);
    assertThat(sum(after.path("replacementCounts")) - countsBefore).isEqualTo(occurrences);
    String stored = db.applicationColumn(id, "anonymized_cv_json");
    assertThat(stored).doesNotContain(term);

    // (4) the term is stored and logged nowhere; the review response does not echo it
    assertThat(db.allTextColumnValues()).noneMatch(v -> v.contains(term));
    assertThat(logs.rawLines()).noneMatch(l -> l.contains(term));
    assertThat(reviewResponse.status()).isEqualTo(200);
    assertThat(reviewResponse.text()).doesNotContain(term);

    // (5) screened without a guard block
    awaitJob(api.screen(postingId, id));
    JsonNode scored = api.application(id);
    assertThat(scored.path("status").asString()).isEqualTo("SCORED");
    assertThat(strings(scored.path("reviewReasons"))).doesNotContain("PII_BLOCKED_BY_GUARD");
  }

  // ---- E2E-16 -------------------------------------------------------------------------------

  @Test
  void reviewRejectIsTerminal() {
    long postingId = newPosting("P01");
    long id = importOne(postingId, Samples.gate("gate-lowdpi-7pt.pdf"));
    assertThat(api.application(id).path("status").asString()).isEqualTo("NEEDS_REVIEW");
    long jobs = db.count("screening_job");

    assertThat(api.review(id, review("REJECT", List.of(), List.of())).status()).isEqualTo(200);
    JsonNode rejected = api.application(id);
    assertThat(rejected.path("status").asString()).isEqualTo("REJECTED_BY_REVIEWER");
    assertThat(strings(rejected.path("allowedActions"))).containsExactly("EXPLAIN");

    JobRef ref = api.screen(postingId, id);
    assertThat(ref.status()).isEqualTo(409);
    assertThat(ref.body().path("errorCode").asString()).isEqualTo("ERR-NOT-SCREENABLE");
    assertThat(db.count("screening_job")).isEqualTo(jobs);
  }

  // ---- E2E-20 -------------------------------------------------------------------------------

  @Test
  void residualPiiNeedsReview() {
    long postingId = newPosting("P01");
    long noName = importOne(postingId, withoutPersonalLines("CV01", "cv01-no-pii.docx", true));
    long emailOnly = importOne(postingId, cv01WithoutNameLine());

    assertReviewFlag(postingId, noName, "NAME_NOT_FOUND");
    assertReviewFlag(postingId, emailOnly, "NAME_LOW_CONFIDENCE");
    assertThat(Journal.calls(claude)).isEmpty();
  }

  // ---- E2E-74 -------------------------------------------------------------------------------

  @Test
  void findingOffsetsIndexStoredText() {
    long postingId = newPosting("P01");
    List<Long> ids =
        List.of(
            importOne(postingId, withoutPersonalLines("CV04", "cv04-no-name.docx", true)),
            importOne(postingId, withoutPersonalLines("CV01", "cv01-no-pii.docx", true)),
            importOne(postingId, cv01WithoutNameLine()));

    for (long id : ids) {
      JsonNode view = api.application(id);
      assertStoredTextIsNormalized(id);
      assertFindingsIndexTheText(view);
      UiPages.ReviewDrawer drawer = openDrawer(postingId, view.path("displayId").asString());
      Locator marks = drawer.dialog().locator("mark[data-finding-key]");
      ui(marks).hasCount(view.path("piiFindings").size());
      String text = view.path("anonymizedText").asString();
      for (int i = 0; i < view.path("piiFindings").size(); i++) {
        JsonNode f = view.path("piiFindings").get(i);
        String expected = text.substring(f.path("start").asInt(), f.path("end").asInt());
        assertThat(marks.nth(i).innerText()).startsWith(expected);
      }
      page.keyboard().press("Escape");

      // after a CONFIRM with an extra term the stored text is still normalized
      String word = firstWord(text);
      List<String> keys = new ArrayList<>();
      view.path("piiFindings").forEach(f -> keys.add(f.path("key").asString()));
      assertThat(api.review(id, review("CONFIRM", List.of(word), keys)).status()).isEqualTo(200);
      assertStoredTextIsNormalized(id);
    }
  }

  // ---- E2E-91 -------------------------------------------------------------------------------

  @Test
  void reviewFormValidation() {
    expectHttpErrors(422);
    long postingId = newPosting("P01");
    long id = importOne(postingId, Samples.gate("gate-lowdpi-7pt.pdf"));
    assertThat(api.application(id).path("status").asString()).isEqualTo("NEEDS_REVIEW");
    String row = rowSnapshot(id);

    assertRejected(
        id,
        review("CONFIRM", List.of("[x]"), List.of()),
        "ERR-REVIEW-TERM-INVALID",
        "extraTermsToRedact[0]");
    assertThat(rowSnapshot(id)).isEqualTo(row);
    String unknownKey = "email:" + "0".repeat(64);
    assertRejected(
        id,
        review("CONFIRM", List.of(), List.of(unknownKey)),
        "ERR-REVIEW-FINDING-UNKNOWN",
        "acknowledgedFindingKeys[0]");
    assertThat(rowSnapshot(id)).isEqualTo(row);
    APIResponse rejectWithTerms = api.review(id, review("REJECT", List.of("Example"), List.of()));
    assertThat(rejectWithTerms.status()).isEqualTo(422);
    assertThat(rowSnapshot(id)).isEqualTo(row);
  }

  // ---- E2E-92 -------------------------------------------------------------------------------

  @Test
  void reviewDetailsExplainWhyReviewIsNeeded() {
    long postingId = newPosting("P01");
    long noName = importOne(postingId, withoutPersonalLines("CV01", "cv01-no-pii.docx", true));
    long lowDpi = importOne(postingId, Samples.gate("gate-lowdpi-7pt.pdf"));
    long cv07 = importOne(postingId, Samples.cv("CV07"));

    // (a) the details behind the review reasons; cleared after CONFIRM
    JsonNode a = api.application(noName);
    assertThat(strings(a.path("reviewDetails"))).contains("NAME_NOT_FOUND");
    assertThat(a.path("piiFindings")).isEmpty();
    assertThat(strings(api.application(lowDpi).path("reviewDetails")))
        .contains("OCR_CONFIDENCE_BELOW_THRESHOLD", "OCR_ORIGIN");
    for (long id : List.of(noName, lowDpi)) {
      confirmAcknowledgingAll(id, List.of());
      assertThat(api.application(id).path("reviewDetails")).isEmpty();
    }

    // (b) redaction provenance of the image-only CV07 while it waits for review (AC-ANON-13)
    JsonNode view = api.application(cv07);
    assertThat(view.path("status").asString()).isEqualTo("NEEDS_REVIEW");
    assertThat(strings(view.path("reviewDetails"))).contains("OCR_ORIGIN");
    String text = view.path("anonymizedText").asString();
    JsonNode redactions = view.path("redactions");
    Matcher m = PLACEHOLDER.matcher(text);
    int placeholders = 0;
    while (m.find()) {
      placeholders++;
      int start = m.start(), end = m.end();
      List<JsonNode> covering = new ArrayList<>();
      redactions.forEach(
          r -> {
            if (r.path("start").asInt() == start && r.path("end").asInt() == end) covering.add(r);
          });
      assertThat(covering).as("placeholder %s at %d", m.group(), start).hasSize(1);
      assertThat(covering.get(0).path("detectors")).isNotEmpty();
      for (JsonNode d : covering.get(0).path("detectors")) {
        assertThat(d.path("detector").asString())
            .isIn("RULES", "SEED", "NER", "GAZETTEER", "PROPAGATION");
        assertThat(d.path("score").isNull())
            .isEqualTo(!d.path("detector").asString().equals("NER"));
      }
    }
    assertThat(redactions).hasSize(placeholders);
    view.path("piiFindings").forEach(f -> assertThat(f.path("detectors")).isNotEmpty());
    UiPages.ReviewDrawer drawer = openDrawer(postingId, view.path("displayId").asString());
    Locator spans = drawer.redactions();
    ui(spans).hasCount(redactions.size());
    for (int i = 0; i < redactions.size(); i++) {
      List<String> ids = new ArrayList<>();
      redactions.get(i).path("detectors").forEach(d -> ids.add(d.path("detector").asString()));
      ui(spans.nth(i)).hasAttribute("data-detectors", String.join(",", ids));
    }
    page.keyboard().press("Escape");

    // (c) a reviewer redaction is stored as a span without detectors; the view of ANONYMIZED has
    // none
    int redactedBefore = occurrences(text, REDACTED);
    String word = firstWord(text);
    confirmAcknowledgingAll(cv07, List.of(word));
    JsonNode confirmed = api.application(cv07);
    assertThat(confirmed.path("status").asString()).isEqualTo("ANONYMIZED");
    assertThat(confirmed.path("redactions")).isEmpty();
    int newTokens =
        occurrences(confirmed.path("anonymizedText").asString(), REDACTED) - redactedBefore;
    assertThat(newTokens).isPositive();
    JsonNode stored = JSON.readTree(db.applicationColumn(cv07, "redactions_json"));
    int reviewerSpans = 0;
    for (JsonNode s : stored) if (s.path("detectors").isEmpty()) reviewerSpans++;
    assertThat(reviewerSpans).isEqualTo(newTokens);
    assertThat(stored).hasSize(redactions.size() + newTokens);
  }

  // ---- helpers ------------------------------------------------------------------------------

  /** Samples.text(cvId) without every line that holds a planted personal value (and the name line). */
  private Path withoutPersonalLines(String cvId, String fileName, boolean dropNameParts) {
    return Samples.textDocx(tmp, fileName, personalLinesRemoved(cvId, dropNameParts));
  }

  private String personalLinesRemoved(String cvId, boolean dropNameParts) {
    JsonNode pii = Samples.manifestEntry(cvId).path("pii");
    List<String> values = new ArrayList<>();
    for (String k :
        List.of("fullName", "email", "phone", "address", "birthDateDisplay", "nationalId"))
      if (pii.path(k).isString()) values.add(pii.path(k).asString());
    pii.path("urls").forEach(u -> values.add(u.asString()));
    if (dropNameParts) pii.path("nameParts").forEach(p -> values.add(p.asString()));
    StringBuilder kept = new StringBuilder();
    for (String line : Samples.text(cvId).split("\n"))
      if (values.stream().noneMatch(line::contains)) kept.append(line).append('\n');
    return kept.toString();
  }

  /** E2E-20 (b): CV01's text with the name line removed and the e-mail line kept. */
  private Path cv01WithoutNameLine() {
    JsonNode pii = Samples.manifestEntry("CV01").path("pii");
    List<String> parts = new ArrayList<>();
    pii.path("nameParts").forEach(p -> parts.add(p.asString()));
    String email = pii.path("email").asString();
    StringBuilder kept = new StringBuilder();
    for (String line : Samples.text("CV01").split("\n"))
      if (line.contains(email) || parts.stream().noneMatch(line::contains))
        kept.append(line).append('\n');
    return Samples.textDocx(tmp, "cv01-email-only.docx", kept.toString());
  }

  private void assertReviewFlag(long postingId, long id, String detail) {
    JsonNode view = api.application(id);
    assertThat(view.path("status").asString()).isEqualTo("NEEDS_REVIEW");
    assertThat(strings(view.path("reviewReasons"))).contains("ANONYMIZATION_UNCERTAIN");
    JsonNode record = record(api.explanation(id), "ANONYMIZATION");
    assertThat(record.path("status").asString()).isEqualTo("COMPLETED"); // a flag, not a failure
    assertThat(record.path("facts").path("reviewDetail").asString()).contains(detail);
    JobRef ref = api.screen(postingId, id);
    assertThat(ref.status()).isEqualTo(409);
    assertThat(ref.body().path("errorCode").asString()).isEqualTo("ERR-NOT-SCREENABLE");
  }

  /** The stored AnonymizedCv text and every section are fixed points of the 9.5.1 normalizer. */
  private void assertStoredTextIsNormalized(long id) {
    JsonNode cv = JSON.readTree(db.applicationColumn(id, "anonymized_cv_json"));
    String text = cv.path("text").asString();
    assertThat(TextNormalizer.normalize(text)).isEqualTo(text);
    for (JsonNode section : cv.path("sections")) {
      String s = section.path("text").asString("");
      assertThat(TextNormalizer.normalize(s)).isEqualTo(s);
    }
  }

  private static void assertFindingsIndexTheText(JsonNode view) {
    String text = view.path("anonymizedText").asString();
    for (JsonNode f : view.path("piiFindings")) {
      int start = f.path("start").asInt(), end = f.path("end").asInt();
      assertThat(start).isGreaterThanOrEqualTo(0).isLessThan(end);
      assertThat(end).isLessThanOrEqualTo(text.length());
      assertThat(text.substring(start, end)).isNotBlank();
    }
  }

  private void confirmAcknowledgingAll(long id, List<String> terms) {
    List<String> keys = new ArrayList<>();
    api.application(id).path("piiFindings").forEach(f -> keys.add(f.path("key").asString()));
    assertThat(api.review(id, review("CONFIRM", terms, keys)).status()).isEqualTo(200);
  }

  private void assertRejected(long id, String body, String code, String field) {
    APIResponse r = api.review(id, body);
    assertThat(r.status()).isEqualTo(422);
    JsonNode problem = JSON.readTree(r.text());
    assertThat(problem.path("errorCode").asString()).isEqualTo(code);
    assertThat(problem.toString()).contains(field);
  }

  /** The application row as the review must leave it: status, version and the review columns. */
  private String rowSnapshot(long id) {
    return String.join(
        "|",
        String.valueOf(db.applicationColumn(id, "status")),
        String.valueOf(db.applicationColumn(id, "version")),
        String.valueOf(db.applicationColumn(id, "acknowledged_pii_keys")),
        String.valueOf(db.applicationColumn(id, "anonymized_cv_json")));
  }

  private static String review(String kind, List<String> terms, List<String> keys) {
    ObjectNode body = JSON.createObjectNode().put("kind", kind);
    body.set("extraTermsToRedact", JSON.valueToTree(terms));
    body.set("acknowledgedFindingKeys", JSON.valueToTree(keys));
    return body.toString();
  }

  private UiPages.ReviewDrawer openDrawer(long postingId, String displayId) {
    page.navigate("/postings/" + postingId + "/ranking");
    new UiPages.RankingPage(page).reviewButton(displayId).click();
    UiPages.ReviewDrawer drawer = new UiPages.ReviewDrawer(page, displayId);
    ui(drawer.dialog()).isVisible();
    return drawer;
  }

  /** The first word of at least five letters that is not a placeholder (a well-formed extra term). */
  private static String firstWord(String text) {
    Matcher m = Pattern.compile("(?<![\\[\\p{L}])\\p{L}{5,}(?![\\]\\p{L}])").matcher(text);
    while (m.find()) if (!m.group().equals(m.group().toUpperCase())) return m.group();
    throw new AssertionError("no word in the text");
  }

  private long importOne(long postingId, Path file) {
    ImportResponse response = api.upload(postingId, file);
    assertThat(response.status()).isEqualTo(200);
    JsonNode item = response.body().path("items").get(0);
    assertThat(item.path("created").asBoolean()).as(item.toString()).isTrue();
    return item.path("applicationId").asLong();
  }

  private JsonNode awaitJob(JobRef ref) {
    assertThat(ref.status()).as(ref.body().toString()).isEqualTo(202);
    return JobAwaiter.awaitTerminal(api, ref.jobId());
  }

  private static JsonNode record(JsonNode explanation, String stage) {
    for (JsonNode s : explanation.path("stages"))
      if (stage.equals(s.path("stage").asString())) return s.path("record");
    throw new AssertionError("no stage " + stage + " in the explanation");
  }

  private static int sum(JsonNode counts) {
    int total = 0;
    for (JsonNode v : counts) total += v.asInt();
    return total;
  }

  private static int occurrences(String text, String needle) {
    int n = 0;
    for (int i = text.indexOf(needle); i >= 0; i = text.indexOf(needle, i + 1)) n++;
    return n;
  }

  private static List<String> strings(JsonNode array) {
    List<String> values = new ArrayList<>();
    array.forEach(v -> values.add(v.asString()));
    return values;
  }

  /**
   * The "Additional terms to redact" field by its label: the drawer renders a Mantine TagsInput, whose input has the
   * combobox role, so the textbox locator of UiPages does not find it.
   */
  private static Locator extraTerms(UiPages.ReviewDrawer drawer) {
    return drawer
        .dialog()
        .getByLabel("Additional terms to redact", new Locator.GetByLabelOptions().setExact(true));
  }

  private static LocatorAssertions ui(Locator locator) {
    return PlaywrightAssertions.assertThat(locator);
  }
}
