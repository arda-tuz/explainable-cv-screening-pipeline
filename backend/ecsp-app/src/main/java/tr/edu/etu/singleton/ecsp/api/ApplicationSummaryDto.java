package tr.edu.etu.singleton.ecsp.api;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import tr.edu.etu.singleton.ecsp.application.ApplicationSummary;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationStatus;
import tr.edu.etu.singleton.ecsp.kernel.ExtractionMethod;
import tr.edu.etu.singleton.ecsp.kernel.ReviewReason;
import tr.edu.etu.singleton.ecsp.lifecycle.ApplicationAction;

@Schema(name = "ApplicationSummary")
public record ApplicationSummaryDto(
    long id,
    String displayId,
    long postingId,
    ApplicationStatus status,
    List<ReviewReason> reviewReasons,
    @Schema(nullable = true) ExtractionMethod extractionMethod,
    @Schema(nullable = true) Double ocrConfidence,
    List<ApplicationAction> allowedActions,
    Instant createdAt) {
  static ApplicationSummaryDto from(ApplicationSummary s) {
    return new ApplicationSummaryDto(
        s.id().value(),
        s.id().displayId(),
        s.postingId().value(),
        s.status(),
        List.copyOf(s.reviewReasons()),
        s.extractionMethod(),
        s.ocrConfidence(),
        List.copyOf(s.allowedActions()),
        s.createdAt());
  }
}
