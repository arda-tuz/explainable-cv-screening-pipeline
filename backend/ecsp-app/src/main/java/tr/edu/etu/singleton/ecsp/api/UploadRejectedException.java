package tr.edu.etu.singleton.ecsp.api;

/** Request-level upload refusal (DEC-API-11). Message = code (J-9). */
final class UploadRejectedException extends RuntimeException {
  private final String errorCode;

  UploadRejectedException(String errorCode) {
    super(errorCode);
    this.errorCode = errorCode;
  }

  String errorCode() {
    return errorCode;
  }
}
