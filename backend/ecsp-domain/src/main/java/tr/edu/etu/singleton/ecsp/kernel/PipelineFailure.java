package tr.edu.etu.singleton.ecsp.kernel;

/** Fail-stop result of a stage (in kernel by DEC-PAT-01). message is reserved and always null (DEC-PAT-36). */
public record PipelineFailure(
    Stage stage, ApplicationStatus status, String errorCode, String message) {
  public PipelineFailure {
    Invariants.notNull(stage, "PipelineFailure.stage");
    Invariants.check(stage.isPipelineStage(), "PipelineFailure.stage", "must be a pipeline stage");
    Invariants.notNull(status, "PipelineFailure.status");
    Invariants.check(
        status.isStageFailure(), "PipelineFailure.status", "must be a stage failure status");
    Invariants.matches(errorCode, Invariants.ERROR_CODE, "PipelineFailure.errorCode");
    Invariants.check(
        message == null,
        "PipelineFailure.message",
        "must be null: user text is rendered from errorCode at the API edge (J-9)");
  }

  public static PipelineFailure of(Stage stage, ApplicationStatus status, String errorCode) {
    return new PipelineFailure(stage, status, errorCode, null);
  }
}
