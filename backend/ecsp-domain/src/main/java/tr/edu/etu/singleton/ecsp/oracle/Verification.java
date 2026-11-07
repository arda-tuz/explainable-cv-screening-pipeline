package tr.edu.etu.singleton.ecsp.oracle;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import tr.edu.etu.singleton.ecsp.spec.Violation;

/** Pattern: Verified Oracle (Verdict) - PAT-20. A rejection is a value, not an exception. */
public sealed interface Verification<T> {

  /** The (possibly repaired) value plus repair facts for the StageRecord (keys and values per 6.4). */
  record Accepted<T>(T value, Map<String, String> repairs) implements Verification<T> {
    public Accepted {
      Objects.requireNonNull(value);
      repairs = Map.copyOf(repairs);
    }
  }

  /** Violations from the fixed vocabulary (11.2.4); at least one. */
  record Rejected<T>(List<Violation> violations) implements Verification<T> {
    public Rejected {
      if (violations.isEmpty())
        throw new IllegalArgumentException("a rejection needs at least one violation");
      violations = List.copyOf(violations);
    }
  }
}
