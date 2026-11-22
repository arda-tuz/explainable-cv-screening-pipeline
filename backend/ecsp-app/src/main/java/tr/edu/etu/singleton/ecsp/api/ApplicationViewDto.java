package tr.edu.etu.singleton.ecsp.api;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import tr.edu.etu.singleton.ecsp.application.ApplicationView;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationStatus;
import tr.edu.etu.singleton.ecsp.kernel.ExtractionMethod;
import tr.edu.etu.singleton.ecsp.kernel.ReviewReason;
import tr.edu.etu.singleton.ecsp.kernel.TokenType;
import tr.edu.etu.singleton.ecsp.lifecycle.ApplicationAction;

@Schema(name = "ApplicationView")
public record ApplicationViewDto(
    long id,
    String displayId,
    long postingId,
    String postingTitle,
    ApplicationStatus status,
    List<ReviewReason> reviewReasons,
    List<String> reviewDetails, // DEC-APP-09 detail codes
    List<ApplicationAction> allowedActions,
    @Schema(nullable = true) ExtractionMethod extractionMethod,
    @Schema(nullable = true) Double ocrConfidence,
    @Schema(nullable = true) String anonymizedText, // anonymized only, never raw (FR-01.5)
    List<PiiFindingDto> piiFindings,
    List<RedactionSpanDto> redactions, // DEC-ANON-25
    Map<TokenType, Integer> replacementCounts,
    int imagesRemoved,
    @Schema(nullable = true) FailureViewDto failure,
    Instant createdAt,
    Instant updatedAt) {
  static ApplicationViewDto from(ApplicationView v, ErrorTexts texts) {
    return new ApplicationViewDto(
        v.id().value(),
        v.id().displayId(),
        v.postingId().value(),
        v.postingTitle(),
        v.status(),
        List.copyOf(v.reviewReasons()),
        List.copyOf(v.reviewDetails()),
        List.copyOf(v.allowedActions()),
        v.extractionMethod(),
        v.ocrConfidence(),
        v.anonymizedText(),
        v.piiFindings().stream().map(PiiFindingDto::from).toList(),
        v.redactions().stream().map(RedactionSpanDto::from).toList(),
        v.replacementCounts(),
        v.imagesRemoved(),
        v.failure() == null ? null : FailureViewDto.from(v.failure(), texts),
        v.createdAt(),
        v.updatedAt());
  }

  @Override
  public String toString() {
    return "ApplicationViewDto[" + displayId + ", " + status + "]";
  } // J-12
}
