package tr.edu.etu.singleton.ecsp.infrastructure.llm;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** Provider-safe JSON Schemas for output_config.format. Built at startup from the pinned schemas (10.7.1). Not a pattern participant. */
public final class SchemaTransformer {
  static final Set<String> FAIL =
      Set.of(
          "oneOf",
          "not",
          "if",
          "then",
          "else",
          "dependentRequired",
          "dependentSchemas",
          "patternProperties",
          "unevaluatedProperties",
          "unevaluatedItems",
          "propertyNames",
          "contains",
          "minContains",
          "maxContains");
  static final Set<String> STRIP_SILENT =
      Set.of(
          "pattern",
          "$schema",
          "$id",
          "$comment",
          "title",
          "uniqueItems",
          "minProperties",
          "maxProperties");
  static final Set<String> FORMATS =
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
  static final int MAX_UNION_PROPERTIES = 16;

  private final JsonMapper mapper = JsonMapper.builder().build();
  private final Map<String, JsonNode> providerSchemas;

  public SchemaTransformer(String schemaRoot) {
    Map<String, JsonNode> m = new TreeMap<>();
    SchemaFiles.pinnedIds(schemaRoot)
        .forEach(
            (id, pin) ->
                m.put(
                    id,
                    transform(
                        id,
                        mapper.readTree(SchemaFiles.verifiedSchemaBytes(schemaRoot, id, pin)))));
    this.providerSchemas = Map.copyOf(m);
  }

  /** The transformed schema; an id without a schema pin in prompts.lock is a programming error. */
  public JsonNode providerSchema(String schemaId) {
    JsonNode s = providerSchemas.get(schemaId);
    if (s == null)
      throw new IllegalStateException(
          "schema " + schemaId + " is not pinned in " + SchemaFiles.LOCK_RESOURCE);
    return s;
  }

  /** Rules T1-T7 on a deep copy. Package-private for the conformance check of 10.14. */
  JsonNode transform(String id, JsonNode full) {
    JsonNode copy = full.deepCopy();
    int unions = walk(id, copy, "$");
    if (unions > MAX_UNION_PROPERTIES)
      throw new IllegalStateException(
          "schema " + id + " has " + unions + " union-typed properties; the provider allows 16");
    return copy;
  }

  /** Returns the number of union-typed properties found below node. */
  private int walk(String id, JsonNode node, String at) {
    if (!(node instanceof ObjectNode o)) return 0;
    for (String k : FAIL)
      if (o.has(k))
        throw new IllegalStateException(
            "schema " + id + " uses unsupported keyword " + k + " at " + at);
    if (o.has("$ref") && !o.get("$ref").asString("").startsWith("#"))
      throw new IllegalStateException("schema " + id + " uses an external $ref at " + at);
    if (o.has("additionalProperties")
        && !(o.get("additionalProperties").isBoolean()
            && !o.get("additionalProperties").asBoolean()))
      throw new IllegalStateException("schema " + id + " allows additional properties at " + at);
    List<String> notes = notesAndStrip(o);
    STRIP_SILENT.forEach(o::remove);
    if (!notes.isEmpty()) {
      String d = o.path("description").asString("");
      o.put("description", (d.isBlank() ? "" : d + " ") + "(" + String.join("; ", notes) + ")");
    }
    int unions = 0;
    if (o.path("type").asString("").equals("object") || o.has("properties")) {
      o.put("additionalProperties", false);
      var required = o.putArray("required");
      if (o.path("properties") instanceof ObjectNode props) {
        for (String name : props.propertyNames()) {
          required.add(name);
          JsonNode p = props.get(name);
          if (p.has("anyOf") || (p.path("type").isArray() && containsNull(p.path("type"))))
            unions++;
          unions += walk(id, p, at + "." + name);
        }
      }
    }
    if (o.has("items")) unions += walk(id, o.get("items"), at + "[*]");
    for (String arrayKey : List.of("prefixItems", "anyOf", "allOf"))
      for (JsonNode child : o.path(arrayKey)) unions += walk(id, child, at + "." + arrayKey);
    for (String mapKey : List.of("$defs", "definitions"))
      if (o.path(mapKey) instanceof ObjectNode defs)
        for (String name : defs.propertyNames())
          unions += walk(id, defs.get(name), at + "." + mapKey + "." + name);
    return unions;
  }

  /** T2/T4: removes the range/length/items/format keywords that the provider rejects and returns the notes in rule order. */
  private static List<String> notesAndStrip(ObjectNode o) {
    List<String> notes = new ArrayList<>();
    String min = text(o, "minimum"), max = text(o, "maximum");
    if (min != null && max != null) notes.add("range " + min + " to " + max);
    else if (min != null) notes.add("minimum " + min);
    else if (max != null) notes.add("maximum " + max);
    if (text(o, "exclusiveMinimum") != null)
      notes.add("greater than " + text(o, "exclusiveMinimum"));
    if (text(o, "exclusiveMaximum") != null) notes.add("less than " + text(o, "exclusiveMaximum"));
    if (text(o, "multipleOf") != null) notes.add("multiple of " + text(o, "multipleOf"));
    String minLen = text(o, "minLength"), maxLen = text(o, "maxLength");
    if (minLen != null && maxLen != null) notes.add(minLen + " to " + maxLen + " characters");
    else if (minLen != null) notes.add("at least " + minLen + " characters");
    else if (maxLen != null) notes.add("at most " + maxLen + " characters");
    if (o.has("minItems") && o.get("minItems").asInt(0) > 1) {
      notes.add("at least " + text(o, "minItems") + " items");
      o.put("minItems", 1);
    }
    if (text(o, "maxItems") != null) notes.add("at most " + text(o, "maxItems") + " items");
    String format = text(o, "format");
    if (format != null && !FORMATS.contains(format)) {
      notes.add("format " + format);
      o.remove("format");
    }
    for (String k :
        List.of(
            "minimum",
            "maximum",
            "exclusiveMinimum",
            "exclusiveMaximum",
            "multipleOf",
            "minLength",
            "maxLength",
            "maxItems")) o.remove(k);
    return notes;
  }

  private static String text(ObjectNode o, String key) {
    return o.has(key) ? o.get(key).asString() : null;
  }

  private static boolean containsNull(JsonNode types) {
    for (JsonNode t : types) if ("null".equals(t.asString(""))) return true;
    return false;
  }
}
