package patterns.auditedstep;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** Pattern: Audited Step (ScratchTrail, Sandboxed variant) - PAT-09. Copy-on-write overlay; never accepted by the DurableStore. */
public final class ScratchTrail<S extends Snapshot> implements AuditTrail<S> {
    private final ReadableTrail<S> official;
    private final Set<StepId> visible;                  // official steps before the fork point
    private final StepId forkPoint;
    private final TrailEntries<S> local = new TrailEntries<>();

    private ScratchTrail(ReadableTrail<S> official, Set<StepId> visible, StepId forkPoint) {
        this.official = Objects.requireNonNull(official); this.visible = Set.copyOf(visible); this.forkPoint = Objects.requireNonNull(forkPoint);
    }
    public static <S extends Snapshot> ScratchTrail<S> forkOf(ReadableTrail<S> official, List<StepId> before, StepId forkPoint) {
        return new ScratchTrail<>(official, Set.copyOf(before), forkPoint);
    }

    @Override public void before(StepId step, S snapshot) { local.putSnapshot(step, snapshot); }   // writes stay local
    @Override public void after(StepRecord record)        { local.putRecord(record); }

    @Override public S snapshotBefore(StepId step) {      // own, else official (only up to the fork point)
        return local.snapshot(step).orElseGet(() -> {
            if (visible.contains(step) || step.equals(forkPoint)) return official.snapshotBefore(step);
            throw new MissingEntryException("SNAPSHOT_MISSING");
        });
    }
    @Override public StepRecord recordOf(StepId step) {
        return local.record(step).orElseGet(() -> {
            if (visible.contains(step)) return official.recordOf(step);
            throw new MissingEntryException("RECORD_MISSING");
        });
    }
    @Override public List<S> snapshots() {
        List<S> all = new ArrayList<>(official.snapshots().stream().filter(s -> visible.contains(s.before())).toList());
        all.addAll(local.snapshots());
        return List.copyOf(all);
    }
    @Override public List<StepRecord> records() {
        List<StepRecord> all = new ArrayList<>(official.records().stream().filter(r -> visible.contains(r.step())).toList());
        all.addAll(local.records());
        return List.copyOf(all);
    }
    /** Only the records this scratch trail wrote (steps at or after the fork point); the Comparison takes these (rule S2). */
    public List<StepRecord> localRecords() { return local.records(); }
}
