package tr.edu.etu.singleton.ecsp.lifecycle;

import static tr.edu.etu.singleton.ecsp.kernel.Invariants.check;
import static tr.edu.etu.singleton.ecsp.kernel.Invariants.notNull;
import static tr.edu.etu.singleton.ecsp.kernel.Invariants.violation;

import java.util.Set;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationStatus;
import tr.edu.etu.singleton.ecsp.kernel.PipelineFailure;
import tr.edu.etu.singleton.ecsp.kernel.ReviewReason;

/** Pattern: State (ConcreteState) - PAT-12. Row created, UC-01 stages 1-2 not finished. */
public record ReceivedState() implements ApplicationState {
  @Override
  public ApplicationStatus status() {
    return ApplicationStatus.RECEIVED;
  }

  /** Review flags are not failures (4.16 rule 3): the import ends ANONYMIZED or NEEDS_REVIEW. */
  @Override
  public ApplicationState importFinished(Set<ReviewReason> reasons) {
    notNull(reasons, "ReceivedState.importFinished.reasons");
    return reasons.isEmpty() ? new AnonymizedState(false) : new NeedsReviewState(reasons, false);
  }

  /** 5b, a stage 1-2 error, or startup recovery: terminal, because the upload is never stored (FR-01.5). */
  @Override
  public ApplicationState importFailed(PipelineFailure f) {
    notNull(f, "ReceivedState.importFailed.failure");
    check(
        f.stage().isLocal(),
        "ReceivedState.importFailed",
        "an import fails only at PARSING or ANONYMIZATION");
    return switch (f.status()) {
      case REJECTED_UNPARSEABLE, STAGE_FAILED -> new TerminalState(f.status());
      default -> throw violation("ReceivedState.importFailed", "not an import failure status");
    };
  }
}
