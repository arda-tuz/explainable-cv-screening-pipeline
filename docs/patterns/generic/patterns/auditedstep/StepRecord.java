package patterns.auditedstep;

import java.time.Duration;
import java.util.List;
import java.util.Objects;

/** Pattern: Audited Step (StepRecord) - PAT-09. Evidence only: codes and facts, never exception messages (rule 5). */
public record StepRecord(StepId step, boolean succeeded, String errorCode, Duration duration, List<String> evidence) {
    public StepRecord {
        Objects.requireNonNull(step);
        Objects.requireNonNull(duration);
        if (succeeded == (errorCode != null)) throw new IllegalArgumentException("RECORD_CODE_MISMATCH");
        evidence = List.copyOf(evidence);
    }
    public static StepRecord success(StepId step, List<String> evidence, Duration d) {
        return new StepRecord(step, true, null, d, evidence);
    }
    public static StepRecord failure(StepId step, String errorCode, Duration d, List<String> attempts) {
        return new StepRecord(step, false, Objects.requireNonNull(errorCode), d, attempts);
    }
}
