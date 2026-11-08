package tr.edu.etu.singleton.ecsp.lifecycle;

import static tr.edu.etu.singleton.ecsp.kernel.Invariants.check;
import static tr.edu.etu.singleton.ecsp.kernel.Invariants.notNull;
import static tr.edu.etu.singleton.ecsp.kernel.Invariants.violation;

import java.util.Set;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationStatus;
import tr.edu.etu.singleton.ecsp.kernel.PipelineFailure;
import tr.edu.etu.singleton.ecsp.kernel.ReviewReason;
import tr.edu.etu.singleton.ecsp.kernel.RunKind;
import tr.edu.etu.singleton.ecsp.kernel.Stage;

/**
 * Pattern: State (ConcreteState) - PAT-12. Stages 3-6 are running inside a job. Rescoring never enters this state.
 */
public record ScreeningState(RunKind runKind) implements ApplicationState {
  public ScreeningState {
    notNull(runKind, "ScreeningState.runKind");
    check(
        runKind != RunKind.RESCORE,
        "ScreeningState.runKind",
        "rescoring causes no transition (DEC-PAT-26)");
  }

  @Override
  public ApplicationStatus status() {
    return ApplicationStatus.SCREENING;
  }

  @Override
  public ApplicationState screeningSucceeded() {
    return new ScoredState();
  }

  @Override
  public ApplicationState screeningFailed(PipelineFailure f) {
    notNull(f, "ScreeningState.screeningFailed.failure");
    check(
        f.stage().compareTo(Stage.SKILL_EXTRACTION) >= 0,
        "ScreeningState.screeningFailed",
        "screening fails at stage 3-6 only");
    return switch (f.status()) {
      // UC-02 2c: in stages 3-6 only the egress guard produces NEEDS_REVIEW (ERR-PII-BLOCKED,
      // ERR-PII-PROVENANCE; 4.16)
      case NEEDS_REVIEW -> new NeedsReviewState(Set.of(ReviewReason.PII_BLOCKED_BY_GUARD), true);
      case LLM_UNAVAILABLE, LLM_INVALID_OUTPUT, STAGE_FAILED ->
          new RetryableFailureState(f.status(), f.stage());
      default ->
          throw violation("ScreeningState.screeningFailed", "not a screening failure status");
    };
  }

  @Override
  public Set<ApplicationAction> allowedActions() {
    return ApplicationAction.setOf();
  }

  @Override
  public boolean screeningAttempted() {
    return runKind == RunKind.RETRY;
  }
}
