package tr.edu.etu.singleton.ecsp.application;

import java.util.Objects;
import java.util.Set;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationStatus;
import tr.edu.etu.singleton.ecsp.kernel.Invariants;
import tr.edu.etu.singleton.ecsp.lifecycle.ApplicationAction;

/** One application of the ranking (DEC-APP-13). rank, score, summary and scoredWith* are null unless an official profile exists. */
public record RankingRow(
    Integer rank /* nullable */,
    ApplicationId applicationId,
    ApplicationStatus status,
    Double score /* nullable, 0..100, one decimal */,
    String summary /* nullable, <= 200 chars */,
    String scoredWithStrategyName /* nullable */,
    String scoredWithStrategyLabel /* nullable */,
    boolean strategyOutdated,
    Set<ApplicationAction> allowedActions) {
  public RankingRow {
    Objects.requireNonNull(applicationId);
    Objects.requireNonNull(status);
    allowedActions =
        Invariants.enumSetCopy(
            allowedActions, ApplicationAction.class, "RankingRow.allowedActions");
    Invariants.check(
        (score == null) == (scoredWithStrategyName == null),
        "RankingRow.score",
        "score and strategy come together");
    Invariants.check(
        rank == null || score != null, "RankingRow.rank", "only scored rows are ranked");
  }
}
