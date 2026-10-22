package tr.edu.etu.singleton.ecsp.posting;

/** Used by WEIGHTED_SKILL_MATCH and MUST_HAVE_FIRST. No constructor checks (R-DM-2). */
public record WeightedParameters(
    int requiredWeightPct, int preferredWeightPct, int experienceWeightPct)
    implements StrategyParameters {
  public static final String TYPE = "WEIGHTED";
  public static final WeightedParameters DEFAULT = new WeightedParameters(60, 25, 15);

  @Override
  public String type() {
    return TYPE;
  }

  public int sum() {
    return requiredWeightPct + preferredWeightPct + experienceWeightPct;
  }
}
