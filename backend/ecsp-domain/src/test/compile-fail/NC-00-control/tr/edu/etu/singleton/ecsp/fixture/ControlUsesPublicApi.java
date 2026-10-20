package tr.edu.etu.singleton.ecsp.fixture;

import tr.edu.etu.singleton.ecsp.kernel.ApplicationStatus;
import tr.edu.etu.singleton.ecsp.kernel.PipelineFailure;
import tr.edu.etu.singleton.ecsp.kernel.Stage;

/** NC-00 control: uses the public kernel API, so it must compile (2.7.4). */
final class ControlUsesPublicApi {
  PipelineFailure attempt() {
    return PipelineFailure.of(Stage.PARSING, ApplicationStatus.STAGE_FAILED, "ERR-STAGE-FAILED");
  }
}
