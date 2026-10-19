package tr.edu.etu.singleton.ecsp.port;

import java.util.List;
import tr.edu.etu.singleton.ecsp.kernel.LlmCallMetadata;
import tr.edu.etu.singleton.ecsp.spec.Violation;

/** Pattern: Verified Oracle (structural rejection) - PAT-20. Structural violation found by SchemaValidatingLlmClient or the parser adapter; becomes a Rejected verdict in the oracle. */
public final class LlmSchemaViolationException extends LlmInvalidOutputException {
  private final List<Violation> violations;

  public LlmSchemaViolationException(List<Violation> violations, List<LlmCallMetadata> attempts) {
    super("ERR-LLM-INVALID-OUTPUT", "SCHEMA", attempts);
    this.violations = List.copyOf(violations);
  }

  public List<Violation> violations() {
    return violations;
  }

  @Override
  public LlmSchemaViolationException withPriorAttempts(List<LlmCallMetadata> prior) {
    return new LlmSchemaViolationException(violations, prepend(prior));
  }
}
