package tr.edu.etu.singleton.ecsp.e2e.support;

import com.github.tomakehurst.wiremock.http.HttpHeader;
import com.github.tomakehurst.wiremock.http.HttpHeaders;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import tools.jackson.databind.JsonNode;
import tr.edu.etu.singleton.ecsp.infrastructure.llm.SchemaKeywords;

/**
 * What the real Messages API would reject (CC-1..CC-3, CC-5..CC-10) plus ECSP's own request-shape rules CC-4 and CC-11
 * (18.3.3). The fake Claude checks every request and answers the first violation with HTTP 400. Not pattern code.
 */
public final class ClaudeContract {
  /** The only model of ECSP (DEC-LLM-MODEL). */
  static final String MODEL = "claude-haiku-5-5";

  static final String API_VERSION = "2023-06-01";

  private static final List<String> REQUIRED_HEADERS =
      List.of("x-api-key", "anthropic-version", "content-type", "accept");

  private static final Set<String> ALLOWED_PROPERTIES =
      Set.of("model", "max_tokens", "system", "messages", "thinking", "output_config");

  private static final List<String> REQUIRED_PROPERTIES =
      List.of("model", "max_tokens", "system", "messages", "output_config");

  private static final List<String> NEVER_SENT =
      List.of(
          "temperature",
          "top_p",
          "top_k",
          "stop_sequences",
          "tools",
          "tool_choice",
          "stream",
          "metadata",
          "service_tier",
          "inference_geo");

  private static final Pattern LONG_BASE64 = Pattern.compile("[A-Za-z0-9+/=]{1025,}");

  /** T2 of 10.7.2: range, length and item-count keywords that SchemaTransformer always removes. */
  private static final Set<String> T2_REMOVED =
      Set.of(
          "minimum",
          "maximum",
          "exclusiveMinimum",
          "exclusiveMaximum",
          "multipleOf",
          "minLength",
          "maxLength",
          "maxItems");

  /** T2 of 10.7.2: the {@code format} values the provider accepts ({@code SchemaTransformer.FORMATS}). */
  private static final Set<String> FORMATS =
      Set.of(
          "date-time",
          "time",
          "date",
          "duration",
          "email",
          "hostname",
          "uri",
          "ipv4",
          "ipv6",
          "uuid");

  /** Expected {@code max_tokens} and effective effort of one stage (CC-9, CC-11). */
  public record StageExpectation(int maxTokens, String effort) {
    public StageExpectation {
      if (maxTokens < 1) throw new IllegalArgumentException("maxTokens must be positive");
      Objects.requireNonNull(effort);
    }
  }

  private static volatile Map<String, StageExpectation> stageExpectations = Map.of();

  /**
   * CC-1: the key of every Spring context created so far (the default context: the content of {@code e2e/test.apikey});
   * empty = any non-blank key. A set, because cached contexts with their own key file (E2E-108) live side by side.
   */
  private static final Set<String> ACCEPTED_KEYS =
      java.util.concurrent.ConcurrentHashMap.newKeySet();

  private ClaudeContract() {}

  /** Prompt id -> expected values, read from the bound {@code EcspProperties} by {@code E2eSupportConfiguration}. */
  public static void expectStageSettings(Map<String, StageExpectation> expectations) {
    stageExpectations = Map.copyOf(expectations);
  }

  /** CC-1: accepts the key of one Spring context (called by {@code E2eSupportConfiguration}). */
  static void acceptApiKey(String key) {
    ACCEPTED_KEYS.add(Objects.requireNonNull(key));
  }

  /** The first violated rule in the order CC-1, CC-3, CC-2, CC-4..CC-11, as the {@code error.message} text. */
  public static Optional<String> firstViolation(HttpHeaders headers, JsonNode body) {
    Objects.requireNonNull(headers);
    if (body == null || !body.isObject()) return Optional.of("body is not a JSON object");
    String v = headersRule(headers, body);
    if (v == null) v = neverSent(body);
    if (v == null) v = propertySet(body);
    if (v == null) v = system(body);
    if (v == null) v = messages(body);
    if (v == null) v = thinking(body);
    if (v == null) v = outputSchema(body);
    if (v == null) v = model(body);
    if (v == null) v = maxTokens(body);
    if (v == null) v = noImages(body);
    if (v == null) v = effort(body);
    return Optional.ofNullable(v);
  }

  /** {@code body.messages[0].content} as a string ("" when absent; CC-5 guarantees a string for valid requests). */
  public static String userText(JsonNode body) {
    JsonNode content = body == null ? null : body.path("messages").path(0).path("content");
    return content != null && content.isString() ? content.asString() : "";
  }

  // CC-1
  private static String headersRule(HttpHeaders headers, JsonNode body) {
    for (String h : REQUIRED_HEADERS)
      if (!headers.getHeader(h).isPresent() || headers.getHeader(h).firstValue().isBlank())
        return "missing header " + h;
    String key = headers.getHeader("x-api-key").firstValue();
    if (!ACCEPTED_KEYS.isEmpty() && !ACCEPTED_KEYS.contains(key)) return "invalid x-api-key";
    if (!API_VERSION.equals(headers.getHeader("anthropic-version").firstValue()))
      return "missing header anthropic-version";
    if (!isJson(headers.getHeader("content-type").firstValue()))
      return "missing header content-type";
    if (!isJson(headers.getHeader("accept").firstValue())) return "missing header accept";
    for (HttpHeader h : headers.all())
      if (!h.keyEquals("x-api-key")) {
        if (h.key()
            .toLowerCase(java.util.Locale.ROOT)
            .contains(key.toLowerCase(java.util.Locale.ROOT)))
          return "API key outside x-api-key"; // header names are case-insensitive
        for (String value : h.values()) if (value.contains(key)) return "API key outside x-api-key";
      }
    for (String s : strings(body)) if (s.contains(key)) return "API key outside x-api-key";
    for (JsonNode n : nodes(body))
      for (String name : n.propertyNames())
        if (name.contains(key)) return "API key outside x-api-key";
    return null;
  }

  private static boolean isJson(String mediaType) {
    String t = mediaType.strip().toLowerCase(java.util.Locale.ROOT);
    return t.equals("application/json") || t.startsWith("application/json;");
  }

  // CC-3 (before CC-2 so that the more specific text wins)
  private static String neverSent(JsonNode body) {
    for (String p : NEVER_SENT)
      if (body.has(p)) return p + " is not supported on " + body.path("model").asString("");
    return null;
  }

  // CC-2
  private static String propertySet(JsonNode body) {
    for (String p : body.propertyNames())
      if (!ALLOWED_PROPERTIES.contains(p)) return "unexpected property " + p;
    for (String p : REQUIRED_PROPERTIES) if (!body.has(p)) return "missing property " + p;
    return null;
  }

  // CC-4
  private static String system(JsonNode body) {
    JsonNode system = body.path("system");
    if (!system.isArray() || system.isEmpty())
      return "system must be a non-empty array of text blocks";
    for (JsonNode block : system)
      if (!block.isObject()
          || !"text".equals(block.path("type").asString(""))
          || !block.path("text").isString())
        return "system must be a non-empty array of text blocks";
    JsonNode lastMarker = system.get(system.size() - 1).path("cache_control");
    if (!isEphemeral(lastMarker)) return "static prefix not marked for caching";
    int markers = 0;
    for (JsonNode n : nodes(body)) if (n.isObject() && n.has("cache_control")) markers++;
    if (markers != 1) return "unexpected cache_control";
    return null;
  }

  private static boolean isEphemeral(JsonNode marker) {
    return marker.isObject()
        && marker.size() == 1
        && "ephemeral".equals(marker.path("type").asString(""));
  }

  // CC-5
  private static String messages(JsonNode body) {
    JsonNode messages = body.path("messages");
    if (!messages.isArray()
        || messages.size() != 1
        || !"user".equals(messages.path(0).path("role").asString(""))
        || !messages.path(0).path("content").isString())
      return "assistant prefill is not supported";
    return null;
  }

  // CC-6
  private static String thinking(JsonNode body) {
    if (!body.has("thinking")) return null;
    JsonNode t = body.path("thinking");
    if (t.isObject() && t.size() == 1 && "adaptive".equals(t.path("type").asString("")))
      return null;
    return "budget_tokens is not supported on " + MODEL;
  }

  // CC-7
  private static String outputSchema(JsonNode body) {
    JsonNode format = body.path("output_config").path("format");
    if (!"json_schema".equals(format.path("type").asString("")))
      return "output_config.format.type must be json_schema";
    JsonNode schema = format.path("schema");
    if (!schema.isObject()) return "output_config.format.schema must be an object";
    return schemaNode(schema, "$");
  }

  /** Walks the schema the way SchemaTransformer does (10.7.2): keywords on schema nodes, names inside maps. */
  private static String schemaNode(JsonNode node, String at) {
    if (!node.isObject()) return null;
    for (String k : node.propertyNames())
      if (SchemaKeywords.fail().contains(k)
          || SchemaKeywords.stripSilent().contains(k)
          || T2_REMOVED.contains(k)) return "schema keyword " + k + " is not supported at " + at;
    if (node.has("minItems") && node.path("minItems").asInt(-1) > 1)
      return "schema keyword minItems above 1 is not supported at " + at;
    if (node.has("format") && !FORMATS.contains(node.path("format").asString("")))
      return "schema format " + node.path("format").asString("") + " is not supported at " + at;
    if ("object".equals(node.path("type").asString("")) || node.has("properties")) {
      JsonNode additional = node.path("additionalProperties");
      if (!additional.isBoolean() || additional.asBoolean())
        return "additionalProperties must be false at " + at;
      Set<String> names = new HashSet<>(node.path("properties").propertyNames());
      Set<String> required = new HashSet<>();
      for (JsonNode r : node.path("required")) required.add(r.asString(""));
      if (!required.equals(names) || node.path("required").size() != names.size())
        return "required must list every property at " + at;
      for (String name : names) {
        String v = schemaNode(node.path("properties").path(name), at + "." + name);
        if (v != null) return v;
      }
    }
    if (node.has("items")) {
      String v = schemaNode(node.path("items"), at + "[*]");
      if (v != null) return v;
    }
    for (String arrayKey : List.of("prefixItems", "anyOf", "allOf"))
      for (JsonNode child : node.path(arrayKey)) {
        String v = schemaNode(child, at + "." + arrayKey);
        if (v != null) return v;
      }
    for (String mapKey : List.of("$defs", "definitions"))
      for (String name : node.path(mapKey).propertyNames()) {
        String v = schemaNode(node.path(mapKey).path(name), at + "." + mapKey + "." + name);
        if (v != null) return v;
      }
    return null;
  }

  // CC-8
  private static String model(JsonNode body) {
    String m = body.path("model").asString("");
    return MODEL.equals(m) ? null : "model " + m + " is not available for this key";
  }

  // CC-9
  private static String maxTokens(JsonNode body) {
    JsonNode n = body.path("max_tokens");
    if (!n.isIntegralNumber() || n.asLong() < 1) return "max_tokens must be a positive integer";
    StageExpectation e = expectation(body);
    if (e == null) return null;
    long value = n.asLong();
    return value == e.maxTokens() || value == 2L * e.maxTokens()
        ? null
        : "max_tokens " + value + " does not match the configured stage value " + e.maxTokens();
  }

  // CC-10
  private static String noImages(JsonNode body) {
    for (JsonNode n : nodes(body))
      if (n.isObject() && "image".equals(n.path("type").asString("")))
        return "image content is not allowed";
    for (String s : strings(body))
      if (LONG_BASE64.matcher(s).find()) return "base64 data is not allowed";
    return null;
  }

  // CC-11
  private static String effort(JsonNode body) {
    JsonNode effort = body.path("output_config").path("effort");
    if (!effort.isString() || effort.asString().isBlank()) return "effort missing or wrong";
    StageExpectation e = expectation(body);
    if (e != null && !e.effort().equals(effort.asString())) return "effort missing or wrong";
    return null;
  }

  private static StageExpectation expectation(JsonNode body) {
    return StageDetector.promptId(body).map(stageExpectations::get).orElse(null);
  }

  /** Every node of the tree, depth-first. */
  private static List<JsonNode> nodes(JsonNode root) {
    List<JsonNode> out = new ArrayList<>();
    collect(root, out);
    return out;
  }

  private static void collect(JsonNode n, List<JsonNode> out) {
    out.add(n);
    for (JsonNode child : n) collect(child, out);
  }

  /** Every string value of the tree. */
  private static List<String> strings(JsonNode root) {
    List<String> out = new ArrayList<>();
    for (JsonNode n : nodes(root)) if (n.isString()) out.add(n.asString());
    return out;
  }
}
