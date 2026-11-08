package patterns.auditedstep;

/** Pattern: Audited Step (Snapshot) - PAT-09; Memento (Memento, narrow interface). */
public interface Snapshot {
    StepId before();
    boolean isRestorable();                 // false = redacted: kept for explanation, never a replay point
}
