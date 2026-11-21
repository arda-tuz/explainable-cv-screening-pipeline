package tr.edu.etu.singleton.ecsp.application;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;
import tr.edu.etu.singleton.ecsp.kernel.JobId;
import tr.edu.etu.singleton.ecsp.kernel.PostingId;

/** GET /api/postings/{postingId}/ranking. activeJobId: oldest QUEUED/RUNNING job of the posting (DEC-APP-06). */
public record RankingView(
    PostingId postingId,
    String postingTitle,
    String strategyName,
    String strategyLabel,
    List<RankingRow> rows,
    RankingCounts counts,
    JobId activeJobId /* nullable */,
    BigDecimal postingCostUsd) {
  public RankingView {
    rows = List.copyOf(rows);
    Objects.requireNonNull(counts);
    Objects.requireNonNull(postingCostUsd);
  }
}
