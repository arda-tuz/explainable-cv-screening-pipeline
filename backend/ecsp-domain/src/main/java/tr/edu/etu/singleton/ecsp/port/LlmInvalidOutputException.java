package tr.edu.etu.singleton.ecsp.port;

import java.util.List;
import java.util.Objects;
import tr.edu.etu.singleton.ecsp.kernel.LlmCallMetadata;

public non-sealed class LlmInvalidOutputException extends LlmException {
  private final String ruleCodes; // comma-joined fixed vocabulary, e.g. "EVIDENCE_NOT_FOUND"

  public LlmInvalidOutputException(
      String errorCode, String ruleCodes, List<LlmCallMetadata> attempts) {
    super(errorCode, attempts);
    this.ruleCodes = Objects.requireNonNull(ruleCodes);
  }

  public final String ruleCodes() {
    return ruleCodes;
  }

  @Override
  public LlmInvalidOutputException withPriorAttempts(List<LlmCallMetadata> prior) {
    return new LlmInvalidOutputException(errorCode(), ruleCodes, prepend(prior));
  }
}
