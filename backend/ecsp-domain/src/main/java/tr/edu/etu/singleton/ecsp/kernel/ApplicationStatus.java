package tr.edu.etu.singleton.ecsp.kernel;

public enum ApplicationStatus {
  RECEIVED,
  ANONYMIZED,
  NEEDS_REVIEW,
  REJECTED_UNPARSEABLE,
  REJECTED_BY_REVIEWER,
  SCREENING,
  SCORED,
  LLM_UNAVAILABLE,
  LLM_INVALID_OUTPUT,
  STAGE_FAILED;

  /** Statuses a failed stage can produce (StageRecord.failureStatus, PipelineFailure.status). */
  public boolean isStageFailure() {
    return switch (this) {
      case NEEDS_REVIEW, REJECTED_UNPARSEABLE, LLM_UNAVAILABLE, LLM_INVALID_OUTPUT, STAGE_FAILED ->
          true;
      case RECEIVED, ANONYMIZED, REJECTED_BY_REVIEWER, SCREENING, SCORED -> false;
    };
  }
}
