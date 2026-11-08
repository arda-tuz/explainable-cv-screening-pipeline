package tr.edu.etu.singleton.ecsp.scoring;

import java.util.List;
import tr.edu.etu.singleton.ecsp.posting.JobPosting;
import tr.edu.etu.singleton.ecsp.posting.PostingRules;
import tr.edu.etu.singleton.ecsp.posting.StrategyBinding;
import tr.edu.etu.singleton.ecsp.posting.StrategyParameters;
import tr.edu.etu.singleton.ecsp.posting.WeightedParameters;
import tr.edu.etu.singleton.ecsp.profile.CriterionContribution;
import tr.edu.etu.singleton.ecsp.profile.MatchResult;
import tr.edu.etu.singleton.ecsp.profile.Score;
import tr.edu.etu.singleton.ecsp.spec.Specification;

/** Pattern: Strategy (ConcreteStrategy) - PAT-03. Deterministic, no LLM call (12.3, F-6). Stateless. */
public final class WeightedSkillMatchStrategy implements ScoringStrategy {

  public static final String NAME = "WEIGHTED_SKILL_MATCH";
  static final String KEY_REQUIRED = "required",
      KEY_PREFERRED = "preferred",
      KEY_EXPERIENCE = "experience";

  @Override
  public String name() {
    return NAME;
  }

  @Override
  public String label() {
    return "Weighted Skill Match";
  }

  @Override
  public String description() {
    return "Deterministic, no LLM call: 100 x (wR x req + wP x pref + wE x exp) from the"
        + " requirement verdicts and relevant years.";
  }

  @Override
  public boolean requiresLlm() {
    return false;
  }

  @Override
  public StrategyParameters defaultParameters() {
    return WeightedParameters.DEFAULT;
  } // 60 / 25 / 15

  @Override
  public Specification<StrategyBinding> parameterRules() {
    return PostingRules.WEIGHTED;
  }

  @Override
  public Score score(ScoringInput in) {
    if (!(in.posting().strategyConfig().parameters() instanceof WeightedParameters w))
      throw new IllegalArgumentException(
          "ERR-STRATEGY-PARAMS"); // unreachable after PostingRules.WEIGHTED
    List<CriterionContribution> parts = contributions(w, in.posting(), in.match());
    return new Score(
        Scores.total(parts),
        NAME,
        w,
        parts,
        null,
        List.of()); // reason null, llmCalls empty (DEC-PAT-12)
  }

  /** Rules F-1..F-6 of 12.3. Package-private: only score(..) and the scoring tests call it. */
  static List<CriterionContribution> contributions(
      WeightedParameters w, JobPosting posting, MatchResult match) {
    boolean noPreferred = posting.preferred().isEmpty();
    double wr, wp, we;
    if (noPreferred) { // F-5: share wP in proportion to wR : wE
      int base = w.requiredWeightPct() + w.experienceWeightPct();
      if (base <= 0)
        throw new IllegalArgumentException(
            "ERR-WEIGHT-REDISTRIBUTION"); // unreachable: REDISTRIBUTABLE
      wr = (double) w.requiredWeightPct() / base;
      we = (double) w.experienceWeightPct() / base;
      wp = 0.0;
    } else {
      wr = w.requiredWeightPct() / 100.0;
      wp = w.preferredWeightPct() / 100.0;
      we = w.experienceWeightPct() / 100.0;
    }
    double req = match.averageCredit(posting.required()); // F-2
    double pref = noPreferred ? 0.0 : match.averageCredit(posting.preferred()); // F-3
    double min = posting.minYearsExperience();
    double exp = min <= 0.0 ? 1.0 : Math.min(1.0, match.relevantYears() / min); // F-4
    return List.of(
        CriterionContribution.of(KEY_REQUIRED, "Required requirements", req, wr),
        CriterionContribution.of(KEY_PREFERRED, "Preferred requirements", pref, wp),
        CriterionContribution.of(KEY_EXPERIENCE, "Relevant experience", exp, we));
  }
}
