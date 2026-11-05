package tr.edu.etu.singleton.ecsp.api;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import tr.edu.etu.singleton.ecsp.history.StageChange;
import tr.edu.etu.singleton.ecsp.scoring.StrategyDescriptor;

/** Strategy name -> label from the descriptors (DEC-API-13). */
record StrategyLabels(Map<String, String> byName) {
  StrategyLabels {
    byName = Map.copyOf(byName);
  }

  static StrategyLabels of(List<StrategyDescriptor> descriptors) {
    return new StrategyLabels(
        descriptors.stream()
            .collect(Collectors.toMap(StrategyDescriptor::name, StrategyDescriptor::label)));
  }

  String of(String name) {
    return byName.getOrDefault(name, name);
  }

  /** "Score 86.5 by LLM_RUBRIC" -> "Score 86.5 by LLM Rubric Scoring"; other sentences unchanged. */
  String relabel(StageChange change, String summary) {
    if (change instanceof StageChange.Scoring sc && summary.endsWith(" by " + sc.strategyName())) {
      return summary.substring(0, summary.length() - sc.strategyName().length())
          + of(sc.strategyName());
    }
    return summary;
  }
}
