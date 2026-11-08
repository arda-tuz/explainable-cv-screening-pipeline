package tr.edu.etu.singleton.ecsp.lifecycle;

import java.util.Objects;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationStatus;

/** An operation the current state does not permit; HTTP 409 with errorCode (section 15). */
public final class LifecycleViolationException extends RuntimeException {
  private final String errorCode;
  private final String action;
  private final ApplicationStatus status;

  public LifecycleViolationException(String errorCode, String action, ApplicationStatus status) {
    super(errorCode); // code only (J-9, J-14)
    this.errorCode = Objects.requireNonNull(errorCode);
    this.action = Objects.requireNonNull(action);
    this.status = Objects.requireNonNull(status);
  }

  public String errorCode() {
    return errorCode;
  }

  /** E.g. "confirm review", "SCREEN". */
  public String action() {
    return action;
  }

  public ApplicationStatus status() {
    return status;
  }
}
