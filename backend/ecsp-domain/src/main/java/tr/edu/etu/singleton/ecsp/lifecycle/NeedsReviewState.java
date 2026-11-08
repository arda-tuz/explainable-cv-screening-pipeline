package tr.edu.etu.singleton.ecsp.lifecycle;

import static tr.edu.etu.singleton.ecsp.kernel.Invariants.check;
import static tr.edu.etu.singleton.ecsp.kernel.Invariants.enumSetCopy;
import static tr.edu.etu.singleton.ecsp.kernel.Invariants.notNull;

import java.util.Set;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationStatus;
import tr.edu.etu.singleton.ecsp.kernel.ReviewReason;

/**
 * Pattern: State (ConcreteState, carries data) - PAT-12. Excluded from LLM processing until a reviewer decides (8a,
 * 2c).
 */
public record NeedsReviewState(Set<ReviewReason> reasons, boolean hadScreeningAttempt)
    implements ApplicationState {
  public NeedsReviewState {
    notNull(reasons, "NeedsReviewState.reasons");
    check(!reasons.isEmpty(), "NeedsReviewState.reasons", "a review needs at least one reason");
    reasons = enumSetCopy(reasons, ReviewReason.class, "NeedsReviewState.reasons");
  }

  @Override
  public ApplicationStatus status() {
    return ApplicationStatus.NEEDS_REVIEW;
  }

  @Override
  public ApplicationState reviewConfirmed() {
    return new AnonymizedState(hadScreeningAttempt);
  }

  @Override
  public ApplicationState reviewRejected() {
    return new TerminalState(ApplicationStatus.REJECTED_BY_REVIEWER);
  }

  @Override
  public Set<ApplicationAction> allowedActions() {
    return ApplicationAction.setOf(ApplicationAction.REVIEW, ApplicationAction.EXPLAIN);
  }

  @Override
  public Set<ReviewReason> reviewReasons() {
    return reasons;
  }

  @Override
  public boolean screeningAttempted() {
    return hadScreeningAttempt;
  }
}
