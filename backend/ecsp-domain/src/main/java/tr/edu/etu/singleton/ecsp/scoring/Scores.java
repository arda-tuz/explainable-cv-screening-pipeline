package tr.edu.etu.singleton.ecsp.scoring;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.ToDoubleFunction;
import java.util.function.ToLongFunction;
import tr.edu.etu.singleton.ecsp.kernel.Decimals;
import tr.edu.etu.singleton.ecsp.kernel.Invariants;
import tr.edu.etu.singleton.ecsp.kernel.LlmCallMetadata;
import tr.edu.etu.singleton.ecsp.port.llm.RubricScoringOutput;
import tr.edu.etu.singleton.ecsp.posting.RubricCriterion;
import tr.edu.etu.singleton.ecsp.posting.RubricParameters;
import tr.edu.etu.singleton.ecsp.profile.CriterionContribution;
import tr.edu.etu.singleton.ecsp.profile.Score;

/**
 * Pattern: Verified Oracle (Arbiter) - PAT-20. The single home of score arithmetic shared by all strategies:
 * rounding, the total, the rubric formula and the ranking order. Static, stateless (J-5).
 */
public final class Scores {
  private Scores() {}

  /** The one rounding rule (12.3, F-11): BigDecimal HALF_UP to one decimal; delegates to kernel.Decimals. */
  public static double round1(double value) {
    return Decimals.round1(value);
  }

  /**
   * Total = round1(sum of the UNROUNDED contribution points). The expression is identical to the one the Score
   * compact constructor re-checks (DoubleStream.sum, compensated summation), so both sums are bit-identical.
   */
  public static double total(List<CriterionContribution> parts) {
    return round1(parts.stream().mapToDouble(CriterionContribution::points).sum());
  }

  /**
   * LLM rubric formula (12.3, F-9): score = sum(weight x criterion / 10) x 100. One contribution per rubric
   * criterion, in rubric order: rawValue = criterion / 10.0, weight = weightPct / 100.0. Precondition: accepted by
   * RubricScoreVerifier (every rubric key exactly once, integers 0..10), so scoreOf(..) is never empty.
   */
  public static Score rubric(
      String strategyName,
      RubricParameters rubric,
      RubricScoringOutput verified,
      List<LlmCallMetadata> calls) {
    List<CriterionContribution> parts = new ArrayList<>(rubric.criteria().size());
    for (RubricCriterion c : rubric.criteria()) {
      int s =
          verified
              .scoreOf(c.key())
              .orElseThrow(
                  () ->
                      new IllegalStateException(
                          Invariants.CODE + " Scores.rubric: no verified score for " + c.key()))
              .score();
      parts.add(CriterionContribution.of(c.key(), c.label(), s / 10.0, c.weightPct() / 100.0));
    }
    return new Score(total(parts), strategyName, rubric, parts, null, calls);
  }

  /**
   * Ranking order (FR-02.7, 12.3 F-12): score descending, then ApplicationId.value ascending.
   * Intended for RankingView.rows and the Markdown ranking export (sections 13, 14), so both orders are identical.
   */
  public static <T> Comparator<T> rankingOrder(
      ToDoubleFunction<? super T> score, ToLongFunction<? super T> applicationId) {
    Comparator<T> byScoreDesc = Comparator.<T>comparingDouble(score).reversed();
    return byScoreDesc.thenComparingLong(applicationId);
  }
}
