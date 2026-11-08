package tr.edu.etu.singleton.ecsp.pipeline;

import java.time.Clock;
import java.util.List;
import java.util.Objects;
import tr.edu.etu.singleton.ecsp.history.ProfileMemento;
import tr.edu.etu.singleton.ecsp.history.StageRecord;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;
import tr.edu.etu.singleton.ecsp.kernel.Stage;

/**
 * Pattern: Template Method (Client) - PAT-01; Audited Step (StepSequence) - PAT-09; Observer (notifier) - PAT-10; Observable Audited Step - H-6
 *
 * <p>Teaching points (4.25, 4.28): the sequence owns the order and the fail-stop rule, the steps
 * own the audit. It writes nothing per stage itself; it only adds the final memento of a complete
 * run. H-6: mandatory concerns (snapshot, record) live in the Template Method hierarchy, optional
 * ones (progress) in the subscriptions, and each event is published after the trail write, so a
 * listener never sees progress ahead of the audit.
 */
public final class ScreeningPipeline {

  private static final System.Logger LOG = System.getLogger(ScreeningPipeline.class.getName());

  private final List<PipelineFilter> filters;
  private final Clock clock;

  public ScreeningPipeline(List<PipelineFilter> filters, Clock clock) {
    this.filters = List.copyOf(filters);
    this.clock = Objects.requireNonNull(clock);
    if (!this.filters.stream().map(PipelineFilter::stage).toList().equals(Stage.pipeline()))
      throw new IllegalArgumentException(
          "ERR-PIPELINE-ORDER"); // one filter per Stage.pipeline() constant, in that order
    // (FR-02.1)
  }

  /** Runs the stages from..to (inclusive) once on this context; fail-stop; final memento iff the run reaches the end. */
  public void run(PipelineContext ctx, Stage from, Stage to) {
    requireAdmitted(ctx, from, to);
    ctx.beginRun(); // single use (DEC-PIPE-01)
    execute(ctx, from, to);
  }

  /**
   * Replay contract (PAT-09 v2 rule 6): restore the snapshot before k (own, else the parent's at the fork point),
   * which must be restorable, then run k..JUSTIFICATION. Refusals happen before any stage: no record, no event.
   */
  public void replayFrom(Stage k, PipelineContext ctx) {
    requireAdmitted(ctx, k, Stage.JUSTIFICATION);
    ProfileMemento start =
        ctx.history()
            .snapshotBefore(
                k); // MissingSnapshotException: ERR-SNAPSHOT-MISSING | ERR-MEMENTO-CORRUPT
    if (start.isRedacted()) throw new IllegalStateException("ERR-REPLAY-REDACTED");
    ctx.beginRun();
    ctx.builder().restore(start); // Originator (PAT-04); ERR-MEMENTO-FOREIGN
    execute(ctx, k, Stage.JUSTIFICATION);
  }

  private void execute(PipelineContext ctx, Stage from, Stage to) {
    ApplicationId id = ctx.applicationId();
    for (PipelineFilter f : filters) {
      if (ctx.isFailed()) break; // fail-stop
      Stage s = f.stage();
      if (s.compareTo(from) < 0 || s.compareTo(to) > 0) continue;
      ctx.events().publish(new PipelineEvent.StageStarted(id, s, clock.instant()));
      f.process(ctx); // the audit happens inside, always
      StageRecord r = ctx.history().recordOf(s); // audit first ...
      logFinished(id, r);
      ctx.events()
          .publish(new PipelineEvent.StageFinished(id, r)); // ... notify second (H-6 rule 1)
    }
    if (to == Stage.JUSTIFICATION && !ctx.isFailed())
      ctx.history()
          .saveBefore(
              Stage.COMPLETED,
              ctx.builder().createMemento(Stage.COMPLETED)); // FR-04.1 final snapshot
    ctx.events().publish(new PipelineEvent.RunFinished(id, ctx.failure().orElse(null)));
  }

  private static void requireAdmitted(PipelineContext ctx, Stage from, Stage to) {
    Objects.requireNonNull(ctx, "ctx");
    Objects.requireNonNull(from, "from");
    Objects.requireNonNull(to, "to");
    if (!ctx.admits(from, to))
      throw new IllegalArgumentException("ERR-PIPELINE-RANGE"); // DEC-PIPE-02
  }

  /** Section 17 L5 line (DEC-PIPE-06): ids, stage, status, numbers and codes only; never facts or payloads. */
  private static void logFinished(ApplicationId id, StageRecord r) {
    String line =
        "event=stage.finished app="
            + id.displayId()
            + " stage="
            + r.stage()
            + " status="
            + r.status()
            + " durationMs="
            + r.duration().toMillis()
            + " llmCalls="
            + r.llmCalls().size()
            + " costUsd="
            + r.costUsd().stripTrailingZeros().toPlainString() // 0.001300 -> 0.0013, 0.000000 -> 0
            + (r.succeeded() ? "" : " errorCode=" + r.errorCode());
    LOG.log(r.succeeded() ? System.Logger.Level.INFO : System.Logger.Level.WARNING, line);
  }
}
