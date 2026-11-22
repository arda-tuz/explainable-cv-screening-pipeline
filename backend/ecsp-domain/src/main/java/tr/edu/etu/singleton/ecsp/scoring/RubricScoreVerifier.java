package tr.edu.etu.singleton.ecsp.scoring;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.stream.Collectors;
import tr.edu.etu.singleton.ecsp.oracle.OutputVerifier;
import tr.edu.etu.singleton.ecsp.oracle.Verification;
import tr.edu.etu.singleton.ecsp.port.llm.RubricScoringOutput;
import tr.edu.etu.singleton.ecsp.port.llm.RubricScoringOutput.CriterionScore;
import tr.edu.etu.singleton.ecsp.posting.RubricParameters;
import tr.edu.etu.singleton.ecsp.spec.Violation;

/** Pattern: Verified Oracle (ConcreteVerifier) - PAT-20. Created with a plain new: no template, no subclass (contrast PAT-13). */
final class RubricScoreVerifier implements OutputVerifier<RubricScoringOutput> {

  static final int MIN_SCORE = 0, MAX_SCORE = 10;

  private final RubricParameters rubric;

  RubricScoreVerifier(RubricParameters rubric) {
    this.rubric = Objects.requireNonNull(rubric);
  }

  @Override
  public Verification<RubricScoringOutput> verify(RubricScoringOutput out) {
    List<String> keys = rubric.keys();
    List<Violation> v = new ArrayList<>();
    Map<String, Long> counts =
        out.criteria().stream()
            .collect(
                Collectors.groupingBy(
                    CriterionScore::criterionId, TreeMap::new, Collectors.counting()));
    keys.stream()
        .filter(k -> !counts.containsKey(k)) // RB-1
        .forEach(
            k ->
                v.add(
                    new Violation(
                        "MISSING_CRITERION", "$.criteria", "no score for criterion " + k, k)));
    // RB-2
    if (counts.keySet().stream().anyMatch(k -> !keys.contains(k)))
      v.add(
          Violation.of(
              "UNKNOWN_CRITERION",
              "$.criteria",
              "a score names a criterion that is not in the rubric"));
    keys.stream()
        .filter(k -> counts.getOrDefault(k, 0L) > 1) // RB-3
        .forEach(
            k ->
                v.add(
                    new Violation(
                        "DUPLICATE_CRITERION", "$.criteria", "more than one score for " + k, k)));
    for (int i = 0; i < out.criteria().size(); i++) { // RB-4
      CriterionScore c = out.criteria().get(i);
      if (c.score() < MIN_SCORE || c.score() > MAX_SCORE)
        v.add(
            new Violation(
                "SCORE_OUT_OF_RANGE",
                "$.criteria[" + i + "].score",
                "a score must be an integer from 0 to 10",
                keys.contains(c.criterionId()) ? c.criterionId() : null));
    }
    return v.isEmpty()
        ? new Verification.Accepted<>(out.inOrderOf(keys), Map.of()) // RB-6
        : new Verification.Rejected<>(v); // RB-5
  }
}
