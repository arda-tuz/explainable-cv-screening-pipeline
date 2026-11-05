package tr.edu.etu.singleton.ecsp.port.llm;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

/** Stage-5 answer of rubric-scoring.v1 (JSON: criteria[{criterion_id, score, reason, evidence_refs}]). */
public record RubricScoringOutput(List<CriterionScore> criteria) {

  public RubricScoringOutput {
    criteria = criteria == null ? List.of() : criteria.stream().filter(Objects::nonNull).toList();
  }

  public record CriterionScore(
      String criterionId, int score, String reason, List<String> evidenceRefs) {
    public CriterionScore {
      criterionId =
          criterionId == null
              ? ""
              : criterionId.strip().toLowerCase(Locale.ROOT); // rubric keys are lower-case
      reason = reason == null ? "" : reason.replace('\r', ' ').replace('\n', ' ').strip();
      evidenceRefs =
          evidenceRefs == null
              ? List.of()
              : evidenceRefs.stream().filter(Objects::nonNull).toList();
    }

    @Override
    public String toString() {
      return "CriterionScore[" + criterionId + ", " + score + "]";
    }
  }

  /** The score of a rubric key (used by Scores.rubric after verification: exactly one per key). */
  public Optional<CriterionScore> scoreOf(String key) {
    return criteria.stream().filter(c -> c.criterionId().equals(key)).findFirst();
  }

  /** Same entries in the given key order (keys without an entry are skipped; the verifier guarantees none). */
  public RubricScoringOutput inOrderOf(List<String> keys) {
    return new RubricScoringOutput(
        keys.stream().map(this::scoreOf).flatMap(Optional::stream).toList());
  }

  @Override
  public String toString() {
    return "RubricScoringOutput[criteria=" + criteria.size() + "]";
  } // J-12
}
