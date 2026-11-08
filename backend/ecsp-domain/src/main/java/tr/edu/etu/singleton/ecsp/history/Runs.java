package tr.edu.etu.singleton.ecsp.history;

import java.time.Instant;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationStatus;
import tr.edu.etu.singleton.ecsp.kernel.Invariants;
import tr.edu.etu.singleton.ecsp.kernel.RunId;
import tr.edu.etu.singleton.ecsp.kernel.RunKind;
import tr.edu.etu.singleton.ecsp.kernel.Stage;
import tr.edu.etu.singleton.ecsp.posting.StrategyConfig;

/** The four run-creation rules of DEC-HIST in one place (DEC-MEM-05). Plain code, not a pattern participant. */
public final class Runs {
  private Runs() {}

  /** T1 (UC-01): run 1, official at creation, empty trail. */
  public static OpenedRun initial(
      RunId id, ApplicationId applicationId, StrategyConfig postingStrategy, Instant now) {
    ScreeningRun run =
        new ScreeningRun(
            id, applicationId, 1, RunKind.INITIAL, null, postingStrategy, true, now, null, null);
    return new OpenedRun(run, new ScreeningHistory(id, applicationId));
  }

  /** T8 with ResumeInitialRun (UC-02): the same run 1 continues with stages 3-6 and the posting's current strategy. */
  public static OpenedRun continueInitial(
      ScreeningRun initial, ReadableTrail storedRun1, StrategyConfig currentStrategy) {
    Invariants.check(initial.official(), "Runs.continueInitial", "run 1 must be the official run");
    ScreeningRun resumed =
        initial.resumed(currentStrategy); // 5.6.3: only an INITIAL run that ended its import
    ScreeningHistory trail =
        ScreeningHistory.resume(
            initial.id(), initial.applicationId(), storedRun1, Stage.SKILL_EXTRACTION);
    return new OpenedRun(resumed, trail);
  }

  /** T8 with StartRetryRun / T9 (UC-02 retry): new official run, inherits stages 1-2 of the official parent. */
  public static OpenedRun retry(
      RunId id,
      int runNumber,
      ScreeningRun parent,
      ReadableTrail parentTrail,
      StrategyConfig currentStrategy,
      Instant now) {
    Invariants.check(parent.official(), "Runs.retry.parent", "the parent must be the official run");
    Invariants.check(!parent.running(), "Runs.retry.parent", "the parent run must have ended");
    Invariants.check(
        parent.outcome() != ApplicationStatus.SCORED,
        "Runs.retry.parent",
        "a scored run is rescored, not retried");
    ScreeningRun run =
        new ScreeningRun(
            id,
            parent.applicationId(),
            runNumber,
            RunKind.RETRY,
            parent.id(),
            currentStrategy,
            true,
            now,
            null,
            null);
    ScreeningHistory trail = new ScreeningHistory(id, parent.applicationId());
    trail.inherit(parentTrail, Stage.SKILL_EXTRACTION);
    return new OpenedRun(run, trail);
  }

  /** T14/T15 (UC-03): new run, not official until it succeeds; inherits stages 1-4 of the official SCORED parent. */
  public static OpenedRun rescore(
      RunId id,
      int runNumber,
      ScreeningRun parent,
      ReadableTrail parentTrail,
      StrategyConfig newStrategy,
      Instant now) {
    Invariants.check(
        parent.official(), "Runs.rescore.parent", "the parent must be the official run");
    Invariants.check(
        parent.outcome() == ApplicationStatus.SCORED,
        "Runs.rescore.parent",
        "only a scored run is rescored");
    ScreeningRun run =
        new ScreeningRun(
            id,
            parent.applicationId(),
            runNumber,
            RunKind.RESCORE,
            parent.id(),
            newStrategy,
            false,
            now,
            null,
            null);
    ScreeningHistory trail = new ScreeningHistory(id, parent.applicationId());
    trail.inherit(parentTrail, Stage.SCORING);
    return new OpenedRun(run, trail);
  }
}
