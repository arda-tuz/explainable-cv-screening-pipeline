package tr.edu.etu.singleton.ecsp.application.job;

import tr.edu.etu.singleton.ecsp.history.MissingRecordException;
import tr.edu.etu.singleton.ecsp.history.MissingSnapshotException;
import tr.edu.etu.singleton.ecsp.kernel.Invariants;
import tr.edu.etu.singleton.ecsp.lifecycle.LifecycleViolationException;
import tr.edu.etu.singleton.ecsp.port.ConcurrentUpdateException;
import tr.edu.etu.singleton.ecsp.port.LlmException;
import tr.edu.etu.singleton.ecsp.port.NotFoundException;

/** Error code of an unexpected exception for outcomes and failure records (J-9: never a free-text message). Not a pattern participant. */
public final class ErrorCodes {
  private static final String FALLBACK = "ERR-STAGE-FAILED";

  private ErrorCodes() {}

  public static String of(RuntimeException e) {
    return switch (e) {
      case MissingSnapshotException m -> m.errorCode();
      case MissingRecordException m -> m.errorCode();
      case ConcurrentUpdateException c -> c.errorCode();
      case NotFoundException n -> n.errorCode();
      case LifecycleViolationException l -> l.errorCode();
      case LlmException l -> l.errorCode(); // never expected here: the template maps it (6.6)
      default -> leadingCode(e.getMessage());
    };
  }

  /** First whitespace-separated token if it is an ERR- code (e.g. "ERR-TRAIL-NOT-CONTINUABLE"); ERR-INVARIANT is internal. */
  private static String leadingCode(String message) {
    if (message == null || message.isBlank()) return FALLBACK;
    String token = message.strip().split("\\s+", 2)[0];
    return Invariants.ERROR_CODE.matcher(token).matches() && !token.equals("ERR-INVARIANT")
        ? token
        : FALLBACK;
  }
}
