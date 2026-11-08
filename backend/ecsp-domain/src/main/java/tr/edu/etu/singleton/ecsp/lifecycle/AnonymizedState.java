package tr.edu.etu.singleton.ecsp.lifecycle;

import java.util.Set;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationStatus;
import tr.edu.etu.singleton.ecsp.kernel.RunKind;
import tr.edu.etu.singleton.ecsp.kernel.Stage;

/** Pattern: State (ConcreteState, carries data) - PAT-12. Stages 1-2 done; waiting for screening. */
public record AnonymizedState(boolean hadScreeningAttempt) implements ApplicationState {
  @Override
  public ApplicationStatus status() {
    return ApplicationStatus.ANONYMIZED;
  }

  @Override
  public ScreeningPlan planScreening() {
    return hadScreeningAttempt
        ? new ScreeningPlan.StartRetryRun(Stage.SKILL_EXTRACTION)
        : new ScreeningPlan.ResumeInitialRun();
  }

  /** The run kind must be the planned one: INITIAL continuation, or RETRY after an ended attempt. */
  @Override
  public ApplicationState screeningStarted(RunKind kind) {
    RunKind planned = hadScreeningAttempt ? RunKind.RETRY : RunKind.INITIAL;
    if (kind != planned) {
      throw new LifecycleViolationException(
          "ERR-INVALID-STATE", "start " + kind + " run", status());
    }
    return new ScreeningState(kind);
  }

  @Override
  public Set<ApplicationAction> allowedActions() {
    return ApplicationAction.setOf(ApplicationAction.SCREEN, ApplicationAction.EXPLAIN);
  }

  @Override
  public boolean screeningAttempted() {
    return hadScreeningAttempt;
  }
}
