package tr.edu.etu.singleton.ecsp.sandbox;

import tr.edu.etu.singleton.ecsp.kernel.Invariants;

/** One criterion of the side-by-side comparison (section 16 ComparisonRow). */
public record CriterionDelta(
    String key,
    String label,
    Double officialPoints /* nullable */,
    Double variantPoints /* nullable */,
    Double deltaPoints /* nullable */) {
  public CriterionDelta {
    Invariants.notNull(key, "CriterionDelta.key");
    Invariants.notNull(label, "CriterionDelta.label");
  }
}
