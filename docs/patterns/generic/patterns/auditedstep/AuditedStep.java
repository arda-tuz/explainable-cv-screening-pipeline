package patterns.auditedstep;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

/** Pattern: Audited Step (AuditedStep) - PAT-09; Template Method (AbstractClass). */
public abstract non-sealed class AuditedStep<S extends Snapshot, C extends AuditContext<S>> implements Step<S, C> {
    private final Clock clock;

    protected AuditedStep(Clock clock) { this.clock = Objects.requireNonNull(clock); }

    /** Template method (rule 1): cannot be overridden; the audit cannot be skipped. */
    @Override
    public final void execute(C ctx) {
        Instant start = clock.instant();
        try {
            checkPreconditions(ctx);                                              // hook
            ctx.trail().before(id(), ctx.subject().createSnapshot(id()));         // state BEFORE (rule 2)
            List<String> evidence = perform(ctx);                                 // primitive: work + evidence only
            ctx.trail().after(StepRecord.success(id(), evidence, Duration.between(start, clock.instant())));
        } catch (RuntimeException e) {                                            // never Throwable: an Error stops everything
            String code = classify(e);                                            // rule 5: a code, never e.getMessage()
            ctx.trail().after(StepRecord.failure(id(), code, Duration.between(start, clock.instant()), attemptsOf(e)));
            ctx.halt(id(), code);                                                 // rule 3: fail-stop
        }
    }

    protected void checkPreconditions(C ctx) { }                                 // hook (default: none)
    protected abstract List<String> perform(C ctx);                              // primitive operation
    protected String classify(RuntimeException e) { return "STEP_FAILED"; }      // hook: codes only
    protected List<String> attemptsOf(RuntimeException e) { return List.of(); }  // hook: evidence of failed attempts
}
