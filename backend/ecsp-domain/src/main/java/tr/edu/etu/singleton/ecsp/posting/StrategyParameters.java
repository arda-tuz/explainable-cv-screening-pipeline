package tr.edu.etu.singleton.ecsp.posting;

/**
 * Pattern: Strategy (parameter family) - PAT-03. Sealed: a new parameter shape extends permits
 * (PAT-03 pitfall 3).
 */
public sealed interface StrategyParameters permits WeightedParameters, RubricParameters {
  /** JSON discriminator value (5.10): "WEIGHTED" or "RUBRIC". */
  String type();
}
