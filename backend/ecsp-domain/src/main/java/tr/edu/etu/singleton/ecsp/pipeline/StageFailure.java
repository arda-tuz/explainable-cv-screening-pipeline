package tr.edu.etu.singleton.ecsp.pipeline;

import java.util.Objects;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationStatus;

/** Result of the onError hook (DEC-PAT-37). Not a pattern participant on its own. */
public record StageFailure(ApplicationStatus status, String errorCode) {
  public static final StageFailure DEFAULT =
      new StageFailure(ApplicationStatus.STAGE_FAILED, "ERR-STAGE-FAILED");

  public StageFailure {
    Objects.requireNonNull(status);
    Objects.requireNonNull(errorCode);
    if (status == ApplicationStatus.NEEDS_REVIEW)
      throw new IllegalArgumentException("use ReviewRequiredException");
  }
}
