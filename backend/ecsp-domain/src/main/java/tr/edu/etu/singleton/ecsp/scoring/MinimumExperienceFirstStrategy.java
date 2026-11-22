package tr.edu.etu.singleton.ecsp.scoring;

import java.util.Locale;
import java.util.Objects;
import tr.edu.etu.singleton.ecsp.posting.StrategyBinding;
import tr.edu.etu.singleton.ecsp.posting.StrategyParameters;
import tr.edu.etu.singleton.ecsp.profile.Score;
import tr.edu.etu.singleton.ecsp.spec.Specification;

/** Pattern: Strategy (ConcreteStrategy) - PAT-03. SC-5 extension drill: hard minimum experience, then Weighted Skill Match. */
public final class MinimumExperienceFirstStrategy implements ScoringStrategy {

  public static final String NAME = "MIN_EXPERIENCE_FIRST";
  private final WeightedSkillMatchStrategy weighted;

  public MinimumExperienceFirstStrategy(WeightedSkillMatchStrategy weighted) {
    this.weighted = Objects.requireNonNull(weighted);
  }

  @Override
  public String name() {
    return NAME;
  }

  @Override
  public String label() {
    return "Minimum-Experience-First";
  }

  @Override
  public String description() {
    return "Deterministic, no LLM call: 0 if relevant experience is below the posting's minimum"
        + " years, otherwise Weighted Skill Match.";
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
    Score base = weighted.score(in);
    double min = in.posting().minYearsExperience(), years = in.match().relevantYears();
    return years >= min
        ? base.withStrategyName(NAME)
        : Score.knockOut(
            NAME,
            base.parameters(),
            String.format(
                Locale.ROOT, "Relevant experience %.1f of %.1f required years", years, min));
  }
}
