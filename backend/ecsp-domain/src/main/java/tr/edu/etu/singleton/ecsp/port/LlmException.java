package tr.edu.etu.singleton.ecsp.port;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import tr.edu.etu.singleton.ecsp.kernel.LlmCallMetadata;

/** The sealed LLM failure family (DEC-PAT-11, DEC-PAT-12). Message = error code only (J-9); stack trace kept for debugging. */
public abstract sealed class LlmException extends RuntimeException
    permits LlmUnavailableException,
        LlmTransientException,
        LlmInvalidOutputException,
        PiiLeakBlockedException {
  private final String errorCode;
  private final List<LlmCallMetadata> attempts;

  protected LlmException(String errorCode, List<LlmCallMetadata> attempts) {
    super(errorCode);
    this.errorCode = Objects.requireNonNull(errorCode);
    this.attempts = List.copyOf(attempts);
  }

  public final String errorCode() {
    return errorCode;
  }

  public final List<LlmCallMetadata> attempts() {
    return attempts;
  }

  /** Same failure (same concrete type, same code), with the attempts the caller already paid for in front. */
  public abstract LlmException withPriorAttempts(List<LlmCallMetadata> prior);

  protected final List<LlmCallMetadata> prepend(List<LlmCallMetadata> prior) {
    List<LlmCallMetadata> all = new ArrayList<>(prior);
    all.addAll(attempts);
    return all;
  }
}
