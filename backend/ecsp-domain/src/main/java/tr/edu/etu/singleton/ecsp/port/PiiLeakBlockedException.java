package tr.edu.etu.singleton.ecsp.port;

import java.util.List;
import java.util.Objects;
import tr.edu.etu.singleton.ecsp.kernel.LlmCallMetadata;

/** Pattern: Sanitized Channel (boundary verdict) - PAT-21. Thrown by the PII guard; variable name and rule ids only, never matched text. */
public final class PiiLeakBlockedException extends LlmException {
  private final String variable;
  private final List<String> ruleIds;

  public PiiLeakBlockedException(String errorCode, String variable, List<String> ruleIds) {
    this(errorCode, variable, ruleIds, List.of());
  }

  private PiiLeakBlockedException(
      String errorCode, String variable, List<String> ruleIds, List<LlmCallMetadata> attempts) {
    super(errorCode, attempts);
    this.variable = Objects.requireNonNull(variable);
    this.ruleIds = List.copyOf(ruleIds);
  }

  public String variable() {
    return variable;
  }

  public List<String> ruleIds() {
    return ruleIds;
  }

  @Override
  public PiiLeakBlockedException withPriorAttempts(List<LlmCallMetadata> prior) {
    return new PiiLeakBlockedException(errorCode(), variable, ruleIds, prepend(prior));
  }
}
