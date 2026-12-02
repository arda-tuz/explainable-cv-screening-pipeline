package tr.edu.etu.singleton.ecsp.e2e.ui;

import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.stubbing.Scenario;
import com.microsoft.playwright.Download;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Request;
import com.microsoft.playwright.assertions.LocatorAssertions;
import com.microsoft.playwright.assertions.PlaywrightAssertions;
import com.microsoft.playwright.options.AriaRole;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tr.edu.etu.singleton.ecsp.e2e.E2ETestBase;
import tr.edu.etu.singleton.ecsp.e2e.support.ClaudeStubs;
import tr.edu.etu.singleton.ecsp.e2e.support.ImportResponse;
import tr.edu.etu.singleton.ecsp.e2e.support.JobAwaiter;
import tr.edu.etu.singleton.ecsp.e2e.support.JobRef;
import tr.edu.etu.singleton.ecsp.e2e.support.Journal;
import tr.edu.etu.singleton.ecsp.e2e.support.Postings;
import tr.edu.etu.singleton.ecsp.e2e.support.Samples;
import tr.edu.etu.singleton.ecsp.e2e.support.TestNames;
import tr.edu.etu.singleton.ecsp.e2e.support.UiPages;
import tr.edu.etu.singleton.ecsp.infrastructure.config.EcspProperties;
import tr.edu.etu.singleton.ecsp.kernel.Verdict;
import tr.edu.etu.singleton.ecsp.port.CorrectionText;
import tr.edu.etu.singleton.ecsp.port.PriceTable;
import tr.edu.etu.singleton.ecsp.port.PromptRenderer;
import tr.edu.etu.singleton.ecsp.scoring.Scores;
import tr.edu.etu.singleton.ecsp.spec.Violation;

/**
 * UC-02 Screen an application, through the ranking and explanation pages (18.4, 18.5.2): AT-05, AT-06 and AT-07 and
 * the UC-02 alternative flows (Verified Oracle corrections, guard block, retries, truncation, ranking order).
 */
class UC02_ScreenApplicationTest extends E2ETestBase {

  private static final String SKILLS = "skill-extraction";
  private static final String MATCHING = "requirement-matching";
  private static final String RUBRIC = "rubric-scoring";
  private static final String JUSTIFICATION = "justification";
  private static final List<String> LLM_PROMPTS = List.of(SKILLS, MATCHING, RUBRIC, JUSTIFICATION);
  private static final List<String> STAGES =
      List.of(
          "PARSING", "ANONYMIZATION", "SKILL_EXTRACTION", "MATCHING", "SCORING", "JUSTIFICATION");
  private static final List<String> RUBRIC_KEYS =
      List.of("required_skills", "experience_depth", "relevant_projects", "preferred_skills");
  private static final Map<String, Integer> DEFAULT_RUBRIC_WEIGHTS =
      Map.of(
          "required_skills",
          40,
          "experience_depth",
          25,
          "relevant_projects",
          20,
          "preferred_skills",
          15); // 5.4.4
  private static final Pattern ONE_DECIMAL = Pattern.compile("^\\d{1,3}\\.\\d$");
  private static final Pattern NOW_STAGE =
      Pattern.compile("Now: APP-\\d{6,}, (.+) \\(stage [3-6] of 6\\)");
  private static final String WEIGHTED_DEFAULT =
      "{\"strategyName\":\"%s\",\"parameters\":{\"type\":\"WEIGHTED\",\"requiredWeightPct\":60,"
          + "\"preferredWeightPct\":25,\"experienceWeightPct\":15}}";
  private static final String CONFIRM_EMPTY =
      "{\"kind\":\"CONFIRM\",\"extraTermsToRedact\":[],\"acknowledgedFindingKeys\":[]}";

  /** AC-8-15: more than 40 letters and no skill, tool or requirement of P01 (E2E-25). */
  private static final String MINIMAL_CV =
      "I enjoy hiking in the hills, reading long novels and cooking for my friends.";

  /** The four experience lines of the 11.6.5 worked example (scenario-answers/README.md, E2E-96). */
  private static final String OVERLAP_CV =
      """
      Software Engineer (full-time), 2019-09 to 2022-03: built Java order services.
      Backend Engineer (full-time), 2021-01 to 2023-06: built Spring Boot payment APIs.
      Java Consultant (part-time), 2025-01 to present: reviews Java code for a retail team.
      Engineering Intern (internship), 2018-06 to 2018-08: wrote JUnit tests.\
      """;

  private static final JsonMapper JSON = JsonMapper.builder().build();

  @Autowired JdbcClient jdbc;
  @Autowired EcspProperties properties;

  @Autowired
  @Qualifier("e2ePriceTable")
  PriceTable prices;

  @TempDir Path tmp;

  // ---- E2E-05 -------------------------------------------------------------------------------

  @Test
  void AT05_allSixStagesCompleteWithSevenSnapshotsAndSixRecords() {
    long postingId = newPosting("P01");
    long id = importOne(postingId, Samples.cv("CV01"));
    String displayId = api.application(id).path("displayId").asString();

    UiPages.RankingPage ranking = openRanking(postingId);
    ranking.screenButton(displayId).click();
    ui(ranking.jobProgress()).hasAttribute("data-job-status", "COMPLETED");
    String jobId = latestJobId(postingId);

    // A1: four contract-conformant requests in stage order
    List<Journal.CapturedCall> calls = Journal.calls(claude);
    assertThat(calls)
        .extracting(Journal.CapturedCall::promptId)
        .containsExactlyElementsOf(LLM_PROMPTS);
    assertThat(calls).allSatisfy(c -> assertThat(c.status()).isEqualTo(200));

    // A2, A3
    JsonNode job = api.job(jobId);
    assertThat(job.path("status").asString()).isEqualTo("COMPLETED");
    assertThat(job.path("totalItems").asInt()).isEqualTo(1);
    assertThat(job.path("succeededItems").asInt()).isEqualTo(1);
    assertThat(job.path("progressPercent").asInt()).isEqualTo(100);
    JsonNode application = api.application(id);
    assertThat(application.path("status").asString()).isEqualTo("SCORED");

    // A4: 6 records and 7 snapshots (SC-4)
    JsonNode explanation = api.explanation(id);
    assertThat(explanation.path("stages")).hasSize(6);
    for (JsonNode s : explanation.path("stages")) {
      assertThat(s.path("record").path("status").asString()).isEqualTo("COMPLETED");
      assertThat(s.path("snapshotBefore").isObject())
          .as("snapshot before " + s.path("stage").asString())
          .isTrue();
    }
    assertThat(explanation.path("finalSnapshot").isObject()).isTrue();
    assertThat(explanation.path("gaps")).isEmpty();
    assertThat(explanation.path("officialRun").path("kind").asString()).isEqualTo("INITIAL");

    // A5: the official run's trail in the database
    long runId = officialRunId(id);
    assertThat(
            jdbc.sql("SELECT COUNT(*) FROM run_entry WHERE run_id = ?")
                .params(runId)
                .query(Long.class)
                .single())
        .isEqualTo(7);
    assertThat(
            jdbc.sql("SELECT COUNT(*) FROM run_entry WHERE run_id = ? AND inherited")
                .params(runId)
                .query(Long.class)
                .single())
        .isZero();

    // A6: every evidence quote occurs in the neutralized anonymized text (AC-STG-2)
    String neutralized = PromptRenderer.neutralize(application.path("anonymizedText").asString());
    List<String> quotes = evidenceQuotes(explanation);
    assertThat(quotes).isNotEmpty().allSatisfy(q -> assertThat(neutralized).contains(q));

    // A7: rubric score computed in Java from the captured rubric answer (AC-STG-6)
    JsonNode score = explanation.path("score");
    assertThat(score.path("value").asDouble()).isBetween(0.0, 100.0);
    assertThat(Scores.round1(score.path("value").asDouble()))
        .isEqualTo(score.path("value").asDouble());
    assertThat(score.path("strategyName").asString()).isEqualTo("LLM_RUBRIC");
    assertThat(keys(score.path("contributions"))).containsExactlyElementsOf(RUBRIC_KEYS);
    assertThat(score.path("value").asDouble())
        .isEqualTo(rubricTotal(lastResponse(score.path("llmCalls"))));

    // A8: justification lengths
    JsonNode justification = explanation.path("justification");
    assertThat(justification.path("summary").asString()).isNotBlank().hasSizeLessThanOrEqualTo(200);
    assertThat(justification.path("text").asString()).hasSizeLessThanOrEqualTo(1_200);

    // A9: one fresh call per LLM stage
    for (String stage : List.of("SKILL_EXTRACTION", "MATCHING", "SCORING", "JUSTIFICATION")) {
      JsonNode llmCalls = record(explanation, stage).path("llmCalls");
      assertThat(llmCalls).as(stage).hasSize(1);
      JsonNode call = llmCalls.get(0);
      assertThat(call.path("promptId").asString()).isNotBlank();
      assertThat(call.path("promptVersion").asInt()).isEqualTo(1);
      assertThat(call.path("model").asString()).isEqualTo("claude-haiku-5-5");
      assertThat(call.path("servedFromCache").asBoolean()).isFalse();
      assertThat(call.path("attempts").asInt()).isEqualTo(1);
    }

    // A10: cost computed from the fake's usage (DEC-TEST-11), below 0.05 USD (NFR-08)
    BigDecimal expectedCost = BigDecimal.ZERO;
    for (Journal.CapturedCall c : calls)
      expectedCost =
          expectedCost.add(
              prices.costUsd(
                  c.model(),
                  c.usage().input(),
                  c.usage().output(),
                  c.usage().cacheRead(),
                  c.usage().cacheWrite()));
    BigDecimal totalCost = explanation.path("totals").path("costUsd").decimalValue();
    assertThat(totalCost).isEqualByComparingTo(expectedCost);
    assertThat(totalCost).isLessThan(new BigDecimal("0.05"));

    // A12: request log, cache and stage records agree on the input hash (AC-GW-02)
    List<Map<String, Object>> log = requestLog(id);
    assertThat(log).hasSize(4).allSatisfy(r -> assertThat(r.get("OUTCOME")).isEqualTo("OK"));
    Set<String> cacheKeys =
        new LinkedHashSet<>(
            jdbc.sql("SELECT cache_key FROM llm_response_cache").query(String.class).list());
    for (Map<String, Object> row : log) {
      String hash = (String) row.get("INPUT_HASH");
      assertThat(cacheKeys).contains(hash);
      JsonNode call = record(explanation, (String) row.get("STAGE")).path("llmCalls").get(0);
      assertThat(call.path("inputHash").asString()).isEqualTo(hash);
    }

    // A13: context minimization (AC-STG-9)
    for (Journal.CapturedCall c : calls) {
      if (c.promptId().equals(SKILLS))
        for (var r : Postings.load("P01").requirements())
          assertThat(c.userText()).doesNotContain(r.text());
      else quotes.forEach(q -> assertThat(c.userText()).as(c.promptId()).doesNotContain(q));
    }

    // A11: ranking row and timeline
    page.reload();
    Locator row = ranking.row(displayId);
    ui(row).containsText(oneDecimal(score.path("value").asDouble()));
    ui(row).containsText(justification.path("summary").asString());
    UiPages.ExplanationPage view = openExplanation(ranking, displayId);
    view.tab("Timeline").click();
    for (String stage : STAGES)
      ui(view.stageCard(stage)).hasAttribute("data-stage-status", "COMPLETED");
    ui(page.locator("[data-testid^='snapshot-']")).hasCount(7);
  }

  // ---- E2E-06 -------------------------------------------------------------------------------

  @Test
  void AT06_secondRunIsServedFromCacheAtZeroCost() {
    long cacheRowsBefore = db.count("llm_response_cache");
    long postingId = newPosting("P01");
    Path cv01 = Samples.cv("CV01");
    List<Long> ids = importAll(postingId, cv01, Samples.byteVariant(cv01, tmp));
    long a1 = ids.get(0), a2 = ids.get(1);

    awaitJob(api.screen(postingId, a1));
    int n1 = Journal.calls(claude).size();
    assertThat(n1).isEqualTo(4);
    long logRows = db.count("llm_request_log");

    awaitJob(api.screen(postingId, a2));
    assertThat(Journal.calls(claude)).as("A1 after step 4").hasSize(n1);
    JsonNode rescoring = awaitJob(api.rescore(postingId));
    assertThat(Journal.calls(claude)).as("A1 after step 5").hasSize(n1);

    // A2: byte-identical score and justification
    JsonNode first = api.explanation(a1);
    JsonNode second = api.explanation(a2);
    assertThat(second.path("score").path("value")).isEqualTo(first.path("score").path("value"));
    assertThat(second.path("score").path("contributions"))
        .isEqualTo(first.path("score").path("contributions"));
    assertThat(second.path("justification")).isEqualTo(first.path("justification"));

    // A3: every call of A2 served from the cache
    for (JsonNode call : allLlmCalls(second)) {
      assertThat(call.path("servedFromCache").asBoolean()).isTrue();
      assertThat(call.path("costUsd").decimalValue()).isEqualByComparingTo(BigDecimal.ZERO);
      assertThat(call.path("attempts").asInt()).isZero();
    }
    assertThat(second.path("totals").path("cachedCalls").asInt()).isEqualTo(4);

    // A4, A7
    assertThat(db.count("llm_request_log")).isEqualTo(logRows);
    assertThat(db.count("llm_response_cache")).isEqualTo(cacheRowsBefore + 4);

    // A6: the rescoring job and A1's RESCORE run with the identical score
    assertThat(rescoring.path("status").asString()).isEqualTo("COMPLETED");
    JsonNode rescored = api.explanation(a1);
    assertThat(rescored.path("officialRun").path("kind").asString()).isEqualTo("RESCORE");
    assertThat(rescored.path("score").path("value")).isEqualTo(first.path("score").path("value"));

    // A5: the LLM calls tab of A2
    page.navigate("/applications/" + a2);
    UiPages.ExplanationPage view = new UiPages.ExplanationPage(page);
    view.tab("LLM calls").click();
    ui(view.llmCalls()).hasCount(4);
    for (int i = 0; i < 4; i++) {
      ui(view.llmCalls().nth(i)).hasAttribute("data-cached", "true");
      ui(view.llmCalls().nth(i)).containsText("Served from cache");
    }
  }

  // ---- E2E-07 -------------------------------------------------------------------------------

  @Test
  void AT07_batchContinuesAfterLlmFailure() {
    String marker = "ECSP-SIM-FAIL-Y";
    ClaudeStubs.on(claude).forMarker(marker).onStage(SKILLS).overloaded();
    long postingId = newPosting("P01");
    List<Long> ids =
        importAll(postingId, Samples.cv("CV01"), markedCv02(marker), Samples.cv("CV05"));
    long x = ids.get(0), y = ids.get(1), z = ids.get(2);
    assertScreenable(y);
    String yDisplay = api.application(y).path("displayId").asString();

    UiPages.RankingPage ranking = openRanking(postingId);
    ranking.screenAllPending().click();
    ui(ranking.jobProgress()).hasAttribute("data-job-status", "COMPLETED_WITH_FAILURES");
    JsonNode job = api.job(latestJobId(postingId));

    // A1
    assertThat(job.path("status").asString()).isEqualTo("COMPLETED_WITH_FAILURES");
    assertThat(job.path("succeededItems").asInt()).isEqualTo(2);
    assertThat(job.path("failedItems").asInt()).isEqualTo(1);

    // A2: three attempts with the marker, three logged 529s (AC-GW-04)
    List<Journal.CapturedCall> yCalls =
        Journal.calls(claude).stream().filter(c -> c.userText().contains(marker)).toList();
    assertThat(yCalls).hasSize(3);
    assertThat(requestLog(y))
        .hasSize(3)
        .allSatisfy(r -> assertThat(r.get("OUTCOME")).isEqualTo("ERR-LLM-HTTP-529"));

    // A3: fail-stop at SKILL_EXTRACTION, no stage 4-6 request for Y
    JsonNode yApp = api.application(y);
    assertThat(yApp.path("status").asString()).isEqualTo("LLM_UNAVAILABLE");
    assertThat(yApp.path("failure").path("stage").asString()).isEqualTo("SKILL_EXTRACTION");
    assertThat(yApp.path("failure").path("errorCode").asString()).isEqualTo("ERR-LLM-UNAVAILABLE");
    String yTag = yCalls.get(0).cvTag();
    assertThat(Journal.calls(claude))
        .filteredOn(c -> !c.promptId().equals(SKILLS) && c.cvTag().equals(yTag))
        .isEmpty();

    // A4: no profile and no rank for Y
    assertThat(profileRows(y)).isZero();
    JsonNode yRow = rankingRow(api.ranking(postingId), y);
    assertThat(yRow.path("rank").isNull()).isTrue();
    assertThat(yRow.path("score").isNull()).isTrue();

    // A5, A7
    assertThat(api.application(x).path("status").asString()).isEqualTo("SCORED");
    assertThat(api.application(z).path("status").asString()).isEqualTo("SCORED");
    JsonNode yExplanation = api.explanation(y);
    for (String stage : List.of("PARSING", "ANONYMIZATION"))
      assertThat(record(yExplanation, stage).path("status").asString()).isEqualTo("COMPLETED");
    JsonNode failed = record(yExplanation, "SKILL_EXTRACTION");
    assertThat(failed.path("status").asString()).isEqualTo("FAILED");
    assertThat(failed.path("errorCode").asString()).isEqualTo("ERR-LLM-UNAVAILABLE");
    // the three unpaid 529 attempts are not LLM calls of the record (only paid attempts are,
    // DEC-PAT-12); A2 proves them in the journal and the request log
    assertThat(failed.path("llmCalls")).isEmpty();

    // A6: retry and explain only
    page.reload();
    ui(ranking.retryButton(yDisplay)).isVisible();
    ui(explain(ranking, yDisplay)).isVisible();
    ui(ranking.screenButton(yDisplay)).hasCount(0);
    ui(ranking
            .row(yDisplay)
            .getByRole(
                AriaRole.BUTTON,
                new Locator.GetByRoleOptions().setName(Pattern.compile("What-if"))))
        .hasCount(0);

    // A4 (UI): the failed stage and the stages not run
    UiPages.ExplanationPage view = openExplanation(ranking, yDisplay);
    view.tab("Timeline").click();
    ui(view.stageCard("SKILL_EXTRACTION")).hasAttribute("data-stage-status", "FAILED");
    for (String stage : List.of("MATCHING", "SCORING", "JUSTIFICATION"))
      ui(view.stageCard(stage)).hasAttribute("data-stage-status", "NOT_RUN");
  }

  // ---- E2E-12 -------------------------------------------------------------------------------

  @Test
  void AT05_fabricatedQuoteIsCorrected() {
    ClaudeStubs.on(claude).onStage(SKILLS).flaky(1).answerFromFile("skills-fabricated-quote");
    long postingId = newPosting("P01");
    long id = importOne(postingId, Samples.cv("CV01"));
    awaitJob(api.screen(postingId, id));

    assertThat(api.application(id).path("status").asString()).isEqualTo("SCORED");
    List<Journal.CapturedCall> calls = Journal.calls(claude);
    assertThat(calls).hasSize(5);
    List<Journal.CapturedCall> stage3 =
        calls.stream().filter(c -> c.promptId().equals(SKILLS)).toList();
    assertThat(stage3).hasSize(2);
    String correction =
        CorrectionText.from(
                List.of(
                    Violation.of(
                        "EVIDENCE_NOT_FOUND",
                        "$.skills[*].evidence",
                        "no evidence passage occurs in the CV text")))
            .text();
    assertThat(stage3.get(1).userText()).endsWith(correction);

    List<String> requestIds = requestIds(id, "SKILL_EXTRACTION");
    assertThat(requestIds).hasSize(2);
    assertThat(requestIds.get(1)).isEqualTo(requestIds.get(0) + "-c1");

    JsonNode explanation = api.explanation(id);
    JsonNode record = record(explanation, "SKILL_EXTRACTION");
    assertThat(record.path("llmCalls")).hasSize(2);
    assertThat(record.path("facts").path("corrections").asString()).isEqualTo("1");
    assertThat(names(explanation.path("evidence").path("skills"))).doesNotContain("Kubernetes");

    page.navigate("/applications/" + id);
    UiPages.ExplanationPage view = new UiPages.ExplanationPage(page);
    view.tab("LLM calls").click();
    ui(page.locator("[data-testid='llm-call'][id^='llm-SKILL_EXTRACTION-']")).hasCount(2);
  }

  // ---- E2E-21 -------------------------------------------------------------------------------

  @Test
  void AT07_liveStageProgressPerApplication() {
    ClaudeStubs.delayAllBy(claude, 700);
    long postingId = newPosting("P01");
    List<Long> ids =
        importAll(postingId, Samples.cv("CV01"), Samples.cv("CV02"), Samples.cv("CV05"));
    List<Long> jobPolls = new CopyOnWriteArrayList<>();
    Pattern jobUrl = Pattern.compile(".*/api/jobs/[0-9a-f-]{36}$");
    page.onRequest(
        (Request r) -> {
          if (r.method().equals("GET") && jobUrl.matcher(r.url()).matches())
            jobPolls.add(System.nanoTime());
        });

    UiPages.RankingPage ranking = openRanking(postingId);
    ranking.screenAllPending().click();
    Locator panel = ranking.jobProgress();
    ui(panel).hasAttribute("data-job-status", "RUNNING");
    String jobId = latestJobId(postingId);
    Set<String> labels = new LinkedHashSet<>();
    String previous = null;
    while ("RUNNING".equals(panel.getAttribute("data-job-status"))) {
      String text = panel.innerText();
      Matcher m = NOW_STAGE.matcher(text);
      if (m.find()) labels.add(m.group(1));
      else if ("RUNNING".equals(panel.getAttribute("data-job-status")))
        throw new AssertionError("running panel without the stage line: " + text);
      previous = text;
      ui(panel).not().hasText(previous); // the next change: a new stage, item or the end
    }
    ui(panel).hasAttribute("data-job-status", "COMPLETED");
    long finishedAt = System.nanoTime();
    int pollsAtEnd = jobPolls.size();

    assertThat(labels).as("distinct stage labels while running").hasSizeGreaterThanOrEqualTo(2);
    JsonNode finished = api.job(jobId);
    assertThat(finished.path("completedItems").asInt()).as(finished.toString()).isEqualTo(3);
    for (long id : ids) assertThat(api.explanation(id).path("stages")).hasSize(6);

    // poll cadence 1.5 s +/- 0.3 s while running, none after the terminal status (H-6)
    List<Long> polls = new ArrayList<>(jobPolls.subList(0, pollsAtEnd));
    assertThat(polls).hasSizeGreaterThanOrEqualTo(2);
    for (int i = 1; i < polls.size(); i++) {
      double gapMs = (polls.get(i) - polls.get(i - 1)) / 1e6;
      assertThat(gapMs).as("poll gap %d", i).isBetween(1_200.0, 1_800.0);
    }
    assertThat(polls.get(polls.size() - 1)).isLessThanOrEqualTo(finishedAt);
    assertThat(jobPolls).as("no poll after the terminal status").hasSize(pollsAtEnd);
  }

  // ---- E2E-22 -------------------------------------------------------------------------------

  @Test
  void guardBlockReviewConfirmRetries() {
    ClaudeStubs.on(claude).onStage(SKILLS).flaky(1).answerFromFile("project-summary-with-name");
    long postingId = newPosting("P01");
    long id = importOne(postingId, Samples.cv("CV01"));

    // (1) blocked at MATCHING by the egress guard
    awaitJob(api.screen(postingId, id));
    JsonNode blocked = api.application(id);
    assertThat(blocked.path("status").asString()).isEqualTo("NEEDS_REVIEW");
    assertThat(strings(blocked.path("reviewReasons"))).contains("PII_BLOCKED_BY_GUARD");
    assertThat(blocked.path("failure").path("stage").asString()).isEqualTo("MATCHING");
    assertThat(blocked.path("failure").path("errorCode").asString()).isEqualTo("ERR-PII-BLOCKED");
    assertThat(Journal.count(claude, MATCHING)).isZero();
    assertThat(blocked.path("piiFindings")).isEmpty();

    // (2) CONFIRM with empty lists
    assertThat(api.review(id, CONFIRM_EMPTY).status()).isEqualTo(200);
    assertThat(api.application(id).path("status").asString()).isEqualTo("ANONYMIZED");
    assertThat(db.applicationColumn(id, "screening_attempted")).isEqualToIgnoringCase("TRUE");

    // (3) run 2 is served the cached stage-3 answer and blocked again (fail-closed loop)
    int skillRequests = Journal.count(claude, SKILLS);
    awaitJob(api.screen(postingId, id));
    assertThat(Journal.count(claude, SKILLS)).isEqualTo(skillRequests);
    JsonNode again = api.application(id);
    assertThat(again.path("status").asString()).isEqualTo("NEEDS_REVIEW");
    assertThat(strings(again.path("reviewReasons"))).contains("PII_BLOCKED_BY_GUARD");

    // (4) a cleared cache lets run 3 ask stage 3 afresh; the spent scenario stub leaves the fake
    db.clearLlmCache();
    assertThat(api.review(id, CONFIRM_EMPTY).status()).isEqualTo(200);
    awaitJob(api.screen(postingId, id));
    assertThat(Journal.count(claude, SKILLS)).isEqualTo(skillRequests + 1);
    assertThat(api.application(id).path("status").asString()).isEqualTo("SCORED");
    JsonNode run = api.explanation(id).path("officialRun");
    assertThat(run.path("runNumber").asInt()).isEqualTo(3);
    assertThat(run.path("kind").asString()).isEqualTo("RETRY");
  }

  // ---- E2E-23 -------------------------------------------------------------------------------

  @Test
  void retryButtonQueuesRetryRun() {
    String marker = "ECSP-SIM-FAIL-Y";
    ClaudeStubs.on(claude).forMarker(marker).onStage(SKILLS).overloaded();
    long postingId = newPosting("P01");
    List<Long> ids =
        importAll(postingId, Samples.cv("CV01"), markedCv02(marker), Samples.cv("CV05"));
    long y = ids.get(1);
    assertScreenable(y);
    String yDisplay = api.application(y).path("displayId").asString();
    awaitJob(api.screen(postingId));
    assertThat(api.application(y).path("status").asString()).isEqualTo("LLM_UNAVAILABLE");
    long runIdOfRun1 = officialRunId(y);

    removeScenarioStubs(); // the provider recovers
    UiPages.RankingPage ranking = openRanking(postingId);
    ranking.retryButton(yDisplay).click();
    ui(ranking.jobProgress()).hasAttribute("data-job-status", "COMPLETED");
    JsonNode job = api.job(latestJobId(postingId));
    assertThat(job.path("totalItems").asInt()).isEqualTo(1);

    assertThat(api.application(y).path("status").asString()).isEqualTo("SCORED");
    JsonNode explanation = api.explanation(y);
    JsonNode run = explanation.path("officialRun");
    assertThat(run.path("runNumber").asInt()).isEqualTo(2);
    assertThat(run.path("kind").asString()).isEqualTo("RETRY");
    assertThat(run.path("parentRunId").asLong()).isEqualTo(runIdOfRun1);
    for (String stage : List.of("PARSING", "ANONYMIZATION")) {
      JsonNode s = stage(explanation, stage);
      assertThat(s.path("inherited").asBoolean()).as(stage).isTrue();
      assertThat(s.path("inheritedFromRunNumber").asInt()).as(stage).isEqualTo(1);
    }
    assertThat(Journal.calls(claude))
        .extracting(Journal.CapturedCall::promptId)
        .containsExactlyElementsOf(LLM_PROMPTS);
  }

  @Test
  void retryRunInheritsImportEntriesFromRunOne() {
    String marker = "ECSP-SIM-FAIL-R";
    ClaudeStubs.on(claude).forMarker(marker).onStage(MATCHING).overloaded();
    long postingId =
        api.createPosting(
            Postings.load("P01")
                .withUniqueTitle(TestNames.unique())
                .withRequirementText(
                    "R1",
                    "Professional Java backend development experience (Java 17 or newer) "
                        + marker));
    long id = importOne(postingId, Samples.cv("CV01"));

    awaitJob(api.screen(postingId, id)); // run 1 fails at MATCHING
    assertThat(api.application(id).path("failure").path("stage").asString()).isEqualTo("MATCHING");
    awaitJob(api.screen(postingId, id)); // run 2 (RETRY) fails again
    assertThat(api.application(id).path("status").asString()).isEqualTo("LLM_UNAVAILABLE");
    removeScenarioStubs();
    awaitJob(api.screen(postingId, id)); // run 3 (RETRY) succeeds
    assertThat(api.application(id).path("status").asString()).isEqualTo("SCORED");

    JsonNode explanation = api.explanation(id);
    assertThat(explanation.path("officialRun").path("runNumber").asInt()).isEqualTo(3);
    assertThat(explanation.path("officialRun").path("kind").asString()).isEqualTo("RETRY");
    for (String stage : List.of("PARSING", "ANONYMIZATION")) {
      JsonNode s = stage(explanation, stage);
      assertThat(s.path("inherited").asBoolean()).as(stage).isTrue();
      assertThat(s.path("inheritedFromRunNumber").asInt()).as(stage).isEqualTo(1);
    }

    page.navigate("/applications/" + id);
    UiPages.ExplanationPage view = new UiPages.ExplanationPage(page);
    view.tab("Timeline").click();
    for (String stage : List.of("PARSING", "ANONYMIZATION"))
      ui(view.stageCard(stage)).containsText("Inherited from run #1");
  }

  // ---- E2E-24 -------------------------------------------------------------------------------

  @Test
  void unknownRequirementIdIsCorrected() {
    ClaudeStubs.on(claude)
        .onStage(MATCHING)
        .flaky(1)
        .answerFromFile("matching-unknown-requirement");
    long postingId = newPosting("P01");
    long id = importOne(postingId, Samples.cv("CV01"));
    awaitJob(api.screen(postingId, id));

    assertThat(api.application(id).path("status").asString()).isEqualTo("SCORED");
    List<Journal.CapturedCall> matching =
        Journal.calls(claude).stream().filter(c -> c.promptId().equals(MATCHING)).toList();
    assertThat(matching).hasSize(2);
    String correction = matching.get(1).userText();
    assertThat(correction)
        .contains("- MISSING_REQUIREMENT at $.verdicts (R5)")
        .contains("- UNKNOWN_REQUIREMENT at $.verdicts\n")
        .doesNotContain("R99");
    assertThat(record(api.explanation(id), "MATCHING").path("facts").path("corrections").asString())
        .isEqualTo("1");
  }

  // ---- E2E-25 -------------------------------------------------------------------------------

  @Test
  void noSkillsExtracted() {
    long postingId = newPosting("P01");
    long id = importScreenable(postingId, Samples.textDocx(tmp, "minimal.docx", MINIMAL_CV));
    awaitJob(api.screen(postingId, id));

    assertThat(api.application(id).path("status").asString()).isEqualTo("SCORED");
    JsonNode explanation = api.explanation(id);
    JsonNode evidence = explanation.path("evidence");
    assertThat(evidence.path("skills")).isEmpty();
    assertThat(evidence.path("verdicts"))
        .isNotEmpty()
        .allSatisfy(v -> assertThat(v.path("verdict").asString()).isEqualTo("NOT_MET"));
    assertThat(explanation.path("justification").path("text").asString())
        .startsWith("No listed requirement was evidenced in the CV.");
  }

  // ---- E2E-26 -------------------------------------------------------------------------------

  @Test
  void unparseableNeedsReupload() {
    long postingId = newPosting("P01");
    long id = importOne(postingId, Samples.gate("gate-near-blank.pdf"));
    assertThat(api.application(id).path("status").asString()).isEqualTo("REJECTED_UNPARSEABLE");
    long jobsBefore = db.count("screening_job");

    JobRef ref = api.screen(postingId, id);
    assertThat(ref.status()).isEqualTo(409);
    assertThat(ref.jobId()).isNull();
    assertThat(ref.body().path("errorCode").asString()).isEqualTo("ERR-REUPLOAD-REQUIRED");
    assertThat(db.count("screening_job")).isEqualTo(jobsBefore);
    assertThat(strings(api.application(id).path("allowedActions"))).containsExactly("EXPLAIN");
  }

  @Test
  void screeningRequestValidation() {
    long empty = newPosting("P01");
    JobRef nothing = api.screen(empty);
    assertThat(nothing.status()).isEqualTo(409);
    assertThat(nothing.body().path("errorCode").asString()).isEqualTo("ERR-NOTHING-TO-QUEUE");

    long other = newPosting("P02");
    long foreign = importOne(other, Samples.cv("CV06"));
    JobRef wrongPosting = api.screen(empty, foreign);
    assertThat(wrongPosting.status()).isEqualTo(404);
    assertThat(wrongPosting.body().path("errorCode").asString())
        .isEqualTo("ERR-APPLICATION-NOT-FOUND");
  }

  // ---- E2E-27 -------------------------------------------------------------------------------

  @Test
  void rankingOrderAndTieBreak() throws Exception {
    long postingId = newPosting("P03");
    Path cv16 = Samples.cv("CV16");
    List<Long> ids = importAll(postingId, cv16, Samples.byteVariant(cv16, tmp), Samples.cv("CV05"));
    long a = ids.get(0), b = ids.get(1), cv05 = ids.get(2);
    long unscored =
        importOne(postingId, Samples.cv("CV08")); // image-only: NEEDS_REVIEW (OCR_ORIGIN)
    assertThat(api.application(unscored).path("status").asString()).isEqualTo("NEEDS_REVIEW");
    awaitJob(api.screen(postingId));

    assertThat(
            api.putStrategy(postingId, WEIGHTED_DEFAULT.formatted("MUST_HAVE_FIRST")).status()
                / 100)
        .isEqualTo(2);
    awaitJob(api.rescore(postingId));

    JsonNode view = api.ranking(postingId);
    List<Long> order = new ArrayList<>();
    for (JsonNode row : view.path("rows")) order.add(row.path("applicationId").asLong());
    assertThat(order.subList(0, 3))
        .as("CV05 verdicts %s", api.explanation(cv05).path("evidence").path("verdicts"))
        .containsExactly(cv05, Math.min(a, b), Math.max(a, b));
    JsonNode rows = view.path("rows");
    assertThat(rows.get(0).path("rank").asInt()).isEqualTo(1);
    assertThat(rows.get(1).path("rank").asInt()).isEqualTo(2);
    assertThat(rows.get(2).path("rank").asInt()).isEqualTo(3);
    assertThat(rows.get(1).path("score").asDouble()).isZero();
    assertThat(rows.get(2).path("score").asDouble()).isZero();
    assertThat(rankingRow(view, unscored).path("rank").isNull()).isTrue();
    assertThat(order.indexOf(unscored)).isGreaterThan(2);
    JsonNode counts = view.path("counts");
    assertThat(counts.path("total").asInt())
        .isEqualTo(
            counts.path("scored").asInt()
                + counts.path("pending").asInt()
                + counts.path("needsReview").asInt()
                + counts.path("failed").asInt());

    UiPages.RankingPage ranking = openRanking(postingId);
    Locator uiRows = page.locator("[data-testid^='ranking-row-']");
    ui(uiRows).hasCount(order.size());
    for (int i = 0; i < order.size(); i++)
      ui(uiRows.nth(i))
          .hasAttribute("data-testid", "ranking-row-" + rows.get(i).path("displayId").asString());

    Download download = page.waitForDownload(() -> ranking.exportMarkdown().click());
    assertThat(download.suggestedFilename()).isEqualTo("ecsp-ranking-posting-" + postingId + ".md");
    // the two exports are rendered at different instants, so their Generated lines differ
    // (DB-AC-15)
    assertThat(withoutGenerated(Files.readString(download.path(), StandardCharsets.UTF_8)))
        .isEqualTo(withoutGenerated(api.exportRanking(postingId)));
  }

  // ---- E2E-28 -------------------------------------------------------------------------------

  @Test
  void correctionExhaustedKeepsBothAttempts() {
    ClaudeStubs.on(claude).onStage(SKILLS).answerFromFile("skills-fabricated-quote");
    long postingId = newPosting("P01");
    long id = importOne(postingId, Samples.cv("CV01"));
    awaitJob(api.screen(postingId, id));

    assertInvalidOutputWithTwoPaidAttempts(id, "ERR-LLM-INVALID-OUTPUT");
  }

  @Test
  void rejectedThenRefusedKeepsBothAttempts() {
    ClaudeStubs.on(claude).onStage(SKILLS).refusal(); // attempt 2
    ClaudeStubs.on(claude)
        .onStage(SKILLS)
        .flaky(1)
        .answerFromFile("skills-fabricated-quote"); // attempt 1 (added last, wins while unspent)
    dropFlakyFallThrough(); // attempt 2 must reach the refusal stub, not the fake
    long postingId = newPosting("P01");
    long id = importOne(postingId, Samples.cv("CV01"));
    awaitJob(api.screen(postingId, id));

    assertInvalidOutputWithTwoPaidAttempts(id, "ERR-LLM-REFUSED");
  }

  // ---- E2E-29 -------------------------------------------------------------------------------

  @Test
  void truncationRetriesWithDoubledMaxTokens() {
    int maxTokens = properties.llm().stages().skillExtraction().maxTokens();
    ClaudeStubs.on(claude).onStage(SKILLS).flaky(1).truncated();
    long postingId = newPosting("P01");
    long id = importOne(postingId, Samples.cv("CV01"));
    awaitJob(api.screen(postingId, id));

    assertThat(api.application(id).path("status").asString()).isEqualTo("SCORED");
    List<String> requestIds = requestIds(id, "SKILL_EXTRACTION");
    assertThat(requestIds).hasSize(2);
    assertThat(requestIds.get(1)).endsWith("-t1");
    List<Journal.CapturedCall> stage3 =
        Journal.calls(claude).stream().filter(c -> c.promptId().equals(SKILLS)).toList();
    assertThat(stage3).hasSize(2);
    assertThat(stage3.get(0).body().path("max_tokens").asInt()).isEqualTo(maxTokens);
    assertThat(stage3.get(1).body().path("max_tokens").asInt()).isEqualTo(2 * maxTokens);
    assertThat(record(api.explanation(id), "SKILL_EXTRACTION").path("llmCalls")).hasSize(2);

    // variant: always truncated
    String marker = "ECSP-SIM-TRUNCATED";
    ClaudeStubs.on(claude).forMarker(marker).onStage(SKILLS).truncated();
    long variantPosting = newPosting("P01");
    long variant =
        importOne(
            variantPosting,
            Samples.textDocx(tmp, "truncated.docx", Samples.text("CV01") + "\n" + marker));
    awaitJob(api.screen(variantPosting, variant));
    JsonNode failed = api.application(variant);
    assertThat(failed.path("status").asString()).isEqualTo("LLM_INVALID_OUTPUT");
    assertThat(failed.path("failure").path("errorCode").asString()).isEqualTo("ERR-LLM-TRUNCATED");
  }

  // ---- E2E-30 -------------------------------------------------------------------------------

  @Test
  void rubricMissingCriterionIsCorrected() {
    ClaudeStubs.on(claude).onStage(RUBRIC).flaky(1).answerFromFile("rubric-missing-criterion");
    long postingId = newPosting("P01");
    long id = importOne(postingId, Samples.cv("CV01"));
    awaitJob(api.screen(postingId, id));

    assertThat(api.application(id).path("status").asString()).isEqualTo("SCORED");
    List<Journal.CapturedCall> rubric =
        Journal.calls(claude).stream().filter(c -> c.promptId().equals(RUBRIC)).toList();
    assertThat(rubric).hasSize(2);
    assertThat(rubric.get(1).userText())
        .contains("MISSING_CRITERION at $.criteria (relevant_projects)");
    JsonNode explanation = api.explanation(id);
    JsonNode score = explanation.path("score");
    assertThat(score.path("llmCalls")).hasSize(2);
    assertThat(score.path("value").asDouble())
        .isEqualTo(rubricTotal(lastResponse(score.path("llmCalls"))));

    assertRescoreServedFromCache(postingId, id);
  }

  @Test
  void justificationUngroundedNumberIsCorrected() {
    ClaudeStubs.on(claude)
        .onStage(JUSTIFICATION)
        .flaky(1)
        .answerFromFile("justification-ungrounded-number");
    long postingId = newPosting("P01");
    long id = importOne(postingId, Samples.cv("CV01"));
    awaitJob(api.screen(postingId, id));

    assertThat(api.application(id).path("status").asString()).isEqualTo("SCORED");
    List<Journal.CapturedCall> justification =
        Journal.calls(claude).stream().filter(c -> c.promptId().equals(JUSTIFICATION)).toList();
    assertThat(justification).hasSize(2);
    assertThat(justification.get(1).userText()).contains("UNGROUNDED_CLAIM");
    JsonNode explanation = api.explanation(id);
    assertThat(record(explanation, "JUSTIFICATION").path("facts").path("corrections").asString())
        .isEqualTo("1");
    assertThat(explanation.path("score").path("value").asDouble())
        .isEqualTo(rubricTotal(lastResponse(explanation.path("score").path("llmCalls"))));

    assertRescoreServedFromCache(postingId, id);

    // a repeat of the ungrounded number on attempt 2 exhausts the correction; another CV, so no
    // stage is served from the cache of the first run
    ClaudeStubs.on(claude).onStage(JUSTIFICATION).answerFromFile("justification-ungrounded-number");
    long postingB = newPosting("P01");
    long repeat = importOne(postingB, Samples.cv("CV13"));
    awaitJob(api.screen(postingB, repeat));
    JsonNode failed = api.application(repeat);
    assertThat(failed.path("status").asString())
        .as("failure %s", failed.path("failure"))
        .isEqualTo("LLM_INVALID_OUTPUT");
    assertThat(failed.path("failure").path("errorCode").asString())
        .isEqualTo("ERR-LLM-INVALID-OUTPUT");
    assertThat(record(api.explanation(repeat), "JUSTIFICATION").path("llmCalls")).hasSize(2);
  }

  // ---- E2E-95 -------------------------------------------------------------------------------

  @Test
  void unknownEvidenceRefIsDowngraded() {
    ClaudeStubs.on(claude).onStage(MATCHING).flaky(1).answerFromFile("matching-met-unknown-ref");
    long postingId = newPosting("P01");
    long id = importOne(postingId, Samples.cv("CV01"));
    awaitJob(api.screen(postingId, id));

    assertThat(api.application(id).path("status").asString()).isEqualTo("SCORED");
    assertThat(Journal.calls(claude)).hasSize(4); // a downgrade is a repair, not a rejection
    JsonNode explanation = api.explanation(id);
    JsonNode r1 = verdict(explanation, "R1");
    assertThat(r1.path("verdict").asString()).isEqualTo("NOT_MET");
    assertThat(r1.path("downgraded").asBoolean()).isTrue();
    assertThat(r1.path("reason").asString()).endsWith(" (no verifiable evidence)");
    assertThat(record(explanation, "MATCHING").path("facts").path("downgraded").asString())
        .isEqualTo("1");

    // the section 12 formula recomputed here, with credit 0 for R1
    assertThat(
            api.putStrategy(postingId, WEIGHTED_DEFAULT.formatted("WEIGHTED_SKILL_MATCH")).status()
                / 100)
        .isEqualTo(2);
    awaitJob(api.rescore(postingId));
    JsonNode rescored = api.explanation(id);
    double credit = 0;
    int required = 0;
    for (JsonNode v : rescored.path("evidence").path("verdicts")) {
      if (!"REQUIRED".equals(v.path("kind").asString())) continue;
      required++;
      credit +=
          v.path("requirementId").asString().equals("R1")
              ? 0.0
              : Verdict.valueOf(v.path("verdict").asString()).credit();
    }
    double expectedPoints = credit / required * 0.60 * 100.0;
    JsonNode contribution = contribution(rescored.path("score"), "required");
    assertThat(contribution.path("points").asDouble()).isCloseTo(expectedPoints, within());
  }

  // ---- E2E-96 -------------------------------------------------------------------------------

  @Test
  void relevantYearsOfOverlappingJobs() {
    ClaudeStubs.on(claude).onStage(SKILLS).answerFromFile("experience-overlap-skills");
    ClaudeStubs.on(claude).onStage(MATCHING).answerFromFile("experience-overlap-matching");
    long postingId = newPosting("P01");
    long id = importScreenable(postingId, Samples.textDocx(tmp, "overlap.docx", OVERLAP_CV));
    awaitJob(api.screen(postingId, id));

    assertThat(api.application(id).path("status").asString()).isEqualTo("SCORED");
    JsonNode explanation = api.explanation(id);
    YearMonth ref =
        YearMonth.parse(
            record(explanation, "SKILL_EXTRACTION")
                .path("facts")
                .path("referenceMonth")
                .asString());
    int consultantMonths =
        (ref.getYear() - 2025) * 12 + ref.getMonthValue(); // 2025-01..ref inclusive
    double expected = Scores.round1((46 + consultantMonths + 0.5 * 3) / 12.0);
    assertThat(explanation.path("evidence").path("relevantYears").asDouble()).isEqualTo(expected);
    assertThat(
            Double.parseDouble(
                record(explanation, "MATCHING").path("facts").path("relevantYears").asString()))
        .isEqualTo(expected);
  }

  // ---- helpers ------------------------------------------------------------------------------

  /** DB-AC-15: the raw export without its one table line whose first cell is {@code Generated}. */
  private static String withoutGenerated(String markdown) {
    Matcher m = Pattern.compile("(?m)^\\| Generated \\|[^\n]*\n").matcher(markdown);
    assertThat(m.find()).as("Generated line").isTrue();
    String rest = markdown.substring(0, m.start()) + markdown.substring(m.end());
    assertThat(m.find()).as("one Generated line").isFalse();
    return rest;
  }

  private void assertInvalidOutputWithTwoPaidAttempts(long id, String errorCode) {
    JsonNode application = api.application(id);
    assertThat(application.path("status").asString()).isEqualTo("LLM_INVALID_OUTPUT");
    assertThat(application.path("failure").path("errorCode").asString()).isEqualTo(errorCode);
    JsonNode record = record(api.explanation(id), "SKILL_EXTRACTION");
    assertThat(record.path("status").asString()).isEqualTo("FAILED");
    assertThat(record.path("llmCalls")).hasSize(2);
    // both paid attempts carry their cost, computed from the usage the fake reported (DEC-TEST-11)
    List<Journal.CapturedCall> attempts =
        Journal.calls(claude).stream().filter(c -> c.promptId().equals(SKILLS)).toList();
    assertThat(attempts).hasSize(2);
    for (int i = 0; i < 2; i++) {
      Journal.CapturedCall c = attempts.get(i);
      assertThat(record.path("llmCalls").get(i).path("costUsd").decimalValue())
          .isEqualByComparingTo(
              prices.costUsd(
                  c.model(),
                  c.usage().input(),
                  c.usage().output(),
                  c.usage().cacheRead(),
                  c.usage().cacheWrite()));
    }
    assertThat(Journal.count(claude, MATCHING)).isZero();
  }

  /** AC-STG-12: a RESCORE with the unchanged LLM_RUBRIC strategy asks nothing new. */
  private void assertRescoreServedFromCache(long postingId, long id) {
    JsonNode before = api.explanation(id);
    int requests = Journal.calls(claude).size();
    awaitJob(api.rescore(postingId));
    assertThat(Journal.calls(claude)).hasSize(requests);
    JsonNode after = api.explanation(id);
    assertThat(after.path("officialRun").path("kind").asString()).isEqualTo("RESCORE");
    for (String stage : List.of("SKILL_EXTRACTION", "MATCHING"))
      assertThat(stage(after, stage).path("inherited").asBoolean()).as(stage).isTrue();
    for (String stage : List.of("SCORING", "JUSTIFICATION"))
      for (JsonNode call : record(after, stage).path("llmCalls"))
        assertThat(call.path("servedFromCache").asBoolean()).as(stage).isTrue();
    assertThat(after.path("justification")).isEqualTo(before.path("justification"));
  }

  /** Removes the stub a flaky recipe adds for request n+1 (the fake), so an older scenario stub answers it. */
  private void dropFlakyFallThrough() {
    claude.getStubMappings().stream()
        .filter(m -> m.getScenarioName() != null && m.getScenarioName().startsWith("flaky-"))
        .filter(m -> m.getRequiredScenarioState() != null && m.getNewScenarioState() == null)
        .filter(m -> !Scenario.STARTED.equals(m.getRequiredScenarioState()))
        .toList()
        .forEach(claude::removeStub);
  }

  /** A text DOCX of CV02's text layer with the marker line appended (DEC-TEST-07). */
  private Path markedCv02(String marker) {
    return Samples.textDocx(tmp, "cv02-marked.docx", Samples.text("CV02") + "\n" + marker);
  }

  /** Removes the scenario stubs and the journal; the default fake answers from now on. */
  private void removeScenarioStubs() {
    claude.resetAll();
    ClaudeStubs.installDefaultFake(claude);
  }

  private long importOne(long postingId, Path file) {
    return importAll(postingId, file).get(0);
  }

  /**
   * Imports a text DOCX fixture whose text (fixed by 18.5.2) has no candidate name. The anonymizer sends such a CV to
   * review with the single detail NAME_NOT_FOUND (DEC-ANON-ENSEMBLE); the reviewer confirms it, as in the review flow
   * of 13.7, and the scenario then screens an ANONYMIZED application.
   */
  private long importScreenable(long postingId, Path file) {
    long id = importOne(postingId, file);
    JsonNode application = api.application(id);
    if (application.path("status").asString().equals("NEEDS_REVIEW")) {
      assertThat(strings(application.path("reviewDetails"))).containsExactly("NAME_NOT_FOUND");
      assertThat(api.review(id, CONFIRM_EMPTY).status()).isEqualTo(200);
    }
    assertScreenable(id);
    return id;
  }

  /** Rule and flagged text of every open finding (fixture diagnostics; the text is anonymized output). */
  private static List<String> findingTexts(JsonNode application) {
    String text = application.path("anonymizedText").asString("");
    List<String> out = new ArrayList<>();
    for (JsonNode f : application.path("piiFindings"))
      out.add(
          f.path("ruleId").asString()
              + " '"
              + text.substring(f.path("start").asInt(), f.path("end").asInt())
              + "'");
    return out;
  }

  private void assertScreenable(long id) {
    JsonNode application = api.application(id);
    assertThat(application.path("status").asString())
        .as(
            "application %d: %s %s %s",
            id,
            application.path("reviewReasons"),
            application.path("reviewDetails"),
            findingTexts(application))
        .isEqualTo("ANONYMIZED");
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

  private String latestJobId(long postingId) {
    return jdbc.sql(
            "SELECT CAST(id AS CHARACTER VARYING) FROM screening_job WHERE posting_id = ?"
                + " ORDER BY created_at DESC LIMIT 1")
        .params(postingId)
        .query(String.class)
        .single();
  }

  private long officialRunId(long applicationId) {
    return jdbc.sql("SELECT official_run_id FROM application WHERE id = ?")
        .params(applicationId)
        .query(Long.class)
        .single();
  }

  private long profileRows(long applicationId) {
    return jdbc.sql("SELECT COUNT(*) FROM candidate_profile WHERE application_id = ?")
        .params(applicationId)
        .query(Long.class)
        .single();
  }

  private List<Map<String, Object>> requestLog(long applicationId) {
    return jdbc
        .sql(
            "SELECT stage, request_id, outcome, input_hash FROM llm_request_log"
                + " WHERE application_id = ? ORDER BY id")
        .params(applicationId)
        .query()
        .listOfRows()
        .stream()
        .map(UC02_ScreenApplicationTest::upperKeys)
        .toList();
  }

  private List<String> requestIds(long applicationId, String stage) {
    return jdbc.sql(
            "SELECT request_id FROM llm_request_log WHERE application_id = ? AND stage = ?"
                + " ORDER BY id")
        .params(applicationId, stage)
        .query(String.class)
        .list();
  }

  private UiPages.RankingPage openRanking(long postingId) {
    page.navigate("/postings/" + postingId + "/ranking");
    UiPages.RankingPage ranking = new UiPages.RankingPage(page);
    ui(ranking.exportMarkdown()).isVisible();
    return ranking;
  }

  /**
   * {@code Explain APP-...} by its accessible name: the ranking row renders it as a link to the explanation page (the
   * navigation semantics), while 16.17.2 names a button; the label is the same.
   */
  private Locator explain(UiPages.RankingPage ranking, String displayId) {
    return ranking
        .row(displayId)
        .getByLabel("Explain " + displayId, new Locator.GetByLabelOptions().setExact(true));
  }

  private UiPages.ExplanationPage openExplanation(UiPages.RankingPage ranking, String displayId) {
    explain(ranking, displayId).click();
    UiPages.ExplanationPage view = new UiPages.ExplanationPage(page);
    ui(view.heading(displayId)).isVisible();
    return view;
  }

  private static Map<String, Object> upperKeys(Map<String, Object> row) {
    Map<String, Object> m = new java.util.LinkedHashMap<>();
    row.forEach((k, v) -> m.put(k.toUpperCase(java.util.Locale.ROOT), v));
    return m;
  }

  private static JsonNode stage(JsonNode explanation, String stage) {
    for (JsonNode s : explanation.path("stages"))
      if (stage.equals(s.path("stage").asString())) return s;
    throw new AssertionError("no stage " + stage + " in the explanation");
  }

  private static JsonNode record(JsonNode explanation, String stage) {
    return stage(explanation, stage).path("record");
  }

  private static JsonNode verdict(JsonNode explanation, String requirementId) {
    for (JsonNode v : explanation.path("evidence").path("verdicts"))
      if (requirementId.equals(v.path("requirementId").asString())) return v;
    throw new AssertionError("no verdict for " + requirementId);
  }

  private static JsonNode contribution(JsonNode score, String key) {
    for (JsonNode c : score.path("contributions"))
      if (key.equals(c.path("key").asString())) return c;
    throw new AssertionError("no contribution " + key);
  }

  private static JsonNode rankingRow(JsonNode ranking, long applicationId) {
    for (JsonNode row : ranking.path("rows"))
      if (row.path("applicationId").asLong() == applicationId) return row;
    throw new AssertionError("no ranking row for " + applicationId);
  }

  private static List<JsonNode> allLlmCalls(JsonNode explanation) {
    List<JsonNode> calls = new ArrayList<>();
    for (JsonNode s : explanation.path("stages"))
      s.path("record").path("llmCalls").forEach(calls::add);
    return calls;
  }

  /** Evidence quotes of the explanation: skills, experience, education, projects and verdicts. */
  private static List<String> evidenceQuotes(JsonNode explanation) {
    JsonNode evidence = explanation.path("evidence");
    List<String> quotes = new ArrayList<>();
    for (String list : List.of("skills", "experience", "education", "projects", "verdicts"))
      for (JsonNode item : evidence.path(list)) {
        String quote = item.path("evidence").asString("");
        if (!quote.isBlank()) quotes.add(quote);
      }
    return quotes;
  }

  /** The validated answer of the last (accepted) call of a list of LLM calls. */
  private static JsonNode lastResponse(JsonNode llmCalls) {
    return JSON.readTree(llmCalls.get(llmCalls.size() - 1).path("responseJson").asString());
  }

  /** 12.3.2 (F-9): round1(sum of weight x criterion / 10 x 100) over the default rubric 40/25/20/15. */
  private static double rubricTotal(JsonNode rubricAnswer) {
    double sum = 0;
    for (JsonNode c : rubricAnswer.path("criteria"))
      sum +=
          c.path("score").asInt()
              / 10.0
              * (DEFAULT_RUBRIC_WEIGHTS.get(c.path("criterion_id").asString()) / 100.0)
              * 100.0;
    return Scores.round1(sum);
  }

  private static List<String> keys(JsonNode contributions) {
    List<String> keys = new ArrayList<>();
    contributions.forEach(c -> keys.add(c.path("key").asString()));
    return keys;
  }

  private static List<String> names(JsonNode skills) {
    List<String> names = new ArrayList<>();
    skills.forEach(s -> names.add(s.path("name").asString()));
    return names;
  }

  private static List<String> strings(JsonNode array) {
    List<String> values = new ArrayList<>();
    array.forEach(v -> values.add(v.asString()));
    return values;
  }

  private static String oneDecimal(double value) {
    String text = String.format(java.util.Locale.ROOT, "%.1f", value);
    assertThat(text).matches(ONE_DECIMAL);
    return text;
  }

  private static org.assertj.core.data.Offset<Double> within() {
    return org.assertj.core.data.Offset.offset(1e-9);
  }

  private static LocatorAssertions ui(Locator locator) {
    return PlaywrightAssertions.assertThat(locator);
  }
}
