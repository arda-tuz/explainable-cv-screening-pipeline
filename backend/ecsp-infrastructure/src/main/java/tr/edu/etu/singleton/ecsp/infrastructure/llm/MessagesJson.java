package tr.edu.etu.singleton.ecsp.infrastructure.llm;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.MissingNode;
import tools.jackson.databind.node.ObjectNode;
import tr.edu.etu.singleton.ecsp.kernel.LlmCallMetadata;
import tr.edu.etu.singleton.ecsp.port.LlmInvalidOutputException;
import tr.edu.etu.singleton.ecsp.port.LlmRequest;
import tr.edu.etu.singleton.ecsp.port.LlmResponse;
import tr.edu.etu.singleton.ecsp.port.LlmTransientException;
import tr.edu.etu.singleton.ecsp.port.LlmTruncatedException;
import tr.edu.etu.singleton.ecsp.port.LlmUnavailableException;
import tr.edu.etu.singleton.ecsp.port.ModelSelection;
import tr.edu.etu.singleton.ecsp.port.PriceTable;

/** Messages API JSON mapping for ClaudeLlmAdapter and ClaudeBatchLlmAdapter. Immutable and thread-safe. Not a pattern participant (helper of the Adapters). */
public final class MessagesJson {
  private static final System.Logger LOG = System.getLogger(MessagesJson.class.getName());

  /** DEC-GW-17: above this many prompt tokens the long-prompt rate card applies. */
  static final int LONG_PROMPT_TOKENS = 100_000;

  /** DEC-GW-17: the long-prompt card is exactly 5x every rate of the configured (standard) card. */
  static final BigDecimal LONG_PROMPT_FACTOR = BigDecimal.valueOf(5);

  /** DEC-GW-17: Message Batches results cost half of every token class. */
  static final BigDecimal BATCH_FACTOR = new BigDecimal("0.5");

  private final JsonMapper mapper = JsonMapper.builder().build();
  private final SchemaTransformer schemas;
  private final boolean promptCacheEnabled;

  public MessagesJson(SchemaTransformer schemas, boolean promptCacheEnabled) {
    this.schemas = Objects.requireNonNull(schemas);
    this.promptCacheEnabled = promptCacheEnabled;
  }

  /** 10.6.2: the request body as text (synchronous transport). */
  public String toMessagesBody(LlmRequest request) {
    return mapper.writeValueAsString(toMessagesNode(request));
  }

  /**
   * 10.6.2: the request body as a tree (also the "params" of a batch item, 10.12). Never adds thinking, temperature,
   * top_p, top_k, fallbacks or an assistant turn; the static system block comes first and carries the cache breakpoint (E-2).
   */
  public ObjectNode toMessagesNode(LlmRequest request) {
    ModelSelection m = request.model();
    ObjectNode root = mapper.createObjectNode();
    root.put("model", m.model());
    root.put("max_tokens", m.maxTokens());
    ObjectNode system = root.putArray("system").addObject();
    system.put("type", "text");
    system.put("text", request.prompt().system());
    if (promptCacheEnabled) system.putObject("cache_control").put("type", "ephemeral");
    ObjectNode user = root.putArray("messages").addObject();
    user.put("role", "user");
    user.put("content", request.prompt().user());
    ObjectNode output = root.putObject("output_config");
    output.put("effort", m.effort()); // always (DEC-LLM-EFFORT)
    ObjectNode format = output.putObject("format");
    format.put("type", "json_schema");
    format.set("schema", schemas.providerSchema(request.schemaId())); // shared, never mutated
    return root;
  }

  /** 10.6.4: a Messages API message (HTTP 200 body, or the "message" of a succeeded batch result) -> answer, or the exception of rules A1 and A5. */
  public LlmResponse fromMessage(
      LlmRequest request,
      String body,
      String requestIdHeader /* nullable */,
      long latencyMs,
      PriceTable prices,
      boolean batch) {
    return fromMessage(request, parse(body), requestIdHeader, latencyMs, prices, batch);
  }

  LlmResponse fromMessage(
      LlmRequest request,
      JsonNode root,
      String requestIdHeader /* nullable */,
      long latencyMs,
      PriceTable prices,
      boolean batch) {
    if (!root.isObject() || !"message".equals(root.path("type").asString("")))
      throw new LlmTransientException("ERR-LLM-IO", null);
    StringBuilder text = new StringBuilder();
    for (JsonNode block : root.path("content"))
      if ("text".equals(block.path("type").asString("")))
        text.append(block.path("text").asString(""));
    JsonNode usage = root.path("usage");
    int in = count(usage, "input_tokens"), out = count(usage, "output_tokens");
    int cacheRead = count(usage, "cache_read_input_tokens"),
        cacheWrite = count(usage, "cache_creation_input_tokens");
    String bodyId = root.path("id").asString("");
    String providerRequestId =
        requestIdHeader != null && !requestIdHeader.isBlank()
            ? requestIdHeader
            : bodyId.isBlank() ? null : bodyId;
    String stopReason = root.path("stop_reason").asString("");
    boolean answered = stopReason.equals("end_turn") || stopReason.equals("stop_sequence");
    ModelSelection m = request.model();
    BigDecimal cost = prices.costUsd(m.model(), in, out, cacheRead, cacheWrite);
    if ((long) in + cacheRead + cacheWrite > LONG_PROMPT_TOKENS) { // A8, DEC-GW-17
      LOG.log(
          System.Logger.Level.WARNING,
          "event=llm.price.long-prompt requestId="
              + request.requestId()
              + " tokens="
              + ((long) in + cacheRead + cacheWrite));
      cost =
          cost.multiply(LONG_PROMPT_FACTOR)
              .setScale(LlmCallMetadata.COST_SCALE, RoundingMode.HALF_UP);
    }
    if (batch)
      cost = cost.multiply(BATCH_FACTOR).setScale(LlmCallMetadata.COST_SCALE, RoundingMode.HALF_UP);
    LlmCallMetadata meta =
        new LlmCallMetadata(
            m.provider(),
            m.model(),
            request.promptId(),
            request.promptVersion(),
            request.inputHash(),
            answered ? text.toString() : null,
            in,
            out,
            cacheRead,
            cacheWrite,
            cost,
            false,
            1,
            latencyMs,
            providerRequestId);
    return switch (stopReason) {
      case "end_turn", "stop_sequence" -> new LlmResponse(text.toString(), meta);
      case "refusal" -> {
        LOG.log(
            System.Logger.Level.INFO,
            "event=llm.refusal requestId="
                + request.requestId()
                + " category="
                + root.path("stop_details").path("category").asString("none"));
        throw new LlmInvalidOutputException("ERR-LLM-REFUSED", "REFUSED", List.of(meta));
      }
      case "max_tokens" -> throw new LlmTruncatedException(List.of(meta));
      default ->
          throw new LlmInvalidOutputException(
              "ERR-LLM-INVALID-OUTPUT", "STOP_REASON", List.of(meta));
    };
  }

  public boolean isSpendLimit(String body) {
    return "enforced_spend_limit_reached"
        .equals(error(body).path("details").path("error_code").asString(""));
  }

  public boolean isQuota(String body) {
    return message(body).contains("spend limit");
  }

  public boolean isUsageLimit(String body) {
    String msg = message(body);
    return msg.contains("specified api usage limits")
        || msg.contains("specified workspace api usage limits")
        || msg.contains("credit balance is too low");
  }

  /** 10.12: the submit body of a batch with one item, {@code {"requests":[{"custom_id", "params"}]}}. */
  String batchBody(String customId, LlmRequest request) {
    ObjectNode root = mapper.createObjectNode();
    ObjectNode item = root.putArray("requests").addObject();
    item.put("custom_id", customId);
    item.set("params", toMessagesNode(request));
    return mapper.writeValueAsString(root);
  }

  /** 10.12: the {@code id} of a batch object; blank or {@code type != "message_batch"} -> ERR-LLM-IO. */
  String batchId(String body) {
    JsonNode root = parse(body);
    String id = root.path("id").asString("");
    if (id.isBlank() || !"message_batch".equals(root.path("type").asString("")))
      throw new LlmTransientException("ERR-LLM-IO", null);
    return id;
  }

  /** 10.12: {@code results_url} once {@code processing_status} is {@code ended}, else null; ended without a URL -> ERR-LLM-IO. */
  String resultsUrlIfEnded(String body) {
    JsonNode root = parse(body);
    if (!"ended".equals(root.path("processing_status").asString(""))) return null;
    String url = root.path("results_url").asString("");
    if (url.isBlank()) throw new LlmTransientException("ERR-LLM-IO", null);
    return url;
  }

  /**
   * 10.12 Result row: the JSON Lines result of a one-item batch. {@code succeeded} -> the 10.6.4 mapping at half price
   * (the batch id is the provider request id); {@code errored} with an {@code invalid_request_error} -> ERR-LLM-UNAVAILABLE;
   * any other {@code errored} and {@code canceled} -> ERR-LLM-IO; {@code expired} -> ERR-LLM-TIMEOUT; no line for customId
   * -> ERR-LLM-IO. The error type is read at {@code error.type} or, nested as the API sends it, {@code error.error.type}.
   */
  LlmResponse fromBatchResult(
      LlmRequest request,
      String jsonLines,
      String customId,
      String batchId,
      long latencyMs,
      PriceTable prices) {
    for (String line : (jsonLines == null ? "" : jsonLines).split("\n")) {
      if (line.isBlank()) continue;
      JsonNode item = parse(line.strip());
      if (!customId.equals(item.path("custom_id").asString(""))) continue;
      JsonNode result = item.path("result");
      return switch (result.path("type").asString("")) {
        case "succeeded" ->
            fromMessage(request, result.path("message"), batchId, latencyMs, prices, true);
        case "errored" -> {
          JsonNode error = result.path("error");
          String type = error.path("error").path("type").asString(error.path("type").asString(""));
          if ("invalid_request_error".equals(type))
            throw new LlmUnavailableException("ERR-LLM-UNAVAILABLE");
          throw new LlmTransientException("ERR-LLM-IO", null);
        }
        case "expired" -> throw new LlmTransientException("ERR-LLM-TIMEOUT", null);
        default -> throw new LlmTransientException("ERR-LLM-IO", null); // canceled, unknown
      };
    }
    throw new LlmTransientException("ERR-LLM-IO", null); // no line for customId
  }

  JsonNode parse(String body) {
    try {
      JsonNode n = mapper.readTree(body == null ? "" : body);
      return n == null ? MissingNode.getInstance() : n;
    } catch (JacksonException e) {
      return MissingNode.getInstance();
    }
  }

  private JsonNode error(String body) {
    return parse(body).path("error");
  }

  private String message(String body) {
    return error(body).path("message").asString("").toLowerCase(Locale.ROOT);
  }

  private static int count(JsonNode usage, String field) {
    return Math.max(0, usage.path(field).asInt(0));
  }
}
