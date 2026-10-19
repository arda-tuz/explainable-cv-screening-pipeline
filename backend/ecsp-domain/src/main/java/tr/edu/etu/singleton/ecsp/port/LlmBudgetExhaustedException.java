package tr.edu.etu.singleton.ecsp.port;

import java.util.List;
import tr.edu.etu.singleton.ecsp.kernel.LlmCallMetadata;

public final class LlmBudgetExhaustedException extends LlmUnavailableException {
  public LlmBudgetExhaustedException(String errorCode) {
    this(errorCode, List.of());
  }

  public LlmBudgetExhaustedException(String errorCode, List<LlmCallMetadata> attempts) {
    super(errorCode, attempts);
  }

  @Override
  public LlmBudgetExhaustedException withPriorAttempts(
      List<LlmCallMetadata> prior) { // subtype survives the re-throw
    return new LlmBudgetExhaustedException(errorCode(), prepend(prior));
  }
}
