package tr.edu.etu.singleton.ecsp.application;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import tr.edu.etu.singleton.ecsp.kernel.JobId;
import tr.edu.etu.singleton.ecsp.port.ApplicationHeader;
import tr.edu.etu.singleton.ecsp.port.OfficialScore;
import tr.edu.etu.singleton.ecsp.port.RankingEntry;
import tr.edu.etu.singleton.ecsp.posting.JobPosting;
import tr.edu.etu.singleton.ecsp.scoring.Scores;

/** Builds RankingView (DEC-APP-13) from the light ranking read model (DEC-DB-13: no CLOB). Stateless; inside a read-only unit. */
final class RankingAssembler {

  /** FR-02.7: descending score, ties by ascending application id. The single order of 12.3.7 rule 2 / 12.4.1; the export (13.13, 14.10) inherits it through RankingView.rows. */
  private static final Comparator<RankingEntry> ORDER =
      Scores.rankingOrder(
          (RankingEntry e) -> e.score().value(),
          e -> e.application().id().value()); // 12.3.7 rule 2, 12.4.1

  RankingView assemble(
      JobPosting posting,
      List<RankingEntry> entries /* ascending id, 14.4.5 */,
      Map<String, String> labels,
      JobId activeJob /* nullable */,
      BigDecimal postingCostUsd) {
    List<RankingRow> rows = new ArrayList<>(entries.size());

    List<RankingEntry> ranked =
        entries.stream().filter(e -> e.score() != null).sorted(ORDER).toList();
    int rank = 0;
    for (RankingEntry e : ranked) {
      ApplicationHeader h = e.application();
      OfficialScore s = e.score();
      boolean outdated =
          !s.scoredWith().equals(posting.strategyConfig()); // name AND parameters (DEC-APP-13)
      rows.add(
          new RankingRow(
              ++rank,
              h.id(),
              h.status(),
              s.value(),
              s.summary(),
              s.strategyName(),
              labels.getOrDefault(s.strategyName(), s.strategyName()),
              outdated,
              h.lifecycle().allowedActions()));
    }
    for (RankingEntry e : entries) { // unranked, ascending id
      if (e.score() != null) continue;
      ApplicationHeader h = e.application();
      rows.add(
          new RankingRow(
              null,
              h.id(),
              h.status(),
              null,
              null,
              null,
              null,
              false,
              h.lifecycle().allowedActions()));
    }

    Map<CountBucket, Integer> b =
        CountBucket.tally(entries.stream().map(e -> e.application().lifecycle()).toList());
    RankingCounts counts =
        new RankingCounts(
            entries.size(),
            b.get(CountBucket.SCORED),
            b.get(CountBucket.PENDING),
            b.get(CountBucket.NEEDS_REVIEW),
            b.get(CountBucket.FAILED));
    String name = posting.strategyConfig().strategyName();
    return new RankingView(
        posting.id(),
        posting.title(),
        name,
        labels.getOrDefault(name, name),
        rows,
        counts,
        activeJob,
        postingCostUsd);
  }
}
