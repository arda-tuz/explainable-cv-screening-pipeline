package tr.edu.etu.singleton.ecsp.profile;

import static tr.edu.etu.singleton.ecsp.kernel.Invariants.*;

import tr.edu.etu.singleton.ecsp.posting.RubricCriterion;

/** One line of the score breakdown (UC-04 step 5): points = rawValue x weight x 100, unrounded. */
public record CriterionContribution(
    String key, String label, double rawValue, double weight, double points) {
  public CriterionContribution {
    matches(
        key,
        RubricCriterion.KEY,
        "CriterionContribution.key"); // "required", "preferred", "experience" or a rubric key
    singleLine(label, 80, "CriterionContribution.label");
    inRange(rawValue, 0.0, 1.0, "CriterionContribution.rawValue");
    inRange(weight, 0.0, 1.0, "CriterionContribution.weight");
    inRange(points, 0.0, 100.0, "CriterionContribution.points");
    check(
        Math.abs(points - rawValue * weight * 100.0) <= 1e-9,
        "CriterionContribution.points",
        "must equal rawValue x weight x 100");
  }

  public static CriterionContribution of(String key, String label, double rawValue, double weight) {
    return new CriterionContribution(key, label, rawValue, weight, rawValue * weight * 100.0);
  }
}
