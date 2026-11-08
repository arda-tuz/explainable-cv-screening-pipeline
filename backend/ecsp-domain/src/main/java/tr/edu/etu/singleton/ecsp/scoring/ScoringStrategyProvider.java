package tr.edu.etu.singleton.ecsp.scoring;

import java.util.List;
import tr.edu.etu.singleton.ecsp.posting.StrategyConfig;

/** Pattern: Strategy (lookup the Context depends on) - PAT-03; Strategy + Singleton - H-4 */
public interface ScoringStrategyProvider {
  /** @throws UnknownStrategyException (ERR-UNKNOWN-STRATEGY, UC-03 2a) if no strategy has config.strategyName(). */
  ScoringStrategy get(StrategyConfig config);

  /** Catalog order; LLM strategies have available == llmAvailable, deterministic ones are always available. */
  List<StrategyDescriptor> descriptors(boolean llmAvailable);
}
