package tr.edu.etu.singleton.ecsp.port;

import java.util.List;
import tr.edu.etu.singleton.ecsp.kernel.LlmCallMetadata;

public non-sealed class LlmUnavailableException extends LlmException {
  public LlmUnavailableException(String errorCode) {
    this(errorCode, List.of());
  }

  public LlmUnavailableException(String errorCode, List<LlmCallMetadata> attempts) {
    super(errorCode, attempts);
  }

  @Override
  public LlmUnavailableException withPriorAttempts(List<LlmCallMetadata> prior) {
    return new LlmUnavailableException(errorCode(), prepend(prior));
  }
}
