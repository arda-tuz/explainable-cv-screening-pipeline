package tr.edu.etu.singleton.ecsp.explanation;

import java.util.List;
import java.util.Set;
import tr.edu.etu.singleton.ecsp.history.ScreeningRun;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationStatus;
import tr.edu.etu.singleton.ecsp.kernel.Invariants;
import tr.edu.etu.singleton.ecsp.kernel.PostingId;
import tr.edu.etu.singleton.ecsp.kernel.ReviewReason;
import tr.edu.etu.singleton.ecsp.kernel.Stage;
import tr.edu.etu.singleton.ecsp.lifecycle.ApplicationAction;
import tr.edu.etu.singleton.ecsp.profile.Justification;
import tr.edu.etu.singleton.ecsp.profile.Score;

/**
 * UC-04 report of the official run (FR-04.1, FR-04.2): computed, never persisted, no LLM call.
 * Field names follow the section 16 ExplanationReport; section 15 maps it to the DTO (ScreeningRun -> RunSummary, Score/Justification/
 * ExplanationEvidence -> their views, Stage/enum values by name; DEC-ARC-08; the DTO mapping is owned by sections 15 and 16).
 */
public record ExplanationReport(
    ApplicationId applicationId,
    PostingId postingId,
    String postingTitle,
    ApplicationStatus status,
    Set<ApplicationAction> allowedActions,
    Set<ReviewReason> reviewReasons,
    ScreeningRun officialRun /* nullable: no run (should not happen after T1) */,
    List<StageExplanation> stages /* always 6, PARSING..JUSTIFICATION */,
    SnapshotEntry finalSnapshot /* nullable */,
    Score score /* nullable */,
    Justification justification /* nullable */,
    ExplanationEvidence evidence /* nullable */,
    List<ExplanationGap> gaps,
    LlmTotals totals,
    boolean postingEditedAfterRun) {
  public ExplanationReport {
    Invariants.notNull(applicationId, "ExplanationReport.applicationId");
    Invariants.notNull(postingId, "ExplanationReport.postingId");
    Invariants.notNull(postingTitle, "ExplanationReport.postingTitle");
    Invariants.notNull(status, "ExplanationReport.status");
    allowedActions =
        Invariants.enumSetCopy(
            allowedActions, ApplicationAction.class, "ExplanationReport.allowedActions");
    reviewReasons =
        Invariants.enumSetCopy(
            reviewReasons, ReviewReason.class, "ExplanationReport.reviewReasons");
    stages = List.copyOf(stages);
    Invariants.check(
        stages.stream().map(StageExplanation::stage).toList().equals(Stage.pipeline()),
        "ExplanationReport.stages",
        "exactly the six pipeline stages in order");
    Invariants.check(
        (score == null) == (justification == null) && (score == null) == (evidence == null),
        "ExplanationReport.score",
        "score, justification and evidence come together from the official profile");
    gaps = List.copyOf(gaps);
    Invariants.notNull(totals, "ExplanationReport.totals");
  }

  public String displayId() {
    return applicationId.displayId();
  }

  /** UC-04 3a "flagged for re-screening" (DEC-MEM-09): computed, not persisted. */
  public boolean rescreeningRecommended() {
    return !gaps.isEmpty();
  }

  @Override
  public String toString() {
    return "ExplanationReport["
        + applicationId.displayId()
        + ", status="
        + status
        + ", gaps="
        + gaps.size()
        + "]";
  }
}
