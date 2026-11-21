package tr.edu.etu.singleton.ecsp.application;

import tr.edu.etu.singleton.ecsp.kernel.Invariants;

/** A job submission that queues nothing (DEC-APP-04/05). HTTP 409. */
public final class JobRefusedException extends RuntimeException {
  private final String errorCode;

  public JobRefusedException(String errorCode) {
    super(errorCode);
    this.errorCode =
        Invariants.matches(errorCode, Invariants.ERROR_CODE, "JobRefusedException.errorCode");
  }

  public String errorCode() {
    return errorCode;
  }
}
