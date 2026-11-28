package tr.edu.etu.singleton.ecsp.api;

import io.swagger.v3.oas.annotations.media.Schema;
import tr.edu.etu.singleton.ecsp.application.FailureView;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationStatus;
import tr.edu.etu.singleton.ecsp.kernel.PipelineFailure;
import tr.edu.etu.singleton.ecsp.kernel.Stage;

@Schema(name = "FailureView")
public record FailureViewDto(
    Stage stage, ApplicationStatus status, String errorCode, String message) {
  static FailureViewDto from(FailureView f, ErrorTexts texts) {
    return new FailureViewDto(f.stage(), f.status(), f.errorCode(), texts.message(f.errorCode()));
  }

  static FailureViewDto from(PipelineFailure f, ErrorTexts texts) { // what-if failure (7.6.1)
    return new FailureViewDto(f.stage(), f.status(), f.errorCode(), texts.message(f.errorCode()));
  }
}
