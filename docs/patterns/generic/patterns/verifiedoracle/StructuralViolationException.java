package patterns.verifiedoracle;

import java.util.List;

/** Structural check failed (schema or mapping); the Coordinator turns it into a Rejected verdict. */
public final class StructuralViolationException extends InvalidAnswerException {
    private final List<Violation> violations;
    public StructuralViolationException(List<Violation> violations, List<Attempt> attempts) {
        super("INVALID_OUTPUT", attempts);
        this.violations = List.copyOf(violations);
    }
    public List<Violation> violations() { return violations; }
    @Override public StructuralViolationException withPriorAttempts(List<Attempt> prior) {
        return new StructuralViolationException(violations, prepend(prior));
    }
}
