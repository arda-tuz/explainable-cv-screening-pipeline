package tr.edu.etu.singleton.ecsp.api;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import tr.edu.etu.singleton.ecsp.application.PostingView;

@Schema(name = "PostingView")
public record PostingViewDto(
    long id,
    String title,
    String description,
    double minYearsExperience,
    List<RequirementDto> requirements,
    StrategyConfigDto strategyConfig,
    String strategyLabel,
    int applicationCount,
    int scoredCount,
    int pendingCount,
    Instant createdAt,
    Instant updatedAt) {
  static PostingViewDto from(PostingView v) {
    return new PostingViewDto(
        v.id().value(),
        v.title(),
        v.description(),
        v.minYearsExperience(),
        v.requirements().stream().map(RequirementDto::from).toList(),
        StrategyConfigDto.from(v.strategyConfig()),
        v.strategyLabel(),
        v.applicationCount(),
        v.scoredCount(),
        v.pendingCount(),
        v.createdAt(),
        v.updatedAt());
  }
}
