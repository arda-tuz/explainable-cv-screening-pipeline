package tr.edu.etu.singleton.ecsp.sandbox;

import java.util.List;
import java.util.stream.Collectors;
import tr.edu.etu.singleton.ecsp.kernel.Invariants;
import tr.edu.etu.singleton.ecsp.spec.Violation;

/** A what-if refused before any LLM call (HTTP 422, fieldErrors from violations). Message: comma-joined distinct codes (J-9). */
public final class SandboxRefusedException extends RuntimeException {
  private final List<Violation> violations;

  public SandboxRefusedException(List<Violation> violations) {
    super(codesOf(violations)); // validates before anything else is read
    this.violations = List.copyOf(violations);
  }

  public List<Violation> violations() {
    return violations;
  }

  private static String codesOf(List<Violation> violations) {
    Invariants.notNull(violations, "SandboxRefusedException.violations");
    Invariants.check(
        !violations.isEmpty(), "SandboxRefusedException.violations", "at least one violation");
    return violations.stream().map(Violation::code).distinct().collect(Collectors.joining(","));
  }
}
