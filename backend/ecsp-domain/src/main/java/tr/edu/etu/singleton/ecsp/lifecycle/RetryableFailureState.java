package tr.edu.etu.singleton.ecsp.lifecycle;

import static tr.edu.etu.singleton.ecsp.kernel.Invariants.check;
import static tr.edu.etu.singleton.ecsp.kernel.Invariants.notNull;

import java.util.Optional;
import java.util.Set;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationStatus;
import tr.edu.etu.singleton.ecsp.kernel.RunKind;
import tr.edu.etu.singleton.ecsp.kernel.Stage;

/** Pattern: State (ConcreteState, carries data) - PAT-12. The failed stage is part of the state. */
public record RetryableFailureState(ApplicationStatus status, Stage failedAt)
    implements ApplicationState {
  private static final Set<ApplicationStatus> RETRYABLE =
      Set.of(
          ApplicationStatus.LLM_UNAVAILABLE,
          ApplicationStatus.LLM_INVALID_OUTPUT,
          ApplicationStatus.STAGE_FAILED);

  public RetryableFailureState {
    notNull(status, "RetryableFailureState.status");
    notNull(failedAt, "RetryableFailureState.failedAt");
    check(
        RETRYABLE.contains(status),
        "RetryableFailureState.status",
        "not a retryable failure status");
    check(
        failedAt.isPipelineStage() && failedAt.compareTo(Stage.SKILL_EXTRACTION) >= 0,
        "RetryableFailureState.failedAt",
        "stage 1-2 failures are terminal (re-upload)");
  }

  @Override
  public ScreeningPlan planScreening() {
    return new ScreeningPlan.StartRetryRun(Stage.SKILL_EXTRACTION);
  }

  @Override
  public ApplicationState screeningStarted(RunKind kind) {
    if (kind != RunKind.RETRY) {
      throw new LifecycleViolationException("ERR-INVALID-STATE", "start " + kind + " run", status);
    }
    return new ScreeningState(kind);
  }

  @Override
  public Set<ApplicationAction> allowedActions() {
    return ApplicationAction.setOf(ApplicationAction.RETRY, ApplicationAction.EXPLAIN);
  }

  @Override
  public Optional<Stage> failedStage() {
    return Optional.of(failedAt);
  }

  @Override
  public boolean screeningAttempted() {
    return true;
  }
}
