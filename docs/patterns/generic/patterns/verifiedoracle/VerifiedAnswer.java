package patterns.verifiedoracle;

import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Pattern: Verified Oracle (Answer) - PAT-20. Verified value + every attempt + repair facts. */
public record VerifiedAnswer<T>(T value, List<Attempt> attempts, Map<String, String> repairs, int corrections) {
    public VerifiedAnswer {
        Objects.requireNonNull(value); attempts = List.copyOf(attempts); repairs = Map.copyOf(repairs);
    }
}
