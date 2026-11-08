package patterns.auditedstep;

/** Pattern: Audited Step (Step, sealed) - PAT-09. Nothing but an AuditedStep can be run (rule 4). */
public sealed interface Step<S extends Snapshot, C extends AuditContext<S>> permits AuditedStep {
    StepId id();
    void execute(C ctx);
}
