package tr.edu.etu.singleton.ecsp.api;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import tr.edu.etu.singleton.ecsp.explanation.ExplanationReport;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationStatus;
import tr.edu.etu.singleton.ecsp.kernel.ReviewReason;
import tr.edu.etu.singleton.ecsp.lifecycle.ApplicationAction;

/** GET /api/applications/{applicationId}/explanation: explanation.ExplanationReport (7.5.1) on the wire. */
@Schema(name = "ExplanationReport")
public record ExplanationReportDto(
    long applicationId,
    String displayId,
    long postingId,
    String postingTitle,
    ApplicationStatus status,
    List<ApplicationAction> allowedActions,
    List<ReviewReason> reviewReasons,
    @Schema(nullable = true) RunSummaryDto officialRun,
    List<StageExplanationDto> stages,
    @Schema(nullable = true) SnapshotViewDto finalSnapshot,
    @Schema(nullable = true) ScoreDto score,
    @Schema(nullable = true) JustificationDto justification,
    @Schema(nullable = true) EvidenceViewDto evidence,
    List<ExplanationGapDto> gaps,
    LlmTotalsDto totals,
    boolean rescreeningRecommended,
    boolean postingEditedAfterRun) {
  static ExplanationReportDto from(ExplanationReport r, StrategyLabels labels, ErrorTexts texts) {
    return new ExplanationReportDto(
        r.applicationId().value(),
        r.displayId(),
        r.postingId().value(),
        r.postingTitle(),
        r.status(),
        List.copyOf(r.allowedActions()),
        List.copyOf(r.reviewReasons()),
        r.officialRun() == null ? null : RunSummaryDto.from(r.officialRun(), labels),
        r.stages().stream().map(s -> StageExplanationDto.from(s, labels, texts)).toList(),
        r.finalSnapshot() == null ? null : SnapshotViewDto.from(r.finalSnapshot()),
        r.score() == null ? null : ScoreDto.from(r.score(), labels),
        r.justification() == null ? null : JustificationDto.from(r.justification()),
        r.evidence() == null ? null : EvidenceViewDto.from(r.evidence()),
        r.gaps().stream().map(g -> ExplanationGapDto.from(g, texts)).toList(),
        LlmTotalsDto.from(r.totals()),
        r.rescreeningRecommended(),
        r.postingEditedAfterRun());
  }

  @Override
  public String toString() {
    return "ExplanationReportDto[" + displayId + ", " + status + "]";
  }
}
