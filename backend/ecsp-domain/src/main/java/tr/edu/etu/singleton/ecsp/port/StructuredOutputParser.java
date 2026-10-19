package tr.edu.etu.singleton.ecsp.port;

/** Pattern: Adapter (Target) - PAT-07. JSON text -> port.llm DTO record. */
public interface StructuredOutputParser {
  /**
   * Maps json onto type (a record of package port.llm) per 11.12 P-1..P-5: snake_case names, case-insensitive enums,
   * unknown properties fail, floats are not coerced to int, an absent component takes its default (0, false, null).
   * Any mapping failure (unknown property, wrong type, unknown enum value, DTO compact-constructor rejection) throws
   * LlmSchemaViolationException(List.of(new Violation("SCHEMA", "$", "the answer does not map to the expected type")),
   * List.of()) (11.12 P-6): path "$" only, so no model-chosen name reaches the corrective text; attempts EMPTY,
   * because VerifiedOracle already recorded the response metadata before parsing (4.26.8).
   */
  <T> T parse(String json, Class<T> type);
}
