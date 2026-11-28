package tr.edu.etu.singleton.ecsp.api;

import io.swagger.v3.oas.annotations.media.Schema;
import tr.edu.etu.singleton.ecsp.explanation.StageExplanation;
import tr.edu.etu.singleton.ecsp.kernel.Stage;

@Schema(name = "StageExplanation")
public record StageExplanationDto(
    Stage stage,
    int number,
    @Schema(nullable = true) StageRecordDto record,
    boolean inherited,
    @Schema(nullable = true) Integer inheritedFromRunNumber,
    @Schema(nullable = true) SnapshotViewDto snapshotBefore,
    @Schema(nullable = true) StageChangeDto change,
    @Schema(nullable = true) String summary) {
  static StageExplanationDto from(StageExplanation s, StrategyLabels labels, ErrorTexts texts) {
    return new StageExplanationDto(
        s.stage(),
        s.number(),
        s.record() == null ? null : StageRecordDto.from(s.record(), texts),
        s.inherited(),
        s.inheritedFromRunNumber(),
        s.snapshotBefore() == null ? null : SnapshotViewDto.from(s.snapshotBefore()),
        s.change() == null ? null : StageChangeDto.from(s.change(), s.details(), labels),
        s.change() == null ? null : labels.relabel(s.change(), s.summary())); // DEC-API-13
  }
}
