package tr.edu.etu.singleton.ecsp.e2e.support;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.containing;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.MappingBuilder;
import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import com.github.tomakehurst.wiremock.http.Fault;
import com.github.tomakehurst.wiremock.matching.StringValuePattern;
import com.github.tomakehurst.wiremock.stubbing.Scenario;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Envelopes, error bodies, stage selectors and the scenario recipes of 18.3.5 and 18.3.6. Static helpers install the
 * shared stubs; the recipes are an instance DSL on a target ({@code on(server).forMarker(m).onStage(id).flaky(1)
 * .overloaded()}): each recipe adds one priority-1 stub on {@code POST /v1/messages} that matches the marker and the
 * stage selector of DEC-TEST-07. Not pattern code.
 */
public final class ClaudeStubs {
  /** Id of the only priority-10 stub (EB-2), so that {@link #delayAllBy} can replace it in place. */
  static final UUID DEFAULT_STUB_ID = UUID.fromString("00000000-0000-4000-8000-0000000fa4e0");

  static final int SCENARIO_PRIORITY = 1;
  static final int DEFAULT_PRIORITY = 10;
  static final String REQUEST_ID = "req_test_0001";
  static final String ANSWERS = "e2e/scenario-answers/";

  private static final Set<Integer> SERVER_ERRORS = Set.of(408, 409, 500, 502, 503, 504);

  private final WireMockServer server;
  private final String marker; // nullable: every request
  private final String promptId; // nullable: every stage
  private final int flaky; // 0: the recipe answers every matching request

  private ClaudeStubs(WireMockServer server, String marker, String promptId, int flaky) {
    this.server = Objects.requireNonNull(server);
    this.marker = marker;
    this.promptId = promptId;
    this.flaky = flaky;
  }

  // ---- shared stubs --------------------------------------------------------------------------

  /** EB-2: the only priority-10 stub, every Messages API request goes to the transformer {@code fake-claude}. */
  public static void installDefaultFake(WireMockServer server) {
    server.stubFor(defaultStub(0));
  }

  /** DEC-TEST-06: replaces the default stub by the same stub with a fixed delay below the 1 s test timeout. */
  public static void delayAllBy(WireMockServer server, int ms) {
    if (ms < 0 || ms >= 1_000)
      throw new IllegalArgumentException("delay must be 0..999 ms (DEC-TEST-06)");
    server.editStub(defaultStub(ms));
  }

  private static MappingBuilder defaultStub(int delayMs) {
    ResponseDefinitionBuilder r = aResponse().withTransformers(FakeClaudeTransformer.NAME);
    if (delayMs > 0) r = r.withFixedDelay(delayMs);
    return post(urlPathEqualTo(Journal.MESSAGES_PATH))
        .withId(DEFAULT_STUB_ID)
        .atPriority(DEFAULT_PRIORITY)
        .willReturn(r);
  }

  /** E2E-113: the Message Batches API on {@code server}; every batch succeeds with the fake's answer. */
  public static void batchFake(WireMockServer server) {
    batchStubs(server, server.baseUrl(), null);
  }

  /** E2E-113 variant: the first batch of this stub set ends with result type {@code type} (e.g. {@code expired}). */
  public static void batchResult(WireMockServer server, String type) {
    batchStubs(server, server.baseUrl(), Objects.requireNonNull(type));
  }

  /** E2E-113 variant: {@code results_url} points at {@code foreign}, a server on another port. */
  public static void foreignResultsUrl(WireMockServer server, WireMockServer foreign) {
    batchStubs(server, foreign.baseUrl(), null);
  }

  private static void batchStubs(WireMockServer server, String resultsBase, String firstResult) {
    String stubSet = UUID.randomUUID().toString();
    ResponseDefinitionBuilder submit =
        aResponse()
            .withTransformers(FakeClaudeTransformer.NAME)
            .withTransformerParameter(FakeClaudeTransformer.P_BATCH, "submit")
            .withTransformerParameter("stubSet", stubSet);
    if (firstResult != null)
      submit = submit.withTransformerParameter(FakeClaudeTransformer.P_FIRST_RESULT, firstResult);
    server.stubFor(
        post(urlPathEqualTo("/v1/messages/batches"))
            .atPriority(SCENARIO_PRIORITY)
            .willReturn(submit));
    server.stubFor(
        get(urlPathMatching("/v1/messages/batches/msgbatch_fake_[0-9]+"))
            .atPriority(SCENARIO_PRIORITY)
            .willReturn(
                aResponse()
                    .withTransformers(FakeClaudeTransformer.NAME)
                    .withTransformerParameter(FakeClaudeTransformer.P_BATCH, "poll")
                    .withTransformerParameter(FakeClaudeTransformer.P_RESULTS_BASE, resultsBase)));
    server.stubFor(
        get(urlPathMatching("/results/.*"))
            .atPriority(SCENARIO_PRIORITY)
            .willReturn(
                aResponse()
                    .withTransformers(FakeClaudeTransformer.NAME)
                    .withTransformerParameter(FakeClaudeTransformer.P_BATCH, "results")));
  }

  // ---- envelopes and selectors ---------------------------------------------------------------

  /** HTTP 200 with the message envelope of 18.3.2 around {@code json}. */
  public static ResponseDefinitionBuilder message(String model, String json, Journal.Usage u) {
    String hex12 = FakeClaudeTransformer.sha256Hex(json).substring(0, 12);
    return json(200, FakeClaudeTransformer.envelope(hex12, model, json, u))
        .withHeader("request-id", "req_fake_" + hex12);
  }

  /** An API error body; {@code request_id} in the body and in the {@code request-id} header (A4 of 10.6.4). */
  public static ResponseDefinitionBuilder error(int status, String type, String message) {
    return json(status, errorBody(type, message, null)).withHeader("request-id", REQUEST_ID);
  }

  /** DEC-TEST-07 stage selector: a top-level property that only this prompt's schema has. */
  public static StringValuePattern stage(String promptId) {
    String key = StageDetector.SELECTOR_KEYS.get(promptId);
    if (key == null) throw new IllegalArgumentException("unknown prompt id " + promptId);
    return matchingJsonPath("$.output_config.format.schema.properties." + key);
  }

  // ---- the instance DSL ----------------------------------------------------------------------

  /** A target that matches every Messages API request of {@code server}. */
  public static ClaudeStubs on(WireMockServer server) {
    return new ClaudeStubs(server, null, null, 0);
  }

  /** Only requests whose body contains {@code marker} (DEC-TEST-07, {@code ECSP-SIM-<NAME>}). */
  public ClaudeStubs forMarker(String marker) {
    return new ClaudeStubs(server, Objects.requireNonNull(marker), promptId, flaky);
  }

  /** Only requests of the given prompt (stage selector of DEC-TEST-07). */
  public ClaudeStubs onStage(String promptId) {
    stage(promptId); // validates the id
    return new ClaudeStubs(server, marker, promptId, flaky);
  }

  /** {@code flaky(n, recipe)}: the next recipe answers the first {@code n} requests, request {@code n+1} the fake. */
  public ClaudeStubs flaky(int n) {
    if (n < 1) throw new IllegalArgumentException("n must be at least 1");
    return new ClaudeStubs(server, marker, promptId, n);
  }

  public void rateLimited(int retryAfterSeconds) {
    install(
        () ->
            error(429, "rate_limit_error", "Rate limit exceeded")
                .withHeader("retry-after", String.valueOf(retryAfterSeconds)));
  }

  public void rateLimitedNoHint() {
    install(() -> error(429, "rate_limit_error", "Rate limit exceeded"));
  }

  public void spendLimit() {
    install(
        () -> {
          ObjectNode body = errorBody("rate_limit_error", "Spend limit reached", null);
          ((ObjectNode) body.path("error"))
              .putObject("details")
              .put("error_code", "enforced_spend_limit_reached");
          return json(429, body).withHeader("request-id", REQUEST_ID);
        });
  }

  public void quota() {
    install(() -> error(429, "rate_limit_error", "Monthly spend limit reached"));
  }

  public void usageLimit() {
    install(
        () ->
            error(
                400,
                "invalid_request_error",
                "You have reached your specified API usage limits. You will regain access on"
                    + " 2026-11-01 at 00:00 UTC."));
  }

  public void billing() {
    install(() -> error(402, "billing_error", "Billing problem"));
  }

  public void creditBalance() {
    install(
        () ->
            error(
                400,
                "invalid_request_error",
                "Your credit balance is too low to access the Anthropic API."));
  }

  public void unauthorized() {
    install(() -> error(401, "authentication_error", "invalid x-api-key"));
  }

  public void forbidden() {
    install(
        () ->
            error(
                403,
                "permission_error",
                "Your API key does not have permission to use the specified resource."));
  }

  public void notFound() {
    install(() -> error(404, "not_found_error", "model: unknown"));
  }

  public void payloadTooLarge() {
    install(
        () ->
            error(
                413, "request_too_large", "Request exceeds the maximum allowed number of bytes."));
  }

  public void badRequest() {
    install(() -> error(400, "invalid_request_error", "max_tokens: too large"));
  }

  public void overloaded() {
    install(() -> error(529, "overloaded_error", "Overloaded").withHeader("retry-after", "0"));
  }

  /** {@code status} in {408, 409, 500, 502, 503, 504}. */
  public void serverError(int status) {
    if (!SERVER_ERRORS.contains(status))
      throw new IllegalArgumentException("status must be one of " + SERVER_ERRORS);
    String message =
        switch (status) {
          case 408 -> "Request Timeout";
          case 409 -> "Conflict";
          case 500 -> "Internal server error";
          case 502 -> "Bad Gateway";
          case 503 -> "Service Unavailable";
          default -> "Gateway Timeout";
        };
    install(() -> error(status, "api_error", message).withHeader("retry-after", "0"));
  }

  /** 200 after 3 s: beyond the 1 s test timeout ({@code ERR-LLM-TIMEOUT}). */
  public void slow() {
    install(() -> json(200, "{}").withFixedDelay(3_000));
  }

  public void reset() {
    install(() -> aResponse().withFault(Fault.CONNECTION_RESET_BY_PEER));
  }

  public void malformedEnvelope() {
    install(() -> json(200, "{\"type\":\"not_a_message\"}"));
  }

  public void refusal() {
    refusal("general_harms");
  }

  public void refusal(String category) {
    install(
        () -> {
          ObjectNode root = messageSkeleton("refusal", 0);
          root.putArray("content");
          ObjectNode details = root.putObject("stop_details");
          details.put("type", "refusal");
          details.put("category", category);
          details.putNull("explanation");
          return json(200, root).withHeader("request-id", REQUEST_ID);
        });
  }

  /** The fake's answer with {@code usage} replaced by the four values (AC-GW-15). */
  public void fixedUsage(int input, int output, int cacheRead, int cacheWrite) {
    install(
        () ->
            aResponse()
                .withTransformers(FakeClaudeTransformer.NAME)
                .withTransformerParameter(
                    FakeClaudeTransformer.P_USAGE,
                    Map.of(
                        "input", input,
                        "output", output,
                        "cacheRead", cacheRead,
                        "cacheWrite", cacheWrite)));
  }

  /** A thinking block, then the cut text <code>{"skills": [</code> with {@code stop_reason: max_tokens}. */
  public void truncated() {
    install(
        () -> {
          ObjectNode root = messageSkeleton("max_tokens", 64);
          var content = root.putArray("content");
          thinkingBlock(content.addObject());
          ObjectNode text = content.addObject();
          text.put("type", "text");
          text.put("text", "{\"skills\": [");
          return json(200, root).withHeader("request-id", REQUEST_ID);
        });
  }

  /** Two thinking blocks and no text block, {@code stop_reason: max_tokens} (E2E-111). */
  public void thinkingOnly() {
    install(
        () -> {
          ObjectNode root = messageSkeleton("max_tokens", 128);
          var content = root.putArray("content");
          thinkingBlock(content.addObject());
          thinkingBlock(content.addObject());
          return json(200, root).withHeader("request-id", REQUEST_ID);
        });
  }

  /** The envelope of 18.3.2 whose text is {@code e2e/scenario-answers/<name>.json} (18.3.6). */
  public void answerFromFile(String name) {
    String answer = scenarioAnswer(name);
    install(
        () ->
            aResponse()
                .withTransformers(FakeClaudeTransformer.NAME)
                .withTransformerParameter(FakeClaudeTransformer.P_ANSWER, answer));
  }

  /** The compact JSON text of {@code e2e/scenario-answers/<name>.json}. */
  static String scenarioAnswer(String name) {
    String resource = ANSWERS + name + ".json";
    try (InputStream in = ClaudeStubs.class.getClassLoader().getResourceAsStream(resource)) {
      if (in == null) throw new IllegalArgumentException("no scenario answer " + resource);
      JsonNode node =
          FakeClaudeTransformer.parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
      if (node == null || !node.isObject())
        throw new IllegalStateException(resource + " is not a JSON object");
      return FakeClaudeTransformer.MAPPER.writeValueAsString(node);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  // ---- helpers -------------------------------------------------------------------------------

  private void install(Supplier<ResponseDefinitionBuilder> response) {
    if (flaky == 0) {
      server.stubFor(target().willReturn(response.get()));
      return;
    }
    String scenario =
        "flaky-" + (marker == null ? "all" : marker) + (promptId == null ? "" : "-" + promptId);
    for (int i = 0; i < flaky; i++)
      server.stubFor(
          target()
              .inScenario(scenario)
              .whenScenarioStateIs(i == 0 ? Scenario.STARTED : "after-" + i)
              .willSetStateTo("after-" + (i + 1))
              .willReturn(response.get()));
    server.stubFor(
        target()
            .inScenario(scenario)
            .whenScenarioStateIs("after-" + flaky)
            .willReturn(aResponse().withTransformers(FakeClaudeTransformer.NAME)));
  }

  private MappingBuilder target() {
    MappingBuilder b = post(urlPathEqualTo(Journal.MESSAGES_PATH)).atPriority(SCENARIO_PRIORITY);
    if (marker != null) b = b.withRequestBody(containing(marker));
    if (promptId != null) b = b.withRequestBody(stage(promptId));
    return b;
  }

  private static ObjectNode errorBody(String type, String message, String requestId) {
    ObjectNode root = FakeClaudeTransformer.MAPPER.createObjectNode();
    root.put("type", "error");
    ObjectNode error = root.putObject("error");
    error.put("type", type);
    error.put("message", message);
    root.put("request_id", requestId == null ? REQUEST_ID : requestId);
    return root;
  }

  private static ObjectNode messageSkeleton(String stopReason, int outputTokens) {
    ObjectNode root = FakeClaudeTransformer.MAPPER.createObjectNode();
    root.put("id", "msg_test_0001");
    root.put("type", "message");
    root.put("role", "assistant");
    root.put("model", ClaudeContract.MODEL);
    root.put("stop_reason", stopReason);
    root.putNull("stop_sequence");
    ObjectNode u = root.putObject("usage");
    u.put("input_tokens", 0);
    u.put("output_tokens", outputTokens);
    u.put("cache_creation_input_tokens", 0);
    u.put("cache_read_input_tokens", 0);
    return root;
  }

  private static void thinkingBlock(ObjectNode block) {
    block.put("type", "thinking");
    block.put("thinking", "");
    block.put("signature", "fake-signature-test");
  }

  private static ResponseDefinitionBuilder json(int status, ObjectNode body) {
    return json(status, FakeClaudeTransformer.MAPPER.writeValueAsString(body));
  }

  private static ResponseDefinitionBuilder json(int status, String body) {
    return aResponse()
        .withStatus(status)
        .withHeader("content-type", "application/json")
        .withBody(body);
  }
}
