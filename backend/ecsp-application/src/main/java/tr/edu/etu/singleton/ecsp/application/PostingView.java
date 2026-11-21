package tr.edu.etu.singleton.ecsp.application;

import java.time.Instant;
import java.util.List;
import tr.edu.etu.singleton.ecsp.kernel.PostingId;
import tr.edu.etu.singleton.ecsp.posting.Requirement;
import tr.edu.etu.singleton.ecsp.posting.StrategyConfig;

/** GET /api/postings/{id}, and the answer of create/update/setStrategy. */
public record PostingView(
    PostingId id,
    String title,
    String description,
    double minYearsExperience,
    List<Requirement> requirements,
    StrategyConfig strategyConfig,
    String strategyLabel,
    int applicationCount,
    int scoredCount,
    int pendingCount,
    Instant createdAt,
    Instant updatedAt) {
  public PostingView {
    requirements = List.copyOf(requirements);
  }
}
