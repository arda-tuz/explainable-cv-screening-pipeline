package tr.edu.etu.singleton.ecsp.infrastructure.llm;

import com.networknt.schema.InputFormat;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.dialect.Dialects;
import java.nio.charset.StandardCharsets;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tr.edu.etu.singleton.ecsp.port.ResponseSchemaValidator;
import tr.edu.etu.singleton.ecsp.spec.Violation;

/** Pattern: Adapter (Adapter) - PAT-07. Target: ResponseSchemaValidator. Adaptee: networknt json-schema-validator 3.0.6 (draft 2020-12). */
public final class NetworkntSchemaValidator implements ResponseSchemaValidator {
  static final int MAX_VIOLATIONS = 20;
  private final JsonMapper mapper =
      JsonMapper.builder().enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build();
  private final Map<String, Schema>
      schemas; // compiled at construction, thread-safe (networknt README)

  public NetworkntSchemaValidator(String schemaRoot) {
    SchemaRegistry registry = SchemaRegistry.withDialect(Dialects.getDraft202012());
    Map<String, Schema> m = new TreeMap<>();
    SchemaFiles.pinnedIds(schemaRoot)
        .forEach(
            (id, pin) ->
                m.put(
                    id,
                    registry.getSchema(
                        new String(
                            SchemaFiles.verifiedSchemaBytes(schemaRoot, id, pin),
                            StandardCharsets.UTF_8),
                        InputFormat.JSON)));
    this.schemas = Map.copyOf(m);
  }

  @Override
  public List<Violation> validate(String schemaId, String json) {
    Schema schema = schemas.get(schemaId);
    if (schema == null)
      throw new IllegalStateException(
          "schema " + schemaId + " is not pinned in " + SchemaFiles.LOCK_RESOURCE);
    JsonNode instance;
    try {
      instance = mapper.readTree(json);
    } catch (JacksonException e) {
      return List.of(new Violation("SCHEMA", "$", "not valid JSON"));
    }
    if (instance == null || instance.isMissingNode())
      return List.of(new Violation("SCHEMA", "$", "not valid JSON"));
    return errorsOf(schema, instance).stream()
        .distinct()
        .sorted(Comparator.comparing(Violation::path).thenComparing(Violation::message))
        .limit(MAX_VIOLATIONS)
        .toList();
  }

  /** One Violation per networknt error: code SCHEMA, $-path of the instance location, {@code "keyword <k>"} (no instance value, J-9). */
  private static List<Violation> errorsOf(Schema schema, JsonNode instance) {
    return schema.validate(instance).stream()
        .map(
            e ->
                new Violation(
                    "SCHEMA",
                    dollarPath(e.getInstanceLocation().toString()),
                    "keyword " + e.getKeyword()))
        .toList();
  }

  private static final Pattern NAME = Pattern.compile("[a-z][a-z0-9_]{0,39}");
  private static final Pattern INDEX = Pattern.compile("[0-9]{1,3}");

  /**
   * JSON Pointer -> "$" path (11.2.3): "" or "/" -> "$"; "/skills/3/evidence" -> "$.skills[3].evidence".
   * Only NAME and INDEX segments are kept; the path is truncated before the first other segment
   * ("/skills/3/Ignore all" -> "$.skills[3]"), so no model-chosen key can travel into the corrective text.
   * A location in "$..." form (some library versions) is first converted to pointer form.
   */
  static String dollarPath(String location) {
    if (location == null || location.isEmpty() || location.equals("/") || location.equals("$"))
      return "$";
    String pointer =
        location.startsWith("$")
            ? location.substring(1).replaceAll("\\[([0-9]+)\\]", "/$1").replace('.', '/')
            : location;
    StringBuilder sb = new StringBuilder("$");
    for (String raw : pointer.substring(pointer.startsWith("/") ? 1 : 0).split("/", -1)) {
      String seg = raw.replace("~1", "/").replace("~0", "~");
      if (INDEX.matcher(seg).matches()) sb.append('[').append(seg).append(']');
      else if (NAME.matcher(seg).matches()) sb.append('.').append(seg);
      else break; // unknown shape: stop here
    }
    return sb.toString();
  }
}
