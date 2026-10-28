package tr.edu.etu.singleton.ecsp.lifecycle;

import java.util.Optional;
import java.util.Set;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationStatus;
import tr.edu.etu.singleton.ecsp.kernel.PipelineFailure;
import tr.edu.etu.singleton.ecsp.kernel.ReviewReason;
import tr.edu.etu.singleton.ecsp.kernel.RunKind;
import tr.edu.etu.singleton.ecsp.kernel.Stage;

/** Pattern: State (State) - PAT-12. Defaults deny; each state overrides only what it permits. No I/O in a state. */
public sealed interface ApplicationState
    permits ReceivedState,
        AnonymizedState,
        NeedsReviewState,
        ScreeningState,
        ScoredState,
        RetryableFailureState,
        TerminalState {

  ApplicationStatus status();

  default ApplicationState importFinished(Set<ReviewReason> reasons) {
    throw illegal("finish import");
  }

  default ApplicationState importFailed(PipelineFailure failure) {
    throw illegal("fail import");
  }

  default ApplicationState reviewConfirmed() {
    throw illegal("confirm review");
  }

  default ApplicationState reviewRejected() {
    throw illegal("reject");
  }

  default ScreeningPlan planScreening() {
    return new ScreeningPlan.Refused("ERR-NOT-SCREENABLE");
  }

  default ApplicationState screeningStarted(RunKind kind) {
    throw illegal("start screening");
  }

  default ApplicationState screeningSucceeded() {
    throw illegal("finish screening");
  }

  default ApplicationState screeningFailed(PipelineFailure failure) {
    throw illegal("fail screening");
  }

  default Set<ApplicationAction> allowedActions() {
    return ApplicationAction.setOf(ApplicationAction.EXPLAIN);
  }

  /**
   * True iff a screening job may be queued now (SCREEN or RETRY); the receiver re-plans when the item runs (DEC-PAT-44).
   */
  default boolean acceptsScreeningJob() {
    return !(planScreening() instanceof ScreeningPlan.Refused);
  }

  // ---- persistence projection (DEC-PAT-33 columns); restore(projection) == this (5.8.5) ----

  /** Column application.failed_stage: present only for a retryable failure (terminal stage 1-2 failures: see 5.8.5). */
  default Optional<Stage> failedStage() {
    return Optional.empty();
  }

  /** Column application.review_reasons: non-empty only for NEEDS_REVIEW. */
  default Set<ReviewReason> reviewReasons() {
    return Set.of();
  }

  /** Column application.screening_attempted: a screening run had already ended before the current one (5.8.5). */
  default boolean screeningAttempted() {
    return false;
  }

  private LifecycleViolationException illegal(String action) {
    return new LifecycleViolationException("ERR-INVALID-STATE", action, status());
  }
}
