package patterns.auditedstep;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** Pattern: Audited Step (OfficialTrail) - PAT-09; Memento (Caretaker). The only trail type the DurableStore accepts. */
public final class OfficialTrail<S extends Snapshot> implements AuditTrail<S> {
    private final TrailEntries<S> entries = new TrailEntries<>();
    private final Set<StepId> inherited = new HashSet<>();
    private final ReadableTrail<S> parent;              // null for a first run
    private final StepId forkPoint;                     // null for a first run

    private OfficialTrail(ReadableTrail<S> parent, StepId forkPoint) { this.parent = parent; this.forkPoint = forkPoint; }

    public static <S extends Snapshot> OfficialTrail<S> fresh() { return new OfficialTrail<>(null, null); }

    /** Rule 6: borrow the parent's entries of the steps before the fork point by reference; nothing is copied. */
    public static <S extends Snapshot> OfficialTrail<S> inheriting(ReadableTrail<S> parent, List<StepId> borrowed, StepId forkPoint) {
        OfficialTrail<S> t = new OfficialTrail<>(Objects.requireNonNull(parent), Objects.requireNonNull(forkPoint));
        for (StepId s : borrowed) {
            t.entries.putSnapshot(s, parent.snapshotBefore(s));
            t.entries.putRecord(parent.recordOf(s));
            t.inherited.add(s);
        }
        return t;
    }

    public boolean isInherited(StepId step) { return inherited.contains(step); }

    @Override public void before(StepId step, S snapshot) { entries.putSnapshot(step, snapshot); }
    @Override public void after(StepRecord record)        { entries.putRecord(record); }
    @Override public List<S> snapshots()                   { return entries.snapshots(); }
    @Override public List<StepRecord> records()            { return entries.records(); }

    @Override public S snapshotBefore(StepId step) {
        return entries.snapshot(step).orElseGet(() -> {
            if (parent != null && step.equals(forkPoint)) return parent.snapshotBefore(step);   // the replay point
            throw new MissingEntryException("SNAPSHOT_MISSING");
        });
    }
    @Override public StepRecord recordOf(StepId step) {
        return entries.record(step).orElseThrow(() -> new MissingEntryException("RECORD_MISSING"));
    }
}
