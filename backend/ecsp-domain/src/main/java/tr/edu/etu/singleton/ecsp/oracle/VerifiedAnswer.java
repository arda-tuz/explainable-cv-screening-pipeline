package tr.edu.etu.singleton.ecsp.oracle;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import tr.edu.etu.singleton.ecsp.kernel.LlmCallMetadata;

/** Pattern: Verified Oracle (Answer) - PAT-20. calls = every attempt in call order (accepted and rejected). */
public record VerifiedAnswer<T>(
    T value, List<LlmCallMetadata> calls, Map<String, String> repairFacts, int corrections) {
  public VerifiedAnswer {
    Objects.requireNonNull(value);
    calls = List.copyOf(calls);
    repairFacts = Map.copyOf(repairFacts);
    if (corrections < 0 || corrections > VerifiedOracle.MAX_CORRECTIONS)
      throw new IllegalArgumentException("corrections");
  }

  @Override
  public String toString() { // J-12: the value may hold CV-derived text
    return "VerifiedAnswer[calls="
        + calls.size()
        + ", corrections="
        + corrections
        + ", repairs="
        + repairFacts.keySet()
        + "]";
  }
}
