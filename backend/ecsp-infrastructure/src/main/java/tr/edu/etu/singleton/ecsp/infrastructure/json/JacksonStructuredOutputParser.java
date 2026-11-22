package tr.edu.etu.singleton.ecsp.infrastructure.json;

import java.util.List;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.MapperFeature;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.json.JsonMapper;
import tr.edu.etu.singleton.ecsp.port.LlmSchemaViolationException;
import tr.edu.etu.singleton.ecsp.port.StructuredOutputParser;
import tr.edu.etu.singleton.ecsp.spec.Violation;

/** Pattern: Adapter (Adapter) - PAT-07. Target: StructuredOutputParser. Adaptee: Jackson 3 JsonMapper (strict, 11.12). */
public final class JacksonStructuredOutputParser implements StructuredOutputParser {
  private static final String DTO_PACKAGE = "tr.edu.etu.singleton.ecsp.port.llm";

  /** 11.12 P-6: fixed text; never the JSON, a property name or Jackson's message (which quotes input values). */
  static final Violation NOT_MAPPABLE =
      new Violation("SCHEMA", "$", "the answer does not map to the expected type");

  private final JsonMapper mapper =
      JsonMapper.builder()
          .propertyNamingStrategy(
              PropertyNamingStrategies.SNAKE_CASE) // P-1: requirement_id <-> requirementId
          .enable(MapperFeature.ACCEPT_CASE_INSENSITIVE_ENUMS) // P-2: enum casing is not guaranteed
          .enable(
              DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES) // P-3 (Jackson 3 default is false)
          .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT) // P-3: "score": 7.5 fails
          .disable(
              DeserializationFeature
                  .FAIL_ON_MISSING_CREATOR_PROPERTIES) // P-4: bookkeeping components are absent
          .disable(DeserializationFeature.FAIL_ON_NULL_CREATOR_PROPERTIES) // P-4
          .disable(
              DeserializationFeature
                  .FAIL_ON_NULL_FOR_PRIMITIVES) // P-4: absent int/boolean -> 0/false
          .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
          .build();

  @Override
  public <T> T parse(String json, Class<T> type) {
    if (!type.getPackageName().equals(DTO_PACKAGE))
      throw new IllegalArgumentException(
          "only port.llm DTO records are parsed: " + type.getName()); // programming error
    try {
      return mapper.readValue(json, type); // P-5: canonical constructor
    } catch (JacksonException e) { // incl. compact-constructor rejections (wrapped)
      throw new LlmSchemaViolationException(List.of(NOT_MAPPABLE), List.of());
    }
  }
}
