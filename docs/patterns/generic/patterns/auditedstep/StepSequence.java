package patterns.auditedstep;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;

/** Pattern: Audited Step (StepSequence) - PAT-09. Runs in order, halts, replays from a restorable snapshot. */
public final class StepSequence<S extends Snapshot, C extends AuditContext<S>> {
    private final List<Step<S, C>> steps;

    public StepSequence(List<Step<S, C>> steps) {
        this.steps = List.copyOf(steps);
        if (new HashSet<>(this.steps.stream().map(Step::id).toList()).size() != this.steps.size())
            throw new IllegalArgumentException("STEP_ID_DUPLICATE");
    }

    public void run(C ctx) { runFrom(0, ctx); }

    /** Rule 6: ctx.trail() is a fresh trail that inherits (official) or overlays (scratch) the parent before k. */
    public void replayFrom(StepId k, C ctx) {
        S start = ctx.trail().snapshotBefore(k);
        if (!start.isRestorable()) throw new IllegalStateException("REPLAY_REDACTED");   // I5
        ctx.subject().restore(start);
        runFrom(indexOf(k), ctx);
    }

    /** The steps a replay from k borrows from its parent. */
    public List<StepId> idsBefore(StepId k) { return steps.subList(0, indexOf(k)).stream().map(Step::id).toList(); }

    private void runFrom(int first, C ctx) {
        for (int i = first; i < steps.size() && !ctx.isHalted(); i++) steps.get(i).execute(ctx);
        if (!ctx.isHalted()) ctx.trail().before(StepId.FINAL, ctx.subject().createSnapshot(StepId.FINAL));   // I3
    }

    private int indexOf(StepId k) {
        Objects.requireNonNull(k);
        for (int i = 0; i < steps.size(); i++) if (steps.get(i).id().equals(k)) return i;
        throw new IllegalArgumentException("STEP_UNKNOWN");
    }
}
