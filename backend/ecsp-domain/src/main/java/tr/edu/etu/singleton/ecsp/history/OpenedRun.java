package tr.edu.etu.singleton.ecsp.history;

import tr.edu.etu.singleton.ecsp.kernel.Invariants;

/** A run row value plus its in-memory official trail; the pair the application layer persists and runs. */
public record OpenedRun(ScreeningRun run, ScreeningHistory trail) {
  public OpenedRun {
    Invariants.notNull(run, "OpenedRun.run");
    Invariants.notNull(trail, "OpenedRun.trail");
    Invariants.check(run.id().equals(trail.runId()), "OpenedRun.trail", "must belong to the run");
    Invariants.check(
        run.applicationId().equals(trail.applicationId()),
        "OpenedRun.trail",
        "must belong to the run's application");
  }
}
