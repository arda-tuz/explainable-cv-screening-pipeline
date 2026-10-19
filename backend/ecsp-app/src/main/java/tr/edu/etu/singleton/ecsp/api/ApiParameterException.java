package tr.edu.etu.singleton.ecsp.api;

/** Malformed path or query parameter (400 ERR-INVALID-PARAMETER). Carries the parameter name only, never the value. */
final class ApiParameterException extends RuntimeException {
  private final String parameter;

  ApiParameterException(String parameter) {
    super("ERR-INVALID-PARAMETER");
    this.parameter = parameter;
  }

  String parameter() {
    return parameter;
  }
}
