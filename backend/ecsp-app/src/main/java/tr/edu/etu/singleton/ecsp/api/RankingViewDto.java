package tr.edu.etu.singleton.ecsp.api;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.util.List;
import tr.edu.etu.singleton.ecsp.application.RankingView;

@Schema(name = "RankingView")
public record RankingViewDto(
    long postingId,
    String postingTitle,
    String strategyName,
    String strategyLabel,
    List<RankingRowDto> rows,
    RankingCountsDto counts,
    @Schema(nullable = true) String activeJobId,
    BigDecimal postingCostUsd) {
  static RankingViewDto from(RankingView v) {
    return new RankingViewDto(
        v.postingId().value(),
        v.postingTitle(),
        v.strategyName(),
        v.strategyLabel(),
        v.rows().stream().map(RankingRowDto::from).toList(),
        RankingCountsDto.from(v.counts()),
        v.activeJobId() == null ? null : v.activeJobId().value().toString(),
        v.postingCostUsd());
  }
}
