package tr.edu.etu.singleton.ecsp.lifecycle;

import static tr.edu.etu.singleton.ecsp.kernel.Invariants.check;
import static tr.edu.etu.singleton.ecsp.kernel.Invariants.matches;
import static tr.edu.etu.singleton.ecsp.kernel.Invariants.notNull;

import java.util.Optional;
import tr.edu.etu.singleton.ecsp.kernel.Invariants;
import tr.edu.etu.singleton.ecsp.kernel.RunKind;
import tr.edu.etu.singleton.ecsp.kernel.Stage;

/** Pattern: State (behaviour result) - PAT-12. What "screen this application" means in the current state. */
public sealed interface ScreeningPlan {

  /** AnonymizedState(false): continue run 1 with stages 3-6. */
  record ResumeInitialRun() implements ScreeningPlan {}

  /**
   * RetryableFailureState, or AnonymizedState(true) after a reviewed guard block: new RETRY run from {@code from}. Every
   * state of 5.8.3 plans from SKILL_EXTRACTION; the record admits any LLM stage (same check as 4.16).
   */
  record StartRetryRun(Stage from) implements ScreeningPlan {
    public StartRetryRun {
      notNull(from, "ScreeningPlan.StartRetryRun.from");
      check(
          from.compareTo(Stage.SKILL_EXTRACTION) >= 0 && from != Stage.COMPLETED,
          "ScreeningPlan.StartRetryRun.from",
          "a retry starts at SKILL_EXTRACTION or later");
    }
  }

  /** Not screenable now; errorCode is the 409 answer (ERR-NOT-SCREENABLE or ERR-REUPLOAD-REQUIRED). */
  record Refused(String errorCode) implements ScreeningPlan {
    public Refused {
      matches(errorCode, Invariants.ERROR_CODE, "ScreeningPlan.Refused.errorCode");
    }
  }

  /** INITIAL, RETRY, or empty for Refused. */
  default Optional<RunKind> runKind() {
    return switch (this) {
      case ResumeInitialRun r -> Optional.of(RunKind.INITIAL);
      case StartRetryRun s -> Optional.of(RunKind.RETRY);
      case Refused f -> Optional.empty();
    };
  }
}
