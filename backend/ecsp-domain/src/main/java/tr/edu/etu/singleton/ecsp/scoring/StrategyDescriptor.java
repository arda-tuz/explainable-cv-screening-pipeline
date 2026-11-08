package tr.edu.etu.singleton.ecsp.scoring;

import static tr.edu.etu.singleton.ecsp.kernel.Invariants.*;

import tr.edu.etu.singleton.ecsp.posting.StrategyParameters;

/**
 * Pattern: Strategy self-description, published through the Singleton catalog - H-7. GET /api/strategies.
 * Normative declaration; sections 3.4.1 and 4.10 use this component order.
 */
public record StrategyDescriptor(
    String name,
    String description,
    boolean requiresLlm,
    StrategyParameters defaultParameters,
    boolean available,
    String label) {
  public StrategyDescriptor {
    singleLine(name, 64, "StrategyDescriptor.name");
    boundedText(description, 500, "StrategyDescriptor.description");
    notNull(defaultParameters, "StrategyDescriptor.defaultParameters");
    check(
        available || requiresLlm,
        "StrategyDescriptor.available",
        "only LLM strategies can be unavailable (UC-04 7a)");
    singleLine(label, 80, "StrategyDescriptor.label");
  }

  public static StrategyDescriptor of(ScoringStrategy s, boolean available) {
    return new StrategyDescriptor(
        s.name(), s.description(), s.requiresLlm(), s.defaultParameters(), available, s.label());
  }

  /** "WEIGHTED" or "RUBRIC": which parameter form the settings page renders (section 16 parametersType). */
  public String parametersType() {
    return defaultParameters.type();
  }
}
