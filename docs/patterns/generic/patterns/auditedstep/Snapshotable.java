package patterns.auditedstep;

/** Pattern: Audited Step (Snapshotable) - PAT-09; Memento (Originator). Decides what is safe to store. */
public interface Snapshotable<S extends Snapshot> {
    S createSnapshot(StepId before);        // may return a redacted (non-restorable) snapshot
    void restore(S snapshot);               // rejects redacted and foreign snapshots (IllegalArgumentException)
}
