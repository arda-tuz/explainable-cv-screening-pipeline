package tr.edu.etu.singleton.ecsp.e2e.api;

import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.http.HttpHeader;
import com.github.tomakehurst.wiremock.stubbing.ServeEvent;
import com.github.tomakehurst.wiremock.verification.LoggedRequest;
import com.microsoft.playwright.APIResponse;
import com.microsoft.playwright.Playwright;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.test.context.TestPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tr.edu.etu.singleton.ecsp.e2e.E2ETestBase;
import tr.edu.etu.singleton.ecsp.e2e.support.ClaudeContract;
import tr.edu.etu.singleton.ecsp.e2e.support.ClaudeStubs;
import tr.edu.etu.singleton.ecsp.e2e.support.EcspApi;
import tr.edu.etu.singleton.ecsp.e2e.support.FakeClaudeTransformer;
import tr.edu.etu.singleton.ecsp.e2e.support.ImportResponse;
import tr.edu.etu.singleton.ecsp.e2e.support.JobAwaiter;
import tr.edu.etu.singleton.ecsp.e2e.support.JobRef;
import tr.edu.etu.singleton.ecsp.e2e.support.Journal;
import tr.edu.etu.singleton.ecsp.e2e.support.PostingRequest;
import tr.edu.etu.singleton.ecsp.e2e.support.Postings;
import tr.edu.etu.singleton.ecsp.e2e.support.Samples;
import tr.edu.etu.singleton.ecsp.e2e.support.StandaloneApp;
import tr.edu.etu.singleton.ecsp.e2e.support.TestNames;
import tr.edu.etu.singleton.ecsp.kernel.LlmCallMetadata;
import tr.edu.etu.singleton.ecsp.port.PriceTable;
import tr.edu.etu.singleton.ecsp.port.PromptRenderer;

/**
 * The two LLM product families behind the same port (PAT-14; 18.5.8 E2E-58, E2E-59, E2E-113): the offline Fake family
 * of this own context, and the Anthropic family over the Message Batches API (the batch Adapter, PAT-07), started as a
 * {@code StandaloneApp} against its own WireMock server. E2E-113 is the pattern-demonstration evidence of {@code
 * ClaudeBatchLlmAdapter} (DEC-TEST-16).
 */
@Disabled("#55: pending S4 integration")
@TestPropertySource(
    properties = {
      "ecsp.llm.provider=fake",
      "spring.datasource.url=jdbc:h2:mem:ecsp-ProviderFamilyTest;DB_CLOSE_DELAY=-1"
    })
class ProviderFamilyTest extends E2ETestBase {

  private static final List<String> PROMPTS =
      List.of("skill-extraction", "requirement-matching", "rubric-scoring", "justification");
  private static final Pattern BATCH_ID = Pattern.compile("msgbatch_fake_[0-9]+");
  private static final String BATCHES = "/v1/messages/batches";
  private static final String WEIGHTED =
      "\"strategyConfig\":{\"strategyName\":\"WEIGHTED_SKILL_MATCH\",\"parameters\":{\"type\":"
          + "\"WEIGHTED\",\"requiredWeightPct\":60,\"preferredWeightPct\":25,"
          + "\"experienceWeightPct\":15}}";
  private static final List<String> TRAIL_TABLES =
      List.of(
          "screening_run", "profile_snapshot", "stage_record", "run_entry", "candidate_profile");
  private static final JsonMapper JSON = JsonMapper.builder().build();

  @Autowired
  @Qualifier("e2ePriceTable")
  PriceTable prices;

  // ---- E2E-58 -------------------------------------------------------------------------------

  @Test
  void fakeFamilyIsConsistent() {
    JsonNode info = api.systemInfo();
    assertThat(info.path("provider").asString()).isEqualTo("fake");
    assertThat(info.path("model").asString()).isEqualTo("fake-model");
    assertThat(info.path("llmTransport").asString()).isEqualTo("offline");

    long postingId = newPosting("P01");
    long id = importScreened(api, postingId, Samples.cv("CV01"));
    JsonNode application = api.application(id);
    assertThat(application.path("status").asString()).isEqualTo("SCORED");
    JsonNode report = api.explanation(id);
    assertThat(report.path("totals").path("costUsd").decimalValue())
        .isEqualByComparingTo(BigDecimal.ZERO);
    assertThat(report.path("totals").path("calls").asInt()).isPositive();
    assertThat(report.path("totals").path("models"))
        .extracting(JsonNode::asString)
        .containsOnly("fake-model");
    assertThat(claude.getAllServeEvents())
        .as("the Fake family never touches the network")
        .isEmpty();

    // verified skills: every evidence quote occurs in the neutralized anonymized text (Verified
    // Oracle)
    String neutralized = PromptRenderer.neutralize(application.path("anonymizedText").asString());
    JsonNode skills = report.path("evidence").path("skills");
    assertThat(skills).isNotEmpty();
    for (JsonNode s : skills) {
      String quote = s.path("evidence").asString("");
      assertThat(quote).as(s.path("id").asString()).isNotBlank();
      assertThat(neutralized).as("evidence of " + s.path("id").asString()).contains(quote);
    }
  }

  // ---- E2E-59 -------------------------------------------------------------------------------

  @Test
  void whatIfCannotSelectAModel() {
    long postingId = newPosting("P01");
    long id = importScreened(api, postingId, Samples.cv("CV01"));
    Map<String, Long> before = db.counts(TRAIL_TABLES.toArray(String[]::new));
    String version = db.applicationColumn(id, "version");

    APIResponse withModel = api.whatIf(id, "{" + WEIGHTED + ",\"model\":\"claude-haiku-5-5\"}");
    assertThat(withModel.status()).as(withModel.text()).isEqualTo(400);
    assertThat(JSON.readTree(withModel.text()).path("errorCode").asString())
        .isEqualTo("ERR-MALFORMED-REQUEST");
    assertThat(db.counts(TRAIL_TABLES.toArray(String[]::new))).isEqualTo(before);

    APIResponse without = api.whatIf(id, "{" + WEIGHTED + "}");
    assertThat(without.status()).as(without.text()).isEqualTo(200);
    assertThat(JSON.readTree(without.text()).path("persisted").asBoolean()).isFalse();
    assertThat(db.counts(TRAIL_TABLES.toArray(String[]::new))).isEqualTo(before);
    assertThat(db.applicationColumn(id, "version")).isEqualTo(version);
  }

  // ---- E2E-113 ------------------------------------------------------------------------------

  @Test
  void batchTransportIsTheSameFamily() throws IOException {
    String key = testKey();
    PostingRequest posting = Postings.load("P01").withUniqueTitle(TestNames.unique());
    List<WireMockServer> servers = new ArrayList<>(); // each one stopped, whatever fails later
    try (Playwright pw = Playwright.create()) {
      WireMockServer batchServer = wireMock(servers);
      WireMockServer syncServer = wireMock(servers);
      WireMockServer foreign = wireMock(servers);
      // the synchronous run of the same input: the reference request bodies of A1
      List<JsonNode> syncBodies = new ArrayList<>();
      List<Journal.CapturedCall> syncCalls;
      ClaudeStubs.installDefaultFake(syncServer);
      try (StandaloneApp sync =
          StandaloneApp.start(
              "ecsp-batch-sync",
              syncServer.baseUrl(),
              Map.of("ecsp.llm.provider", "anthropic", "ecsp.llm.anthropic.transport", "sync"))) {
        EcspApi a = sync.api(pw);
        try {
          long id = importScreened(a, a.createPosting(posting), Samples.cv("CV01"));
          assertThat(a.application(id).path("status").asString()).isEqualTo("SCORED");
        } finally {
          a.dispose();
        }
      }
      syncCalls = Journal.calls(syncServer);
      syncCalls.forEach(c -> syncBodies.add(c.body()));
      assertThat(syncCalls)
          .extracting(Journal.CapturedCall::promptId)
          .containsExactlyElementsOf(PROMPTS);

      ClaudeStubs.batchFake(batchServer);
      try (StandaloneApp app =
          StandaloneApp.start(
              "ecsp-batch",
              batchServer.baseUrl(),
              Map.of(
                  "ecsp.llm.provider", "anthropic",
                  "ecsp.llm.anthropic.transport", "batch",
                  "ecsp.llm.anthropic.batch.poll-interval", "20ms"))) {
        EcspApi a = app.api(pw);
        try {
          // (1) a screening over the batch transport
          assertThat(a.systemInfo().path("llmTransport").asString()).isEqualTo("batch");
          long postingId = a.createPosting(posting);
          long id = importScreened(a, postingId, Samples.cv("CV01"));
          assertThat(a.application(id).path("status").asString()).isEqualTo("SCORED");

          // A1: one item per batch whose params equal the synchronous body
          List<LoggedRequest> submits = requests(batchServer, "POST", BATCHES);
          assertThat(submits).hasSize(4);
          List<String> batchIds = new ArrayList<>();
          for (int i = 0; i < submits.size(); i++) {
            JsonNode body = JSON.readTree(submits.get(i).getBodyAsString());
            JsonNode items = body.path("requests");
            assertThat(items).hasSize(1);
            assertThat(items.get(0).path("custom_id").asString()).isEqualTo("r1");
            JsonNode params = items.get(0).path("params");
            assertThat(params).as("params of batch " + i).isEqualTo(syncBodies.get(i));
            assertThat(ClaudeContract.firstViolation(submits.get(i).getHeaders(), params))
                .as("ClaudeContract on params of batch " + i)
                .isEmpty();
          }
          for (ServeEvent e : events(batchServer))
            if (e.getRequest().getMethod().getName().equals("POST")
                && e.getRequest().getUrl().equals(BATCHES))
              batchIds.add(JSON.readTree(e.getResponse().getBodyAsString()).path("id").asString());
          assertThat(batchIds).hasSize(4).allMatch(b -> BATCH_ID.matcher(b).matches());

          // A2: polled until ended, results fetched once per batch
          for (String batchId : batchIds) {
            assertThat(requests(batchServer, "GET", BATCHES + "/" + batchId))
                .as("polls of " + batchId)
                .hasSizeGreaterThanOrEqualTo(2);
          }
          java.util.Map<String, JsonNode> usageOf = new java.util.HashMap<>();
          for (String batchId : batchIds) {
            List<ServeEvent> results = new ArrayList<>();
            for (ServeEvent e : events(batchServer))
              if (e.getRequest().getMethod().getName().equals("GET")
                  && path(e.getRequest().getUrl()).equals("/results/" + batchId)) results.add(e);
            assertThat(results).as("results fetches of " + batchId).hasSize(1);
            // the usage the fake returned for this batch (DEC-TEST-11: read back from the journal)
            JsonNode line = JSON.readTree(results.get(0).getResponse().getBodyAsString().strip());
            usageOf.put(batchId, line.path("result").path("message").path("usage"));
          }

          // A3: half the synchronous price, the batch id as provider request id
          JsonNode report = a.explanation(id);
          List<JsonNode> calls = llmCalls(report);
          assertThat(calls).hasSize(4);
          for (int i = 0; i < calls.size(); i++) {
            JsonNode c = calls.get(i);
            JsonNode u = usageOf.get(batchIds.get(i));
            assertThat(u.isObject()).as("usage of batch " + i).isTrue();
            BigDecimal sync =
                prices.costUsd(
                    "claude-haiku-5-5",
                    u.path("input_tokens").asInt(),
                    u.path("output_tokens").asInt(),
                    u.path("cache_read_input_tokens").asInt(),
                    u.path("cache_creation_input_tokens").asInt());
            assertThat(c.path("costUsd").decimalValue())
                .as("batch cost of call " + i)
                .isEqualByComparingTo( // DEC-GW-17: 0.5x at the stored cost scale
                    sync.multiply(new BigDecimal("0.5"))
                        .setScale(LlmCallMetadata.COST_SCALE, java.math.RoundingMode.HALF_UP));
            assertThat(c.path("providerRequestId").asString()).isEqualTo(batchIds.get(i));
          }

          // A4: an expired result is retried by RetryingLlmClient
          assertKeyOnly(batchServer, key); // A6 for the journal that the reset discards
          app.db().clearLlmCache();
          batchServer.resetAll();
          ClaudeStubs.batchResult(batchServer, "expired");
          long retried =
              importScreened(a, a.createPosting(posting.withUniqueTitle("a4")), Samples.cv("CV01"));
          assertThat(a.application(retried).path("status").asString()).isEqualTo("SCORED");
          List<LoggedRequest> resubmits = requests(batchServer, "POST", BATCHES);
          assertThat(resubmits).hasSize(5);
          assertThat(JSON.readTree(resubmits.get(1).getBodyAsString()))
              .as("the expired request is submitted again")
              .isEqualTo(JSON.readTree(resubmits.get(0).getBodyAsString()));
          assertThat(llmCalls(a.explanation(retried)).get(0).path("attempts").asInt()).isEqualTo(2);
          assertKeyOnly(batchServer, key);

          // A5: a results URL on another host is refused; the key never reaches it
          app.db().clearLlmCache();
          batchServer.resetAll();
          ClaudeStubs.foreignResultsUrl(batchServer, foreign);
          long refused =
              importScreened(a, a.createPosting(posting.withUniqueTitle("a5")), Samples.cv("CV01"));
          JsonNode r = a.application(refused);
          assertThat(r.path("status").asString()).isEqualTo("LLM_UNAVAILABLE");
          assertThat(r.path("failure").path("errorCode").asString())
              .isEqualTo("ERR-LLM-UNAVAILABLE");
          boolean foreignUrlServed = false; // the poll did hand the adapter the foreign results URL
          for (ServeEvent e : events(batchServer))
            if (e.getRequest().getMethod().getName().equals("GET")
                && e.getRequest().getUrl().startsWith(BATCHES + "/")
                && e.getResponse().getBodyAsString().contains(foreign.baseUrl() + "/results/"))
              foreignUrlServed = true;
          assertThat(foreignUrlServed).as("an ended poll with the foreign results_url").isTrue();
          assertThat(foreign.getAllServeEvents())
              .as("requests that reached the foreign host")
              .isEmpty();
          assertKeyOnly(batchServer, key);
        } finally {
          a.dispose();
        }
      }
      // A6: every request carried the key of the test key file
      assertKeyOnly(syncServer, key);
    } finally {
      servers.forEach(WireMockServer::stop);
    }
  }

  // ---- helpers ------------------------------------------------------------------------------

  /** A6: every request of {@code server} carries {@code x-api-key} = the test key. */
  private static void assertKeyOnly(WireMockServer server, String key) {
    assertThat(server.getAllServeEvents()).isNotEmpty();
    for (ServeEvent e : server.getAllServeEvents()) {
      HttpHeader h = e.getRequest().getHeaders().getHeader("x-api-key");
      assertThat(h.isPresent()).as(e.getRequest().getUrl()).isTrue();
      assertThat(h.values()).as(e.getRequest().getUrl()).containsExactly(key);
    }
  }

  /** The content of {@code e2e/test.apikey} as ApiKeyFile reads it (a committed dummy, not a secret). */
  private static String testKey() throws IOException {
    return Files.readString(Path.of("src/test/resources/e2e/test.apikey"), StandardCharsets.UTF_8)
        .lines()
        .findFirst()
        .orElseThrow()
        .strip();
  }

  private static WireMockServer wireMock(List<WireMockServer> started) {
    WireMockServer s =
        new WireMockServer(
            wireMockConfig().dynamicPort().extensions(FakeClaudeTransformer.create()));
    started.add(s);
    s.start();
    return s;
  }

  private static List<ServeEvent> events(WireMockServer server) {
    List<ServeEvent> events = new ArrayList<>(server.getAllServeEvents());
    Collections.reverse(events); // arrival order
    return events;
  }

  private static List<LoggedRequest> requests(WireMockServer server, String method, String path) {
    return events(server).stream()
        .map(ServeEvent::getRequest)
        .filter(r -> r.getMethod().getName().equals(method) && path(r.getUrl()).equals(path))
        .toList();
  }

  private static String path(String url) {
    Matcher m = Pattern.compile("^([^?]*)").matcher(url);
    return m.find() ? m.group(1) : url;
  }

  /** The LLM calls of the four LLM stages in stage order. */
  private static List<JsonNode> llmCalls(JsonNode report) {
    List<JsonNode> calls = new ArrayList<>();
    for (JsonNode s : report.path("stages")) s.path("record").path("llmCalls").forEach(calls::add);
    return calls;
  }

  /** Imports one file, confirms a review if needed (E2E-03 step 3) and runs one screening job to its end. */
  private static long importScreened(EcspApi a, long postingId, Path file) {
    ImportResponse response = a.upload(postingId, file);
    assertThat(response.status()).isEqualTo(200);
    JsonNode item = response.body().path("items").get(0);
    assertThat(item.path("created").asBoolean()).as(item.toString()).isTrue();
    long id = item.path("applicationId").asLong();
    JsonNode application = a.application(id);
    if ("NEEDS_REVIEW".equals(application.path("status").asString())) {
      StringBuilder keys = new StringBuilder();
      for (JsonNode finding : application.path("piiFindings"))
        keys.append(keys.isEmpty() ? "" : ",")
            .append('"')
            .append(finding.path("key").asString())
            .append('"');
      APIResponse r =
          a.review(
              id,
              "{\"kind\":\"CONFIRM\",\"extraTermsToRedact\":[],\"acknowledgedFindingKeys\":["
                  + keys
                  + "]}");
      assertThat(r.status()).as("CONFIRM: %s", r.text()).isEqualTo(200);
    }
    JobRef ref = a.screen(postingId, id);
    assertThat(ref.status()).as(ref.body().toString()).isEqualTo(202);
    JobAwaiter.awaitTerminal(a, ref.jobId());
    return id;
  }
}
