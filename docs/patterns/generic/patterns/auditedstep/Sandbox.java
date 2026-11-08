package patterns.auditedstep;

import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;

/** Pattern: Audited Step (Sandbox, Sandboxed variant) - PAT-09. Holds no DurableStore: there is nothing it could save with. */
public final class Sandbox<S extends Snapshot, C extends AuditContext<S>, R> {
    private final StepSequence<S, C> sequence;                 // the production steps, unchanged

    public Sandbox(StepSequence<S, C> sequence) { this.sequence = Objects.requireNonNull(sequence); }

    /**
     * Replays from the fork point on an overlay of the official trail.
     * contextFor builds a context around the scratch trail with the substituted policy; outcome reads the result
     * (empty when the replay halted); haltCode reads the halt code of a halted context.
     */
    public Comparison<R> replay(ReadableTrail<S> official, StepId forkPoint, R officialOutcome,
                                Function<ScratchTrail<S>, C> contextFor, Function<C, Optional<R>> outcome,
                                Function<C, String> haltCode) {
        ScratchTrail<S> scratch = ScratchTrail.forkOf(official, sequence.idsBefore(forkPoint), forkPoint);   // rule S1
        C ctx = contextFor.apply(scratch);
        sequence.replayFrom(forkPoint, ctx);
        return ctx.isHalted()
                ? new Comparison<>(officialOutcome, null, haltCode.apply(ctx), scratch.localRecords())
                : new Comparison<>(officialOutcome, outcome.apply(ctx).orElse(null), null, scratch.localRecords());
    }
}
