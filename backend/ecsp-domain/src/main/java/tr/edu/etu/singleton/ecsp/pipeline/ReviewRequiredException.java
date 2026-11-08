package tr.edu.etu.singleton.ecsp.pipeline;

import tr.edu.etu.singleton.ecsp.kernel.ApplicationStatus;
import tr.edu.etu.singleton.ecsp.kernel.Invariants;
import tr.edu.etu.singleton.ecsp.kernel.ReviewReason;

/**
 * A stage-3..6 condition that needs a human decision. Status NEEDS_REVIEW with the given reason.
 * No ECSP filter throws it today (stages 1-2 raise review FLAGS, 4.16 rule 3; the PII guard path is
 * PiiLeakBlockedException); it is the reserved, already-mapped extension point for a future stage-3..6 review condition.
 */
public final class ReviewRequiredException extends PipelineException {
  private final ReviewReason reason;

  public ReviewRequiredException(ReviewReason reason, String errorCode) {
    super(ApplicationStatus.NEEDS_REVIEW, errorCode);
    this.reason = Invariants.notNull(reason, "ReviewRequiredException.reason");
  }

  public ReviewReason reason() {
    return reason;
  }
}
