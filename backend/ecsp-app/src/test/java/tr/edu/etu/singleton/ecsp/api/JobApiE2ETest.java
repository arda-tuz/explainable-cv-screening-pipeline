package tr.edu.etu.singleton.ecsp.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.microsoft.playwright.APIResponse;
import com.microsoft.playwright.options.RequestOptions;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tr.edu.etu.singleton.ecsp.e2e.E2ETestBase;
import tr.edu.etu.singleton.ecsp.e2e.support.ClaudeStubs;
import tr.edu.etu.singleton.ecsp.e2e.support.ImportResponse;
import tr.edu.etu.singleton.ecsp.e2e.support.JobAwaiter;
import tr.edu.etu.singleton.ecsp.e2e.support.JobRef;
import tr.edu.etu.singleton.ecsp.e2e.support.Samples;

/** Section 15 wire contract of the job endpoints (15.12 AC-15-07, 18.5.7 E2E-79): submission, polling and refusals. */
class JobApiE2ETest extends E2ETestBase {

  private static final JsonMapper MAPPER = JsonMapper.builder().build();
  private static final long POLL_LIMIT_NANOS = 60_000_000_000L;

  // ---- E2E-79 -------------------------------------------------------------------------------

  @Test
  void jobPollingContract() throws InterruptedException {
    ClaudeStubs.delayAllBy(
        claude, 300); // the job stays RUNNING long enough to be polled (DEC-TEST-06)
    long postingId = newPosting("P01");
    List<Long> ids = importAll(postingId, Samples.cv("CV01"), Samples.cv("CV03"));

    // POST -> 202 with Location; GET on it returns the same job
    APIResponse accepted = post("/api/postings/" + postingId + "/screenings", "{}");
    assertThat(accepted.status()).as(accepted.text()).isEqualTo(202);
    String jobId = json(accepted).path("jobId").asString();
    assertThat(jobId).isNotBlank();
    assertThat(accepted.headers().get("location")).endsWith("/api/jobs/" + jobId);
    APIResponse located = get(accepted.headers().get("location"));
    assertThat(located.status()).isEqualTo(200);
    assertThat(json(located).path("jobId").asString()).isEqualTo(jobId);

    // polling: completedItems never decreases and is the sum of the three outcomes; current only
    // while RUNNING
    List<JsonNode> views = new ArrayList<>();
    long deadline = System.nanoTime() + POLL_LIMIT_NANOS;
    JsonNode view = api.job(jobId);
    views.add(view);
    while (!isTerminal(view)) {
      assertThat(System.nanoTime()).as("job terminal within 60 s: " + view).isLessThan(deadline);
      Thread.sleep(50);
      view = api.job(jobId);
      views.add(view);
    }
    int previous = 0;
    for (JsonNode v : views) {
      int completed = v.path("completedItems").asInt();
      assertThat(v.path("jobId").asString()).isEqualTo(jobId);
      assertThat(v.path("totalItems").asInt()).as(v.toString()).isEqualTo(2);
      assertThat(completed).as("non-decreasing: " + v).isGreaterThanOrEqualTo(previous);
      assertThat(completed)
          .as("completed = succeeded + failed + skipped: " + v)
          .isEqualTo(
              v.path("succeededItems").asInt()
                  + v.path("failedItems").asInt()
                  + v.path("skippedItems").asInt());
      if (!v.path("current").isNull())
        assertThat(v.path("status").asString())
            .as("current only while RUNNING: " + v)
            .isEqualTo("RUNNING");
      previous = completed;
    }
    assertThat(view.path("status").asString()).as(view.toString()).isEqualTo("COMPLETED");
    assertThat(view.path("completedItems").asInt()).isEqualTo(2);
    assertThat(view.path("succeededItems").asInt()).isEqualTo(2);
    assertThat(view.path("progressPercent").asInt()).isEqualTo(100);
    assertThat(view.path("current").isNull()).as("no current item once terminal").isTrue();
    for (long id : ids)
      assertThat(api.application(id).path("status").asString()).isEqualTo("SCORED");

    // nothing pending any more: both forms of an empty submission are refused and create no job row
    long jobRows = db.count("screening_job");
    APIResponse nothing = post("/api/postings/" + postingId + "/screenings", "{}");
    assertProblem(nothing, 409, "ERR-NOTHING-TO-QUEUE");
    APIResponse emptyList =
        post("/api/postings/" + postingId + "/screenings", "{\"applicationIds\":[]}");
    assertProblem(emptyList, 409, "ERR-NOTHING-TO-QUEUE");
    assertThat(db.count("screening_job"))
        .as("no new screening_job row (DEC-APP-04)")
        .isEqualTo(jobRows);

    // Retry (AT-07): an explicit id of an LLM_UNAVAILABLE application queues exactly one item
    claude.resetAll();
    ClaudeStubs.installDefaultFake(claude);
    ClaudeStubs.on(claude).onStage("skill-extraction").unauthorized();
    long failing = importAll(postingId, Samples.cv("CV05")).get(0);
    JsonNode failedJob = awaitJob(api.screen(postingId, failing));
    assertThat(failedJob.path("failedItems").asInt()).as(failedJob.toString()).isEqualTo(1);
    assertThat(api.application(failing).path("status").asString()).isEqualTo("LLM_UNAVAILABLE");

    claude.resetAll();
    ClaudeStubs.installDefaultFake(claude);
    JobRef retry = api.screen(postingId, failing);
    assertThat(retry.status()).as(retry.body().toString()).isEqualTo(202);
    assertThat(retry.body().path("totalItems").asInt()).as(retry.body().toString()).isEqualTo(1);
    JsonNode retried = JobAwaiter.awaitTerminal(api, retry.jobId());
    assertThat(retried.path("totalItems").asInt()).isEqualTo(1);
    assertThat(retried.path("succeededItems").asInt()).as(retried.toString()).isEqualTo(1);
    assertThat(api.application(failing).path("status").asString()).isEqualTo("SCORED");
  }

  // ---- helpers ------------------------------------------------------------------------------

  private static boolean isTerminal(JsonNode job) {
    return List.of("COMPLETED", "COMPLETED_WITH_FAILURES", "FAILED")
        .contains(job.path("status").asString(""));
  }

  private List<Long> importAll(long postingId, java.nio.file.Path... files) {
    ImportResponse response = api.upload(postingId, files);
    assertThat(response.status()).as(response.body().toString()).isEqualTo(200);
    List<Long> ids = new ArrayList<>();
    for (JsonNode item : response.body().path("items")) {
      assertThat(item.path("created").asBoolean()).as(item.toString()).isTrue();
      ids.add(item.path("applicationId").asLong());
    }
    return ids;
  }

  private JsonNode awaitJob(JobRef ref) {
    assertThat(ref.status()).as(ref.body().toString()).isEqualTo(202);
    return JobAwaiter.awaitTerminal(api, ref.jobId());
  }

  private static void assertProblem(APIResponse r, int status, String errorCode) {
    assertThat(r.status()).as(r.text()).isEqualTo(status);
    assertThat(r.headers().get("content-type")).startsWith("application/problem+json");
    assertThat(json(r).path("errorCode").asString()).isEqualTo(errorCode);
  }

  private APIResponse get(String pathOrUrl) {
    return page.request()
        .get(pathOrUrl, RequestOptions.create().setHeader("Authorization", "Bearer " + TOKEN));
  }

  private APIResponse post(String path, String body) {
    return page.request()
        .post(
            path,
            RequestOptions.create()
                .setHeader("Authorization", "Bearer " + TOKEN)
                .setHeader("Content-Type", "application/json")
                .setData(body));
  }

  private static JsonNode json(APIResponse r) {
    return MAPPER.readTree(r.text());
  }
}
