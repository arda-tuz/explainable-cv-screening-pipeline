package tr.edu.etu.singleton.ecsp.pipeline;

import tr.edu.etu.singleton.ecsp.kernel.ApplicationStatus;
import tr.edu.etu.singleton.ecsp.kernel.Invariants;
import tr.edu.etu.singleton.ecsp.kernel.Stage;

/** A stage's input is not in the required state (validateInput hooks). Status STAGE_FAILED. */
public final class InputValidationException extends PipelineException {
  private final Stage stage;

  public InputValidationException(String errorCode, Stage stage) {
    super(ApplicationStatus.STAGE_FAILED, errorCode);
    this.stage = Invariants.notNull(stage, "InputValidationException.stage");
  }

  public Stage stage() {
    return stage;
  }
}
