package tr.edu.etu.singleton.ecsp.e2e.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.microsoft.playwright.Playwright;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.SimpleDriverDataSource;
import tools.jackson.databind.JsonNode;
import tr.edu.etu.singleton.ecsp.e2e.E2ETestBase;
import tr.edu.etu.singleton.ecsp.e2e.support.ClaudeStubs;
import tr.edu.etu.singleton.ecsp.e2e.support.EcspApi;
import tr.edu.etu.singleton.ecsp.e2e.support.ImportResponse;
import tr.edu.etu.singleton.ecsp.e2e.support.JobAwaiter;
import tr.edu.etu.singleton.ecsp.e2e.support.JobRef;
import tr.edu.etu.singleton.ecsp.e2e.support.Journal;
import tr.edu.etu.singleton.ecsp.e2e.support.Postings;
import tr.edu.etu.singleton.ecsp.e2e.support.Samples;
import tr.edu.etu.singleton.ecsp.e2e.support.StandaloneApp;
import tr.edu.etu.singleton.ecsp.e2e.support.TestNames;

/**
 * LLM failure policy at API level (18.5.3): every row of the provider-outcome table of 10.6.5, the budget guard below
 * the cache, the duplicate queued item and the provider spend limit (AC-GW-03..08, AC-13-08, AC-13-09, COST-AC-01).
 */
@Disabled("#48: pending S4 integration")
class LlmFailurePolicyTest extends E2ETestBase {

  private static final String SKILLS = "skill-extraction";
  private static final String BUDGET_DB = "ecsp-budget";

  /** The StandaloneApp database of E2E-32; the application's own credentials (17.1.4). */
  private static final JdbcClient BUDGET_JDBC = budgetJdbc();

  @Autowired JdbcClient jdbc;

  @TempDir Path tmp;

  /** One row of the E2E-31 case table: recipe, requests for the stage, final status, error code, log outcome. */
  record Case(
      String recipe,
      Consumer<ClaudeStubs> stub,
      int requests,
      String status,
      String errorCode,
      String logOutcome) {
    @Override
    public String toString() {
      return recipe;
    }
  }

  static Stream<Arguments> providerOutcomes() {
    List<Case> cases = new ArrayList<>();
    String unavailable = "ERR-LLM-UNAVAILABLE";
    cases.add(new Case("slow()", ClaudeStubs::slow, 3, "LLM_UNAVAILABLE", unavailable, null));
    cases.add(
        new Case("rateLimited(0)", s -> s.rateLimited(0), 3, "LLM_UNAVAILABLE", unavailable, null));
    cases.add(
        new Case("rateLimited(1)", s -> s.rateLimited(1), 1, "LLM_UNAVAILABLE", unavailable, null));
    cases.add(
        new Case(
            "rateLimitedNoHint()",
            ClaudeStubs::rateLimitedNoHint,
            3,
            "LLM_UNAVAILABLE",
            unavailable,
            null));
    for (int status : new int[] {408, 409, 500, 502, 503, 504})
      cases.add(
          new Case(
              "serverError(" + status + ")",
              s -> s.serverError(status),
              3,
              "LLM_UNAVAILABLE",
              unavailable,
              "ERR-LLM-HTTP-" + status));
    cases.add(
        new Case(
            "overloaded()",
            ClaudeStubs::overloaded,
            3,
            "LLM_UNAVAILABLE",
            unavailable,
            "ERR-LLM-HTTP-529"));
    cases.add(
        new Case("reset()", ClaudeStubs::reset, 3, "LLM_UNAVAILABLE", unavailable, "ERR-LLM-IO"));
    cases.add(
        new Case(
            "malformedEnvelope()",
            ClaudeStubs::malformedEnvelope,
            3,
            "LLM_UNAVAILABLE",
            unavailable,
            null));
    cases.add(
        new Case("flaky(2, overloaded())", s -> s.flaky(2).overloaded(), 3, "SCORED", null, null));
    for (var row :
        List.<Map.Entry<String, Consumer<ClaudeStubs>>>of(
            Map.entry("unauthorized()", ClaudeStubs::unauthorized),
            Map.entry("forbidden()", ClaudeStubs::forbidden),
            Map.entry("notFound()", ClaudeStubs::notFound),
            Map.entry("payloadTooLarge()", ClaudeStubs::payloadTooLarge),
            Map.entry("badRequest()", ClaudeStubs::badRequest)))
      cases.add(new Case(row.getKey(), row.getValue(), 1, "LLM_UNAVAILABLE", unavailable, null));
    for (var row :
        List.<Map.Entry<String, Consumer<ClaudeStubs>>>of(
            Map.entry("spendLimit()", ClaudeStubs::spendLimit),
            Map.entry("quota()", ClaudeStubs::quota),
            Map.entry("usageLimit()", ClaudeStubs::usageLimit),
            Map.entry("creditBalance()", ClaudeStubs::creditBalance),
            Map.entry("billing()", ClaudeStubs::billing)))
      cases.add(
          new Case(
              row.getKey(),
              row.getValue(),
              1,
              "LLM_UNAVAILABLE",
              "ERR-LLM-BUDGET-EXHAUSTED",
              null));
    cases.add(
        new Case(
            "refusal()", ClaudeStubs::refusal, 1, "LLM_INVALID_OUTPUT", "ERR-LLM-REFUSED", null));
    return cases.stream().map(Arguments::of);
  }

  // ---- E2E-31 -------------------------------------------------------------------------------

  @ParameterizedTest(name = "{0}")
  @MethodSource("providerOutcomes")
  void classifiesProviderOutcome(Case c) {
    c.stub().accept(ClaudeStubs.on(claude).onStage(SKILLS));
    long postingId = newPosting("P01");
    long id = importAll(api, postingId, Samples.cv("CV01")).get(0);
    awaitJob(api, api.screen(postingId, id));

    assertThat(Journal.count(claude, SKILLS)).as("requests for stage 3").isEqualTo(c.requests());
    JsonNode application = api.application(id);
    assertThat(application.path("status").asString()).isEqualTo(c.status());
    JsonNode record = stageRecord(api.explanation(id), "SKILL_EXTRACTION");
    if (c.errorCode() == null) {
      assertThat(record.path("llmCalls").get(0).path("attempts").asInt()).isEqualTo(3);
      return;
    }
    assertThat(application.path("failure").path("errorCode").asString()).isEqualTo(c.errorCode());
    if (c.recipe().equals("rateLimited(1)")) // gave up without waiting (DEC-PAT-27)
    assertThat(record.path("durationMs").asLong()).isLessThan(1_000);
    if (c.logOutcome() != null)
      assertThat(logOutcomes(id)).hasSize(c.requests()).containsOnly(c.logOutcome());
    // fail-stop: no later stage requested, no profile
    assertThat(Journal.calls(claude))
        .allSatisfy(call -> assertThat(call.promptId()).isEqualTo(SKILLS));
    assertThat(
            jdbc.sql("SELECT COUNT(*) FROM candidate_profile WHERE application_id = ?")
                .params(id)
                .query(Long.class)
                .single())
        .isZero();
  }

  // ---- E2E-32 -------------------------------------------------------------------------------

  @Test
  void budgetExhaustedAbortsRemainingItems() {
    try (Playwright pw = Playwright.create()) {
      long postingId;
      // (1) budget 50: screen CV01 into a new posting
      try (StandaloneApp app =
          StandaloneApp.start(
              BUDGET_DB, claude.baseUrl(), Map.of("ecsp.llm.budget.max-usd-total", "50"))) {
        EcspApi a = app.api(pw);
        try {
          postingId = a.createPosting(Postings.load("P01").withUniqueTitle(TestNames.unique()));
          long first = importAll(a, postingId, Samples.cv("CV01")).get(0);
          awaitJob(a, a.screen(postingId, first));
          assertThat(a.application(first).path("status").asString()).isEqualTo("SCORED");
        } finally {
          a.dispose();
        }
      }

      // (2) budget 0 on the same database: the cached re-run of CV01 still succeeds
      try (StandaloneApp app =
          StandaloneApp.start(
              BUDGET_DB, claude.baseUrl(), Map.of("ecsp.llm.budget.max-usd-total", "0"))) {
        EcspApi a = app.api(pw);
        try {
          List<Long> ids =
              importAll(
                  a,
                  postingId,
                  Samples.byteVariant(Samples.cv("CV01"), tmp),
                  Samples.cv("CV02"),
                  Samples.cv("CV05"));
          long a2 = ids.get(0), cv02 = ids.get(1), cv05 = ids.get(2);
          int requests = Journal.calls(claude).size();
          awaitJob(a, a.screen(postingId, a2));
          assertThat(a.application(a2).path("status").asString()).isEqualTo("SCORED");
          assertThat(Journal.calls(claude)).hasSize(requests);

          // (3) the uncached items: the first fails on the budget, the second is skipped
          JsonNode job = awaitJob(a, a.screen(postingId, cv02, cv05));
          assertThat(job.path("failedItems").asInt()).as(job.toString()).isEqualTo(1);
          assertThat(job.path("skippedItems").asInt()).as(job.toString()).isEqualTo(1);
          JsonNode failed = a.application(cv02);
          assertThat(failed.path("status").asString()).isEqualTo("LLM_UNAVAILABLE");
          assertThat(failed.path("failure").path("errorCode").asString())
              .isEqualTo("ERR-LLM-BUDGET-EXHAUSTED");
          assertThat(a.application(cv05).path("status").asString()).isEqualTo("ANONYMIZED");
          assertThat(itemErrorCodes(BUDGET_JDBC, job.path("jobId").asString()))
              .containsExactly("ERR-LLM-BUDGET-EXHAUSTED", "ERR-LLM-BUDGET-EXHAUSTED");
          assertThat(Journal.calls(claude)).hasSize(requests);
          JsonNode info = a.systemInfo();
          assertThat(info.path("totalCostUsd").decimalValue())
              .isGreaterThanOrEqualTo(info.path("budgetLimitUsd").decimalValue());
        } finally {
          a.dispose();
        }
      }
    }
  }

  // ---- E2E-33 -------------------------------------------------------------------------------

  @Test
  void duplicateQueuedItemIsSkipped() {
    ClaudeStubs.delayAllBy(claude, 700);
    long postingId = newPosting("P01");
    List<Long> ids = importAll(api, postingId, Samples.cv("CV05"), Samples.cv("CV01"));
    long w = ids.get(0), x = ids.get(1);

    JobRef blocker = api.screen(postingId, w);
    assertThat(blocker.status()).isEqualTo(202);
    JobRef jobA = api.screen(postingId, x);
    JobRef jobB = api.screen(postingId, x);
    assertThat(jobA.status()).as("A accepted, X is ANONYMIZED at submit").isEqualTo(202);
    assertThat(jobB.status()).as("B accepted, X is ANONYMIZED at submit").isEqualTo(202);

    JobAwaiter.awaitTerminal(api, blocker.jobId());
    JsonNode a = JobAwaiter.awaitTerminal(api, jobA.jobId());
    JsonNode b = JobAwaiter.awaitTerminal(api, jobB.jobId());
    assertThat(a.path("succeededItems").asInt()).as(a.toString()).isEqualTo(1);
    assertThat(api.application(x).path("status").asString()).isEqualTo("SCORED");
    assertThat(b.path("status").asString()).as(b.toString()).isEqualTo("COMPLETED");
    assertThat(b.path("skippedItems").asInt()).as(b.toString()).isEqualTo(1);
    assertThat(itemErrorCodes(jdbc, jobB.jobId())).containsExactly("ERR-NOT-SCREENABLE");
    assertThat(
            jdbc.sql(
                    "SELECT COUNT(*) FROM screening_run WHERE application_id = ? AND kind ="
                        + " 'INITIAL'")
                .params(x)
                .query(Long.class)
                .single())
        .isEqualTo(1);
  }

  // ---- E2E-34 -------------------------------------------------------------------------------

  @Test
  void providerSpendLimitAbortsJob() {
    ClaudeStubs.on(claude).spendLimit();
    long postingId = newPosting("P01");
    List<Long> ids =
        importAll(api, postingId, Samples.cv("CV01"), Samples.cv("CV02"), Samples.cv("CV05"));
    JsonNode job = awaitJob(api, api.screen(postingId, ids.get(0), ids.get(1), ids.get(2)));

    assertThat(job.path("status").asString())
        .as(job.toString())
        .isEqualTo("COMPLETED_WITH_FAILURES");
    assertThat(job.path("failedItems").asInt()).as(job.toString()).isEqualTo(1);
    assertThat(job.path("skippedItems").asInt()).as(job.toString()).isEqualTo(2);
    assertThat(Journal.calls(claude)).hasSize(1);
    JsonNode first = api.application(ids.get(0));
    assertThat(first.path("status").asString()).isEqualTo("LLM_UNAVAILABLE");
    assertThat(first.path("failure").path("errorCode").asString())
        .isEqualTo("ERR-LLM-BUDGET-EXHAUSTED");
    for (long skipped : ids.subList(1, 3))
      assertThat(api.application(skipped).path("status").asString()).isEqualTo("ANONYMIZED");
    assertThat(itemErrorCodes(jdbc, job.path("jobId").asString()))
        .containsExactly(
            "ERR-LLM-BUDGET-EXHAUSTED", "ERR-LLM-BUDGET-EXHAUSTED", "ERR-LLM-BUDGET-EXHAUSTED");
  }

  // ---- helpers ------------------------------------------------------------------------------

  private static List<Long> importAll(EcspApi a, long postingId, Path... files) {
    ImportResponse response = a.upload(postingId, files);
    assertThat(response.status()).isEqualTo(200);
    List<Long> ids = new ArrayList<>();
    for (JsonNode item : response.body().path("items")) {
      assertThat(item.path("created").asBoolean()).as(item.toString()).isTrue();
      ids.add(item.path("applicationId").asLong());
    }
    return ids;
  }

  private static JsonNode awaitJob(EcspApi a, JobRef ref) {
    assertThat(ref.status()).as(ref.body().toString()).isEqualTo(202);
    return JobAwaiter.awaitTerminal(a, ref.jobId());
  }

  private List<String> logOutcomes(long applicationId) {
    return jdbc.sql("SELECT outcome FROM llm_request_log WHERE application_id = ? ORDER BY id")
        .params(applicationId)
        .query(String.class)
        .list();
  }

  /** Error codes of the job's items in submission order (FAILED and SKIPPED items carry one). */
  private static List<String> itemErrorCodes(JdbcClient client, String jobId) {
    return client
        .sql(
            "SELECT error_code FROM screening_job_item WHERE job_id = CAST(? AS UUID)"
                + " AND error_code IS NOT NULL ORDER BY list_index")
        .params(jobId)
        .query(String.class)
        .list();
  }

  private static JdbcClient budgetJdbc() {
    SimpleDriverDataSource ds = new SimpleDriverDataSource();
    ds.setDriverClass(org.h2.Driver.class);
    ds.setUrl("jdbc:h2:mem:" + BUDGET_DB + ";DB_CLOSE_DELAY=-1");
    ds.setUsername("sa");
    ds.setPassword("");
    return JdbcClient.create(ds);
  }

  private static JsonNode stageRecord(JsonNode explanation, String stage) {
    for (JsonNode s : explanation.path("stages"))
      if (stage.equals(s.path("stage").asString())) return s.path("record");
    throw new AssertionError("no stage " + stage + " in the explanation");
  }
}
