package tr.edu.etu.singleton.ecsp.application;

import java.util.List;
import java.util.stream.Collectors;
import tr.edu.etu.singleton.ecsp.kernel.Invariants;
import tr.edu.etu.singleton.ecsp.spec.Violation;

/** DEC-APP-11: Specification violations (PAT-18) of a posting or of strategy parameters. HTTP 422 with fieldErrors. */
public final class RuleViolationException extends RuntimeException {
  private final List<Violation> violations;

  public RuleViolationException(List<Violation> violations) {
    super(
        violations.stream()
            .map(Violation::code)
            .distinct()
            .collect(Collectors.joining(","))); // codes only (J-9)
    Invariants.check(
        !violations.isEmpty(), "RuleViolationException.violations", "at least one violation");
    this.violations = List.copyOf(violations);
  }

  public List<Violation> violations() {
    return violations;
  }
}
