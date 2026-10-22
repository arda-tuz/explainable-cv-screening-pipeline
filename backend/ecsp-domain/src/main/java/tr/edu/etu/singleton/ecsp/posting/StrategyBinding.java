package tr.edu.etu.singleton.ecsp.posting;

import static tr.edu.etu.singleton.ecsp.kernel.Invariants.*;

/** Pattern: Specification (candidate object) - PAT-18. "These parameters for this posting." */
public record StrategyBinding(JobPosting posting, StrategyParameters parameters) {
  public StrategyBinding {
    notNull(posting, "StrategyBinding.posting");
    notNull(parameters, "StrategyBinding.parameters");
  }

  public static StrategyBinding of(JobPosting posting) {
    return new StrategyBinding(posting, posting.strategyConfig().parameters());
  }

  public static StrategyBinding of(JobPosting posting, StrategyConfig config) {
    return new StrategyBinding(posting, config.parameters());
  }
}
