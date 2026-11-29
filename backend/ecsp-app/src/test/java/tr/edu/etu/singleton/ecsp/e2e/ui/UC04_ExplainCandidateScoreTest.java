package tr.edu.etu.singleton.ecsp.e2e.ui;

import static org.assertj.core.api.Assertions.assertThat;

import com.microsoft.playwright.APIResponse;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Response;
import com.microsoft.playwright.assertions.LocatorAssertions;
import com.microsoft.playwright.assertions.PlaywrightAssertions;
import com.microsoft.playwright.options.AriaRole;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import tr.edu.etu.singleton.ecsp.e2e.E2ETestBase;
import tr.edu.etu.singleton.ecsp.e2e.support.Canary;
import tr.edu.etu.singleton.ecsp.e2e.support.CanaryRegistry;
import tr.edu.etu.singleton.ecsp.e2e.support.ClaudeStubs;
import tr.edu.etu.singleton.ecsp.e2e.support.ImportResponse;
import tr.edu.etu.singleton.ecsp.e2e.support.JobAwaiter;
import tr.edu.etu.singleton.ecsp.e2e.support.JobRef;
import tr.edu.etu.singleton.ecsp.e2e.support.Journal;
import tr.edu.etu.singleton.ecsp.e2e.support.LogCapture;
import tr.edu.etu.singleton.ecsp.e2e.support.PiiAssertions;
import tr.edu.etu.singleton.ecsp.e2e.support.Samples;
import tr.edu.etu.singleton.ecsp.e2e.support.UiPages;
import tr.edu.etu.singleton.ecsp.kernel.Decimals;

/**
 * UC-04 Explain a candidate's score, through the explanation page (18.4 E2E-09, E2E-10, 18.5.5): AT-09, AT-10, the
 * UC-04 alternative flows 2a and 3a, the what-if rules (only for SCORED, validated, never persisted, concurrent with a
 * running job) and the system-info contract of the only model (E2E-47, E2E-112).
 */
@Disabled("#55: pending S4 integration")
class UC04_ExplainCandidateScoreTest extends E2ETestBase {

  private static final List<String> STAGES =
      List.of(
          "PARSING", "ANONYMIZATION", "SKILL_EXTRACTION", "MATCHING", "SCORING", "JUSTIFICATION");
  private static final Map<String, String> PROMPT_OF =
      Map.of(
          "SKILL_EXTRACTION", "skill-extraction",
          "MATCHING", "requirement-matching",
          "SCORING", "rubric-scoring",
          "JUSTIFICATION", "justification");
  private static final List<String> TRAIL_TABLES =
      List.of(
          "screening_run", "profile_snapshot", "stage_record", "run_entry", "candidate_profile");
  private static final String MODEL = "claude-haiku-5-5";
  private static final String WEIGHTED =
      "{\"strategyConfig\":{\"strategyName\":\"WEIGHTED_SKILL_MATCH\",\"parameters\":{\"type\":"
          + "\"WEIGHTED\",\"requiredWeightPct\":60,\"preferredWeightPct\":25,"
          + "\"experienceWeightPct\":15}}}";
  private static final JsonMapper JSON = JsonMapper.builder().build();

  @Autowired JdbcClient jdbc;
  @Autowired LogCapture logs;

  // ---- E2E-09 -------------------------------------------------------------------------------

  @Test
  void AT09_explanationWithoutLlmCallsAndWhatIfComparison() {
    // (1), (2)
    long postingId = newPosting("P01");
    long id = importAll(postingId, Samples.cv("CV02")).get(0);
    awaitJob(api.screen(postingId, id));
    assertThat(status(id)).isEqualTo("SCORED");
    int n = Journal.calls(claude).size();
    Map<String, Long> before = db.counts(TRAIL_TABLES.toArray(String[]::new));
    String version = db.applicationColumn(id, "version");
    double rankingBefore = rankingScore(postingId, id);
    JsonNode report = api.explanation(id);

    // (3) the Timeline tab; A6: loaded in under 1 s from navigation start (ST-7)
    page.navigate("/applications/" + id);
    UiPages.ExplanationPage view = new UiPages.ExplanationPage(page);
    ui(view.stageCard("JUSTIFICATION")).isVisible();
    double loadMs = ((Number) page.evaluate("() => performance.now()")).doubleValue();
    assertThat(loadMs).as("UI explanation load (FE-AC-10, ST-7)").isLessThan(1_000);
    view.tab("Timeline").click();

    // A1: no LLM request, and the second API call is fast
    api.explanation(id);
    long start = System.nanoTime();
    api.explanation(id);
    assertThat((System.nanoTime() - start) / 1_000_000)
        .as("2nd explanation call")
        .isLessThan(1_000);
    assertThat(Journal.calls(claude)).as("opening the explanation").hasSize(n);

    // A2: every stage card shows its change summary and record; LLM stages name the prompt and the
    // model
    for (String stage : STAGES) {
      Locator card = view.stageCard(stage);
      String summary = stageOf(report, stage).path("summary").asString();
      assertThat(summary).as(stage).isNotBlank();
      ui(card).containsText(summary);
      ui(card).hasAttribute("data-stage-status", "COMPLETED");
      if (PROMPT_OF.containsKey(stage)) {
        ui(card).containsText(PROMPT_OF.get(stage) + " v1");
        ui(card).containsText(MODEL);
        JsonNode call = stageOf(report, stage).path("record").path("llmCalls").get(0);
        ui(card).containsText(" in / "); // the record's token line (16.12.6 Timeline)
        ui(card)
            .containsText(
                String.format(java.util.Locale.ROOT, "%,d", call.path("inputTokens").asInt()));
      }
    }
    ui(view.snapshot("COMPLETED")).isVisible();

    // A3: the justification on the Score tab
    view.tab("Score").click();
    Locator scorePanel = page.getByRole(AriaRole.TABPANEL);
    ui(scorePanel).containsText(report.path("justification").path("summary").asString());
    String firstParagraph =
        report.path("justification").path("text").asString().split("\\n\\s*\\n")[0].strip();
    ui(scorePanel).containsText(firstParagraph);

    // (4), A4: the what-if, not saved, side by side, one new request
    view.tab("What-if").click();
    chooseStrategy(view, "Weighted Skill Match");
    Response response =
        page.waitForResponse(
            r -> r.url().endsWith("/api/applications/" + id + "/what-if"),
            () -> view.runWhatIf().click());
    assertThat(response.status()).isEqualTo(200);
    JsonNode comparison = JSON.readTree(response.text());
    Locator result = view.whatIfResult();
    ui(result).containsText("What-if result - not saved");
    Locator officialSide =
        result.getByRole(
            AriaRole.REGION, new Locator.GetByRoleOptions().setName("Official").setExact(true));
    Locator variantSide =
        result.getByRole(
            AriaRole.REGION,
            new Locator.GetByRoleOptions().setName("What-if (not saved)").setExact(true));
    ui(officialSide)
        .containsText(
            oneDecimal(comparison.path("official").path("score").path("value").asDouble()));
    ui(variantSide)
        .containsText(
            oneDecimal(comparison.path("variant").path("score").path("value").asDouble()));
    assertThat(comparison.path("variant").path("score").path("strategyName").asString())
        .isEqualTo("WEIGHTED_SKILL_MATCH");
    List<Journal.CapturedCall> calls = Journal.calls(claude);
    assertThat(calls.subList(n, calls.size()))
        .extracting(Journal.CapturedCall::promptId)
        .containsExactly("justification");

    // A5: nothing persisted, the official score unchanged
    assertThat(db.counts(TRAIL_TABLES.toArray(String[]::new))).isEqualTo(before);
    assertThat(db.applicationColumn(id, "version")).isEqualTo(version);
    assertThat(rankingScore(postingId, id)).isEqualTo(rankingBefore);
    assertThat(api.explanation(id).path("score").path("value"))
        .isEqualTo(report.path("score").path("value"));
  }

  // ---- E2E-10 -------------------------------------------------------------------------------

  @Test
  void AT10_redactedSummaryOnly() {
    logs.clear(); // the log channel covers import, screening and the explanation
    long postingId = newPosting("P01");
    List<Long> ids = importAll(postingId, Samples.cv("CV13"), Samples.cv("CV12"));
    awaitJob(api.screen(postingId, ids.get(0), ids.get(1)));
    CanaryRegistry registry = CanaryRegistry.load();
    List<Canary> canaries = new ArrayList<>(registry.forCv("CV13"));
    canaries.addAll(registry.forCv("CV12"));

    for (long id : ids) {
      assertThat(status(id)).isEqualTo("SCORED");
      // A2: the API
      JsonNode report = api.explanation(id);
      for (int k = 0; k < 2; k++) {
        JsonNode snapshot = report.path("stages").get(k).path("snapshotBefore");
        assertThat(snapshot.path("redacted").asBoolean()).isTrue();
        assertThat(snapshot.path("state").isNull()).isTrue();
        assertThat(snapshot.path("redactedSummary").isObject()).isTrue();
      }
      assertThat(report.path("stages").get(2).path("snapshotBefore").path("redacted").asBoolean())
          .isFalse();
      String hmac =
          report
              .path("stages")
              .get(1)
              .path("snapshotBefore")
              .path("redactedSummary")
              .path("rawTextHmac")
              .asString();

      // A1: the UI
      page.navigate("/applications/" + id + "?tab=timeline");
      UiPages.ExplanationPage view = new UiPages.ExplanationPage(page);
      for (String stage : List.of("PARSING", "ANONYMIZATION")) {
        Locator snapshot = view.snapshot(stage);
        ui(snapshot).hasAttribute("data-redacted", "true");
        snapshot
            .getByRole(
                AriaRole.BUTTON,
                new Locator.GetByRoleOptions().setName(java.util.regex.Pattern.compile("^Show")))
            .click();
      }
      Locator parsing = view.snapshot("PARSING");
      ui(parsing).containsText("No text had been extracted yet.");
      ui(parsing).not().containsText("Sections present"); // nothing before stage 1
      ui(parsing).not().containsText("Text extraction");
      ui(parsing).not().containsText("Raw-text fingerprint");
      Locator anonymization = view.snapshot("ANONYMIZATION");
      for (String label :
          List.of("Sections present", "Text extraction", "OCR confidence", "Pages", "Images"))
        ui(anonymization).containsText(label);
      ui(anonymization).containsText(hmac.substring(0, 12) + "...");
      assertThat(anonymization.innerText()).doesNotContain(hmac.substring(0, 13));

      // A3: no FAIL-class canary in the DOM, the JSON, the stored snapshots
      // the UI's duration unit "ms" is not the title canary "Ms" (a case-insensitive token
      // match): text nodes that are only a duration are left out, every other text node is scanned
      PiiAssertions.assertNoLeak("explanation DOM", domTextWithoutDurations(), canaries);
      PiiAssertions.assertNoLeak("explanation JSON", report.toString(), canaries);
      PiiAssertions.assertNoLeak(
          "profile_snapshot.state_json",
          String.join(
              "\n",
              jdbc.sql("SELECT state_json FROM profile_snapshot WHERE application_id = ?")
                  .params(id)
                  .query(String.class)
                  .list()),
          canaries);
    }
    PiiAssertions.assertNoLeak("log", String.join("\n", logs.rawLines().toList()), canaries);
  }

  // ---- E2E-42 -------------------------------------------------------------------------------

  @Test
  void whatIfOnlyForScored() {
    long postingId = newPosting("P01");
    List<Long> ids = importAll(postingId, Samples.cv("CV01"), Samples.cv("CV05"));
    long scored = ids.get(0), anonymized = ids.get(1);
    awaitJob(api.screen(postingId, scored));
    assertThat(status(anonymized)).isEqualTo("ANONYMIZED");

    page.navigate("/applications/" + scored);
    UiPages.ExplanationPage view = new UiPages.ExplanationPage(page);
    ui(view.tab("What-if")).isEnabled();
    page.navigate("/applications/" + anonymized);
    ui(view.heading(displayId(anonymized))).isVisible();
    ui(view.tab("What-if")).isDisabled(); // 16.12.6: disabled unless allowedActions has WHAT_IF

    APIResponse r = api.whatIf(anonymized, WEIGHTED);
    assertThat(r.status()).as(r.text()).isEqualTo(409);
    assertThat(JSON.readTree(r.text()).path("errorCode").asString()).isEqualTo("ERR-INVALID-STATE");
  }

  // ---- E2E-43 -------------------------------------------------------------------------------

  @Test
  void whatIfValidatesParameters() {
    long postingId = newPosting("P01");
    long id = importAll(postingId, Samples.cv("CV01")).get(0);
    awaitJob(api.screen(postingId, id));
    Map<String, Long> before = db.counts(TRAIL_TABLES.subList(0, 4).toArray(String[]::new));
    APIResponse r = api.whatIf(id, rubricWhatIf(40, 25, 20, 5)); // 90
    assertThat(r.status()).as(r.text()).isEqualTo(422);
    assertThat(errorCodes(JSON.readTree(r.text()))).contains("ERR-RUBRIC-WEIGHT-SUM");
    assertThat(db.counts(TRAIL_TABLES.subList(0, 4).toArray(String[]::new))).isEqualTo(before);
  }

  // ---- E2E-44 -------------------------------------------------------------------------------

  @Test
  void whatIfLeavesOfficialRowsUnchanged() {
    long postingId = newPosting("P01");
    long id = importAll(postingId, Samples.cv("CV02")).get(0);
    awaitJob(api.screen(postingId, id));
    Map<String, Long> before = db.counts(TRAIL_TABLES.toArray(String[]::new));
    Map<String, Object> row = applicationRow(id);
    Map<String, List<Map<String, Object>>> trail = trailRows(id);
    double rankingBefore = rankingScore(postingId, id);
    JsonNode scoreBefore = api.explanation(id).path("score").path("value");
    int n = Journal.calls(claude).size();

    // 25/25/25/25 with a variant-only criterion in place of preferred_skills, so that rows() must
    // append it
    APIResponse r =
        api.whatIf(id, rubricWhatIf(Map.of("preferred_skills", "team_leadership"), 25, 25, 25, 25));
    assertThat(r.status()).as(r.text()).isEqualTo(200);
    JsonNode comparison = JSON.readTree(r.text());
    assertThat(comparison.path("persisted").asBoolean()).isFalse();
    List<Journal.CapturedCall> calls = Journal.calls(claude);
    List<Journal.CapturedCall> fresh = calls.subList(n, calls.size());
    assertThat(fresh).extracting(Journal.CapturedCall::promptId).contains("justification");
    assertThat(fresh).allSatisfy(c -> assertThat(c.model()).isEqualTo(MODEL));

    assertThat(db.counts(TRAIL_TABLES.toArray(String[]::new))).isEqualTo(before);
    assertThat(applicationRow(id)).isEqualTo(row);
    assertThat(trailRows(id)).isEqualTo(trail);
    assertThat(rankingScore(postingId, id)).isEqualTo(rankingBefore);
    assertThat(api.explanation(id).path("score").path("value")).isEqualTo(scoreBefore);

    // rows: the official criteria in official order, variant-only keys appended; scoreDelta as 7.6
    List<String> officialKeys =
        keys(comparison.path("official").path("score").path("contributions"));
    List<String> variantKeys = keys(comparison.path("variant").path("score").path("contributions"));
    List<String> expected = new ArrayList<>(officialKeys);
    variantKeys.stream().filter(k -> !officialKeys.contains(k)).forEach(expected::add);
    assertThat(variantKeys).contains("team_leadership").doesNotContain("preferred_skills");
    assertThat(keys(comparison.path("rows"))).containsExactlyElementsOf(expected);
    assertThat(expected.get(expected.size() - 1)).isEqualTo("team_leadership");
    double delta =
        Decimals.round1(
            comparison.path("variant").path("score").path("value").asDouble()
                - comparison.path("official").path("score").path("value").asDouble());
    assertThat(comparison.path("scoreDelta").asDouble()).isEqualTo(delta);
  }

  // ---- E2E-45 -------------------------------------------------------------------------------

  @Test
  void corruptSnapshotIsMarkedAsGap() {
    long postingId = newPosting("P01");
    long id = importAll(postingId, Samples.cv("CV01")).get(0);
    awaitJob(api.screen(postingId, id));
    String anonymized = api.application(id).path("anonymizedText").asString("");
    db.corruptSnapshotJson(id, "MATCHING");
    logs.clear();

    JsonNode report = api.explanation(id);
    JsonNode gaps = report.path("gaps");
    assertThat(gaps).hasSize(1);
    assertThat(gaps.get(0).path("stage").asString()).isEqualTo("MATCHING");
    assertThat(gaps.get(0).path("subject").asString()).isEqualTo("SNAPSHOT_BEFORE");
    assertThat(gaps.get(0).path("errorCode").asString()).isEqualTo("ERR-MEMENTO-CORRUPT");
    assertThat(stageOf(report, "SKILL_EXTRACTION").path("change").isNull()).isTrue();
    assertThat(stageOf(report, "MATCHING").path("change").isNull()).isTrue();
    assertThat(report.path("rescreeningRecommended").asBoolean()).isTrue();
    List<String> gapLines =
        logs.rawLines().filter(l -> l.contains("event=explanation.gap")).toList();
    assertThat(gapLines).hasSize(1);
    for (String line : anonymized.lines().map(String::strip).filter(l -> l.length() >= 20).toList())
      assertThat(gapLines.get(0)).as("CV text in the gap log line").doesNotContain(line);

    page.navigate("/applications/" + id);
    Locator alert =
        page.getByRole(AriaRole.ALERT)
            .filter(
                new Locator.FilterOptions()
                    .setHasText("Part of the history is missing or damaged."));
    ui(alert)
        .containsText(
            "Part of the history is missing or damaged. The application is flagged for"
                + " re-screening.");
    ui(alert).containsText("Matching, snapshot before the stage: ");
    ui(alert).containsText("(ERR-MEMENTO-CORRUPT)");
  }

  // ---- E2E-46 -------------------------------------------------------------------------------

  @Test
  void unscoredApplicationShowsCompletedStages() {
    long postingId = newPosting("P01");
    long id = importAll(postingId, Samples.cv("CV01")).get(0);
    JsonNode report = api.explanation(id);
    for (String stage : List.of("PARSING", "ANONYMIZATION")) {
      assertThat(stageOf(report, stage).path("record").path("status").asString())
          .isEqualTo("COMPLETED");
      assertThat(stageOf(report, stage).path("change").isObject()).as(stage).isTrue();
    }
    for (String stage : STAGES.subList(2, 6))
      assertThat(stageOf(report, stage).path("record").isNull()).as(stage + " not run").isTrue();
    assertThat(report.path("score").isNull()).isTrue();
    assertThat(report.path("gaps")).isEmpty();

    page.navigate("/applications/" + id);
    UiPages.ExplanationPage view = new UiPages.ExplanationPage(page);
    for (String stage : STAGES)
      ui(view.stageCard(stage))
          .hasAttribute("data-stage-status", STAGES.indexOf(stage) < 2 ? "COMPLETED" : "NOT_RUN");
  }

  // ---- E2E-47 -------------------------------------------------------------------------------

  @Test
  void anthropicFamilyListsPricedModels() {
    JsonNode info = api.systemInfo();
    assertThat(info.path("provider").asString()).isEqualTo("anthropic");
    assertThat(info.path("model").asString()).isEqualTo(MODEL);
    info.path("stages").forEach(s -> assertThat(s.path("effort").asString()).isEqualTo("high"));

    long postingId = newPosting("P01");
    long id = importAll(postingId, Samples.cv("CV01")).get(0);
    awaitJob(api.screen(postingId, id));
    // the family's catalog (ConfiguredModelCatalog, built inside the factory) seen through its use:
    // every LLM call of a screening names the one model
    JsonNode report = api.explanation(id);
    assertThat(report.path("totals").path("models"))
        .extracting(JsonNode::asString)
        .containsExactly(MODEL);
    for (JsonNode st : report.path("stages"))
      for (JsonNode c : st.path("record").path("llmCalls"))
        assertThat(c.path("model").asString()).isEqualTo(MODEL);
    page.navigate("/applications/" + id + "?tab=what-if");
    UiPages.ExplanationPage view = new UiPages.ExplanationPage(page);
    ui(view.whatIfStrategy()).isVisible();
    ui(view.whatIfModel()).hasCount(0);
    ui(page.getByLabel("Model")).hasCount(0);
    ui(page.getByLabel("Provider")).hasCount(0);
  }

  // ---- E2E-49 -------------------------------------------------------------------------------

  @Test
  void whatIfDuringRunningJob() {
    long postingId = newPosting("P01");
    List<Long> ids =
        importAll(postingId, Samples.cv("CV01"), Samples.cv("CV02"), Samples.cv("CV05"));
    long scored = ids.get(0);
    awaitJob(api.screen(postingId, scored));
    Map<String, Object> row = applicationRow(scored);
    Map<String, List<Map<String, Object>>> rows = trailRows(scored);

    ClaudeStubs.delayAllBy(claude, 700);
    JobRef job = api.screen(postingId, ids.get(1), ids.get(2));
    assertThat(job.status()).isEqualTo(202);
    JobAwaiter.awaitStatus(api, ids.get(1), "SCREENING"); // the job is RUNNING its first item
    assertThat(api.job(job.jobId()).path("status").asString()).isEqualTo("RUNNING");

    long start = System.nanoTime();
    APIResponse r = api.whatIf(scored, WEIGHTED); // on the test thread (ST-5)
    assertThat(r.status()).as(r.text()).isEqualTo(200);
    assertThat((System.nanoTime() - start) / 1_000_000)
        .as("what-if during a running job")
        .isLessThan(5_000);

    JsonNode finished = JobAwaiter.awaitTerminal(api, job.jobId());
    assertThat(finished.path("status").asString()).isEqualTo("COMPLETED");
    assertThat(status(ids.get(1))).isEqualTo("SCORED");
    assertThat(status(ids.get(2))).isEqualTo("SCORED");
    assertThat(applicationRow(scored)).isEqualTo(row);
    assertThat(trailRows(scored)).isEqualTo(rows);
  }

  // ---- E2E-112 ------------------------------------------------------------------------------

  @Test
  void systemInfoReportsTheOnlyModel() throws IOException {
    JsonNode info = api.systemInfo();
    // A1
    assertThat(info.path("provider").asString()).isEqualTo("anthropic");
    assertThat(info.path("model").asString()).isEqualTo(MODEL);
    assertThat(info.path("llmTransport").asString()).isEqualTo("sync");
    // A2
    JsonNode stages = info.path("stages");
    assertThat(stages).hasSize(4);
    List<String> order = List.of("SKILL_EXTRACTION", "MATCHING", "SCORING", "JUSTIFICATION");
    List<Integer> maxTokens = List.of(16_000, 12_000, 8_000, 8_000);
    for (int i = 0; i < 4; i++) {
      JsonNode s = stages.get(i);
      assertThat(s.path("stage").asString()).isEqualTo(order.get(i));
      assertThat(s.path("promptId").asString()).isEqualTo(PROMPT_OF.get(order.get(i)));
      assertThat(s.path("promptVersion").asInt()).isEqualTo(1);
      assertThat(s.path("effort").asString()).isEqualTo("high");
      assertThat(s.path("maxTokens").asInt()).isEqualTo(maxTokens.get(i));
      assertThat(s.has("model")).as("stage entry has no model member").isFalse();
    }
    // no budget guard unless ecsp.llm.budget.max-usd-total is set (owner 2026-11-29)
    assertThat(info.has("budgetLimitUsd")).isTrue();
    assertThat(info.path("budgetLimitUsd").isNull()).isTrue();
    // A3, A4
    assertThat(info.path("nerAvailable").asBoolean()).isTrue();
    assertThat(info.path("unavailableDetectors")).isEmpty();
    assertThat(info.path("ocrAvailable").asBoolean()).isTrue();
    List<String> types = new ArrayList<>();
    info.path("acceptedUploadTypes").forEach(t -> types.add(t.asString()));
    assertThat(types)
        .containsExactly(
            "application/pdf",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "application/vnd.oasis.opendocument.text");
    // A5
    List<String> members = new ArrayList<>();
    for (Iterator<String> it = info.propertyNames().iterator(); it.hasNext(); )
      members.add(it.next());
    assertThat(members).doesNotContain("whatIfModels", "modelSummary");
    String key =
        Files.readString(Path.of("src/test/resources/e2e/test.apikey"), StandardCharsets.UTF_8)
            .lines()
            .findFirst()
            .orElseThrow()
            .strip();
    assertThat(info.toString()).doesNotContain(key).doesNotContain("test.apikey");

    // A6: the System popover shows the model and the effort per stage, and no selector
    page.navigate("/postings");
    page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("System information"))
        .click();
    Locator popover = page.getByRole(AriaRole.DIALOG);
    ui(popover).containsText(MODEL);
    for (String prompt : PROMPT_OF.values()) {
      Locator row =
          popover
              .getByRole(AriaRole.ROW)
              .filter(new Locator.FilterOptions().setHasText(prompt + " v1"));
      ui(row).hasCount(1);
      ui(row).containsText("high");
    }
    ui(popover.getByRole(AriaRole.COMBOBOX)).hasCount(0);
    ui(popover.getByRole(AriaRole.LISTBOX)).hasCount(0);
  }

  // ---- helpers ------------------------------------------------------------------------------

  /** Opens the Strategy combobox of the What-if tab and picks an option by its label. */
  private void chooseStrategy(UiPages.ExplanationPage view, String label) {
    view.whatIfStrategy().click();
    page.getByRole(AriaRole.OPTION, new Page.GetByRoleOptions().setName(label).setExact(true))
        .click();
  }

  /** A what-if body with the default rubric criteria of LLM_RUBRIC and the given weights. */
  private String rubricWhatIf(int... weights) {
    return rubricWhatIf(Map.of(), weights);
  }

  /** As above, with criterion keys renamed ({@code old -> new}). */
  private String rubricWhatIf(Map<String, String> renamed, int... weights) {
    JsonNode rubric = null;
    APIResponse r =
        page.request()
            .get(
                "/api/strategies",
                com.microsoft.playwright.options.RequestOptions.create()
                    .setHeader("Authorization", "Bearer " + TOKEN));
    for (JsonNode d : JSON.readTree(r.text()))
      if (d.path("name").asString().equals("LLM_RUBRIC")) rubric = d.path("defaultParameters");
    assertThat(rubric).isNotNull();
    ObjectNode params = (ObjectNode) rubric.deepCopy();
    ArrayNode criteria = (ArrayNode) params.path("criteria");
    assertThat(criteria).hasSize(weights.length);
    for (int i = 0; i < weights.length; i++) {
      ObjectNode c = (ObjectNode) criteria.get(i);
      c.put("weightPct", weights[i]);
      String key = c.path("key").asString();
      if (renamed.containsKey(key)) {
        c.put("key", renamed.get(key));
        c.put("label", "Team leadership");
      }
    }
    ObjectNode body = JSON.createObjectNode();
    ObjectNode config = body.putObject("strategyConfig");
    config.put("strategyName", "LLM_RUBRIC");
    config.set("parameters", params);
    return body.toString();
  }

  /** Every column of the application row. */
  private Map<String, Object> applicationRow(long id) {
    return normalized(
        jdbc.sql("SELECT * FROM application WHERE id = ?").params(id).query().singleRow());
  }

  /** Every row (all columns) of the application's trail tables, in id order. */
  private Map<String, List<Map<String, Object>>> trailRows(long applicationId) {
    Map<String, List<Map<String, Object>>> m = new java.util.LinkedHashMap<>();
    for (String t : TRAIL_TABLES)
      m.put(
          t,
          jdbc
              .sql(
                  t.equals("run_entry") // run_entry has no application column (14.3)
                      ? "SELECT e.* FROM run_entry e JOIN screening_run r ON e.run_id = r.id"
                          + " WHERE r.application_id = ? ORDER BY e.id"
                      : "SELECT * FROM "
                          + t
                          + " WHERE application_id = ? ORDER BY "
                          + (t.equals("candidate_profile") ? "run_id" : "id"))
              .params(applicationId)
              .query()
              .listOfRows()
              .stream()
              .map(UC04_ExplainCandidateScoreTest::normalized)
              .toList());
    return m;
  }

  /** CLOB values as strings, so that two reads of the same row compare equal. */
  private static Map<String, Object> normalized(Map<String, Object> row) {
    Map<String, Object> m = new java.util.LinkedHashMap<>();
    row.forEach(
        (k, v) -> {
          try {
            m.put(k, v instanceof java.sql.Clob c ? c.getSubString(1, (int) c.length()) : v);
          } catch (java.sql.SQLException e) {
            throw new IllegalStateException(e);
          }
        });
    return m;
  }

  /** The text of every text node of the page, except nodes that are only a duration such as "412 ms". */
  private String domTextWithoutDurations() {
    return (String)
        page.evaluate(
            "() => { const w = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT);"
                + " const out = []; let n; while ((n = w.nextNode())) { const t ="
                + " n.textContent.trim(); if (t && !/^\\d[\\d,.]*\\s?ms$/.test(t)) out.push(t); }"
                + " return out.join('\\n"
                + "'); }");
  }

  private double rankingScore(long postingId, long applicationId) {
    for (JsonNode row : api.ranking(postingId).path("rows"))
      if (row.path("applicationId").asLong() == applicationId) return row.path("score").asDouble();
    throw new AssertionError("no ranking row for " + applicationId);
  }

  private static List<String> keys(JsonNode items) {
    List<String> keys = new ArrayList<>();
    items.forEach(i -> keys.add(i.path("key").asString()));
    return keys;
  }

  private static List<String> errorCodes(JsonNode problem) {
    List<String> codes = new ArrayList<>();
    codes.add(problem.path("errorCode").asString());
    problem.path("fieldErrors").forEach(f -> codes.add(f.path("errorCode").asString()));
    return codes;
  }

  private static JsonNode stageOf(JsonNode report, String stage) {
    for (JsonNode s : report.path("stages")) if (stage.equals(s.path("stage").asString())) return s;
    throw new AssertionError("no stage " + stage);
  }

  private static String oneDecimal(double value) {
    return String.format(java.util.Locale.ROOT, "%.1f", value);
  }

  private String status(long id) {
    return api.application(id).path("status").asString();
  }

  private String displayId(long id) {
    return api.application(id).path("displayId").asString();
  }

  /** Imports the files and confirms every review (E2E-03 step 3); ids in file order. */
  private List<Long> importAll(long postingId, Path... files) {
    ImportResponse response = api.upload(postingId, files);
    assertThat(response.status()).isEqualTo(200);
    List<Long> ids = new ArrayList<>();
    for (JsonNode item : response.body().path("items")) {
      assertThat(item.path("created").asBoolean()).as(item.toString()).isTrue();
      ids.add(item.path("applicationId").asLong());
    }
    assertThat(ids).hasSize(files.length);
    for (long id : ids) {
      JsonNode application = api.application(id);
      if (!"NEEDS_REVIEW".equals(application.path("status").asString())) continue;
      ObjectNode body = JSON.createObjectNode();
      body.put("kind", "CONFIRM");
      body.putArray("extraTermsToRedact");
      ArrayNode keys = body.putArray("acknowledgedFindingKeys");
      application.path("piiFindings").forEach(f -> keys.add(f.path("key").asString()));
      APIResponse r = api.review(id, body.toString());
      assertThat(r.status()).as("CONFIRM: %s", r.text()).isEqualTo(200);
    }
    return ids;
  }

  private JsonNode awaitJob(JobRef ref) {
    assertThat(ref.status()).as(ref.body().toString()).isEqualTo(202);
    return JobAwaiter.awaitTerminal(api, ref.jobId());
  }

  private static LocatorAssertions ui(Locator locator) {
    return PlaywrightAssertions.assertThat(locator);
  }
}
