package tr.edu.etu.singleton.ecsp.api;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import tr.edu.etu.singleton.ecsp.application.RankingRow;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationStatus;
import tr.edu.etu.singleton.ecsp.lifecycle.ApplicationAction;

@Schema(name = "RankingRow")
public record RankingRowDto(
    @Schema(nullable = true) Integer rank,
    long applicationId,
    String displayId,
    ApplicationStatus status,
    @Schema(nullable = true) Double score,
    @Schema(nullable = true) String summary,
    @Schema(nullable = true) String scoredWithStrategyName,
    @Schema(nullable = true) String scoredWithStrategyLabel,
    boolean strategyOutdated,
    List<ApplicationAction> allowedActions) {
  static RankingRowDto from(RankingRow r) {
    return new RankingRowDto(
        r.rank(),
        r.applicationId().value(),
        r.applicationId().displayId(),
        r.status(),
        r.score(),
        r.summary(),
        r.scoredWithStrategyName(),
        r.scoredWithStrategyLabel(),
        r.strategyOutdated(),
        List.copyOf(r.allowedActions()));
  }
}
