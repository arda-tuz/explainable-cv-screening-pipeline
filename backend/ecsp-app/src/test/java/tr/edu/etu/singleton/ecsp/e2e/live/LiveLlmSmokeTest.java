package tr.edu.etu.singleton.ecsp.e2e.live;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.client.EntityExchangeResult;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;
import tr.edu.etu.singleton.ecsp.kernel.JobStatus;

/**
 * L7 live smoke against the real Anthropic API (17.7.4, 18 L7, OQ-65 decided (b), R-20): two synthetic CVs (change request #198) through
 * six stages with profile {@code live-smoke}, run only with {@code -Plive-llm-smoke} on a developer machine with the
 * developer's own repository-root {@code .apikey} (DEC-SECRETS-APIKEY, C19, S-BLD-05). It is the contract check of the
 * strict WireMock fake against reality: provider {@code anthropic}, model {@code claude-haiku-5-5} (DEC-LLM-MODEL), a
 * provider request id on every LLM stage record, prompt-cache evidence in {@code llm_request_log} (DEC-LLM-EFFICIENCY
 * rule 2, DEC-GW-12, 11.0.1) and an application cost below 0.05 USD (NFR-08). Not an {@code E2ETestBase} subclass: no
 * fake Claude, no browser. The test never reads, prints or asserts the key value and never prints a request or
 * response payload.
 */
@Tag("live-llm")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("live-smoke")
@AutoConfigureRestTestClient
@Timeout(value = 300, unit = TimeUnit.SECONDS)
class LiveLlmSmokeTest {

  /** Same value as {@code ecsp.security.access-token} in application-live-smoke.yml (17.1.7). */
  private static final String TOKEN = "live-smoke-token-0123456789abcdef0123456789";

  /** The repository root; the Surefire working directory is {@code backend/ecsp-app}. */
  private static final Path REPO_ROOT = Path.of("../..");

  /** Same file as {@code ecsp.llm.api-key-file} in application-live-smoke.yml (DEC-SECRETS-APIKEY). */
  private static final Path API_KEY_FILE = REPO_ROOT.resolve(".apikey");

  private static final Path POSTING = REPO_ROOT.resolve("data/postings/P01.json");

  /**
   * Two CVs of P01 screened in one job (change request #198): the first application writes each stage's cached system
   * prefix, the second reads it (11.0.1 rule 3).
   */
  private static final List<Path> CVS =
      List.of(
          REPO_ROOT.resolve("data/samples/CV01.pdf"), REPO_ROOT.resolve("data/samples/CV12.docx"));

  private static final Duration POLL = Duration.ofSeconds(2);
  private static final Duration LIMIT = Duration.ofSeconds(180);

  private static final String PROVIDER = "anthropic";
  private static final String MODEL = "claude-haiku-5-5";

  /** The four LLM stages of the default strategy {@code LLM_RUBRIC} (11.0.1). */
  private static final List<String> LLM_STAGES =
      List.of("SKILL_EXTRACTION", "MATCHING", "SCORING", "JUSTIFICATION");

  /** Minimum cacheable prompt length of {@code claude-haiku-5-5} (DEC-LLM-EFFICIENCY rule 2). */
  private static final int MIN_CACHEABLE_TOKENS = 512;

  private static final BigDecimal MAX_COST_USD = new BigDecimal("0.05"); // NFR-08

  private static final JsonMapper JSON = JsonMapper.builder().build();

  @Autowired RestTestClient http;
  @Autowired JdbcClient jdbc;

  @Test
  void realApiScreensTwoCvsWithinContractAndBudget() throws IOException {
    // (1) the developer's own key file exists and is not empty; its value is never read
    if (!Files.isRegularFile(API_KEY_FILE) || Files.size(API_KEY_FILE) == 0)
      fail("the API key file .apikey is missing or empty");

    // (2) posting P01
    EntityExchangeResult<String> created =
        http.post()
            .uri("/api/postings")
            .headers(h -> h.setBearerAuth(TOKEN))
            .contentType(MediaType.APPLICATION_JSON)
            .body(Files.readString(POSTING))
            .exchange()
            .returnResult(String.class);
    long postingId = ok("POST /api/postings", created).path("id").asLong();

    // (3) CV01 and CV12 in one request, both anonymized; parts are named file-<n>, never the
    // original name (SUP-2)
    MultiValueMap<String, Object> parts = new LinkedMultiValueMap<>();
    for (int i = 0; i < CVS.size(); i++) {
      Path cv = CVS.get(i);
      boolean pdf = cv.toString().endsWith(".pdf");
      String name = "file-" + (i + 1) + (pdf ? ".pdf" : ".docx");
      HttpHeaders headers = new HttpHeaders();
      headers.setContentDisposition(
          ContentDisposition.formData().name("files").filename(name).build());
      headers.setContentType(
          pdf
              ? MediaType.APPLICATION_PDF
              : MediaType.parseMediaType(
                  "application/vnd.openxmlformats-officedocument.wordprocessingml.document"));
      parts.add("files", new HttpEntity<>(new ByteArrayResource(Files.readAllBytes(cv)), headers));
    }
    EntityExchangeResult<String> imported =
        http.post()
            .uri("/api/postings/{id}/applications", postingId)
            .headers(h -> h.setBearerAuth(TOKEN))
            .contentType(MediaType.MULTIPART_FORM_DATA)
            .body(parts)
            .exchange()
            .returnResult(String.class);
    JsonNode items = ok("POST /api/postings/{id}/applications", imported).path("items");
    assertThat(items).hasSize(CVS.size());
    List<Long> applicationIds = new ArrayList<>();
    for (JsonNode item : items) {
      assertThat(item.path("created").asBoolean())
          .as("import created, errorCode %s", item.path("errorCode").asString(""))
          .isTrue();
      long id = item.path("applicationId").asLong();
      JsonNode view = get("/api/applications/" + id);
      assertThat(item.path("status").asString())
          .as("application %d: %s %s", id, view.path("reviewReasons"), view.path("reviewDetails"))
          .isEqualTo("ANONYMIZED");
      applicationIds.add(id);
    }

    // (4) one screening job for both applications
    ObjectNode screening = JSON.createObjectNode();
    applicationIds.forEach(screening.putArray("applicationIds")::add);
    EntityExchangeResult<String> started =
        http.post()
            .uri("/api/postings/{id}/screenings", postingId)
            .headers(h -> h.setBearerAuth(TOKEN))
            .contentType(MediaType.APPLICATION_JSON)
            .body(screening.toString())
            .exchange()
            .returnResult(String.class);
    assertThat(started.getStatus().value()).as("POST /api/postings/{id}/screenings").isEqualTo(202);
    String jobId = parse(started.getResponseBody()).path("jobId").asString();
    assertThat(jobId).isNotBlank();

    // (5) poll every 2 s for at most 180 s until a terminal JobStatus
    JsonNode job = awaitTerminal(jobId);
    assertThat(job.path("status").asString())
        .as("job %s: %s failed item(s)", jobId, job.path("failedItems").asInt())
        .isEqualTo("COMPLETED");

    // (6) both applications SCORED, each with six records from the real provider and model, each
    // below 0.05 USD (NFR-08)
    for (long applicationId : applicationIds) {
      JsonNode application = get("/api/applications/" + applicationId);
      assertThat(application.path("status").asString()).isEqualTo("SCORED");

      // six stage records; the four LLM records were answered by the real provider and model
      JsonNode explanation = get("/api/applications/" + applicationId + "/explanation");
      JsonNode stages = explanation.path("stages");
      assertThat(stages).hasSize(6);
      for (JsonNode s : stages) {
        String stage = s.path("stage").asString();
        JsonNode record = s.path("record");
        assertThat(record.isObject()).as("record of " + stage).isTrue();
        assertThat(record.path("status").asString())
            .as("status of " + stage)
            .isEqualTo("COMPLETED");
        if (!LLM_STAGES.contains(stage)) continue;
        JsonNode calls = record.path("llmCalls");
        assertThat(calls).as("LLM calls of " + stage).isNotEmpty();
        for (JsonNode call : calls) {
          assertThat(call.path("provider").asString())
              .as("provider of " + stage)
              .isEqualTo(PROVIDER);
          assertThat(call.path("model").asString()).as("model of " + stage).isEqualTo(MODEL);
          assertThat(call.path("providerRequestId").asString(""))
              .as("providerRequestId of " + stage)
              .isNotBlank();
        }
      }

      BigDecimal cost = explanation.path("totals").path("costUsd").decimalValue();
      assertThat(cost).as("cost of application %d (USD)", applicationId).isLessThan(MAX_COST_USD);
    }

    // prompt-cache evidence in llm_request_log (DEC-LLM-EFFICIENCY rule 2, 11.0.1 rule 3)
    List<String> notCacheable = new ArrayList<>();
    for (String stage : LLM_STAGES) {
      List<Map<String, Object>> rows = requestLog(postingId, stage);
      assertThat(rows).as("llm_request_log rows of " + stage).isNotEmpty();
      for (int i = 0; i < rows.size(); i++) {
        Map<String, Object> row = rows.get(i);
        String what = stage + " row " + (i + 1);
        assertThat(row.get("provider")).as("provider of " + what).isEqualTo(PROVIDER);
        assertThat(row.get("model")).as("model of " + what).isEqualTo(MODEL);
        int prefixTokens = tokens(((Number) row.get("prefix_chars")).intValue());
        int cacheRead = ((Number) row.get("cache_read_tokens")).intValue();
        int cacheWrite = ((Number) row.get("cache_write_tokens")).intValue();
        if (prefixTokens < MIN_CACHEABLE_TOKENS) {
          if (i == 0) notCacheable.add(stage);
          continue;
        }
        if (i == 0)
          // the first application writes the stage's prefix, or reads it while an earlier run's
          // prefix is still within its five-minute lifetime
          assertThat(cacheRead + cacheWrite)
              .as("cache read or write tokens of " + what)
              .isPositive();
        else // the second application reads it (11.0.1 rule 3)
        assertThat(cacheRead).as("cache_read_tokens of " + what).isPositive();
      }
    }
    if (!notCacheable.isEmpty())
      System.out.println(
          "LiveLlmSmokeTest: system prefix below "
              + MIN_CACHEABLE_TOKENS
              + " tokens, not cacheable: "
              + notCacheable);
  }

  // ---- helpers ------------------------------------------------------------------------------

  private JsonNode awaitTerminal(String jobId) {
    long deadline = System.nanoTime() + LIMIT.toNanos();
    JsonNode job = get("/api/jobs/" + jobId);
    while (!JobStatus.valueOf(job.path("status").asString()).finished()) {
      if (System.nanoTime() > deadline)
        fail(
            "job %s not terminal after %s: status %s, %s of %s items completed",
            jobId,
            LIMIT,
            job.path("status").asString(),
            job.path("completedItems").asInt(),
            job.path("totalItems").asInt());
      try {
        Thread.sleep(POLL.toMillis());
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        throw new AssertionError("interrupted while waiting for job " + jobId, e);
      }
      job = get("/api/jobs/" + jobId);
    }
    return job;
  }

  private JsonNode get(String path) {
    EntityExchangeResult<String> result =
        http.get()
            .uri(path)
            .headers(h -> h.setBearerAuth(TOKEN))
            .exchange()
            .returnResult(String.class);
    return ok("GET " + path, result);
  }

  /** The successful rows of one stage for every application of the posting, in insertion order. */
  private List<Map<String, Object>> requestLog(long postingId, String stage) {
    return jdbc
        .sql(
            "SELECT provider, model, cache_read_tokens, cache_write_tokens,"
                + " CHAR_LENGTH(system_text) AS prefix_chars FROM llm_request_log"
                + " WHERE stage = ? AND outcome = 'OK'"
                + " AND application_id IN (SELECT id FROM application WHERE posting_id = ?)"
                + " ORDER BY id")
        .params(stage, postingId)
        .query()
        .listOfRows()
        .stream()
        .map(LiveLlmSmokeTest::lowerKeys)
        .toList();
  }

  /** Same 4-characters-per-token estimate as the fake and {@code ClaudeRequestShapeTest} (10.9.2). */
  private static int tokens(int chars) {
    return (int) Math.ceil(chars / 4.0);
  }

  private static Map<String, Object> lowerKeys(Map<String, Object> row) {
    Map<String, Object> out = new HashMap<>();
    row.forEach((k, v) -> out.put(k.toLowerCase(Locale.ROOT), v));
    return out;
  }

  /** The parsed body of a 2xx answer; otherwise fails with the status and error code only (no payload). */
  private static JsonNode ok(String what, EntityExchangeResult<String> result) {
    int status = result.getStatus().value();
    JsonNode body = parse(result.getResponseBody());
    if (status / 100 != 2)
      fail("%s answered %d (errorCode %s)", what, status, body.path("errorCode").asString("-"));
    return body;
  }

  private static JsonNode parse(String body) {
    return body == null || body.isBlank() ? JSON.createObjectNode() : JSON.readTree(body);
  }
}
