package tr.edu.etu.singleton.ecsp.port;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import tr.edu.etu.singleton.ecsp.kernel.LlmCallMetadata;

/** Between adapter and RetryingLlmClient only; a leak maps to LLM_UNAVAILABLE (PAT-01). */
public final class LlmTransientException extends LlmException {
  private final Duration retryAfter; // nullable (J-13)

  public LlmTransientException(String errorCode, Duration retryAfter) {
    this(errorCode, retryAfter, List.of());
  }

  private LlmTransientException(
      String errorCode, Duration retryAfter, List<LlmCallMetadata> attempts) {
    super(errorCode, attempts);
    this.retryAfter = retryAfter;
  }

  public Optional<Duration> retryAfter() {
    return Optional.ofNullable(retryAfter);
  }

  @Override
  public LlmTransientException withPriorAttempts(List<LlmCallMetadata> prior) {
    return new LlmTransientException(errorCode(), retryAfter, prepend(prior));
  }
}
