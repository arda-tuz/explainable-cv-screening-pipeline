package tr.edu.etu.singleton.ecsp.e2e.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.stubbing.ServeEvent;
import com.microsoft.playwright.APIResponse;
import com.microsoft.playwright.Playwright;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.JsonNode;
import tr.edu.etu.singleton.ecsp.e2e.E2ETestBase;
import tr.edu.etu.singleton.ecsp.e2e.support.ClaudeContract;
import tr.edu.etu.singleton.ecsp.e2e.support.ClaudeStubs;
import tr.edu.etu.singleton.ecsp.e2e.support.EcspApi;
import tr.edu.etu.singleton.ecsp.e2e.support.ImportResponse;
import tr.edu.etu.singleton.ecsp.e2e.support.JobAwaiter;
import tr.edu.etu.singleton.ecsp.e2e.support.JobRef;
import tr.edu.etu.singleton.ecsp.e2e.support.Journal;
import tr.edu.etu.singleton.ecsp.e2e.support.LogCapture;
import tr.edu.etu.singleton.ecsp.e2e.support.Postings;
import tr.edu.etu.singleton.ecsp.e2e.support.Samples;
import tr.edu.etu.singleton.ecsp.e2e.support.StandaloneApp;
import tr.edu.etu.singleton.ecsp.e2e.support.TestNames;
import tr.edu.etu.singleton.ecsp.infrastructure.config.EcspProperties;
import tr.edu.etu.singleton.ecsp.port.PriceTable;

/**
 * The shape of every request the real {@code ClaudeLlmAdapter} sends and how it reads the answers (18.5.3 E2E-111;
 * DEC-LLM-MODEL, DEC-LLM-EFFORT, DEC-LLM-EFFICIENCY rules 2, 4, 5, 7, CC-1..CC-11, AC-GW-01, AC-GW-15).
 */
@Disabled("#55: pending S4 integration")
class ClaudeRequestShapeTest extends E2ETestBase {

  private static final String SKILLS = "skill-extraction";
  private static final String MATCHING = "requirement-matching";
  private static final String RUBRIC = "rubric-scoring";
  private static final String JUSTIFICATION = "justification";
  private static final List<String> PROMPTS = List.of(SKILLS, MATCHING, RUBRIC, JUSTIFICATION);
  private static final Map<String, String> STAGE_OF =
      Map.of(
          SKILLS, "SKILL_EXTRACTION",
          MATCHING, "MATCHING",
          RUBRIC, "SCORING",
          JUSTIFICATION, "JUSTIFICATION");
  private static final Pattern ISO_DATE_TIME =
      Pattern.compile("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}");
  private static final int MIN_CACHEABLE_TOKENS =
      512; // claude-haiku-5-5 (DEC-LLM-EFFICIENCY rule 2)

  /** A CV line of this length or more counts as CV prose (AC-STG-9). */
  private static final int PROSE = 40;

  @Autowired EcspProperties properties;
  @Autowired JdbcClient jdbc;
  @Autowired LogCapture logs;

  @Autowired
  @Qualifier("e2ePriceTable")
  PriceTable prices;

  // ---- E2E-111 (a) (b) (c) ------------------------------------------------------------------

  @Test
  void requestShapeFollowsTheEfficiencyRules() {
    long postingId = newPosting("P01");
    long cv01 = importScreened(postingId, Samples.cv("CV01"));
    long cv13 = importScreened(postingId, Samples.cv("CV13"));

    List<Journal.CapturedCall> calls = Journal.calls(claude);
    assertThat(calls)
        .extracting(Journal.CapturedCall::promptId)
        .containsExactly(concat(PROMPTS, PROMPTS));
    List<String> applicationIds = new ArrayList<>();
    for (long id : List.of(cv01, cv13)) {
      applicationIds.add(api.application(id).path("displayId").asString());
      applicationIds.add("\"" + id + "\"");
    }
    List<String> postingTexts = new ArrayList<>();
    Postings.load("P01").requirements().forEach(r -> postingTexts.add(r.text()));
    postingTexts.add(Postings.load("P01").description());
    List<String> prose = new ArrayList<>(proseLines(cv01));
    prose.addAll(proseLines(cv13));
    for (long id : List.of(cv01, cv13))
      prose.addAll(evidenceQuotes(api.explanation(id))); // AC-STG-9

    // (a) the request shape of every captured call
    for (Journal.CapturedCall c : calls) {
      JsonNode b = c.body();
      String what = c.toString();
      assertThat(ClaudeContract.firstViolation(c.headers(), b)).as(what).isEmpty();
      assertThat(b.path("model").asString()).as(what).isEqualTo("claude-haiku-5-5");
      assertThat(b.path("output_config").path("effort").asString()).as(what).isEqualTo("high");
      assertThat(b.path("output_config").path("format").path("type").asString())
          .as(what)
          .isEqualTo("json_schema");
      for (String never : List.of("temperature", "top_p", "top_k"))
        assertThat(b.has(never)).as(what + " " + never).isFalse();
      JsonNode thinking = b.path("thinking");
      if (!thinking.isMissingNode())
        assertThat(thinking.toString()).as(what).isEqualTo("{\"type\":\"adaptive\"}");
      assertThat(b.toString()).as(what).doesNotContain("budget_tokens");
      assertThat(b.path("messages")).as(what).hasSize(1);
      assertThat(b.path("messages").get(0).path("role").asString()).as(what).isEqualTo("user");
      JsonNode system = b.path("system");
      assertThat(system.get(system.size() - 1).path("cache_control").toString())
          .as(what)
          .isEqualTo("{\"type\":\"ephemeral\"}");
      String systemText = systemText(b);
      assertThat(ISO_DATE_TIME.matcher(systemText).find()).as(what + " date-time").isFalse();
      for (String appId : applicationIds) assertThat(systemText).as(what).doesNotContain(appId);
      assertThat(b.path("max_tokens").asInt()).as(what).isEqualTo(stage(c.promptId()).maxTokens());
      if (c.promptId().equals(SKILLS))
        postingTexts.forEach(t -> assertThat(c.userText() + systemText).as(what).doesNotContain(t));
      else
        prose.forEach(
            line ->
                assertThat(c.userText() + systemText).as(what + " CV prose").doesNotContain(line));
    }

    // (b) prompt caching of the second application's requests
    List<Map<String, Object>> log = requestLog(cv13);
    assertThat(log).hasSize(4);
    List<String> notCacheable = new ArrayList<>();
    for (int i = 0; i < 4; i++) {
      Journal.CapturedCall first = calls.get(i), second = calls.get(4 + i);
      Map<String, Object> row = log.get(i);
      assertThat(row.get("STAGE")).isEqualTo(STAGE_OF.get(second.promptId()));
      assertThat(((Number) row.get("CACHE_READ_TOKENS")).intValue())
          .isEqualTo(second.usage().cacheRead());
      assertThat(((Number) row.get("CACHE_WRITE_TOKENS")).intValue())
          .isEqualTo(second.usage().cacheWrite());
      assertThat((BigDecimal) row.get("COST_USD"))
          .as("DEC-TEST-11 cost of " + second.promptId())
          .isEqualByComparingTo(cost(second.usage()));
      if (tokens(systemText(first.body()).length()) >= MIN_CACHEABLE_TOKENS)
        assertThat(second.usage().cacheRead())
            .as("cache read of " + second.promptId())
            .isPositive();
      else notCacheable.add(second.promptId());
    }
    System.out.println(
        "E2E-111 (b): system prefix below "
            + MIN_CACHEABLE_TOKENS
            + " tokens, not cacheable: "
            + notCacheable);

    // (c) every stored responseJson is the text block, never the empty thinking block
    List<ServeEvent> events = new ArrayList<>(claude.getAllServeEvents());
    Collections.reverse(events);
    List<JsonNode> textBlocks = new ArrayList<>();
    for (ServeEvent e : events)
      if (e.getRequest().getUrl().startsWith("/v1/messages"))
        textBlocks.add(textBlock(e.getResponse().getBodyAsString()));
    int k = 0;
    for (long id : List.of(cv01, cv13)) {
      JsonNode report = api.explanation(id);
      for (String prompt : PROMPTS) {
        JsonNode llmCalls = record(report, STAGE_OF.get(prompt)).path("llmCalls");
        assertThat(llmCalls).as(prompt).hasSize(1);
        assertThat(parse(llmCalls.get(0).path("responseJson").asString()))
            .as("stored answer of " + prompt)
            .isEqualTo(textBlocks.get(k++));
      }
    }
  }

  // ---- E2E-111 (d) (d2) ---------------------------------------------------------------------

  @Test
  void thinkingBlocksAreSkipped() {
    // (d) thinking blocks only: the truncation retry with doubled max_tokens, then
    // ERR-LLM-TRUNCATED
    ClaudeStubs.on(claude).onStage(SKILLS).thinkingOnly();
    long truncated = importScreened(newPosting("P01"), Samples.cv("CV01"));
    JsonNode application = api.application(truncated);
    assertThat(application.path("status").asString()).isEqualTo("LLM_INVALID_OUTPUT");
    assertThat(application.path("failure").path("errorCode").asString())
        .isEqualTo("ERR-LLM-TRUNCATED");
    List<Journal.CapturedCall> calls = Journal.calls(claude);
    assertThat(calls).extracting(Journal.CapturedCall::promptId).containsExactly(SKILLS, SKILLS);
    int maxTokens = stage(SKILLS).maxTokens();
    assertThat(calls.get(0).body().path("max_tokens").asInt()).isEqualTo(maxTokens);
    assertThat(calls.get(1).body().path("max_tokens").asInt()).isEqualTo(2 * maxTokens);
    assertThat(record(api.explanation(truncated), "SKILL_EXTRACTION").path("llmCalls")).hasSize(2);
    removeScenarioStubs();

    // (d2) AC-GW-15: fixed usage after a thinking block
    ClaudeStubs.on(claude).onStage(SKILLS).fixedUsage(3400, 3000, 1100, 0);
    long fixed = importScreened(newPosting("P01"), Samples.cv("CV05"));
    assertThat(api.application(fixed).path("status").asString()).isEqualTo("SCORED");
    Map<String, Object> row = requestLog(fixed).get(0);
    assertThat(row.get("STAGE")).isEqualTo("SKILL_EXTRACTION");
    assertThat(((Number) row.get("INPUT_TOKENS")).intValue()).isEqualTo(3400);
    assertThat(((Number) row.get("OUTPUT_TOKENS")).intValue()).isEqualTo(3000);
    assertThat(((Number) row.get("CACHE_READ_TOKENS")).intValue()).isEqualTo(1100);
    assertThat(((Number) row.get("CACHE_WRITE_TOKENS")).intValue()).isZero();
    BigDecimal expected = new BigDecimal("0.001851"); // the AC-GW-15 worked example
    assertThat(cost(Journal.calls(claude).get(0).usage()))
        .as("DEC-TEST-11 over the usage the stub returned")
        .isEqualByComparingTo(expected);
    assertThat((BigDecimal) row.get("COST_USD")).isEqualByComparingTo(expected);
    JsonNode call = record(api.explanation(fixed), "SKILL_EXTRACTION").path("llmCalls").get(0);
    assertThat(call.path("costUsd").decimalValue()).isEqualByComparingTo(expected);
    assertThat(parse(call.path("responseJson").asString()).path("skills").isArray())
        .as("answer read from the text block after the thinking block")
        .isTrue();
    removeScenarioStubs();

    // AC-GW-07: a refusal with stop_details.category = cyber
    ClaudeStubs.on(claude).onStage(SKILLS).refusal("cyber");
    long cacheRows = db.count("llm_response_cache");
    logs.clear();
    long refused = importScreened(newPosting("P01"), Samples.cv("CV03"));
    JsonNode r = api.application(refused);
    assertThat(r.path("status").asString()).isEqualTo("LLM_INVALID_OUTPUT");
    assertThat(r.path("failure").path("errorCode").asString()).isEqualTo("ERR-LLM-REFUSED");
    JsonNode failed = record(api.explanation(refused), "SKILL_EXTRACTION");
    assertThat(failed.path("status").asString()).isEqualTo("FAILED");
    assertThat(failed.path("llmCalls")).hasSize(1);
    List<Journal.CapturedCall> refusal = Journal.calls(claude);
    assertThat(refusal).extracting(Journal.CapturedCall::promptId).containsExactly(SKILLS);
    assertThat(failed.path("llmCalls").get(0).path("costUsd").decimalValue())
        .as("the paid attempt's cost (DEC-TEST-11)")
        .isEqualByComparingTo(cost(refusal.get(0).usage()));
    assertThat(db.count("llm_response_cache")).as("nothing cached").isEqualTo(cacheRows);
    List<String> refusalLines =
        logs.rawLines().filter(l -> l.contains("event=llm.refusal")).toList();
    assertThat(refusalLines).hasSize(1);
    // 10.6 A6: logged once, without content: only the request id and the category
    assertThat(refusalLines.get(0))
        .matches(
            "^INFO \\S+ event=llm\\.refusal requestId=\\S+ category=cyber( \\| mdc=\\{[^}]*\\})?$");
  }

  // ---- E2E-111 (e) --------------------------------------------------------------------------

  @Test
  void perStageEffortOverrideIsSent() {
    Map<String, ClaudeContract.StageExpectation> expectations = expectations();
    Map<String, ClaudeContract.StageExpectation> medium = new LinkedHashMap<>(expectations);
    medium.put(
        JUSTIFICATION,
        new ClaudeContract.StageExpectation(stage(JUSTIFICATION).maxTokens(), "medium"));
    ClaudeContract.expectStageSettings(medium);
    try (Playwright pw = Playwright.create();
        StandaloneApp app =
            StandaloneApp.start(
                "ecsp-effort",
                claude.baseUrl(),
                Map.of("ecsp.llm.stages.justification.effort", "medium"))) {
      EcspApi a = app.api(pw);
      try {
        long postingId = a.createPosting(Postings.load("P01").withUniqueTitle(TestNames.unique()));
        ImportResponse response = a.upload(postingId, Samples.cv("CV01"));
        long id = response.body().path("items").get(0).path("applicationId").asLong();
        JobRef ref = a.screen(postingId, id);
        assertThat(ref.status()).as(ref.body().toString()).isEqualTo(202);
        JobAwaiter.awaitTerminal(a, ref.jobId());
        assertThat(a.application(id).path("status").asString()).isEqualTo("SCORED");
      } finally {
        a.dispose();
      }
    } finally {
      ClaudeContract.expectStageSettings(expectations);
    }
    List<Journal.CapturedCall> calls = Journal.calls(claude);
    assertThat(calls).extracting(Journal.CapturedCall::promptId).containsExactlyElementsOf(PROMPTS);
    for (Journal.CapturedCall c : calls)
      assertThat(c.body().path("output_config").path("effort").asString())
          .as(c.promptId())
          .isEqualTo(c.promptId().equals(JUSTIFICATION) ? "medium" : "high");
  }

  // ---- helpers ------------------------------------------------------------------------------

  /** The expectations E2eSupportConfiguration registered for this context (restored after E2E-111 (e)). */
  private Map<String, ClaudeContract.StageExpectation> expectations() {
    Map<String, ClaudeContract.StageExpectation> m = new LinkedHashMap<>();
    for (String prompt : PROMPTS)
      m.put(
          prompt,
          new ClaudeContract.StageExpectation(
              stage(prompt).maxTokens(), stage(prompt).effortOr(properties.llm().effort())));
    return m;
  }

  private EcspProperties.StageModel stage(String promptId) {
    EcspProperties.Stages s = properties.llm().stages();
    return switch (promptId) {
      case SKILLS -> s.skillExtraction();
      case MATCHING -> s.requirementMatching();
      case RUBRIC -> s.rubricScoring();
      case JUSTIFICATION -> s.justification();
      default -> throw new IllegalArgumentException(promptId);
    };
  }

  private BigDecimal cost(Journal.Usage u) {
    return prices.costUsd("claude-haiku-5-5", u.input(), u.output(), u.cacheRead(), u.cacheWrite());
  }

  /** Imports one file, confirms a review if needed (E2E-03 step 3) and runs one screening job to its end. */
  private long importScreened(long postingId, Path file) {
    ImportResponse response = api.upload(postingId, file);
    assertThat(response.status()).isEqualTo(200);
    JsonNode item = response.body().path("items").get(0);
    assertThat(item.path("created").asBoolean()).as(item.toString()).isTrue();
    long id = item.path("applicationId").asLong();
    JsonNode application = api.application(id);
    if ("NEEDS_REVIEW".equals(application.path("status").asString())) {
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
    JobRef ref = api.screen(postingId, id);
    assertThat(ref.status()).as(ref.body().toString()).isEqualTo(202);
    JobAwaiter.awaitTerminal(api, ref.jobId());
    return id;
  }

  /** Every stored evidence quote of the report: skills, experience, education, projects, verdicts. */
  private static List<String> evidenceQuotes(JsonNode report) {
    List<String> quotes = new ArrayList<>();
    for (String list : List.of("skills", "experience", "education", "projects", "verdicts"))
      for (JsonNode item : report.path("evidence").path(list)) {
        String quote = item.path("evidence").asString("");
        if (!quote.isBlank()) quotes.add(quote);
      }
    return quotes;
  }

  /** Lines of the application's anonymized text that are long enough to count as CV prose. */
  private List<String> proseLines(long id) {
    return api.application(id)
        .path("anonymizedText")
        .asString("")
        .lines()
        .map(String::strip)
        .filter(l -> l.length() >= PROSE)
        .toList();
  }

  private void removeScenarioStubs() {
    claude.resetAll();
    ClaudeStubs.installDefaultFake(claude);
  }

  private List<Map<String, Object>> requestLog(long applicationId) {
    return jdbc
        .sql(
            "SELECT stage, input_tokens, output_tokens, cache_read_tokens, cache_write_tokens,"
                + " cost_usd FROM llm_request_log WHERE application_id = ? ORDER BY id")
        .params(applicationId)
        .query()
        .listOfRows()
        .stream()
        .map(ClaudeRequestShapeTest::upperKeys)
        .toList();
  }

  private static Map<String, Object> upperKeys(Map<String, Object> row) {
    Map<String, Object> m = new LinkedHashMap<>();
    row.forEach((k, v) -> m.put(k.toUpperCase(java.util.Locale.ROOT), v));
    return m;
  }

  private static String systemText(JsonNode body) {
    StringBuilder b = new StringBuilder();
    for (JsonNode block : body.path("system")) b.append(block.path("text").asString(""));
    return b.toString();
  }

  /** 18.3.2 step 6: 4 characters per token. */
  private static int tokens(int chars) {
    return (int) Math.ceil(chars / 4.0);
  }

  /** The parsed text of the {@code text} block of a Messages API answer. */
  private static JsonNode textBlock(String responseBody) {
    for (JsonNode block : parse(responseBody).path("content"))
      if ("text".equals(block.path("type").asString())) return parse(block.path("text").asString());
    throw new AssertionError("answer without a text block");
  }

  private static JsonNode parse(String json) {
    return tools.jackson.databind.json.JsonMapper.builder().build().readTree(json);
  }

  private static JsonNode record(JsonNode report, String stage) {
    for (JsonNode s : report.path("stages"))
      if (stage.equals(s.path("stage").asString())) return s.path("record");
    throw new AssertionError("no stage " + stage);
  }

  private static String[] concat(List<String> a, List<String> b) {
    List<String> all = new ArrayList<>(a);
    all.addAll(b);
    return all.toArray(String[]::new);
  }
}
