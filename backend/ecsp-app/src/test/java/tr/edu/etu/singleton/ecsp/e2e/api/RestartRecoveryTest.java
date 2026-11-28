package tr.edu.etu.singleton.ecsp.e2e.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.microsoft.playwright.Playwright;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.SimpleDriverDataSource;
import tools.jackson.databind.JsonNode;
import tr.edu.etu.singleton.ecsp.e2e.E2ETestBase;
import tr.edu.etu.singleton.ecsp.e2e.support.ClaudeStubs;
import tr.edu.etu.singleton.ecsp.e2e.support.EcspApi;
import tr.edu.etu.singleton.ecsp.e2e.support.ImportResponse;
import tr.edu.etu.singleton.ecsp.e2e.support.JobAwaiter;
import tr.edu.etu.singleton.ecsp.e2e.support.JobRef;
import tr.edu.etu.singleton.ecsp.e2e.support.Postings;
import tr.edu.etu.singleton.ecsp.e2e.support.Samples;
import tr.edu.etu.singleton.ecsp.e2e.support.StandaloneApp;
import tr.edu.etu.singleton.ecsp.e2e.support.TestNames;

/**
 * Restart policy of DEC-PAT-45 (18.5.9 E2E-67, AC-13-16, DB-AC-12, DB-AC-16): a job that a killed JVM leaves behind ends
 * {@code FAILED}, its application is retryable, and the paid LLM answers survive for the retry.
 */
class RestartRecoveryTest extends E2ETestBase {

  private static final String H2_NAME = "ecsp-restart";

  // ---- E2E-67 -------------------------------------------------------------------------------

  @Test
  @Timeout(180)
  void unfinishedJobIsFailedAndApplicationRetryable() {
    try (Playwright pw = Playwright.create()) {
      restartScenario(pw);
    }
  }

  private void restartScenario(Playwright playwright) {
    JdbcClient jdbc = restartJdbc();
    long postingId;
    List<Long> ids = new ArrayList<>();
    String jobId;

    // (1) app 1: three CVs (CV03 for the spec's CV02, which the current corpus sends to review),
    // stage 4 is slow, kill while the first item is in MATCHING
    ClaudeStubs.on(claude).onStage("requirement-matching").slow();
    try (StandaloneApp app1 = StandaloneApp.start(H2_NAME, claude.baseUrl(), Map.of())) {
      EcspApi a1 = app1.api(playwright);
      try {
        postingId = a1.createPosting(Postings.load("P01").withUniqueTitle(TestNames.unique()));
        ImportResponse imported =
            a1.upload(postingId, Samples.cv("CV01"), Samples.cv("CV03"), Samples.cv("CV05"));
        assertThat(imported.status()).as(imported.body().toString()).isEqualTo(200);
        for (JsonNode item : imported.body().path("items")) {
          assertThat(item.path("created").asBoolean()).as(item.toString()).isTrue();
          ids.add(item.path("applicationId").asLong());
        }
        JobRef job = a1.screen(postingId);
        assertThat(job.status()).as(job.body().toString()).isEqualTo(202);
        jobId = job.jobId();
        awaitMatching(a1, jobId);
        assertThat(a1.application(ids.get(0)).path("status").asString()).isEqualTo("SCREENING");
        app1.kill();
      } finally {
        a1.dispose();
      }
    }

    // (2) app 2 on the same database: recovery ran before the first request
    claude.resetAll();
    ClaudeStubs.installDefaultFake(claude);
    long first = ids.get(0);
    try (StandaloneApp app2 = StandaloneApp.start(H2_NAME, claude.baseUrl(), Map.of())) {
      EcspApi a2 = app2.api(playwright);
      try {
        JsonNode job = a2.job(jobId);
        assertThat(job.path("status").asString()).as(job.toString()).isEqualTo("FAILED");
        assertThat(job.path("skippedItems").asInt()).as(job.toString()).isEqualTo(3);
        assertThat(job.path("succeededItems").asInt()).isZero();
        assertThat(job.path("current").isNull()).as(job.toString()).isTrue();

        JsonNode interrupted = a2.application(first);
        assertThat(interrupted.path("status").asString()).isEqualTo("STAGE_FAILED");
        assertThat(strings(interrupted.path("allowedActions"))).containsExactly("RETRY", "EXPLAIN");
        assertThat(interrupted.path("failure").path("errorCode").asString())
            .isEqualTo("ERR-STAGE-FAILED");
        for (long untouched : ids.subList(1, 3))
          assertThat(a2.application(untouched).path("status").asString())
              .as("not yet run: untouched")
              .isEqualTo("ANONYMIZED");

        // DB-AC-16: nothing is left half-way
        assertThat(
                count(
                    jdbc,
                    "SELECT COUNT(*) FROM screening_job WHERE status IN ('QUEUED', 'RUNNING')"))
            .isZero();
        assertThat(count(jdbc, "SELECT COUNT(*) FROM screening_run WHERE finished_at IS NULL"))
            .isZero();
        assertThat(
                count(
                    jdbc,
                    "SELECT COUNT(*) FROM application WHERE status IN ('SCREENING', 'RECEIVED')"))
            .isZero();
        assertThat(
                jdbc.sql(
                        "SELECT outcome FROM screening_job_item WHERE job_id = CAST(? AS UUID)"
                            + " ORDER BY list_index")
                    .params(jobId)
                    .query(String.class)
                    .list())
            .containsExactly("SKIPPED", "SKIPPED", "SKIPPED");

        // DB-AC-12: the paid answer of stage 3 outlived the item's rolled-back unit B
        assertThat(
                count(
                    jdbc,
                    "SELECT COUNT(*) FROM llm_request_log WHERE application_id = "
                        + first
                        + " AND prompt_id = 'skill-extraction'"))
            .as("llm_request_log row of the interrupted SKILL_EXTRACTION call")
            .isGreaterThanOrEqualTo(1);
        assertThat(
                count(
                    jdbc,
                    "SELECT COUNT(*) FROM llm_response_cache WHERE prompt_id = 'skill-extraction'"))
            .as("cache row of that answer")
            .isGreaterThanOrEqualTo(1);

        // (3) the stub is gone: Retry succeeds and its stage 3 is served from the cache at no cost
        JobRef retry = a2.screen(postingId, first);
        assertThat(retry.status()).as(retry.body().toString()).isEqualTo(202);
        JsonNode retried = JobAwaiter.awaitTerminal(a2, retry.jobId());
        assertThat(retried.path("status").asString()).as(retried.toString()).isEqualTo("COMPLETED");
        assertThat(a2.application(first).path("status").asString()).isEqualTo("SCORED");
        assertThat(
                jdbc.sql(
                        "SELECT kind FROM screening_run WHERE application_id = ? ORDER BY"
                            + " run_number DESC")
                    .params(first)
                    .query(String.class)
                    .list()
                    .get(0))
            .isEqualTo("RETRY");
        JsonNode call = skillExtractionCall(a2.explanation(first));
        assertThat(call.path("servedFromCache").asBoolean()).as(call.toString()).isTrue();
        assertThat(call.path("costUsd").decimalValue().signum()).as(call.toString()).isZero();
      } finally {
        a2.dispose();
      }
    }
  }

  // ---- helpers ------------------------------------------------------------------------------

  /** Polls {@code GET /api/jobs/{id}} until the running item is in MATCHING (DEC-TEST-15 cadence, 60 s). */
  private static void awaitMatching(EcspApi api, String jobId) {
    long deadline = System.nanoTime() + 60_000_000_000L;
    JsonNode view = api.job(jobId);
    while (!"MATCHING".equals(view.path("current").path("stage").asString(""))) {
      if (System.nanoTime() > deadline)
        throw new AssertionError("item never reached MATCHING: " + view);
      try {
        Thread.sleep(100);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        throw new AssertionError("interrupted while waiting", e);
      }
      view = api.job(jobId);
    }
  }

  private static JsonNode skillExtractionCall(JsonNode explanation) {
    for (JsonNode s : explanation.path("stages"))
      if ("SKILL_EXTRACTION".equals(s.path("stage").asString()))
        return s.path("record").path("llmCalls").get(0);
    throw new AssertionError("no SKILL_EXTRACTION stage in " + explanation);
  }

  private static List<String> strings(JsonNode array) {
    List<String> out = new ArrayList<>();
    for (JsonNode n : array) out.add(n.asString());
    return out;
  }

  private static long count(JdbcClient jdbc, String sql) {
    return jdbc.sql(sql).query(Long.class).single();
  }

  /** The application's own credentials on the in-memory database that outlives both contexts (17.1.4). */
  private static JdbcClient restartJdbc() {
    SimpleDriverDataSource ds = new SimpleDriverDataSource();
    ds.setDriverClass(org.h2.Driver.class);
    ds.setUrl("jdbc:h2:mem:" + H2_NAME + ";DB_CLOSE_DELAY=-1");
    ds.setUsername("sa");
    ds.setPassword("");
    return JdbcClient.create(ds);
  }
}
