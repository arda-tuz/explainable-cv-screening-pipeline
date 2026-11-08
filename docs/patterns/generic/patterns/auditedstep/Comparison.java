package patterns.auditedstep;

import java.util.List;
import java.util.Optional;

/** Pattern: Audited Step (Comparison, Sandboxed variant rule S2) - PAT-09. A value; nothing to persist. */
public record Comparison<R>(R official, R variant /* nullable: the replay halted */, String haltCode /* nullable */,
                            List<StepRecord> sandboxRecords) {
    public Comparison { sandboxRecords = List.copyOf(sandboxRecords); }
    public Optional<R> variantOutcome() { return Optional.ofNullable(variant); }
}
