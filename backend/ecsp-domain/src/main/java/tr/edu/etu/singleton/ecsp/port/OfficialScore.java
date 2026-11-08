package tr.edu.etu.singleton.ecsp.port;

import static tr.edu.etu.singleton.ecsp.kernel.Invariants.*;

import java.time.Instant;
import tr.edu.etu.singleton.ecsp.kernel.RunId;
import tr.edu.etu.singleton.ecsp.posting.StrategyConfig;
import tr.edu.etu.singleton.ecsp.profile.Justification;

/** The denormalized columns of the official candidate_profile row and of its run (DEC-DB-07). */
public record OfficialScore(
    RunId runId,
    int runNumber,
    double value,
    String strategyName,
    StrategyConfig scoredWith,
    String summary,
    boolean knockedOut,
    Instant scoredAt) {
  public OfficialScore {
    notNull(runId, "OfficialScore.runId");
    atLeast(runNumber, 1, "OfficialScore.runNumber");
    inRange(value, 0.0, 100.0, "OfficialScore.value");
    singleLine(strategyName, 64, "OfficialScore.strategyName");
    notNull(
        scoredWith,
        "OfficialScore.scoredWith"); // screening_run.strategy_config_json of the official run
    singleLine(summary, Justification.MAX_SUMMARY, "OfficialScore.summary");
    notNull(scoredAt, "OfficialScore.scoredAt"); // screening_run.finished_at of the official run
  }

  @Override
  public String toString() {
    return "OfficialScore[run " + runNumber + ", " + value + ", " + strategyName + "]";
  }
}
