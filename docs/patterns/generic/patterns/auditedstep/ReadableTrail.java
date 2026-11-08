package patterns.auditedstep;

import java.util.List;

/** Pattern: Audited Step (ReadableTrail) - PAT-09; Memento (Caretaker, read side). Never inspects snapshot contents. */
public interface ReadableTrail<S extends Snapshot> {
    S snapshotBefore(StepId step);          // own entry, else the parent's at the fork point (rule 6)
    StepRecord recordOf(StepId step);
    List<S> snapshots();                    // in step order
    List<StepRecord> records();             // in step order
}
