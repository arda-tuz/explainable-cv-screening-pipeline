package tr.edu.etu.singleton.ecsp.port;

import tr.edu.etu.singleton.ecsp.kernel.Invariants;

/** An addressed entity does not exist (HTTP 404, section 15). Message = error code (J-9). */
public final class NotFoundException extends RuntimeException {
  private final String errorCode;

  public NotFoundException(String errorCode) {
    super(errorCode);
    this.errorCode =
        Invariants.matches(errorCode, Invariants.ERROR_CODE, "NotFoundException.errorCode");
  }

  public String errorCode() {
    return errorCode;
  }
}
