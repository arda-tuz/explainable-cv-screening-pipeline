package tr.edu.etu.singleton.ecsp.api;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.Map;
import tr.edu.etu.singleton.ecsp.application.ImportItem;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationStatus;
import tr.edu.etu.singleton.ecsp.kernel.ExtractionMethod;
import tr.edu.etu.singleton.ecsp.kernel.ReviewReason;
import tr.edu.etu.singleton.ecsp.lifecycle.ApplicationAction;
import tr.edu.etu.singleton.ecsp.port.DocumentKind;

@Schema(name = "ImportItem")
public record ImportItemDto(
    int index,
    boolean created,
    @Schema(nullable = true) Long applicationId,
    @Schema(nullable = true) String displayId,
    @Schema(nullable = true) ApplicationStatus status,
    @Schema(nullable = true)
        DocumentKind documentKind, // PDF | DOCX | ODT; null for an intake rejection
    @Schema(nullable = true) ExtractionMethod extractionMethod,
    @Schema(nullable = true) Double ocrConfidence,
    List<ReviewReason> reviewReasons,
    List<ApplicationAction> allowedActions,
    @Schema(nullable = true) String errorCode,
    @Schema(nullable = true) String message,
    @Schema(nullable = true) Long duplicateOfId,
    @Schema(nullable = true) String duplicateOfDisplayId) {
  static final String UNKNOWN_EXISTING = "another application";

  static ImportItemDto from(ImportItem i, ErrorTexts texts) {
    ApplicationId id = i.applicationId();
    ApplicationId dup = i.duplicateOf(); // only with ERR-UPLOAD-DUPLICATE (13.3, DEC-APP-15)
    String message =
        i.errorCode() == null
            ? null
            : texts.message(
                i.errorCode(),
                Map.of("existing", dup == null ? UNKNOWN_EXISTING : dup.displayId()));
    return new ImportItemDto(
        i.index(),
        i.created(),
        id == null ? null : id.value(),
        id == null ? null : id.displayId(),
        i.status(),
        i.documentKind(),
        i.extractionMethod(),
        i.ocrConfidence(),
        List.copyOf(i.reviewReasons()),
        List.copyOf(i.allowedActions()),
        i.errorCode(),
        message,
        dup == null ? null : dup.value(),
        dup == null ? null : dup.displayId());
  }
}
