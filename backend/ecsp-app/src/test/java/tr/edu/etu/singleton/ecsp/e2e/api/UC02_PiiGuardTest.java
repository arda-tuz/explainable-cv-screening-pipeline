package tr.edu.etu.singleton.ecsp.e2e.api;

import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.stubbing.Scenario;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;
import tr.edu.etu.singleton.ecsp.e2e.E2ETestBase;
import tr.edu.etu.singleton.ecsp.e2e.support.ClaudeStubs;
import tr.edu.etu.singleton.ecsp.e2e.support.ImportResponse;
import tr.edu.etu.singleton.ecsp.e2e.support.JobAwaiter;
import tr.edu.etu.singleton.ecsp.e2e.support.JobRef;
import tr.edu.etu.singleton.ecsp.e2e.support.Journal;
import tr.edu.etu.singleton.ecsp.e2e.support.Postings;
import tr.edu.etu.singleton.ecsp.e2e.support.Samples;
import tr.edu.etu.singleton.ecsp.e2e.support.TestNames;

/**
 * The egress PII guard of UC-02 2c (18.5.2, E2E-75): a removed name variant in an LLM-derived value is blocked before
 * the cache and the provider; trusted posting text is never scanned (AC-ANON-08, AC-GW-09, AC-STG-13, PAT-21).
 */
class UC02_PiiGuardTest extends E2ETestBase {

  private static final String MATCHING = "requirement-matching";
  private static final String HR_EMAIL = "hr@company.com";
  private static final String MODEL = "claude-haiku-5-5";
  private static final JsonMapper JSON = JsonMapper.builder().build();

  @Autowired JdbcClient jdbc;

  // ---- E2E-75 (a) ---------------------------------------------------------------------------

  @Test
  void removedNameVariantIsBlocked() {
    String lastName = Samples.manifestEntry("CV01").path("pii").path("nameParts").get(1).asString();
    stubStage3Once(fakeAnswerForCv01WithExperienceSummary("Maintained services with " + lastName));
    long postingId = newPosting("P01");
    long id = importAll(postingId, Samples.cv("CV01")).get(0);
    long cacheRows = db.count("llm_response_cache");
    awaitJob(api.screen(postingId, id));

    JsonNode application = api.application(id);
    assertThat(application.path("status").asString())
        .as(
            "stage-3 experience of the stored answer: %s",
            jdbc.sql(
                    "SELECT response_json FROM llm_request_log WHERE application_id = ? AND stage ="
                        + " 'SKILL_EXTRACTION'")
                .params(id)
                .query(String.class)
                .list())
        .isEqualTo("NEEDS_REVIEW");
    assertThat(strings(application.path("reviewReasons"))).contains("PII_BLOCKED_BY_GUARD");
    assertThat(application.path("failure").path("stage").asString()).isEqualTo("MATCHING");
    assertThat(application.path("failure").path("errorCode").asString())
        .isEqualTo("ERR-PII-BLOCKED");
    // blocked before the cache lookup and before any HTTP call
    assertThat(Journal.count(claude, MATCHING)).isZero();
    assertThat(db.count("llm_response_cache")).isEqualTo(cacheRows + 1); // the stage-3 answer only
    assertThat(
            jdbc.sql("SELECT COUNT(*) FROM llm_response_cache WHERE prompt_id = ?")
                .params(MATCHING)
                .query(Long.class)
                .single())
        .isZero();
  }

  // ---- E2E-75 (b) ---------------------------------------------------------------------------

  @Test
  void postingEmailIsNeverBlocked() {
    var p01 = Postings.load("P01");
    String r1 = p01.requirements().get(0).text();
    long postingId =
        api.createPosting(
            p01.withUniqueTitle(TestNames.unique())
                .withRequirementText("R1", r1 + " Contact " + HR_EMAIL + " or +44 20 7946 0000"));
    long id = importAll(postingId, Samples.cv("CV05")).get(0);
    awaitJob(api.screen(postingId, id));

    JsonNode application = api.application(id);
    assertThat(application.path("status").asString()).isEqualTo("SCORED");
    assertThat(strings(application.path("reviewReasons"))).doesNotContain("PII_BLOCKED_BY_GUARD");
    for (String prompt : List.of(MATCHING, "rubric-scoring", "justification"))
      assertThat(Journal.calls(claude))
          .filteredOn(c -> c.promptId().equals(prompt))
          .as(prompt)
          .isNotEmpty()
          .allSatisfy(c -> assertThat(c.userText()).contains(HR_EMAIL));
  }

  // ---- helpers ------------------------------------------------------------------------------

  /**
   * The fake's stage-3 answer for CV01 (18.3.6: {@code project-summary-with-name.json} is that answer plus one project,
   * so the project is removed again) with the first experience summary replaced; letters only, so ShortText keeps it.
   * The title is replaced too: the stored one holds a '|', which ShortText rejects, and the verifier drops the entry.
   */
  private static String fakeAnswerForCv01WithExperienceSummary(String summary) {
    try (InputStream in =
        UC02_PiiGuardTest.class
            .getClassLoader()
            .getResourceAsStream("e2e/scenario-answers/project-summary-with-name.json")) {
      ObjectNode answer =
          (ObjectNode) JSON.readTree(new String(in.readAllBytes(), StandardCharsets.UTF_8));
      answer.putArray("projects");
      ((ObjectNode) answer.path("experience").get(0))
          .put("title", "Backend Engineer")
          .put("summary", summary);
      return answer.toString();
    } catch (IOException e) {
      throw new AssertionError("scenario answer missing", e);
    }
  }

  /** Answers the first stage-3 request with {@code answer}; later ones fall through to the fake. */
  private static void stubStage3Once(String answer) {
    claude.stubFor(
        post(urlPathEqualTo("/v1/messages"))
            .atPriority(1)
            .withRequestBody(ClaudeStubs.stage("skill-extraction"))
            .inScenario("e2e-75")
            .whenScenarioStateIs(Scenario.STARTED)
            .willSetStateTo("answered")
            .willReturn(ClaudeStubs.message(MODEL, answer, new Journal.Usage(900, 300, 0, 0))));
  }

  private List<Long> importAll(long postingId, java.nio.file.Path... files) {
    ImportResponse response = api.upload(postingId, files);
    assertThat(response.status()).isEqualTo(200);
    List<Long> ids = new ArrayList<>();
    for (JsonNode item : response.body().path("items")) {
      assertThat(item.path("created").asBoolean()).as(item.toString()).isTrue();
      assertThat(item.path("status").asString()).as(item.toString()).isEqualTo("ANONYMIZED");
      ids.add(item.path("applicationId").asLong());
    }
    return ids;
  }

  private JsonNode awaitJob(JobRef ref) {
    assertThat(ref.status()).as(ref.body().toString()).isEqualTo(202);
    return JobAwaiter.awaitTerminal(api, ref.jobId());
  }

  private static List<String> strings(JsonNode array) {
    List<String> values = new ArrayList<>();
    array.forEach(v -> values.add(v.asString()));
    return values;
  }
}
