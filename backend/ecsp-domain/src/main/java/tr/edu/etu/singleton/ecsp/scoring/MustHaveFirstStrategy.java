package tr.edu.etu.singleton.ecsp.scoring;

import java.util.List;
import java.util.Objects;
import tr.edu.etu.singleton.ecsp.posting.Requirement;
import tr.edu.etu.singleton.ecsp.posting.Requirements;
import tr.edu.etu.singleton.ecsp.posting.StrategyBinding;
import tr.edu.etu.singleton.ecsp.posting.StrategyParameters;
import tr.edu.etu.singleton.ecsp.profile.Score;
import tr.edu.etu.singleton.ecsp.spec.Specification;

/** Pattern: Strategy (ConcreteStrategy) - PAT-03. Reuses Weighted Skill Match by composition, not inheritance. */
public final class MustHaveFirstStrategy implements ScoringStrategy {

  public static final String NAME = "MUST_HAVE_FIRST";
  static final String REASON_PREFIX = "Missing required: ";
  private final WeightedSkillMatchStrategy weighted;

  public MustHaveFirstStrategy(WeightedSkillMatchStrategy weighted) {
    this.weighted = Objects.requireNonNull(weighted);
  }

  @Override
  public String name() {
    return NAME;
  }

  @Override
  public String label() {
    return "Must-Have-First";
  }

  @Override
  public String description() {
    return "Deterministic, no LLM call: 0 if any required requirement is not met (the reason names"
        + " it), otherwise Weighted Skill Match.";
  }

  @Override
  public boolean requiresLlm() {
    return false;
  }

  @Override
  public StrategyParameters defaultParameters() {
    return weighted.defaultParameters();
  }

  @Override
  public Specification<StrategyBinding> parameterRules() {
    return weighted.parameterRules();
  }

  @Override
  public Score score(ScoringInput in) {
    Score base = weighted.score(in); // also type-checks the parameters
    List<Requirement> missing = in.match().notMet(in.posting().required()); // posting order
    return missing.isEmpty()
        ? base.withStrategyName(NAME) // F-7: same value and breakdown
        : Score.knockOut(NAME, base.parameters(), REASON_PREFIX + Requirements.ids(missing)); // F-8
  }
}
