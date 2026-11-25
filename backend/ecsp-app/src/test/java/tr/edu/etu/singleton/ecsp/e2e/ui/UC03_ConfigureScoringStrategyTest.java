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
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import tr.edu.etu.singleton.ecsp.e2e.E2ETestBase;
import tr.edu.etu.singleton.ecsp.e2e.support.ClaudeStubs;
import tr.edu.etu.singleton.ecsp.e2e.support.ImportResponse;
import tr.edu.etu.singleton.ecsp.e2e.support.JobAwaiter;
import tr.edu.etu.singleton.ecsp.e2e.support.JobRef;
import tr.edu.etu.singleton.ecsp.e2e.support.Journal;
import tr.edu.etu.singleton.ecsp.e2e.support.PostingRequest;
import tr.edu.etu.singleton.ecsp.e2e.support.Samples;
import tr.edu.etu.singleton.ecsp.e2e.support.TestNames;
import tr.edu.etu.singleton.ecsp.e2e.support.UiPages;

/**
 * UC-03 Configure the scoring strategy, through the settings and postings pages (18.4 E2E-08, 18.5.4): AT-08, the
 * UC-03 alternative flows 2a and 3a, the RESCORE run's storage sharing (DB-AC-05, DB-AC-06), the failed re-score that
 * keeps the official score, posting editing in the UI and the requirements guard of a re-score and a what-if.
 */
@Disabled("#55: pending S4 integration")
class UC03_ConfigureScoringStrategyTest extends E2ETestBase {

  private static final List<String> TRAIL_TABLES =
      List.of("profile_snapshot", "stage_record", "run_entry");
  private static final List<String> INHERITED_STAGES =
      List.of("PARSING", "ANONYMIZATION", "SKILL_EXTRACTION", "MATCHING");
  private static final String MUST_HAVE_FIRST =
      "{\"strategyName\":\"MUST_HAVE_FIRST\",\"parameters\":{\"type\":\"WEIGHTED\","
          + "\"requiredWeightPct\":60,\"preferredWeightPct\":25,\"experienceWeightPct\":15}}";
  private static final String DEFAULT_RUBRIC =
      "{\"type\":\"RUBRIC\",\"criteria\":[{\"key\":\"required_skills\",\"label\":\"Required"
          + " skills\",\"description\":\"\",\"weightPct\":40},{\"key\":\"experience_depth\",\"label\":\"Depth"
          + " of experience\",\"description\":\"\",\"weightPct\":25},{\"key\":\"relevant_projects\",\"label\":\"Relevant"
          + " projects\",\"description\":\"\",\"weightPct\":20},{\"key\":\"preferred_skills\",\"label\":\"Preferred"
          + " skills\",\"description\":\"\",\"weightPct\":15}]}";
  private static final List<String> CATALOG =
      List.of("LLM_RUBRIC", "WEIGHTED_SKILL_MATCH", "MUST_HAVE_FIRST");
  private static final List<String> LABELS =
      List.of("LLM Rubric Scoring", "Weighted Skill Match", "Must-Have-First");
  private static final JsonMapper JSON = JsonMapper.builder().build();

  @Autowired JdbcClient jdbc;

  // ---- E2E-08 -------------------------------------------------------------------------------

  @Test
  void AT08_switchToMustHaveFirstRescoresWithoutStage3Or4Calls() {
    long postingId = newPosting("P03");
    List<Long> ids = importAll(postingId, Samples.cv("CV05"), Samples.cv("CV16"));
    long cv05 = ids.get(0), cv16 = ids.get(1);
    awaitJob(api.screen(postingId, cv05, cv16));
    for (long id : ids) assertThat(status(id)).isEqualTo("SCORED");
    String appVersion = api.systemInfo().path("appVersion").asString();
    Map<String, Long> before = db.counts(TRAIL_TABLES.toArray(String[]::new));
    Map<Long, Long> runOne = new java.util.HashMap<>();
    for (long id : ids) runOne.put(id, officialRunId(id));
    claude.resetRequests();

    // (2) the settings page: Must-Have-First with the default weights, save, confirm the re-score
    UiPages.SettingsPage settings = openSettings(postingId);
    settings.strategy("Must-Have-First").check();
    settings.saveStrategy().click();
    ui(settings.rescoreDialog()).isVisible();
    Locator confirm =
        settings
            .rescoreDialog()
            .getByRole(
                AriaRole.BUTTON,
                new Locator.GetByRoleOptions().setName("Re-score 2 applications").setExact(true));
    confirm.click();
    page.waitForURL("**/postings/" + postingId + "/ranking?job=*");
    String jobId = page.url().replaceFirst(".*[?&]job=([^&]+).*", "$1");
    JsonNode job = JobAwaiter.awaitTerminal(api, jobId);
    assertThat(job.path("type").asString()).isEqualTo("RESCORING");
    assertThat(job.path("status").asString()).isEqualTo("COMPLETED");

    // A1: no restart
    assertThat(api.systemInfo().path("appVersion").asString()).isEqualTo(appVersion);
    // A2: only the two justification requests
    assertThat(Journal.calls(claude))
        .extracting(Journal.CapturedCall::promptId)
        .containsExactly("justification", "justification");
    // A3: the knock-out of CV16 and the positive score of CV05
    JsonNode s16 = api.explanation(cv16).path("score");
    assertThat(s16.path("value").asDouble()).isEqualTo(0.0);
    assertThat(s16.path("reason").asString()).contains("R3");
    assertThat(api.explanation(cv05).path("score").path("value").asDouble()).isPositive();
    page.reload();
    UiPages.RankingPage ranking = new UiPages.RankingPage(page);
    ui(ranking.row(displayId(cv16))).containsText("0.0");
    // A4, A6: inherited stages 1-4 from run 1
    for (long id : ids) {
      JsonNode report = api.explanation(id);
      assertThat(report.path("officialRun").path("kind").asString()).isEqualTo("RESCORE");
      JsonNode stages = report.path("stages");
      for (int k = 0; k < 6; k++) {
        JsonNode s = stages.get(k);
        assertThat(s.path("inherited").asBoolean())
            .as("stage %d inherited", k + 1)
            .isEqualTo(k < 4);
        if (k < 4) assertThat(s.path("inheritedFromRunNumber").asInt()).isEqualTo(1);
      }
      assertInheritedEntries(id, runOne.get(id));
    }
    // A5: the ranking
    JsonNode view = api.ranking(postingId);
    assertThat(view.path("strategyName").asString()).isEqualTo("MUST_HAVE_FIRST");
    List<Long> order = new ArrayList<>();
    view.path("rows").forEach(r -> order.add(r.path("applicationId").asLong()));
    assertThat(order).containsSubsequence(cv05, cv16);
    // A7: one official run per application and the rows the RESCORE added
    for (long id : ids) assertOneOfficialRun(id);
    assertRescoreAdded(before, ids.size());
  }

  // ---- E2E-35 -------------------------------------------------------------------------------

  @Test
  void invalidWeightsRejectedWithRule() {
    expectHttpErrors(422);
    long postingId = newPosting("P01");
    UiPages.SettingsPage settings = openSettings(postingId);
    settings.strategy("Weighted Skill Match").check();
    settings.weight("Required requirements").fill("70");
    settings.weight("Preferred requirements").fill("25");
    settings.weight("Experience").fill("15");
    Response response =
        page.waitForResponse(
            r -> r.url().endsWith("/api/postings/" + postingId + "/strategy"),
            () -> settings.saveStrategy().click());
    assertThat(response.status()).isEqualTo(422);
    JsonNode problem = JSON.readTree(response.text());
    JsonNode field = problem.path("fieldErrors").get(0);
    assertThat(field.path("errorCode").asString()).isEqualTo("ERR-WEIGHT-SUM");
    assertThat(field.path("field").asString()).isEqualTo("strategyConfig.parameters");
    Locator alert =
        page.getByRole(AriaRole.ALERT)
            .filter(new Locator.FilterOptions().setHasText("ERR-WEIGHT-SUM"));
    ui(alert).containsText("weights must sum to exactly 100 % but sum to 110 %");
    page.reload();
    ui(settings.strategy("LLM Rubric Scoring")).isChecked();
    assertThat(posting(postingId).path("strategyConfig").path("strategyName").asString())
        .isEqualTo("LLM_RUBRIC");
  }

  // ---- E2E-36 -------------------------------------------------------------------------------

  @Test
  void unknownStrategyIsRejected() {
    long postingId = newPosting("P01");
    JsonNode before = posting(postingId);
    APIResponse r =
        api.putStrategy(
            postingId,
            "{\"strategyName\":\"NO_SUCH\",\"parameters\":{\"type\":\"WEIGHTED\","
                + "\"requiredWeightPct\":60,\"preferredWeightPct\":25,\"experienceWeightPct\":15}}");
    assertThat(r.status()).as(r.text()).isEqualTo(422);
    JsonNode problem = JSON.readTree(r.text());
    assertThat(problem.path("errorCode").asString()).isEqualTo("ERR-UNKNOWN-STRATEGY");
    assertThat(problem.path("detail").asString())
        .contains("LLM_RUBRIC, WEIGHTED_SKILL_MATCH, MUST_HAVE_FIRST");
    assertThat(posting(postingId)).isEqualTo(before);
  }

  // ---- E2E-37 -------------------------------------------------------------------------------

  @Test
  void strategiesAreListedInCatalogOrder() {
    JsonNode strategies = JSON.readTree(get("/api/strategies").text());
    assertThat(strategies).hasSize(3);
    for (int i = 0; i < 3; i++) {
      JsonNode d = strategies.get(i);
      assertThat(d.path("name").asString()).isEqualTo(CATALOG.get(i));
      assertThat(d.path("label").asString()).isEqualTo(LABELS.get(i));
      assertThat(d.path("requiresLlm").asBoolean()).isEqualTo(i == 0);
    }
    JsonNode rubric = strategies.get(0).path("defaultParameters");
    assertThat(rubric.path("type").asString()).isEqualTo("RUBRIC");
    List<Integer> rubricWeights = new ArrayList<>();
    rubric.path("criteria").forEach(c -> rubricWeights.add(c.path("weightPct").asInt()));
    assertThat(rubricWeights).containsExactly(40, 25, 20, 15);
    for (int i = 1; i < 3; i++) {
      JsonNode w = strategies.get(i).path("defaultParameters");
      assertThat(w.path("type").asString()).isEqualTo("WEIGHTED");
      assertThat(
              List.of(
                  w.path("requiredWeightPct").asInt(),
                  w.path("preferredWeightPct").asInt(),
                  w.path("experienceWeightPct").asInt()))
          .containsExactly(60, 25, 15);
    }
    UiPages.SettingsPage settings = openSettings(newPosting("P01"));
    Locator radios = settings.strategyGroup().getByRole(AriaRole.RADIO);
    ui(radios).hasCount(3);
    for (int i = 0; i < 3; i++) ui(radios.nth(i)).hasAccessibleName(LABELS.get(i));
  }

  // ---- E2E-38 -------------------------------------------------------------------------------

  @Test
  void removingLastPreferredWithZeroRequiredAndExperienceWeight() {
    long postingId =
        api.createPosting(
            new PostingRequest(
                "Weight redistribution " + TestNames.unique(),
                "One required and one preferred requirement.",
                2,
                List.of(
                    new PostingRequest.Requirement(null, "Java backend development", "REQUIRED"),
                    new PostingRequest.Requirement(null, "Kubernetes operations", "PREFERRED"))));
    APIResponse set =
        api.putStrategy(
            postingId,
            "{\"strategyName\":\"WEIGHTED_SKILL_MATCH\",\"parameters\":{\"type\":\"WEIGHTED\","
                + "\"requiredWeightPct\":0,\"preferredWeightPct\":100,\"experienceWeightPct\":0}}");
    assertThat(set.status()).as(set.text()).isEqualTo(200);
    JsonNode before = posting(postingId);

    ObjectNode update = updateBody(before);
    ArrayNode requirements = (ArrayNode) update.path("requirements");
    requirements.remove(1); // the only PREFERRED requirement
    APIResponse r = putPosting(postingId, update);
    assertThat(r.status()).as(r.text()).isEqualTo(422);
    assertThat(errorCodes(JSON.readTree(r.text()))).contains("ERR-WEIGHT-REDISTRIBUTION");
    assertThat(posting(postingId)).isEqualTo(before);
  }

  // ---- E2E-39 -------------------------------------------------------------------------------

  @Test
  void rubricParametersForWeightedStrategy() {
    long postingId = newPosting("P01");
    JsonNode before = posting(postingId);
    APIResponse r =
        api.putStrategy(
            postingId,
            "{\"strategyName\":\"WEIGHTED_SKILL_MATCH\",\"parameters\":" + DEFAULT_RUBRIC + "}");
    assertThat(r.status()).as(r.text()).isEqualTo(422);
    assertThat(errorCodes(JSON.readTree(r.text()))).contains("ERR-STRATEGY-PARAMS");
    assertThat(posting(postingId)).isEqualTo(before);
  }

  // ---- E2E-40 -------------------------------------------------------------------------------

  @Test
  void failedRescoreKeepsOfficialScore() {
    long postingId = newPosting("P01");
    long id = importAll(postingId, Samples.cv("CV01")).get(0);
    awaitJob(api.screen(postingId, id));
    assertThat(status(id)).isEqualTo("SCORED");
    long official = officialRunId(id);
    double rankingBefore = rankingScore(postingId, id);

    ClaudeStubs.on(claude).onStage("justification").overloaded();
    APIResponse set = api.putStrategy(postingId, MUST_HAVE_FIRST);
    assertThat(set.status()).as(set.text()).isEqualTo(200);
    // after the save (it sets postingEditedAfterRun), before the failed re-score
    JsonNode reportBefore = api.explanation(id);
    JobRef ref = api.rescore(postingId);
    JsonNode job = awaitJob(ref);

    assertThat(job.path("status").asString()).isEqualTo("COMPLETED_WITH_FAILURES");
    assertThat(status(id)).isEqualTo("SCORED");
    assertThat(officialRunId(id)).isEqualTo(official);
    assertThat(rankingScore(postingId, id)).isEqualTo(rankingBefore);
    JsonNode reportAfter = api.explanation(id);
    assertThat(reportAfter).as("the whole explanation").isEqualTo(reportBefore);
    Map<String, Object> failed =
        jdbc.sql(
                "SELECT official, outcome FROM screening_run WHERE application_id = ? AND kind ="
                    + " 'RESCORE'")
            .params(id)
            .query()
            .singleRow();
    assertThat(failed.values()).containsExactly(false, "LLM_UNAVAILABLE");
    JsonNode failures = api.job(ref.jobId()).path("failures");
    assertThat(failures).hasSize(1);
    assertThat(failures.get(0).path("applicationId").asLong()).isEqualTo(id);
    assertThat(failures.get(0).path("status").asString()).isEqualTo("LLM_UNAVAILABLE");
    assertThat(failures.get(0).path("errorCode").asString()).isEqualTo("ERR-LLM-UNAVAILABLE");
  }

  // ---- E2E-41 -------------------------------------------------------------------------------

  @Test
  void rescoreRunReferencesInheritedRows() {
    long postingId = newPosting("P03");
    List<Long> ids = importAll(postingId, Samples.cv("CV05"), Samples.cv("CV16"));
    awaitJob(api.screen(postingId, ids.get(0), ids.get(1)));
    Map<Long, Long> runOne = new java.util.HashMap<>();
    for (long id : ids) runOne.put(id, officialRunId(id));
    Map<String, Long> before = db.counts(TRAIL_TABLES.toArray(String[]::new));

    APIResponse set = api.putStrategy(postingId, MUST_HAVE_FIRST);
    assertThat(set.status()).as(set.text()).isEqualTo(200);
    JsonNode job = awaitJob(api.rescore(postingId));
    assertThat(job.path("status").asString()).isEqualTo("COMPLETED");

    for (long id : ids) {
      assertInheritedEntries(id, runOne.get(id));
      long rescore = officialRunId(id);
      assertThat(
              jdbc.sql("SELECT before_stage FROM profile_snapshot WHERE run_id = ? ORDER BY id")
                  .params(rescore)
                  .query(String.class)
                  .list())
          .as("snapshots written by the RESCORE run")
          .containsExactly("SCORING", "JUSTIFICATION", "COMPLETED");
      assertOneOfficialRun(id);
    }
    assertRescoreAdded(before, ids.size());
  }

  // ---- E2E-72 -------------------------------------------------------------------------------

  @Test
  void createAndEditPostingInUi() {
    String title = "Platform Engineer " + TestNames.unique();
    page.navigate("/postings");
    UiPages.PostingsPage postings = new UiPages.PostingsPage(page);
    postings.newPostingButton().click();
    ui(postings.newPostingDialog()).isVisible();
    field("Title").fill(title);
    field("Description").fill("Build and run the deployment platform.");
    field("Minimum years of experience").fill("3");
    field("Requirement 1").fill("Java backend development");
    radio(postings.kindOfRequirement(1), "Required").click();
    postings.addRequirementButton().click();
    field("Requirement 2").fill("Kubernetes operations");
    radio(postings.kindOfRequirement(2), "Preferred").click();
    postings.createPostingButton().click();
    page.waitForURL("**/postings/*/upload");
    long postingId = Long.parseLong(page.url().replaceFirst(".*/postings/(\\d+)/upload.*", "$1"));

    page.navigate("/postings");
    ui(postings.row(title)).isVisible();

    // a scored application of this posting before the edit
    long id = importAll(postingId, Samples.cv("CV01")).get(0);
    awaitJob(api.screen(postingId, id));
    assertThat(api.explanation(id).path("postingEditedAfterRun").asBoolean()).isFalse();

    postings.actionsFor(title).click();
    page.getByRole(AriaRole.MENUITEM, new Page.GetByRoleOptions().setName("Edit posting")).click();
    ui(page.getByRole(AriaRole.DIALOG, new Page.GetByRoleOptions().setName("Edit job posting")))
        .isVisible();
    ui(field("Requirement 2")).hasValue("Kubernetes operations");
    postings.addRequirementButton().click();
    field("Requirement 3").fill("SQL and relational databases");
    postings.saveChangesButton().click();
    ui(page.getByText("Posting saved.")).isVisible();

    List<String> ids = new ArrayList<>();
    posting(postingId).path("requirements").forEach(r -> ids.add(r.path("id").asString()));
    assertThat(ids).containsExactly("R1", "R2", "R3");
    assertThat(api.explanation(id).path("postingEditedAfterRun").asBoolean()).isTrue();
  }

  // ---- E2E-93 -------------------------------------------------------------------------------

  @Test
  void addedRequirementRefusesRescoreAndWhatIf() {
    // (1) a REQUIRED requirement added after the run: the re-score item fails, nothing is written
    long postingId = newPosting("P01");
    long id = importAll(postingId, Samples.cv("CV01")).get(0);
    awaitJob(api.screen(postingId, id));
    long official = officialRunId(id);
    double score = api.explanation(id).path("score").path("value").asDouble();
    long runs = db.count("screening_run");
    ObjectNode added = updateBody(posting(postingId));
    ObjectNode requirement = ((ArrayNode) added.path("requirements")).addObject();
    requirement.putNull("id");
    requirement.put("text", "Experience with payment card industry compliance");
    requirement.put("kind", "REQUIRED");
    APIResponse put = putPosting(postingId, added);
    assertThat(put.status()).as(put.text()).isEqualTo(200);

    JobRef ref = api.rescore(postingId);
    awaitJob(ref);
    assertThat(
            jdbc.sql(
                    "SELECT outcome, error_code FROM screening_job_item WHERE job_id = CAST(? AS"
                        + " UUID)")
                .params(ref.jobId())
                .query()
                .singleRow()
                .values())
        .containsExactly("FAILED", "ERR-REQUIREMENTS-CHANGED");
    assertThat(db.count("screening_run")).isEqualTo(runs);
    assertThat(officialRunId(id)).isEqualTo(official);
    assertThat(api.explanation(id).path("score").path("value").asDouble()).isEqualTo(score);

    // (2) the what-if is refused the same way
    APIResponse whatIf = api.whatIf(id, "{\"strategyConfig\":" + MUST_HAVE_FIRST + "}");
    assertThat(whatIf.status()).as(whatIf.text()).isEqualTo(422);
    assertThat(JSON.readTree(whatIf.text()).path("errorCode").asString())
        .isEqualTo("ERR-REQUIREMENTS-CHANGED");

    // AC-13-22: the same CV file can be uploaded again (the duplicate guard was released)
    ImportResponse again = api.upload(postingId, Samples.cv("CV01"));
    assertThat(again.status()).isEqualTo(200);
    JsonNode item = again.body().path("items").get(0);
    assertThat(item.path("created").asBoolean()).as(item.toString()).isTrue();
    assertThat(item.path("applicationId").asLong()).isNotEqualTo(id);

    // (3) a removed requirement does not block the re-score
    long second = newPosting("P01");
    long other = importAll(second, Samples.cv("CV01")).get(0);
    awaitJob(api.screen(second, other));
    ObjectNode removed = updateBody(posting(second));
    ((ArrayNode) removed.path("requirements")).remove(8); // R9, a PREFERRED requirement
    APIResponse put2 = putPosting(second, removed);
    assertThat(put2.status()).as(put2.text()).isEqualTo(200);
    JsonNode job = awaitJob(api.rescore(second));
    assertThat(job.path("status").asString()).isEqualTo("COMPLETED");
    assertThat(status(other)).isEqualTo("SCORED");
    assertThat(api.explanation(other).path("officialRun").path("kind").asString())
        .isEqualTo("RESCORE");
  }

  // ---- helpers ------------------------------------------------------------------------------

  /** DB-AC-06: the RESCORE run's entries of PARSING..MATCHING are inherited and reference run 1's rows. */
  private void assertInheritedEntries(long applicationId, long runOne) {
    long rescore = officialRunId(applicationId);
    assertThat(rescore).isNotEqualTo(runOne);
    List<Map<String, Object>> entries = entries(rescore);
    assertThat(entries).hasSize(7);
    assertThat(entries.stream().filter(e -> Boolean.TRUE.equals(e.get("INHERITED"))).count())
        .isEqualTo(4);
    Map<String, Map<String, Object>> first = byStage(entries(runOne));
    Map<String, Map<String, Object>> now = byStage(entries);
    for (String stage : INHERITED_STAGES) {
      assertThat(now.get(stage).get("INHERITED")).as(stage).isEqualTo(true);
      assertThat(now.get(stage).get("SNAPSHOT_ID"))
          .as(stage)
          .isEqualTo(first.get(stage).get("SNAPSHOT_ID"));
      assertThat(now.get(stage).get("RECORD_ID"))
          .as(stage)
          .isEqualTo(first.get(stage).get("RECORD_ID"));
    }
    for (String stage : List.of("SCORING", "JUSTIFICATION", "COMPLETED"))
      assertThat(now.get(stage).get("INHERITED")).as(stage).isEqualTo(false);
  }

  /** DB-AC-05: exactly one official run, equal to the pointer; a second official row violates the unique key. */
  private void assertOneOfficialRun(long applicationId) {
    List<Long> official =
        jdbc.sql("SELECT id FROM screening_run WHERE application_id = ? AND official")
            .params(applicationId)
            .query(Long.class)
            .list();
    assertThat(official).containsExactly(officialRunId(applicationId));
    long other =
        jdbc.sql(
                "SELECT id FROM screening_run WHERE application_id = ? AND NOT official ORDER BY id"
                    + " LIMIT 1")
            .params(applicationId)
            .query(Long.class)
            .single();
    assertThatThrownBy(
            () ->
                jdbc.sql("UPDATE screening_run SET official = TRUE WHERE id = ?")
                    .params(other)
                    .update())
        .isInstanceOf(DataIntegrityViolationException.class)
        .satisfies(
            e -> {
              Throwable t = e;
              while (t != null && !(t instanceof java.sql.SQLException)) t = t.getCause();
              assertThat(t).isNotNull();
              assertThat(((java.sql.SQLException) t).getSQLState()).isEqualTo("23505");
              assertThat(t.getMessage()).containsIgnoringCase("uq_screening_run_one_official");
            });
  }

  /** DB-AC-06: a RESCORE adds 3 snapshots, 2 records and 7 entries per application. */
  private void assertRescoreAdded(Map<String, Long> before, int applications) {
    Map<String, Long> after = db.counts(TRAIL_TABLES.toArray(String[]::new));
    assertThat(after.get("profile_snapshot") - before.get("profile_snapshot"))
        .isEqualTo(3L * applications);
    assertThat(after.get("stage_record") - before.get("stage_record")).isEqualTo(2L * applications);
    assertThat(after.get("run_entry") - before.get("run_entry")).isEqualTo(7L * applications);
  }

  private List<Map<String, Object>> entries(long runId) {
    return jdbc
        .sql("SELECT stage, snapshot_id, record_id, inherited FROM run_entry WHERE run_id = ?")
        .params(runId)
        .query()
        .listOfRows()
        .stream()
        .map(UC03_ConfigureScoringStrategyTest::upperKeys)
        .toList();
  }

  private static Map<String, Map<String, Object>> byStage(List<Map<String, Object>> entries) {
    Map<String, Map<String, Object>> m = new java.util.HashMap<>();
    for (Map<String, Object> e : entries) m.put((String) e.get("STAGE"), e);
    return m;
  }

  private static Map<String, Object> upperKeys(Map<String, Object> row) {
    Map<String, Object> m = new java.util.LinkedHashMap<>();
    row.forEach((k, v) -> m.put(k.toUpperCase(java.util.Locale.ROOT), v));
    return m;
  }

  private long officialRunId(long applicationId) {
    return jdbc.sql("SELECT official_run_id FROM application WHERE id = ?")
        .params(applicationId)
        .query(Long.class)
        .single();
  }

  private double rankingScore(long postingId, long applicationId) {
    for (JsonNode row : api.ranking(postingId).path("rows"))
      if (row.path("applicationId").asLong() == applicationId) return row.path("score").asDouble();
    throw new AssertionError("no ranking row for " + applicationId);
  }

  private UiPages.SettingsPage openSettings(long postingId) {
    page.navigate("/postings/" + postingId + "/settings");
    UiPages.SettingsPage settings = new UiPages.SettingsPage(page);
    ui(settings.strategyGroup()).isVisible();
    return settings;
  }

  /**
   * A form field of the posting dialog by its accessible name (16.17.2). Mantine appends an aria-hidden " *" to the
   * label text of a required field, so a label-text match ({@code UiPages.PostingsPage.field}) misses "Title".
   */
  private Locator field(String name) {
    return page.getByRole(
        AriaRole.TEXTBOX, new Page.GetByRoleOptions().setName(name).setExact(true));
  }

  /** A segment of "Kind of requirement n": its radio input is visually hidden, the label takes the click. */
  private Locator radio(Locator group, String name) {
    return group.getByText(name, new Locator.GetByTextOptions().setExact(true));
  }

  /** The body of {@code PUT /api/postings/{id}} built from a {@code PostingView}. */
  private static ObjectNode updateBody(JsonNode posting) {
    ObjectNode body = JSON.createObjectNode();
    body.put("title", posting.path("title").asString());
    body.put("description", posting.path("description").asString());
    body.put("minYearsExperience", posting.path("minYearsExperience").asDouble());
    ArrayNode reqs = body.putArray("requirements");
    for (JsonNode r : posting.path("requirements")) {
      ObjectNode o = reqs.addObject();
      o.put("id", r.path("id").asString());
      o.put("text", r.path("text").asString());
      o.put("kind", r.path("kind").asString());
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

  private JsonNode posting(long postingId) {
    APIResponse r = get("/api/postings/" + postingId);
    assertThat(r.status()).isEqualTo(200);
    return JSON.readTree(r.text());
  }

  private APIResponse get(String path) {
    return page.request()
        .get(path, RequestOptions.create().setHeader("Authorization", "Bearer " + TOKEN));
  }

  private static List<String> errorCodes(JsonNode problem) {
    List<String> codes = new ArrayList<>();
    codes.add(problem.path("errorCode").asString());
    problem.path("fieldErrors").forEach(f -> codes.add(f.path("errorCode").asString()));
    return codes;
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
