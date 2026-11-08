package patterns.auditedstep;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/** Shared append-only storage of both trail kinds (composition, not inheritance). Package-private. */
final class TrailEntries<S extends Snapshot> {
    private final Map<StepId, S> snapshots = new LinkedHashMap<>();
    private final Map<StepId, StepRecord> records = new LinkedHashMap<>();

    void putSnapshot(StepId step, S snapshot) { putOnce(snapshots, step, snapshot); }
    void putRecord(StepRecord record)         { putOnce(records, record.step(), record); }
    Optional<S> snapshot(StepId step)          { return Optional.ofNullable(snapshots.get(step)); }
    Optional<StepRecord> record(StepId step)   { return Optional.ofNullable(records.get(step)); }
    List<S> snapshots()                        { return List.copyOf(snapshots.values()); }
    List<StepRecord> records()                 { return List.copyOf(records.values()); }

    private static <V> void putOnce(Map<StepId, V> map, StepId step, V value) {
        if (map.putIfAbsent(Objects.requireNonNull(step), Objects.requireNonNull(value)) != null)
            throw new IllegalStateException("TRAIL_APPEND_ONLY");
    }
}
