package tr.edu.etu.singleton.ecsp.api;

import io.swagger.v3.oas.annotations.media.Schema;
import tr.edu.etu.singleton.ecsp.application.RankingCounts;

@Schema(name = "RankingCounts")
public record RankingCountsDto(int total, int scored, int pending, int needsReview, int failed) {
  static RankingCountsDto from(RankingCounts c) {
    return new RankingCountsDto(c.total(), c.scored(), c.pending(), c.needsReview(), c.failed());
  }
}
