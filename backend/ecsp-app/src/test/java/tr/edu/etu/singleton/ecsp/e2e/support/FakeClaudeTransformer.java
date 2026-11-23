package tr.edu.etu.singleton.ecsp.e2e.support;

import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import com.github.tomakehurst.wiremock.extension.Parameters;
import com.github.tomakehurst.wiremock.extension.ResponseDefinitionTransformerV2;
import com.github.tomakehurst.wiremock.http.HttpHeaders;
import com.github.tomakehurst.wiremock.http.Request;
import com.github.tomakehurst.wiremock.http.ResponseDefinition;
import com.github.tomakehurst.wiremock.stubbing.ServeEvent;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;
import tr.edu.etu.singleton.ecsp.infrastructure.llm.FakeResponses;
import tr.edu.etu.singleton.ecsp.infrastructure.llm.FilePromptTemplateRepository;
import tr.edu.etu.singleton.ecsp.infrastructure.llm.SchemaTransformer;

/**
 * Strict fake of the Anthropic Messages API (18.3.2): checks every request against {@link ClaudeContract}, detects the
 * stage, inverts the user turn and answers with the deterministic {@link FakeResponses} answer inside a real message
 * envelope, with simulated prompt caching. Also serves the Message Batches stubs of {@link ClaudeStubs#batchFake}
 * through transformer parameters (see {@link #transform}). Not pattern code.
 */
public final class FakeClaudeTransformer implements ResponseDefinitionTransformerV2 {
  static final String NAME = "fake-claude";

  /** Provider schemas built from the same class path as production (10.7.2). */
  static final SchemaTransformer SCHEMAS = new SchemaTransformer("schemas/");

  /** The pinned prompt templates (11.3). */
  static final FilePromptTemplateRepository PROMPTS = new FilePromptTemplateRepository("prompts/");

  static final JsonMapper MAPPER = JsonMapper.builder().build();

  /** Minimum cacheable prompt length of claude-haiku-5-5 in tokens. */
  static final int MIN_CACHEABLE_TOKENS = 512;

  /** Fixed thinking output per answer, so that every cost assertion includes thinking tokens. */
  static final int THINKING_TOKENS = 64;

  // transformer parameters set by ClaudeStubs
  static final String P_ANSWER = "answer"; // replaces the fake answer text (answerFromFile)
  static final String P_USAGE = "usage"; // replaces the computed usage (fixedUsage)
  static final String P_BATCH = "batch"; // submit | poll | results
  static final String P_RESULTS_BASE = "resultsBase"; // base URL of the results_url
  static final String P_FIRST_RESULT =
      "firstResult"; // e.g. expired: the first batch result of the stub set

  /** SHA-256 hex digests of the system prefixes already "cached" (DEC-TEST-05: emptied before every test). */
  private static final Set<String> PROMPT_CACHE = ConcurrentHashMap.newKeySet();

  /** Batch id -> the kept result line (built at submit from requests[0].params). */
  private static final Map<String, String> BATCH_RESULTS = new ConcurrentHashMap<>();

  private static final Map<String, Boolean> BATCH_POLLED = new ConcurrentHashMap<>();
  private static final Set<String> FIRST_RESULT_USED = ConcurrentHashMap.newKeySet();
  private static final AtomicInteger BATCH_SEQUENCE = new AtomicInteger();

  private final FakeResponses fakeResponses;

  private FakeClaudeTransformer(FakeResponses fakeResponses) {
    this.fakeResponses = Objects.requireNonNull(fakeResponses);
  }

  public static FakeClaudeTransformer create() {
    return new FakeClaudeTransformer(FakeResponses.load());
  }

  /** Empties the simulated prompt cache (and the kept batch state). */
  public static void resetPromptCache() {
    PROMPT_CACHE.clear();
    BATCH_RESULTS.clear();
    BATCH_POLLED.clear();
    FIRST_RESULT_USED.clear();
  }

  @Override
  public String getName() {
    return NAME;
  }

  @Override
  public boolean applyGlobally() {
    return false;
  }

  @Override
  public ResponseDefinition transform(ServeEvent serveEvent) {
    Request request = serveEvent.getRequest();
    Parameters p = serveEvent.getTransformerParameters();
    String batch = p == null ? null : p.getString(P_BATCH, null);
    ResponseDefinitionBuilder answer =
        batch != null
            ? batch(batch, request, p)
            : message(request.getHeaders(), request.getBodyAsString(), p);
    Integer delay = serveEvent.getResponseDefinition().getFixedDelayMilliseconds();
    if (delay != null) answer = answer.withFixedDelay(delay); // delayAllBy (DEC-TEST-06)
    return answer.build();
  }

  /** Steps 1-7 of 18.3.2 for one Messages API body. */
  private ResponseDefinitionBuilder message(HttpHeaders headers, String raw, Parameters p) {
    JsonNode body = parse(raw);
    if (body == null || !body.isObject())
      return ClaudeStubs.error(400, "invalid_request_error", "fake-claude: body is not JSON");
    Optional<String> violation = ClaudeContract.firstViolation(headers, body);
    if (violation.isPresent())
      return ClaudeStubs.error(400, "invalid_request_error", violation.get());
    Optional<String> promptId = StageDetector.promptId(body);
    if (promptId.isEmpty())
      return ClaudeStubs.error(500, "api_error", "fake-claude: unknown stage");
    String userText = ClaudeContract.userText(body);
    String json;
    try {
      String fixed = p == null ? null : p.getString(P_ANSWER, null);
      json =
          fixed != null
              ? fixed
              : fakeResponses.answer(
                  promptId.get(), TemplateInverter.variables(promptId.get(), userText));
    } catch (RuntimeException e) { // inverter mismatch, missing variable, unreadable JSON input
      String m = String.valueOf(e.getMessage());
      return ClaudeStubs.error(
          500, "api_error", m.startsWith("fake-") ? m : "fake-claude: no fake answer (" + m + ")");
    }
    Journal.Usage usage = usage(body, userText, json);
    if (p != null && p.containsKey(P_USAGE)) usage = fixedUsage(p);
    String hex12 = sha256Hex(raw).substring(0, 12);
    return ResponseDefinitionBuilder.responseDefinition()
        .withStatus(200)
        .withHeader("content-type", "application/json")
        .withHeader("request-id", "req_fake_" + hex12)
        .withBody(envelope(hex12, body.path("model").asString(""), json, usage));
  }

  /** Step 6 of 18.3.2: 4 characters per token, simulated prompt caching, fixed thinking tokens. */
  private static Journal.Usage usage(JsonNode body, String userText, String json) {
    StringBuilder systemText = new StringBuilder();
    for (JsonNode block : body.path("system")) systemText.append(block.path("text").asString(""));
    int prefixTokens = tokens(systemText.length());
    int userTokens = tokens(userText.length());
    int output = tokens(json.length()) + THINKING_TOKENS;
    JsonNode system = body.path("system");
    boolean marked = system.path(system.size() - 1).has("cache_control");
    if (!marked || prefixTokens < MIN_CACHEABLE_TOKENS)
      return new Journal.Usage(prefixTokens + userTokens, output, 0, 0);
    boolean added = PROMPT_CACHE.add(sha256Hex(systemText.toString()));
    return added
        ? new Journal.Usage(userTokens, output, 0, prefixTokens)
        : new Journal.Usage(userTokens, output, prefixTokens, 0);
  }

  private static int tokens(int chars) {
    return (int) Math.ceil(chars / 4.0);
  }

  private static Journal.Usage fixedUsage(Parameters p) {
    @SuppressWarnings("unchecked")
    Map<String, Object> u = (Map<String, Object>) p.get(P_USAGE);
    return new Journal.Usage(
        ((Number) u.get("input")).intValue(),
        ((Number) u.get("output")).intValue(),
        ((Number) u.get("cacheRead")).intValue(),
        ((Number) u.get("cacheWrite")).intValue());
  }

  /** The message envelope of 18.3.2: a leading thinking block, then the text answer. */
  static String envelope(String hex12, String model, String json, Journal.Usage usage) {
    ObjectNode root = MAPPER.createObjectNode();
    root.put("id", "msg_fake_" + hex12);
    root.put("type", "message");
    root.put("role", "assistant");
    var content = root.putArray("content");
    ObjectNode thinking = content.addObject();
    thinking.put("type", "thinking");
    thinking.put("thinking", "");
    thinking.put("signature", "fake-signature-" + hex12);
    ObjectNode text = content.addObject();
    text.put("type", "text");
    text.put("text", json);
    root.put("model", model);
    root.put("stop_reason", "end_turn");
    root.putNull("stop_sequence");
    ObjectNode u = root.putObject("usage");
    u.put("input_tokens", usage.input());
    u.put("output_tokens", usage.output());
    u.put("cache_creation_input_tokens", usage.cacheWrite());
    u.put("cache_read_input_tokens", usage.cacheRead());
    return MAPPER.writeValueAsString(root);
  }

  /**
   * Message Batches fake of {@link ClaudeStubs#batchFake} (E2E-113): {@code submit} keeps the answer for {@code
   * requests[0].params} under a new batch id, {@code poll} answers {@code in_progress} once and then {@code ended},
   * {@code results} serves the kept JSON Lines result.
   */
  private ResponseDefinitionBuilder batch(String mode, Request request, Parameters p) {
    String url = request.getUrl();
    String batchId = url.substring(url.lastIndexOf('/') + 1);
    return switch (mode) {
      case "submit" -> submit(request, p);
      case "poll" -> {
        if (!BATCH_RESULTS.containsKey(batchId))
          yield ClaudeStubs.error(404, "not_found_error", "batch " + batchId + " not found");
        boolean ended = BATCH_POLLED.put(batchId, Boolean.TRUE) != null;
        ObjectNode b = batchObject(batchId, ended ? "ended" : "in_progress");
        if (ended) b.put("results_url", p.getString(P_RESULTS_BASE) + "/results/" + batchId);
        yield json200(MAPPER.writeValueAsString(b));
      }
      case "results" -> {
        String line = BATCH_RESULTS.get(batchId);
        yield line == null
            ? ClaudeStubs.error(404, "not_found_error", "batch " + batchId + " not found")
            : ResponseDefinitionBuilder.responseDefinition()
                .withStatus(200)
                .withHeader("content-type", "application/x-ndjson")
                .withBody(line + "\n");
      }
      default -> ClaudeStubs.error(500, "api_error", "fake-claude: unknown batch mode " + mode);
    };
  }

  private ResponseDefinitionBuilder submit(Request request, Parameters p) {
    JsonNode root = parse(request.getBodyAsString());
    JsonNode item = root == null ? null : root.path("requests").path(0);
    if (item == null || root.path("requests").size() != 1 || !item.path("params").isObject())
      return ClaudeStubs.error(400, "invalid_request_error", "requests must hold one item");
    String customId = item.path("custom_id").asString("");
    String batchId = "msgbatch_fake_" + BATCH_SEQUENCE.incrementAndGet();
    ObjectNode line = MAPPER.createObjectNode();
    line.put("custom_id", customId);
    ObjectNode result = line.putObject("result");
    String first = p.getString(P_FIRST_RESULT, null);
    String stubSet = p.getString("stubSet", "");
    if (first != null && FIRST_RESULT_USED.add(stubSet)) {
      result.put("type", first);
    } else {
      String params = MAPPER.writeValueAsString(item.path("params"));
      var answer = message(request.getHeaders(), params, null).build();
      if (answer.getStatus() == 200) {
        result.put("type", "succeeded");
        result.set("message", parse(answer.getBody()));
      } else {
        result.put("type", "errored");
        ObjectNode error = result.putObject("error");
        error.put("type", "error");
        error.set("error", parse(answer.getBody()).path("error"));
      }
    }
    BATCH_RESULTS.put(batchId, MAPPER.writeValueAsString(line));
    return json200(MAPPER.writeValueAsString(batchObject(batchId, "in_progress")));
  }

  private static ObjectNode batchObject(String batchId, String status) {
    ObjectNode b = MAPPER.createObjectNode();
    b.put("id", batchId);
    b.put("type", "message_batch");
    b.put("processing_status", status);
    return b;
  }

  private static ResponseDefinitionBuilder json200(String body) {
    return ResponseDefinitionBuilder.responseDefinition()
        .withStatus(200)
        .withHeader("content-type", "application/json")
        .withBody(body);
  }

  static JsonNode parse(String raw) {
    try {
      return raw == null || raw.isBlank() ? null : MAPPER.readTree(raw);
    } catch (JacksonException e) {
      return null;
    }
  }

  static String sha256Hex(String s) {
    try {
      return HexFormat.of()
          .formatHex(
              MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("SHA-256 unavailable", e);
    }
  }
}
