package tr.edu.etu.singleton.ecsp.lifecycle;

import java.util.Set;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationStatus;

/** Pattern: State (ConcreteState) - PAT-12. Rescore and what-if cause no transition (DEC-PAT-26, FR-04.5). */
public record ScoredState() implements ApplicationState {
  @Override
  public ApplicationStatus status() {
    return ApplicationStatus.SCORED;
  }

  @Override
  public Set<ApplicationAction> allowedActions() {
    return ApplicationAction.setOf(
        ApplicationAction.RESCORE, ApplicationAction.EXPLAIN, ApplicationAction.WHAT_IF);
  }

  @Override
  public boolean screeningAttempted() {
    return true;
  }
}
