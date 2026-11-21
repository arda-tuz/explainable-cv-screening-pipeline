package tr.edu.etu.singleton.ecsp.api;

/** Shared constraint constants (compile-time constants for annotation values). */
final class ApiConstraints {
  private ApiConstraints() {}

  static final String SINGLE_LINE = "[^\\r\\n]*";
  static final String SINGLE_LINE_MESSAGE = "Must be a single line.";
}
