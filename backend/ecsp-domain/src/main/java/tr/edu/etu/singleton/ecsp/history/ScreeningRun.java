package tr.edu.etu.singleton.ecsp.history;

import static tr.edu.etu.singleton.ecsp.kernel.Invariants.*;

import java.time.Instant;
import java.util.Set;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationStatus;
import tr.edu.etu.singleton.ecsp.kernel.RunId;
import tr.edu.etu.singleton.ecsp.kernel.RunKind;
import tr.edu.etu.singleton.ecsp.posting.StrategyConfig;

public record ScreeningRun(
    RunId id,
    ApplicationId applicationId,
    int runNumber,
    RunKind kind,
    RunId parentRunId /* nullable */,
    StrategyConfig strategyConfig,
    boolean official,
    Instant startedAt,
    Instant finishedAt /* nullable */,
    ApplicationStatus outcome /* nullable */) {

  private static final Set<ApplicationStatus> OUTCOMES =
      Set.of(
          ApplicationStatus.ANONYMIZED,
          ApplicationStatus.NEEDS_REVIEW,
          ApplicationStatus.REJECTED_UNPARSEABLE,
          ApplicationStatus.SCORED,
          ApplicationStatus.LLM_UNAVAILABLE,
          ApplicationStatus.LLM_INVALID_OUTPUT,
          ApplicationStatus.STAGE_FAILED);

  public ScreeningRun {
    notNull(id, "ScreeningRun.id");
    notNull(applicationId, "ScreeningRun.applicationId");
    atLeast(runNumber, 1, "ScreeningRun.runNumber");
    notNull(kind, "ScreeningRun.kind");
    check(
        (kind == RunKind.INITIAL) == (runNumber == 1),
        "ScreeningRun.runNumber",
        "run 1 is the INITIAL run and only it");
    check(
        (kind == RunKind.INITIAL) == (parentRunId == null),
        "ScreeningRun.parentRunId",
        "RETRY and RESCORE runs have a parent");
    notNull(strategyConfig, "ScreeningRun.strategyConfig");
    notNull(startedAt, "ScreeningRun.startedAt");
    check(
        (finishedAt == null) == (outcome == null),
        "ScreeningRun.outcome",
        "set together with finishedAt");
    if (finishedAt != null)
      check(
          !finishedAt.isBefore(startedAt),
          "ScreeningRun.finishedAt",
          "must not be before startedAt");
    if (outcome != null)
      check(OUTCOMES.contains(outcome), "ScreeningRun.outcome", "must be a run outcome");
  }

  public boolean running() {
    return finishedAt == null;
  }

  public ScreeningRun finished(ApplicationStatus outcome, Instant at) {
    return new ScreeningRun(
        id,
        applicationId,
        runNumber,
        kind,
        parentRunId,
        strategyConfig,
        official,
        startedAt,
        at,
        outcome);
  }

  /** UC-02 continuation of the INITIAL run: stages 3-6 run on run 1 with the posting's current strategy. */
  public ScreeningRun resumed(StrategyConfig current) {
    check(kind == RunKind.INITIAL, "ScreeningRun.kind", "only the INITIAL run is resumed");
    check(
        outcome == ApplicationStatus.ANONYMIZED || outcome == ApplicationStatus.NEEDS_REVIEW,
        "ScreeningRun.outcome",
        "only a finished import is resumed");
    return new ScreeningRun(
        id, applicationId, runNumber, kind, null, current, official, startedAt, null, null);
  }

  public ScreeningRun withOfficial(boolean flag) {
    return new ScreeningRun(
        id,
        applicationId,
        runNumber,
        kind,
        parentRunId,
        strategyConfig,
        flag,
        startedAt,
        finishedAt,
        outcome);
  }
}
