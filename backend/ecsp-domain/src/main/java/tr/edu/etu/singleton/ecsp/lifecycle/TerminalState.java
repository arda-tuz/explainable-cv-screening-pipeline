package tr.edu.etu.singleton.ecsp.lifecycle;

import static tr.edu.etu.singleton.ecsp.kernel.Invariants.check;
import static tr.edu.etu.singleton.ecsp.kernel.Invariants.notNull;

import java.util.Set;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationStatus;

/** Pattern: State (ConcreteState) - PAT-12. No further processing; EXPLAIN only (the default). */
public record TerminalState(ApplicationStatus status) implements ApplicationState {
  private static final Set<ApplicationStatus> TERMINAL =
      Set.of(
          ApplicationStatus.REJECTED_UNPARSEABLE,
          ApplicationStatus.REJECTED_BY_REVIEWER,
          ApplicationStatus.STAGE_FAILED);

  public TerminalState {
    notNull(status, "TerminalState.status");
    check(TERMINAL.contains(status), "TerminalState.status", "not a terminal status");
  }

  /** A stage 1-2 failure needs a new upload: the file was never stored (FR-01.5). */
  @Override
  public ScreeningPlan planScreening() {
    return status == ApplicationStatus.REJECTED_BY_REVIEWER
        ? new ScreeningPlan.Refused("ERR-NOT-SCREENABLE")
        : new ScreeningPlan.Refused("ERR-REUPLOAD-REQUIRED");
  }
}
