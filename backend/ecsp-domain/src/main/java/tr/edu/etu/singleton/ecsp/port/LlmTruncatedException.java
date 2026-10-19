package tr.edu.etu.singleton.ecsp.port;

import java.util.List;
import tr.edu.etu.singleton.ecsp.kernel.LlmCallMetadata;

/** stop_reason "max_tokens"; retried once with doubled max tokens by the oracle (DEC-PAT-38). */
public final class LlmTruncatedException extends LlmInvalidOutputException {
  public LlmTruncatedException(List<LlmCallMetadata> attempts) {
    super("ERR-LLM-TRUNCATED", "TRUNCATED", attempts);
  }

  @Override
  public LlmTruncatedException withPriorAttempts(List<LlmCallMetadata> prior) {
    return new LlmTruncatedException(prepend(prior));
  }
}
