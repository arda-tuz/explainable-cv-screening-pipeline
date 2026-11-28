package tr.edu.etu.singleton.ecsp.application.job;

import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationStatus;

/** Pattern: Command (result value) - PAT-11. Value every command returns; the invoker interprets it without knowing the job type. */
public record ItemOutcome(
    ApplicationId applicationId,
    Kind kind,
    ApplicationStatus status,
    String errorCode /* nullable */) {
  public enum Kind {
    SUCCEEDED,
    FAILED,
    SKIPPED
  }

  public boolean abortsJob() {
    return "ERR-LLM-BUDGET-EXHAUSTED".equals(errorCode);
  }

  static ItemOutcome crashed(ApplicationId id) {
    return new ItemOutcome(id, Kind.FAILED, ApplicationStatus.STAGE_FAILED, "ERR-STAGE-FAILED");
  }
}
