package patterns.auditedstep;

/** Pattern: Audited Step (AuditContext) - PAT-09. Subject + trail + halt flag of one run. */
public interface AuditContext<S extends Snapshot> {
    Snapshotable<S> subject();
    AuditTrail<S> trail();
    boolean isHalted();
    void halt(StepId step, String errorCode);
}
