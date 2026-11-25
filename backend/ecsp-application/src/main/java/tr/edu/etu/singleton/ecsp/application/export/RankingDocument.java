package tr.edu.etu.singleton.ecsp.application.export;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationStatus;
import tr.edu.etu.singleton.ecsp.kernel.PostingId;
import tr.edu.etu.singleton.ecsp.profile.CandidateProfile;

/**
 * Input of the ranking export (DEC-DB-14), assembled by ScreeningService.exportRankingMarkdown (13) from
 * ProfileRepository.rankingEntries + profileOf in display order: ranked rows first (rank 1..n), then unscored rows.
 */
public record RankingDocument(
    PostingId postingId,
    String postingTitle,
    String strategyName,
    String strategyLabel,
    Instant generatedAt,
    List<Row> rows) {
  public RankingDocument {
    Objects.requireNonNull(postingId);
    Objects.requireNonNull(postingTitle);
    Objects.requireNonNull(strategyName);
    Objects.requireNonNull(strategyLabel);
    Objects.requireNonNull(generatedAt);
    rows = List.copyOf(rows);
  }

  /**
   * rank and profile are present together (a scored row whose profile could not be read is exported as unscored);
   * a ranked row also carries its scoredWithLabel; an unscored row may carry one (13.13 passes the RankingRow value), which
   * the template ignores.
   */
  public record Row(
      Integer rank /* nullable */,
      ApplicationId applicationId,
      ApplicationStatus status,
      CandidateProfile profile /* nullable */,
      String scoredWithLabel /* nullable */,
      boolean strategyOutdated) {
    public Row {
      Objects.requireNonNull(applicationId);
      Objects.requireNonNull(status);
      if ((rank == null) != (profile == null))
        throw new IllegalArgumentException("ERR-INVARIANT RankingDocument.Row: rank iff profile");
      if (rank != null && rank < 1)
        throw new IllegalArgumentException("ERR-INVARIANT RankingDocument.Row.rank: >= 1");
      if (rank != null && scoredWithLabel == null)
        throw new IllegalArgumentException(
            "ERR-INVARIANT RankingDocument.Row.scoredWithLabel: required for a ranked row");
    }

    @Override
    public String toString() {
      return "RankingDocument.Row[" + applicationId.displayId() + ", rank=" + rank + "]";
    }
  }

  @Override
  public String toString() {
    return "RankingDocument[" + postingId.value() + ", rows=" + rows.size() + "]";
  }
}
