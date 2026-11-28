package tr.edu.etu.singleton.ecsp.application;

import java.util.Objects;
import tr.edu.etu.singleton.ecsp.posting.StrategyConfig;
import tr.edu.etu.singleton.ecsp.sandbox.PolicySubstitution;

// ---------------------------------------------------------------- what-if (UC-04 step 7)

/** POST /api/applications/{applicationId}/what-if body: another strategy and parameters only; never another model (DEC-LLM-MODEL). */
public record WhatIfRequest(StrategyConfig strategyConfig) {
  public WhatIfRequest {
    Objects.requireNonNull(strategyConfig);
  }

  /** The sandbox's Substitution (7.6.1): the strategy configuration is the only thing a what-if varies. */
  public PolicySubstitution substitution() {
    return new PolicySubstitution(strategyConfig);
  }
}
