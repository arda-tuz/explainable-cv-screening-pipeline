package tr.edu.etu.singleton.ecsp.api;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import tr.edu.etu.singleton.ecsp.history.RedactedSummary;
import tr.edu.etu.singleton.ecsp.kernel.ExtractionMethod;
import tr.edu.etu.singleton.ecsp.kernel.SectionType;

@Schema(name = "RedactedSummary")
public record RedactedSummaryDto(
    List<SectionType> presentSections,
    @Schema(nullable = true) ExtractionMethod method,
    @Schema(nullable = true) Double ocrConfidence,
    @Schema(nullable = true) String rawTextHmac,
    int pageCount,
    int imageCount) {
  static RedactedSummaryDto from(RedactedSummary s) {
    return new RedactedSummaryDto(
        s.presentSections(),
        s.method(),
        s.ocrConfidence(),
        s.rawTextHmac(),
        s.pageCount(),
        s.imageCount());
  }
}
