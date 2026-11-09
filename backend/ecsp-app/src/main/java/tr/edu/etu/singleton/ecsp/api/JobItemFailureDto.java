package tr.edu.etu.singleton.ecsp.api;

import io.swagger.v3.oas.annotations.media.Schema;
import tr.edu.etu.singleton.ecsp.application.JobView;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationStatus;

/** A FAILED job item (JobView.JobItemFailure, DEC-PAT-26): the only place a failed RESCORE is visible (the application stays SCORED). */
@Schema(name = "JobItemFailure")
public record JobItemFailureDto(
    long applicationId,
    String displayId,
    ApplicationStatus status,
    String errorCode,
    String message) {
  static JobItemFailureDto from(JobView.JobItemFailure f, ErrorTexts texts) {
    return new JobItemFailureDto(
        f.applicationId().value(),
        f.applicationId().displayId(),
        f.status(),
        f.errorCode(),
        texts.message(f.errorCode()));
  }
}
