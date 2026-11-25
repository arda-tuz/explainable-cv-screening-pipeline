package tr.edu.etu.singleton.ecsp.api;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import tr.edu.etu.singleton.ecsp.history.ScreeningRun;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationStatus;
import tr.edu.etu.singleton.ecsp.kernel.RunKind;

@Schema(name = "RunSummary")
public record RunSummaryDto(
    long runId,
    int runNumber,
    RunKind kind,
    @Schema(nullable = true) Long parentRunId,
    StrategyConfigDto strategyConfig,
    String strategyLabel,
    boolean official,
    Instant startedAt,
    @Schema(nullable = true) Instant finishedAt,
    @Schema(nullable = true) ApplicationStatus outcome) {
  static RunSummaryDto from(ScreeningRun r, StrategyLabels labels) {
    return new RunSummaryDto(
        r.id().value(),
        r.runNumber(),
        r.kind(),
        r.parentRunId() == null ? null : r.parentRunId().value(),
        StrategyConfigDto.from(r.strategyConfig()),
        labels.of(r.strategyConfig().strategyName()),
        r.official(),
        r.startedAt(),
        r.finishedAt(),
        r.outcome());
  }
}
