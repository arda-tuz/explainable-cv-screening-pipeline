package patterns.verifiedoracle;

import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Pattern: Verified Oracle (Verdict, sealed) - PAT-20. A rejection is a value, not an exception. */
public sealed interface Verdict<T> {
    record Accepted<T>(T value, Map<String, String> repairs) implements Verdict<T> {
        public Accepted { Objects.requireNonNull(value); repairs = Map.copyOf(repairs); }
    }
    record Rejected<T>(List<Violation> violations) implements Verdict<T> {
        public Rejected {
            if (violations.isEmpty()) throw new IllegalArgumentException("REJECTION_WITHOUT_VIOLATION");
            violations = List.copyOf(violations);
        }
    }
}
