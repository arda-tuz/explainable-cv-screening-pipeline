package patterns.auditedstep;

/** Pattern: Audited Step (AuditTrail, sealed) - PAT-09; Memento (Caretaker). Append-only (rule 6). */
public sealed interface AuditTrail<S extends Snapshot> extends ReadableTrail<S> permits OfficialTrail, ScratchTrail {
    void before(StepId step, S snapshot);   // second write for the same step throws TRAIL_APPEND_ONLY
    void after(StepRecord record);          // second write for the same step throws TRAIL_APPEND_ONLY
}
