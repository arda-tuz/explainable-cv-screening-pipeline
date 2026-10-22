package tr.edu.etu.singleton.ecsp.sandbox;

import java.util.Objects;
import tr.edu.etu.singleton.ecsp.posting.StrategyConfig;

/**
 * Pattern: Audited Step (Substitution, Sandboxed variant) - PAT-09.
 * The only thing a what-if may substitute is the scoring strategy with its parameters. There is no model component:
 * every LLM call uses the one model claude-haiku-5-5 (DEC-LLM-MODEL), so a what-if can never change the model.
 */
public record PolicySubstitution(StrategyConfig strategy) {
  public PolicySubstitution {
    Objects.requireNonNull(strategy);
  }
}
