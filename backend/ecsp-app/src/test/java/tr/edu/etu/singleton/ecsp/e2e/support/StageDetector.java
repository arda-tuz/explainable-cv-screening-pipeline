package tr.edu.etu.singleton.ecsp.e2e.support;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import tools.jackson.databind.JsonNode;

/**
 * DEC-TEST-02: identifies the prompt of a captured Messages API request by JSON equality of {@code
 * output_config.format.schema} with the provider schemas, with the sorted top-level {@code required} set as fallback.
 * Not pattern code.
 */
public final class StageDetector {
  /** The four LLM prompts of ECSP, in stage order (3, 4, 5, 6). */
  static final List<String> PROMPT_IDS =
      List.of("skill-extraction", "requirement-matching", "rubric-scoring", "justification");

  /** Stage selector key of DEC-TEST-07: a top-level property that only this prompt's schema has. */
  static final Map<String, String> SELECTOR_KEYS =
      Map.of(
          "skill-extraction", "skills",
          "requirement-matching", "verdicts",
          "rubric-scoring", "criteria",
          "justification", "headline");

  private static final Map<String, JsonNode> PROVIDER_SCHEMAS = providerSchemas();

  private static final Map<Set<String>, String> BY_REQUIRED =
      Map.of(
          Set.of("document_flags", "education", "experience", "projects", "skills", "text_quality"),
          "skill-extraction",
          Set.of("relevant_experience_ids", "verdicts"),
          "requirement-matching",
          Set.of("criteria"),
          "rubric-scoring",
          Set.of("gaps", "headline", "strengths", "summary"),
          "justification");

  private StageDetector() {}

  /** The prompt id of the request body, or empty when the schema matches no ECSP prompt. */
  public static Optional<String> promptId(JsonNode body) {
    if (body == null) return Optional.empty();
    JsonNode schema = body.path("output_config").path("format").path("schema");
    if (!schema.isObject()) return Optional.empty();
    for (Map.Entry<String, JsonNode> e : PROVIDER_SCHEMAS.entrySet())
      if (e.getValue().equals(schema)) return Optional.of(e.getKey());
    Set<String> required = new TreeSet<>();
    for (JsonNode n : schema.path("required")) required.add(n.asString(""));
    return Optional.ofNullable(BY_REQUIRED.get(required));
  }

  private static Map<String, JsonNode> providerSchemas() {
    Map<String, JsonNode> m = new LinkedHashMap<>();
    for (String id : PROMPT_IDS)
      m.put(id, FakeClaudeTransformer.SCHEMAS.providerSchema(id + ".v1"));
    return Map.copyOf(m);
  }
}
