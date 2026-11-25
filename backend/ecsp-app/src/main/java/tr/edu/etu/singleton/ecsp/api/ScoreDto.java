package tr.edu.etu.singleton.ecsp.api;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import tr.edu.etu.singleton.ecsp.profile.Score;

/** profile.Score; llmCalls lists every paid attempt (DEC-PAT-12); strategyLabel is resolved at the edge (DEC-API-13). */
@Schema(name = "Score")
public record ScoreDto(
    double value,
    String strategyName,
    String strategyLabel,
    StrategyParametersDto parameters,
    List<CriterionContributionDto> contributions,
    @Schema(nullable = true) String reason,
    List<LlmCallMetadataDto> llmCalls) {
  static ScoreDto from(Score s, StrategyLabels labels) {
    return new ScoreDto(
        s.value(),
        s.strategyName(),
        labels.of(s.strategyName()),
        StrategyParametersDto.from(s.parameters()),
        s.contributions().stream().map(CriterionContributionDto::from).toList(),
        s.reason(),
        LlmCallMetadataDto.all(s.llmCalls()));
  }
}
