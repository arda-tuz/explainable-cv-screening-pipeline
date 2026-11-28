package tr.edu.etu.singleton.ecsp.api;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import tr.edu.etu.singleton.ecsp.application.PostingSummary;

@Schema(name = "PostingSummary")
public record PostingSummaryDto(
    long id,
    String title,
    String strategyName,
    String strategyLabel,
    int requirementCount,
    int requiredCount,
    int preferredCount,
    int applicationCount,
    int scoredCount,
    int pendingCount,
    int needsReviewCount,
    int failedCount,
    Instant updatedAt) {
  static PostingSummaryDto from(PostingSummary s) {
    return new PostingSummaryDto(
        s.id().value(),
        s.title(),
        s.strategyName(),
        s.strategyLabel(),
        s.requirementCount(),
        s.requiredCount(),
        s.preferredCount(),
        s.applicationCount(),
        s.scoredCount(),
        s.pendingCount(),
        s.needsReviewCount(),
        s.failedCount(),
        s.updatedAt());
  }
}
