package tr.edu.etu.singleton.ecsp.posting;

import static tr.edu.etu.singleton.ecsp.kernel.Invariants.*;

/** Which registered strategy scores this posting, with its parameters (FR-03.2, FR-03.4). */
public record StrategyConfig(String strategyName, StrategyParameters parameters) {
  public StrategyConfig {
    singleLine(
        strategyName,
        64,
        "StrategyConfig.strategyName"); // unknown names are legal here: UC-03 2a is answered
    notNull(
        parameters,
        "StrategyConfig.parameters"); // by the registry (UnknownStrategyException, section 12)
  }
}
