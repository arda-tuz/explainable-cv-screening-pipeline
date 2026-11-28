package tr.edu.etu.singleton.ecsp.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.microsoft.playwright.APIResponse;
import com.microsoft.playwright.Download;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.assertions.PlaywrightAssertions;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.RequestOptions;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.stream.Stream;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;
import tr.edu.etu.singleton.ecsp.application.ScreeningService;
import tr.edu.etu.singleton.ecsp.e2e.E2ETestBase;
import tr.edu.etu.singleton.ecsp.e2e.support.Canary;
import tr.edu.etu.singleton.ecsp.e2e.support.CanaryRegistry;
import tr.edu.etu.singleton.ecsp.e2e.support.ClaudeStubs;
import tr.edu.etu.singleton.ecsp.e2e.support.ImportResponse;
import tr.edu.etu.singleton.ecsp.e2e.support.JobAwaiter;
import tr.edu.etu.singleton.ecsp.e2e.support.JobRef;
import tr.edu.etu.singleton.ecsp.e2e.support.Journal;
import tr.edu.etu.singleton.ecsp.e2e.support.PiiAssertions;
import tr.edu.etu.singleton.ecsp.e2e.support.Samples;
import tr.edu.etu.singleton.ecsp.e2e.support.TestDb;
import tr.edu.etu.singleton.ecsp.e2e.support.UiPages;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;

/**
 * Section 15 wire contract of the explanation endpoints (15.12, 18.5.5 E2E-48, 18.5.7 E2E-80, E2E-98, E2E-99): the
 * two Markdown exports, the shape of the explanation report, the gap rules of 7.5.3 over damaged trails and the stage
 * summary sentences of 7.5.5.
 */
@Disabled("#55: pending S4 integration")
class ExplanationApiE2ETest extends E2ETestBase {

  private static final List<String> STAGES =
      List.of(
          "PARSING", "ANONYMIZATION", "SKILL_EXTRACTION", "MATCHING", "SCORING", "JUSTIFICATION");
  private static final String MARKDOWN = "text/markdown;charset=UTF-8";
  private static final int MAX_LISTED_SKILLS = 10; // 7.5.5

  /** AC-8-15: more than 40 letters and no skill, tool or requirement of P01 (the minimal DOCX of E2E-25). */
  private static final String MINIMAL_CV =
      "I enjoy hiking in the hills, reading long novels and cooking for my friends.";

  @Autowired ScreeningService facade;

  @TempDir Path tmp;

  // ---- E2E-48 -------------------------------------------------------------------------------

  @Test
  void exports() throws IOException {
    long postingId = newPosting("P01");
    long id = importOne(postingId, Samples.cv("CV01"));
    awaitJob(api.screen(postingId, id));
    String displayId = api.application(id).path("displayId").asString();
    List<Canary> canaries = CanaryRegistry.load().forCv("CV01");

    // explanation export
    APIResponse explanation = get("/api/applications/" + id + "/explanation/export");
    assertExport(explanation, "ecsp-explanation-" + displayId + ".md");
    String first = explanation.text();
    assertThat(withoutGenerated(get("/api/applications/" + id + "/explanation/export").text()))
        .as("second call (DB-AC-15: equal apart from the Generated line)")
        .isEqualTo(withoutGenerated(first));
    assertThat(first).contains(displayId);
    for (String stage : STAGES) assertThat(first).contains("| " + stage + " |");
    PiiAssertions.assertNoLeak("explanation export", first, canaries);
    assertThat(withoutGenerated(facade.exportExplanationMarkdown(new ApplicationId(id))))
        .as("AC-15-11: the body is the Facade output")
        .isEqualTo(withoutGenerated(first));
    page.navigate("/applications/" + id);
    UiPages.ExplanationPage view = new UiPages.ExplanationPage(page);
    PlaywrightAssertions.assertThat(view.heading(displayId)).isVisible();
    assertThat(withoutGenerated(download(() -> exportButton().click())))
        .as("UI download of the explanation")
        .isEqualTo(withoutGenerated(first));

    // ranking export
    APIResponse ranking = get("/api/postings/" + postingId + "/export");
    assertExport(ranking, "ecsp-ranking-posting-" + postingId + ".md");
    String rankingText = ranking.text();
    assertThat(withoutGenerated(get("/api/postings/" + postingId + "/export").text()))
        .as("second call (DB-AC-15: equal apart from the Generated line)")
        .isEqualTo(withoutGenerated(rankingText));
    assertThat(rankingText).contains(displayId);
    PiiAssertions.assertNoLeak("ranking export", rankingText, canaries);
    page.navigate("/postings/" + postingId + "/ranking");
    UiPages.RankingPage rankingPage = new UiPages.RankingPage(page);
    assertThat(withoutGenerated(download(() -> rankingPage.exportMarkdown().click())))
        .as("UI download of the ranking")
        .isEqualTo(withoutGenerated(rankingText));
  }

  // ---- E2E-80 -------------------------------------------------------------------------------

  @Test
  void explanationShapes() {
    long postingId = newPosting("P01");
    long id = importOne(postingId, Samples.cv("CV01"));
    awaitJob(api.screen(postingId, id));
    int requests = Journal.calls(claude).size();

    JsonNode report = api.explanation(id);
    long start = System.nanoTime();
    JsonNode second = api.explanation(id);
    long millis = (System.nanoTime() - start) / 1_000_000;

    assertThat(second).isEqualTo(report);
    assertThat(millis).as("2nd explanation call (ST-7)").isLessThan(1_000);
    assertThat(Journal.calls(claude)).as("no LLM request for an explanation").hasSize(requests);
    JsonNode stages = report.path("stages");
    assertThat(stages).hasSize(6);
    for (int k = 0; k < 6; k++) {
      JsonNode s = stages.get(k);
      assertThat(s.path("stage").asString()).isEqualTo(STAGES.get(k));
      JsonNode snapshot = s.path("snapshotBefore");
      if (k < 2) {
        assertThat(snapshot.path("redacted").asBoolean()).as(STAGES.get(k)).isTrue();
        assertThat(snapshot.path("state").isNull()).as(STAGES.get(k)).isTrue();
        assertThat(snapshot.path("redactedSummary").isObject()).as(STAGES.get(k)).isTrue();
      } else {
        assertThat(snapshot.path("redacted").asBoolean()).as(STAGES.get(k)).isFalse();
        assertThat(snapshot.path("state").isObject())
            .as("state of the snapshot before %s is a JSON object", STAGES.get(k))
            .isTrue();
      }
    }
    assertThat(report.path("finalSnapshot").path("state").isObject()).isTrue();
    String label = report.path("score").path("strategyLabel").asString();
    assertThat(label).isNotBlank();
    assertThat(stage(report, "SCORING").path("summary").asString()).endsWith(label);
  }

  // ---- E2E-98 -------------------------------------------------------------------------------

  /** One row of 7.5.3 (or a not-a-gap row): how the trail is damaged and the one expected gap. */
  record GapCase(
      String rule,
      BiConsumer<TestDb, Long> damage,
      String stage,
      String subject,
      String errorCode,
      List<String> nullChangesOf) {
    @Override
    public String toString() {
      return rule;
    }
  }

  static Stream<Arguments> gapCases() {
    return Stream.of(
            new GapCase(
                "G1 corrupt record",
                (db, id) -> db.corruptRecordJson(id, "MATCHING"),
                "MATCHING",
                "RECORD",
                "ERR-RECORD-CORRUPT",
                List.of("MATCHING")),
            new GapCase(
                "G2 missing record",
                (db, id) ->
                    db.deleteRecordEntry(id, "MATCHING"), // the entry also held the snapshot
                "MATCHING",
                "RECORD",
                "ERR-RECORD-MISSING",
                List.of("SKILL_EXTRACTION", "MATCHING")),
            new GapCase(
                "G4 missing snapshot",
                (db, id) -> db.deleteSnapshotEntry(id, "MATCHING"),
                "MATCHING",
                "SNAPSHOT_BEFORE",
                "ERR-SNAPSHOT-MISSING",
                List.of("SKILL_EXTRACTION", "MATCHING")),
            new GapCase(
                "G5 corrupt final snapshot",
                (db, id) -> db.corruptSnapshotJson(id, "COMPLETED"),
                "COMPLETED",
                "FINAL_SNAPSHOT",
                "ERR-MEMENTO-CORRUPT",
                List.of("JUSTIFICATION")),
            new GapCase(
                "G6 missing final snapshot",
                (db, id) -> db.deleteSnapshotEntry(id, "COMPLETED"),
                "COMPLETED",
                "FINAL_SNAPSHOT",
                "ERR-SNAPSHOT-MISSING",
                List.of("JUSTIFICATION")),
            new GapCase(
                "G8 missing profile",
                (db, id) -> db.deleteCandidateProfile(id),
                "COMPLETED",
                "PROFILE",
                "ERR-PROFILE-MISSING",
                List.of()),
            new GapCase(
                "G9 corrupt profile",
                (db, id) -> db.corruptProfileJson(id),
                "COMPLETED",
                "PROFILE",
                "ERR-PROFILE-CORRUPT",
                List.of()),
            new GapCase("not a gap: unscored application", null, null, null, null, List.of()),
            new GapCase("not a gap: fail-stopped application", null, null, null, null, List.of()))
        .map(Arguments::of);
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("gapCases")
  void gapRulesOverDamagedTrails(GapCase c) {
    long postingId = newPosting("P01");
    List<Long> ids = importAll(postingId, Samples.cv("CV01"), Samples.cv("CV02"));
    long subject = ids.get(0), untouched = ids.get(1);

    if (c.rule().endsWith("unscored application")) { // E2E-46: imported only
      JsonNode report = api.explanation(subject);
      assertThat(report.path("score").isNull()).isTrue();
      assertThat(report.path("gaps")).isEmpty();
      assertThat(report.path("rescreeningRecommended").asBoolean()).isFalse();
      return;
    }
    if (c.rule().endsWith("fail-stopped application")) { // E2E-07: three 529s on stage 3
      ClaudeStubs.on(claude).onStage("skill-extraction").overloaded();
      awaitJob(api.screen(postingId, subject));
      JsonNode report = api.explanation(subject);
      assertThat(report.path("status").asString()).isEqualTo("LLM_UNAVAILABLE");
      assertThat(report.path("gaps")).isEmpty();
      assertThat(report.path("rescreeningRecommended").asBoolean()).isFalse();
      return;
    }

    confirmReviews(subject, untouched);
    awaitJob(api.screen(postingId, subject, untouched));
    assertThat(api.application(untouched).path("status").asString()).isEqualTo("SCORED");
    c.damage().accept(db, subject);

    JsonNode report = api.explanation(subject);
    JsonNode gaps = report.path("gaps");
    assertThat(gaps).as(gaps.toString()).hasSize(1);
    JsonNode gap = gaps.get(0);
    assertThat(gap.path("stage").asString()).isEqualTo(c.stage());
    assertThat(gap.path("subject").asString()).isEqualTo(c.subject());
    assertThat(gap.path("errorCode").asString()).isEqualTo(c.errorCode());
    assertThat(report.path("rescreeningRecommended").asBoolean()).isTrue();
    switch (c.subject()) {
      case "RECORD" -> assertThat(stage(report, c.stage()).path("record").isNull()).isTrue();
      case "SNAPSHOT_BEFORE" ->
          assertThat(stage(report, c.stage()).path("snapshotBefore").isNull()).isTrue();
      case "FINAL_SNAPSHOT" -> assertThat(report.path("finalSnapshot").isNull()).isTrue();
      case "PROFILE" -> {
        assertThat(report.path("score").isNull()).isTrue();
        assertThat(report.path("justification").isNull()).isTrue();
        assertThat(report.path("evidence").isNull()).isTrue();
      }
      default -> throw new AssertionError(c.subject());
    }
    for (String s : c.nullChangesOf())
      assertThat(stage(report, s).path("change").isNull()).as("change of " + s).isTrue();
    for (String s : STAGES)
      if (!c.nullChangesOf().contains(s))
        assertThat(stage(report, s).path("change").isObject()).as("change of " + s).isTrue();

    // the damage of one application is not a gap of its neighbour
    assertThat(api.explanation(untouched).path("gaps")).isEmpty();
  }

  // ---- E2E-99 -------------------------------------------------------------------------------

  @Test
  void stageSummariesFollowTheTemplates() {
    long postingId = newPosting("P01");
    List<Long> ids =
        importAll(
            postingId,
            Samples.cv("CV01"),
            Samples.cv("CV07"),
            Samples.textDocx(tmp, "minimal.docx", MINIMAL_CV),
            Samples.gate("gate-mixed.pdf"));
    long scored = ids.get(0), ocr = ids.get(1), minimal = ids.get(2), mixed = ids.get(3);
    confirmReviews(scored, minimal);
    awaitJob(api.screen(postingId, scored, minimal));
    assertThat(api.application(minimal).path("status").asString()).isEqualTo("SCORED");

    // (a) a PDF with a text layer, scored with LLM_RUBRIC
    JsonNode a = api.explanation(scored);
    assertSummariesFollowTemplates(a);
    assertThat(stage(a, "PARSING").path("summary").asString())
        .isEqualTo("Text extracted via the PDF text layer");
    assertThat(stage(a, "SCORING").path("summary").asString())
        .startsWith("Score ")
        .endsWith(" by " + a.path("score").path("strategyLabel").asString())
        .endsWith(" by LLM Rubric Scoring"); // spec 2.33, DEC-API-13

    // (b) image-only PDF: OCR with its confidence
    JsonNode b = api.explanation(ocr);
    assertSummariesFollowTemplates(b);
    assertThat(stage(b, "PARSING").path("summary").asString())
        .startsWith("Text extracted via OCR, OCR confidence ")
        .endsWith(" %");

    // (c) the minimal DOCX: office text and no skills
    JsonNode c = api.explanation(minimal);
    assertSummariesFollowTemplates(c);
    assertThat(stage(c, "PARSING").path("summary").asString())
        .isEqualTo("Text extracted from the document (DOCX/ODT)");
    assertThat(stage(c, "SKILL_EXTRACTION").path("summary").asString())
        .startsWith("No skills with evidence were found");

    // (d) text layer and OCR in one PDF
    JsonNode d = api.explanation(mixed);
    assertSummariesFollowTemplates(d);
    assertThat(stage(d, "PARSING").path("summary").asString())
        .startsWith("Text extracted via the PDF text layer and OCR");
  }

  // ---- helpers ------------------------------------------------------------------------------

  /** Every stage summary equals the 7.5.5 template over the same response's change; stages not run have none. */
  private static void assertSummariesFollowTemplates(JsonNode report) {
    for (JsonNode s : report.path("stages")) {
      String name = s.path("stage").asString();
      if (s.path("record").isNull()) {
        assertThat(s.path("summary").isNull()).as("summary of %s (not run)", name).isTrue();
        continue;
      }
      assertThat(s.path("summary").asString())
          .as("summary of %s", name)
          .isEqualTo(template(s.path("change")));
    }
  }

  /** 7.5.5 {@code StageSummaries.describe}, with the SCORING sentence ending in the label (DEC-API-13). */
  private static String template(JsonNode change) {
    return switch (change.path("kind").asString()) {
      case "PARSING" -> {
        String method =
            switch (change.path("method").asString()) {
              case "OFFICE_TEXT" -> "Text extracted from the document (DOCX/ODT)";
              case "PDF_TEXT_LAYER" -> "Text extracted via the PDF text layer";
              case "OCR" -> "Text extracted via OCR";
              case "MIXED" -> "Text extracted via the PDF text layer and OCR";
              default -> throw new AssertionError(change.toString());
            };
        JsonNode conf = change.path("ocrConfidence");
        yield method
            + (conf.isNull() || conf.isMissingNode()
                ? ""
                : ", OCR confidence " + Math.round(conf.asDouble()) + " %");
      }
      case "ANONYMIZATION" ->
          count(change.path("replacements").asInt(), "personal-data item", "personal-data items")
              + " replaced, "
              + count(change.path("imagesRemoved").asInt(), "image", "images")
              + " removed";
      case "SKILL_EXTRACTION" -> {
        List<String> names = strings(change.path("skillNames"));
        String head =
            names.isEmpty()
                ? "No skills with evidence were found"
                : "Skills found: "
                    + String.join(", ", names.subList(0, Math.min(MAX_LISTED_SKILLS, names.size())))
                    + (names.size() > MAX_LISTED_SKILLS
                        ? " and " + (names.size() - MAX_LISTED_SKILLS) + " more"
                        : "");
        int dropped = change.path("dropped").asInt();
        yield head + (dropped > 0 ? " (dropped without evidence: " + dropped + ")" : "");
      }
      case "MATCHING" -> {
        int total = change.path("requiredTotal").asInt();
        int partial = change.path("requiredPartial").asInt();
        List<String> missing = strings(change.path("missingIds"));
        yield change.path("requiredMet").asInt()
            + " of "
            + total
            + (total == 1 ? " required requirement met" : " required requirements met")
            + (partial > 0 ? ", " + partial + " partially" : "")
            + (missing.isEmpty() ? "" : "; missing: " + String.join(", ", missing));
      }
      case "SCORING" ->
          "Score "
              + String.format(Locale.ROOT, "%.1f", change.path("value").asDouble())
              + " by "
              + change.path("strategyLabel").asString();
      case "JUSTIFICATION" -> change.path("summary").asString();
      default -> throw new AssertionError(change.toString());
    };
  }

  private static String count(int n, String singular, String plural) {
    return n + " " + (n == 1 ? singular : plural);
  }

  /** DB-AC-15: the raw export without its one table line whose first cell is {@code Generated}. */
  private static String withoutGenerated(String markdown) {
    java.util.regex.Matcher m =
        java.util.regex.Pattern.compile("(?m)^\\| Generated \\|[^\n]*\n").matcher(markdown);
    assertThat(m.find()).as("Generated line").isTrue();
    String rest = markdown.substring(0, m.start()) + markdown.substring(m.end());
    assertThat(m.find()).as("one Generated line").isFalse();
    return rest;
  }

  /** E2E-03 step 3: a NEEDS_REVIEW application is confirmed with no extra terms, acknowledging every finding. */
  private void confirmReviews(long... ids) {
    for (long id : ids) {
      JsonNode application = api.application(id);
      if (!"NEEDS_REVIEW".equals(application.path("status").asString())) continue;
      StringBuilder keys = new StringBuilder();
      for (JsonNode finding : application.path("piiFindings"))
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
  }

  private static void assertExport(APIResponse r, String fileName) {
    assertThat(r.status()).as(r.url()).isEqualTo(200);
    Map<String, String> headers = r.headers();
    assertThat(headers.get("content-type")).isEqualTo(MARKDOWN);
    assertThat(headers.get("content-disposition"))
        .isEqualTo("attachment; filename=\"" + fileName + "\"");
  }

  /** GET with the bearer header but without EcspApi's status check (status and headers are asserted). */
  private APIResponse get(String path) {
    return page.request()
        .get(path, RequestOptions.create().setHeader("Authorization", "Bearer " + TOKEN));
  }

  private String download(Runnable trigger) throws IOException {
    Download d = page.waitForDownload(trigger);
    Path file = tmp.resolve("download-" + System.nanoTime() + ".md");
    d.saveAs(file);
    return Files.readString(file, StandardCharsets.UTF_8);
  }

  private com.microsoft.playwright.Locator exportButton() {
    return page.getByRole(
        AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Export Markdown").setExact(true));
  }

  private long importOne(long postingId, Path file) {
    return importAll(postingId, file).get(0);
  }

  private List<Long> importAll(long postingId, Path... files) {
    ImportResponse response = api.upload(postingId, files);
    assertThat(response.status()).isEqualTo(200);
    List<Long> ids = new ArrayList<>();
    for (JsonNode item : response.body().path("items")) {
      assertThat(item.path("created").asBoolean()).as(item.toString()).isTrue();
      ids.add(item.path("applicationId").asLong());
    }
    assertThat(ids).hasSize(files.length);
    return ids;
  }

  private JsonNode awaitJob(JobRef ref) {
    assertThat(ref.status()).as(ref.body().toString()).isEqualTo(202);
    return JobAwaiter.awaitTerminal(api, ref.jobId());
  }

  private static JsonNode stage(JsonNode report, String stage) {
    for (JsonNode s : report.path("stages")) if (stage.equals(s.path("stage").asString())) return s;
    throw new AssertionError("no stage " + stage + " in the explanation");
  }

  private static List<String> strings(JsonNode array) {
    List<String> values = new ArrayList<>();
    array.forEach(v -> values.add(v.asString()));
    return values;
  }
}
