package tr.edu.etu.singleton.ecsp.spec;

import java.util.*;
import java.util.Objects;

/**
 * Pattern: Specification (result) - PAT-18; Verified Oracle (Violation) - PAT-20. Messages never contain CV text.
 * message: for the UI / RFC 9457 only. knownId: an ECSP-generated id ("R3", "S2", a rubric key) or null; the
 * corrective prompt text is rendered from code, path and knownId only, never from message (DEC-PAT-42).
 */
public record Violation(String code, String path, String message, String knownId /* nullable */) {
  public Violation {
    Objects.requireNonNull(code);
    Objects.requireNonNull(path);
    Objects.requireNonNull(message);
  }

  public Violation(String code, String path, String message) {
    this(code, path, message, null);
  }

  public static Violation of(String code, String path, String message) {
    return new Violation(code, path, message);
  }
}
