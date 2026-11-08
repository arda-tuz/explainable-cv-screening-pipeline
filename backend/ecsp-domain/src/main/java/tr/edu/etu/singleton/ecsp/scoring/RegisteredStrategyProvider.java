package tr.edu.etu.singleton.ecsp.scoring;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import tr.edu.etu.singleton.ecsp.posting.StrategyConfig;

/** Pattern: Strategy lookup bound to the Singleton catalog - PAT-03, PAT-06 (H-4). Immutable, thread-safe. */
public final class RegisteredStrategyProvider implements ScoringStrategyProvider {
  private final Map<String, ScoringStrategy> byName;

  RegisteredStrategyProvider(
      Map<String, ScoringStrategy> byName) { // package-private: only StrategyRegistry.bind
    this.byName = Collections.unmodifiableMap(new LinkedHashMap<>(byName));
  }

  @Override
  public ScoringStrategy get(StrategyConfig config) {
    ScoringStrategy s = byName.get(config.strategyName()); // exact, case-sensitive match
    if (s == null)
      throw new UnknownStrategyException(
          config.strategyName(), List.copyOf(byName.keySet())); // UC-03 2a
    return s;
  }

  @Override
  public List<StrategyDescriptor> descriptors(boolean llmAvailable) {
    return byName.values().stream()
        .map(s -> StrategyDescriptor.of(s, llmAvailable || !s.requiresLlm()))
        .toList();
  }
}
