package tr.edu.etu.singleton.ecsp.port;

import java.util.List;
import tr.edu.etu.singleton.ecsp.spec.Violation;

/** Pattern: Adapter (Target) - PAT-07. Full JSON Schema (draft 2020-12) validation of an LLM answer. */
public interface ResponseSchemaValidator {
  /**
   * Violations of the FULL schema file of schemaId (ranges, lengths and item counts included), code "SCHEMA",
   * path "$..." of the instance location built only from "$", ".name" (name matching [a-z][a-z0-9_]{0,39}) and
   * "[index]" segments, truncated before the first other segment (11.2.3), message {@code "keyword <k>"} only
   * (never instance values, J-9); duplicates removed, sorted by path then message, at most 20. Empty list = valid.
   * Unparsable JSON = one violation ("SCHEMA", "$", "not valid JSON").
   * An unknown schemaId is a programming error: IllegalStateException.
   */
  List<Violation> validate(String schemaId, String json);
}
