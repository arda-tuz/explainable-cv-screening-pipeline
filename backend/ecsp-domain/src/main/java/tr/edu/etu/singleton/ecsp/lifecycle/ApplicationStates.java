package tr.edu.etu.singleton.ecsp.lifecycle;

import java.util.Objects;
import java.util.Set;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationStatus;
import tr.edu.etu.singleton.ecsp.kernel.ReviewReason;
import tr.edu.etu.singleton.ecsp.kernel.RunKind;
import tr.edu.etu.singleton.ecsp.kernel.Stage;

/** Pattern: State (rehydration) - PAT-12. The one exhaustive switch over ApplicationStatus (4.16). */
public final class ApplicationStates {
  private ApplicationStates() {}

  public static ApplicationState restore(
      ApplicationStatus status,
      Stage failedAt /* nullable */,
      Set<ReviewReason> reasons,
      boolean screeningAttempted) {
    Objects.requireNonNull(status);
    Objects.requireNonNull(reasons);
    try {
      return switch (status) {
        case RECEIVED -> new ReceivedState();
        case ANONYMIZED -> new AnonymizedState(screeningAttempted);
        case NEEDS_REVIEW -> new NeedsReviewState(reasons, screeningAttempted);
        case SCREENING -> new ScreeningState(screeningAttempted ? RunKind.RETRY : RunKind.INITIAL);
        case SCORED -> new ScoredState();
        case LLM_UNAVAILABLE, LLM_INVALID_OUTPUT -> new RetryableFailureState(status, failedAt);
        case STAGE_FAILED ->
            failedAt != null && failedAt.compareTo(Stage.SKILL_EXTRACTION) >= 0
                ? new RetryableFailureState(status, failedAt)
                : new TerminalState(status);
        case REJECTED_UNPARSEABLE, REJECTED_BY_REVIEWER -> new TerminalState(status);
      };
    } catch (IllegalArgumentException | NullPointerException e) {
      // the row violates a state invariant (e.g. LLM_* without failed_stage)
      throw new IllegalStateException("ERR-LIFECYCLE-CORRUPT", e);
    }
  }
}
