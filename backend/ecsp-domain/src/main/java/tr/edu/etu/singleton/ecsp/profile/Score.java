package tr.edu.etu.singleton.ecsp.profile;

import static tr.edu.etu.singleton.ecsp.kernel.Invariants.*;

import java.math.BigDecimal;
import java.util.List;
import tr.edu.etu.singleton.ecsp.kernel.Decimals;
import tr.edu.etu.singleton.ecsp.kernel.LlmCallMetadata;
import tr.edu.etu.singleton.ecsp.posting.RubricParameters;
import tr.edu.etu.singleton.ecsp.posting.StrategyParameters;

/** Pattern: Strategy (result of ScoringStrategy.score) - PAT-03; Builder (Part) - PAT-02 */
public record Score(
    double value,
    String strategyName,
    StrategyParameters parameters,
    List<CriterionContribution> contributions,
    String reason /* nullable: knock-out explanation */,
    List<LlmCallMetadata> llmCalls) {

  public Score {
    inRange(value, 0.0, 100.0, "Score.value");
    check(Decimals.hasAtMostOneDecimal(value), "Score.value", "must have at most one decimal");
    singleLine(strategyName, 64, "Score.strategyName");
    notNull(parameters, "Score.parameters");
    contributions = listCopy(contributions, RubricParameters.MAX_CRITERIA, "Score.contributions");
    check(
        contributions.stream().map(CriterionContribution::key).distinct().count()
            == contributions.size(),
        "Score.contributions",
        "keys must be unique");
    if (reason != null) {
      singleLine(reason, 300, "Score.reason");
      check(
          value == 0.0 && contributions.isEmpty(),
          "Score.reason",
          "a reason marks a knock-out: value 0, no breakdown");
    } else {
      check(
          !contributions.isEmpty(),
          "Score.contributions",
          "a score without a knock-out reason needs its breakdown");
      double weights = contributions.stream().mapToDouble(CriterionContribution::weight).sum();
      check(Math.abs(weights - 1.0) <= 1e-6, "Score.contributions", "weights must sum to 1");
      double points = contributions.stream().mapToDouble(CriterionContribution::points).sum();
      check(
          Decimals.round1(points) == value,
          "Score.value",
          "must equal round1(sum of contribution points)");
    }
    llmCalls =
        listCopy(llmCalls, 64, "Score.llmCalls"); // empty for deterministic strategies (DEC-PAT-12)
  }

  /** Must-Have-First: "Missing required: R2, R5" (PAT-03, 4.7). */
  public static Score knockOut(String strategyName, StrategyParameters parameters, String reason) {
    return new Score(
        0.0, strategyName, parameters, List.of(), notNull(reason, "Score.reason"), List.of());
  }

  public Score withStrategyName(String name) {
    return new Score(value, name, parameters, contributions, reason, llmCalls);
  }

  public boolean knockedOut() {
    return reason != null;
  }

  public BigDecimal costUsd() {
    return LlmCallMetadata.totalCost(llmCalls);
  }
}
