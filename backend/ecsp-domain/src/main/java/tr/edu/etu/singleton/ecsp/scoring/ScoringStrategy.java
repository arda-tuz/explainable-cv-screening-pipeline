package tr.edu.etu.singleton.ecsp.scoring;

import tr.edu.etu.singleton.ecsp.posting.StrategyBinding;
import tr.edu.etu.singleton.ecsp.posting.StrategyParameters;
import tr.edu.etu.singleton.ecsp.profile.Score;
import tr.edu.etu.singleton.ecsp.spec.Specification;

/**
 * Pattern: Strategy (Strategy) - PAT-03; Self-describing Strategy - H-7
 *
 * <p>Teaching points (4.7): the posting picks the algorithm, so changing a scoring method is a
 * settings change and not a code change. That's the difference from State, where the object moves
 * itself to the next state, and from Command, which is a request somebody runs later. Must-Have-First
 * wraps Weighted instead of extending it. Strategies are shared between applications, so they keep no
 * state of their own, and rounding stays in {@code Scores.round1} so all of them round the same way.
 */
public interface ScoringStrategy {
  /** Registry key, stored in every Score (FR-03.4); upper snake case, at most 64 chars. */
  String name();

  /** Display name for the settings page and exports (5.7 addition); overridden by every ECSP strategy. */
  default String label() {
    return name();
  }

  /** One sentence for GET /api/strategies; no CV data, no HTML. */
  String description();

  /** true iff score(..) may call the LLM (UC-04 7a, UC-03 rescoring while the LLM is down). */
  boolean requiresLlm();

  /** Parameters a new posting or a settings reset starts from; must satisfy parameterRules() for any valid posting. */
  StrategyParameters defaultParameters();

  /** The strategy's own validation rules (PAT-18, H-7); evaluated on StrategyBinding before any save or what-if. */
  Specification<StrategyBinding> parameterRules();

  /** Pure with respect to ECSP state: no persistence, no static state; LLM strategies call the Verified Oracle only. */
  Score score(ScoringInput input);
}
