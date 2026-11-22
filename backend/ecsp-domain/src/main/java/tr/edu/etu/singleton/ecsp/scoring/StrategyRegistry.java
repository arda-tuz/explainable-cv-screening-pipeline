package tr.edu.etu.singleton.ecsp.scoring;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

/**
 * Pattern: Singleton (Singleton, enum form) - PAT-06; Strategy + Singleton - H-4.
 * Holds KNOWLEDGE only: the immutable catalog name -> factory. Every assembly binds its own instances (DEC-PAT-22).
 * Only EcspAssembly reads INSTANCE (ArchUnit A24); strategies never reference this enum (A23).
 */
public enum StrategyRegistry {
  INSTANCE;

  private final Map<String, Function<ScoringServices, ScoringStrategy>> catalog = catalog();

  /** FR-03.3 / SC-5: adding a strategy = one class + ONE line here. Insertion order = UI order; default first. */
  private static Map<String, Function<ScoringServices, ScoringStrategy>> catalog() {
    Map<String, Function<ScoringServices, ScoringStrategy>> m = new LinkedHashMap<>();
    m.put(LlmRubricScoringStrategy.NAME, LlmRubricScoringStrategy::new);
    m.put(WeightedSkillMatchStrategy.NAME, services -> new WeightedSkillMatchStrategy());
    m.put(
        MustHaveFirstStrategy.NAME,
        services -> new MustHaveFirstStrategy(new WeightedSkillMatchStrategy()));
    m.put(
        MinimumExperienceFirstStrategy.NAME,
        services -> new MinimumExperienceFirstStrategy(new WeightedSkillMatchStrategy()));
    return Collections.unmodifiableMap(m);
  }

  /** Strategy of a newly created posting (createPosting, section 13). */
  public String defaultName() {
    return LlmRubricScoringStrategy.NAME;
  }

  /** Instantiates every catalog entry once for this assembly; fails fast on a key/name mismatch. */
  public RegisteredStrategyProvider bind(ScoringServices services) {
    Objects.requireNonNull(services);
    Map<String, ScoringStrategy> bound = new LinkedHashMap<>();
    catalog.forEach(
        (name, factory) -> {
          ScoringStrategy s = Objects.requireNonNull(factory.apply(services), name);
          if (!s.name().equals(name))
            throw new IllegalStateException("catalog key " + name + " != " + s.name());
          bound.put(name, s);
        });
    if (!bound.containsKey(defaultName()))
      throw new IllegalStateException("default strategy not in catalog");
    return new RegisteredStrategyProvider(bound);
  }
}
