package tr.edu.etu.singleton.ecsp.e2e.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.microsoft.playwright.APIResponse;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.assertions.PlaywrightAssertions;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.RequestOptions;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.TestPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tr.edu.etu.singleton.ecsp.e2e.E2ETestBase;
import tr.edu.etu.singleton.ecsp.e2e.support.ClaudeStubs;
import tr.edu.etu.singleton.ecsp.e2e.support.ImportResponse;
import tr.edu.etu.singleton.ecsp.e2e.support.JobAwaiter;
import tr.edu.etu.singleton.ecsp.e2e.support.JobRef;
import tr.edu.etu.singleton.ecsp.e2e.support.Journal;
import tr.edu.etu.singleton.ecsp.e2e.support.MutableTestClock;
import tr.edu.etu.singleton.ecsp.e2e.support.Samples;
import tr.edu.etu.singleton.ecsp.e2e.support.UiPages;
import tr.edu.etu.singleton.ecsp.infrastructure.config.EcspAssembly;

/**
 * The LLM circuit breaker in its own context (18.5.8 E2E-63, E2E-65, E2E-66; 18.5.5 E2E-64; PAT-19, DEC-PAT-28,
 * AC-GW-10, AC-07-09, AC-SC-6): it opens after three exhausted calls, fails fast with no request, still lets cache
 * hits through, offers only the deterministic strategies to a what-if, and closes after a passing trial call once the
 * test clock has moved past the open duration. The methods depend on each other in order (CT-4).
 */
@Disabled("#55: pending S4 integration")
@TestPropertySource(
    properties = {
      "ecsp.llm.circuit.enabled=true",
      "ecsp.llm.circuit.failure-threshold=3",
      "ecsp.llm.circuit.open-duration=30s",
      "spring.datasource.url=jdbc:h2:mem:ecsp-LlmCircuitBreakerTest;DB_CLOSE_DELAY=-1"
    })
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class LlmCircuitBreakerTest extends E2ETestBase {

  /** 18.2.2 breaker context: the test clock is the only Overrides component. */
  @TestConfiguration(proxyBeanMethods = false)
  static class BreakerClock {
    @Bean
    EcspAssembly.Overrides overrides() {
      return new EcspAssembly.Overrides(
          new MutableTestClock(Instant.parse("2026-11-02T09:00:00Z")), null, null);
    }
  }

  private static final String WEIGHTED =
      "{\"strategyConfig\":{\"strategyName\":\"WEIGHTED_SKILL_MATCH\",\"parameters\":{\"type\":"
          + "\"WEIGHTED\",\"requiredWeightPct\":60,\"preferredWeightPct\":25,"
          + "\"experienceWeightPct\":15}}}";
  private static final String RUBRIC =
      "{\"strategyConfig\":{\"strategyName\":\"LLM_RUBRIC\",\"parameters\":{\"type\":\"RUBRIC\","
          + "\"criteria\":[{\"key\":\"required_skills\",\"label\":\"Required"
          + " skills\",\"description\":\"\",\"weightPct\":40},{\"key\":\"experience_depth\",\"label\":\"Depth"
          + " of experience\",\"description\":\"\",\"weightPct\":25},{\"key\":\"relevant_projects\",\"label\":\"Relevant"
          + " projects\",\"description\":\"\",\"weightPct\":20},{\"key\":\"preferred_skills\",\"label\":\"Preferred"
          + " skills\",\"description\":\"\",\"weightPct\":15}]}}}";
  private static final JsonMapper JSON = JsonMapper.builder().build();

  /** A (scored before the outage) and E (failed fast while open); E2E-64 and E2E-66 continue with them (CT-4). */
  private static long a;

  private static long e;
  private static long postingId;

  @Autowired EcspAssembly.Overrides overrides;

  @TempDir Path tmp;

  // ---- E2E-63, E2E-65 -----------------------------------------------------------------------

  @Test
  @Order(1)
  void opensAfterThresholdAndFailsFast() {
    // (1) A is scored by the fake
    postingId = newPosting("P01");
    a = importAll(Samples.cv("CV01")).get(0);
    awaitJob(api.screen(postingId, a));
    assertThat(api.application(a).path("status").asString()).isEqualTo("SCORED");
    claude.resetRequests();

    // (2) every request answers 503
    ClaudeStubs.on(claude).serverError(503);

    // (3) one job over B..F
    List<Long> ids =
        importAll(
            Samples.cv("CV02"),
            Samples.cv("CV03"),
            Samples.cv("CV05"),
            Samples.cv("CV06"),
            Samples.cv("CV12"));
    JsonNode job = awaitJob(api.screen(postingId, ids.toArray(Long[]::new)));
    assertThat(job.path("status").asString()).isEqualTo("COMPLETED_WITH_FAILURES");
    for (int i = 0; i < 3; i++) {
      JsonNode x = api.application(ids.get(i));
      assertThat(x.path("status").asString()).as("item %d", i).isEqualTo("LLM_UNAVAILABLE");
      assertThat(x.path("failure").path("errorCode").asString())
          .as("item %d", i)
          .isEqualTo("ERR-LLM-UNAVAILABLE");
    }
    for (int i = 3; i < 5; i++) {
      JsonNode x = api.application(ids.get(i));
      assertThat(x.path("status").asString()).as("item %d", i).isEqualTo("LLM_UNAVAILABLE");
      assertThat(x.path("failure").path("errorCode").asString())
          .as("item %d fails fast", i)
          .isEqualTo("ERR-LLM-CIRCUIT-OPEN");
    }
    List<Journal.CapturedCall> calls = Journal.calls(claude);
    assertThat(calls).as("3 exhausted calls of 3 attempts, then none").hasSize(9);
    // per application (18.3.7, one item at a time): B, C, D 3 stage-3 attempts each, E and F none
    List<String> tags = new ArrayList<>();
    for (Journal.CapturedCall c : calls) {
      assertThat(c.promptId()).isEqualTo("skill-extraction");
      tags.add(c.cvTag());
    }
    for (int k = 0; k < 3; k++) {
      assertThat(tags.subList(3 * k, 3 * k + 3))
          .as("attempts of item %d", k)
          .containsOnly(tags.get(3 * k));
      assertThat(tags.get(3 * k)).as("cv tag of item %d", k).isNotBlank();
    }
    assertThat(java.util.Set.copyOf(tags)).as("three applications, three tags").hasSize(3);
    e = ids.get(3);

    // (4) the descriptors while open (the test clock does not move)
    assertAvailability(false);

    // (5) E2E-65: cache hits pass while the circuit is open (same anonymized text, same posting)
    long a2 = importAll(Samples.byteVariant(Samples.cv("CV01"), tmp)).get(0);
    awaitJob(api.screen(postingId, a2));
    assertThat(api.application(a2).path("status").asString()).isEqualTo("SCORED");
    assertThat(Journal.calls(claude)).as("no new request for cache hits").hasSize(9);
    List<JsonNode> cached = new ArrayList<>();
    for (JsonNode s : api.explanation(a2).path("stages"))
      s.path("record").path("llmCalls").forEach(cached::add);
    assertThat(cached)
        .hasSize(4)
        .allSatisfy(c -> assertThat(c.path("servedFromCache").asBoolean()).isTrue());
  }

  // ---- E2E-64 -------------------------------------------------------------------------------

  @Test
  @Order(2)
  void whatIfDuringOutageOffersOnlyDeterministicStrategies() {
    expectHttpErrors(422);
    assertAvailability(false);

    // UI: the LLM strategy is a disabled option with its reason (FE-AC-12)
    page.navigate("/applications/" + a + "?tab=what-if");
    UiPages.ExplanationPage view = new UiPages.ExplanationPage(page);
    view.whatIfStrategy().click();
    Locator rubric =
        page.getByRole(
            AriaRole.OPTION,
            new Page.GetByRoleOptions()
                .setName("LLM Rubric Scoring - The AI service is currently unavailable."));
    PlaywrightAssertions.assertThat(rubric).isVisible();
    // Mantine's Select marks a disabled option with data-combobox-disabled (it sets no
    // aria-disabled)
    PlaywrightAssertions.assertThat(rubric).hasAttribute("data-combobox-disabled", "true");
    for (String deterministic : List.of("Weighted Skill Match", "Must-Have-First"))
      PlaywrightAssertions.assertThat(
              page.getByRole(
                  AriaRole.OPTION,
                  new Page.GetByRoleOptions().setName(deterministic).setExact(true)))
          .not()
          .hasAttribute("data-combobox-disabled", "true");
    page.keyboard().press("Escape");

    // API: the LLM strategy is refused at the strategy name
    APIResponse refused = api.whatIf(a, RUBRIC);
    assertThat(refused.status()).as(refused.text()).isEqualTo(422);
    JsonNode problem = JSON.readTree(refused.text());
    assertThat(problem.path("errorCode").asString()).isEqualTo("ERR-LLM-UNAVAILABLE");
    assertThat(problem.path("fieldErrors").get(0).path("field").asString())
        .isEqualTo("strategyConfig.strategyName");
    assertThat(problem.path("fieldErrors").get(0).path("errorCode").asString())
        .isEqualTo("ERR-LLM-UNAVAILABLE");

    // a deterministic strategy still fails at JUSTIFICATION, without a request (DEC-MEM-11)
    int requests = Journal.calls(claude).size();
    APIResponse weighted = api.whatIf(a, WEIGHTED);
    assertThat(weighted.status()).as(weighted.text()).isEqualTo(200);
    JsonNode comparison = JSON.readTree(weighted.text());
    assertThat(comparison.path("persisted").asBoolean()).isFalse();
    assertThat(comparison.path("variant").isNull()).isTrue();
    assertThat(comparison.path("scoreDelta").isNull())
        .as("no delta on the wire (15.5.16)")
        .isTrue();
    assertThat(comparison.path("failure").path("stage").asString()).isEqualTo("JUSTIFICATION");
    assertThat(comparison.path("failure").path("errorCode").asString())
        .isEqualTo("ERR-LLM-CIRCUIT-OPEN");
    assertThat(Journal.calls(claude)).hasSize(requests);
  }

  // ---- E2E-66 -------------------------------------------------------------------------------

  @Test
  @Order(3)
  void trialCallClosesCircuit() {
    ((MutableTestClock) overrides.clock()).advance(Duration.ofSeconds(31));
    // the default fake answers again (E2ETestBase installs it before every method)
    String displayId = api.application(e).path("displayId").asString();
    page.navigate("/postings/" + postingId + "/ranking");
    UiPages.RankingPage ranking = new UiPages.RankingPage(page);
    ranking.retryButton(displayId).click();
    JobAwaiter.awaitStatus(api, e, "SCORED");
    assertThat(Journal.calls(claude)).as("the trial request and the rest of the run").isNotEmpty();
    assertThat(Journal.calls(claude)).allSatisfy(c -> assertThat(c.status()).isEqualTo(200));
    assertAvailability(true);
  }

  // ---- helpers ------------------------------------------------------------------------------

  /** {@code GET /api/strategies}: LLM_RUBRIC available as given, the deterministic ones always. */
  private void assertAvailability(boolean llm) {
    APIResponse r =
        page.request()
            .get(
                "/api/strategies",
                RequestOptions.create().setHeader("Authorization", "Bearer " + TOKEN));
    assertThat(r.status()).isEqualTo(200);
    JsonNode strategies = JSON.readTree(r.text());
    assertThat(strategies).hasSize(3);
    for (JsonNode d : strategies) {
      boolean expected = !d.path("name").asString().equals("LLM_RUBRIC") || llm;
      assertThat(d.path("available").asBoolean()).as(d.path("name").asString()).isEqualTo(expected);
    }
  }

  /** Imports into the class's posting and confirms reviews (E2E-03 step 3); ids in file order. */
  private List<Long> importAll(Path... files) {
    ImportResponse response = api.upload(postingId, files);
    assertThat(response.status()).isEqualTo(200);
    List<Long> ids = new ArrayList<>();
    for (JsonNode item : response.body().path("items")) {
      assertThat(item.path("created").asBoolean()).as(item.toString()).isTrue();
      ids.add(item.path("applicationId").asLong());
    }
    assertThat(ids).hasSize(files.length);
    for (long id : ids) confirmIfNeedsReview(id);
    return ids;
  }

  private void confirmIfNeedsReview(long id) {
    JsonNode application = api.application(id);
    if (!"NEEDS_REVIEW".equals(application.path("status").asString())) return;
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
    assertThat(r.status()).as("CONFIRM: %s", r.text()).isEqualTo(200);
  }

  private JsonNode awaitJob(JobRef ref) {
    assertThat(ref.status()).as(ref.body().toString()).isEqualTo(202);
    return JobAwaiter.awaitTerminal(api, ref.jobId());
  }
}
