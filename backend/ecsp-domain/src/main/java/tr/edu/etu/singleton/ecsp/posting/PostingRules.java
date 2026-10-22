package tr.edu.etu.singleton.ecsp.posting;

import java.util.List;
import tr.edu.etu.singleton.ecsp.spec.Specification;
import tr.edu.etu.singleton.ecsp.spec.Violation;

/**
 * Pattern: Specification (ConcreteSpecification catalog) - PAT-18; Self-describing Strategy - H-7.
 * static final fields hold immutable lambdas (J-5). ORDER MATTERS: leaves first, composites last
 * (JLS 8.3.3). Messages are for the UI / RFC 9457 only and never contain CV text.
 *
 * <p>Teaching points (4.22): every posting and scoring-parameter rule is a first-class object with
 * a name, an error code and a field path, so the same rules guard {@code createPosting}, {@code
 * updatePosting}, {@code setStrategy} and the what-if sandbox instead of an {@code if} ladder that
 * would be copied into each of them and drift, and every scoring strategy brings its own rule set
 * through {@code parameterRules()} (H-7). Of the three uses of a Specification (validation,
 * selection, building to order) ECSP uses validation only. {@code and} never short-circuits, so one
 * answer lists every broken rule in composition order; only the type gate {@code parametersOf}
 * stops the rules of the wrong parameter type. The combinators build a tree of rules as Composite
 * does (compare PAT-15); the tree is built in code, not parsed from a language, which is why
 * Interpreter is not used.
 */
public final class PostingRules {
  private PostingRules() {}

  // ---- 1. Leaf rules on the posting
  // -------------------------------------------------------------------------
  public static final Specification<JobPosting> HAS_REQUIRED_REQUIREMENT =
      Specification.rule(
          "ERR-POSTING-NO-REQUIRED",
          "requirements",
          p -> !p.required().isEmpty(),
          p -> "a posting needs at least one REQUIRED requirement");

  public static final Specification<JobPosting> UNIQUE_REQUIREMENT_IDS =
      Specification.rule(
          "ERR-POSTING-DUPLICATE-REQUIREMENT-ID",
          "requirements",
          p ->
              p.requirements().stream().map(Requirement::id).distinct().count()
                  == p.requirements().size(),
          p -> "requirement ids must be unique within a posting");

  public static final Specification<JobPosting> MIN_YEARS_NON_NEGATIVE =
      Specification.rule(
          "ERR-POSTING-MIN-YEARS",
          "minYearsExperience",
          p -> p.minYearsExperience() >= 0,
          p -> "minimum years of experience must not be negative");

  // ---- 2. Leaf rules on WeightedParameters (WEIGHTED_SKILL_MATCH, MUST_HAVE_FIRST)
  // ----------------------------
  public static final Specification<WeightedParameters> WEIGHTS_NON_NEGATIVE =
      Specification.rule(
          "ERR-WEIGHT-NEGATIVE",
          "strategyConfig.parameters",
          w ->
              w.requiredWeightPct() >= 0
                  && w.preferredWeightPct() >= 0
                  && w.experienceWeightPct() >= 0,
          w -> "weights must not be negative");

  public static final Specification<WeightedParameters> WEIGHTS_SUM_100 =
      Specification.rule(
          "ERR-WEIGHT-SUM",
          "strategyConfig.parameters",
          w -> w.sum() == 100,
          w -> "weights must sum to exactly 100 % but sum to " + w.sum() + " %");

  /**
   * Found while implementing PAT-03: redistributing wP needs wR + wE > 0 when the posting has no
   * PREFERRED requirement.
   */
  public static final Specification<StrategyBinding> REDISTRIBUTABLE =
      Specification.rule(
          "ERR-WEIGHT-REDISTRIBUTION",
          "strategyConfig.parameters",
          b ->
              !b.posting().preferred().isEmpty()
                  || !(b.parameters() instanceof WeightedParameters w)
                  || w.requiredWeightPct() + w.experienceWeightPct() > 0,
          b -> "without preferred requirements, required + experience weight must be > 0");

  // ---- 3. Leaf rules on RubricParameters (LLM_RUBRIC)
  // --------------------------------------------------------
  public static final Specification<RubricParameters> RUBRIC_NOT_EMPTY =
      Specification.rule(
          "ERR-RUBRIC-EMPTY",
          "strategyConfig.parameters.criteria",
          r -> !r.criteria().isEmpty(),
          r -> "a rubric needs at least one criterion");

  public static final Specification<RubricParameters> RUBRIC_KEYS_UNIQUE =
      Specification.rule(
          "ERR-RUBRIC-DUPLICATE-KEY",
          "strategyConfig.parameters.criteria",
          r -> r.keys().stream().distinct().count() == r.criteria().size(),
          r -> "rubric criterion keys must be unique");

  public static final Specification<RubricParameters> RUBRIC_WEIGHTS_SUM_100 =
      Specification.rule(
          "ERR-RUBRIC-WEIGHT-SUM",
          "strategyConfig.parameters.criteria",
          r -> r.sum() == 100 && r.criteria().stream().allMatch(c -> c.weightPct() >= 0),
          r -> "rubric weights must be non-negative and sum to exactly 100 %");

  // ---- 4. Composites (declared after every leaf they read)
  // ---------------------------------------------------
  public static final Specification<JobPosting> POSTING =
      HAS_REQUIRED_REQUIREMENT.and(UNIQUE_REQUIREMENT_IDS).and(MIN_YEARS_NON_NEGATIVE);

  public static final Specification<StrategyBinding> WEIGHTED =
      POSTING
          .<StrategyBinding>on(StrategyBinding::posting)
          .and(parametersOf(WeightedParameters.class, WEIGHTS_NON_NEGATIVE.and(WEIGHTS_SUM_100)))
          .and(REDISTRIBUTABLE);

  public static final Specification<StrategyBinding> RUBRIC =
      POSTING
          .<StrategyBinding>on(StrategyBinding::posting)
          .and(
              parametersOf(
                  RubricParameters.class,
                  RUBRIC_NOT_EMPTY.and(RUBRIC_KEYS_UNIQUE).and(RUBRIC_WEIGHTS_SUM_100)));

  /**
   * Type gate: LLM_RUBRIC with WeightedParameters (or the reverse) is ERR-STRATEGY-PARAMS. A static
   * METHOD: no ordering issue.
   */
  static <P extends StrategyParameters> Specification<StrategyBinding> parametersOf(
      Class<P> type, Specification<? super P> rules) {
    return b ->
        type.isInstance(b.parameters())
            ? rules.violationsOf(type.cast(b.parameters()))
            : List.of(
                Violation.of(
                    "ERR-STRATEGY-PARAMS",
                    "strategyConfig.parameters",
                    "parameters must be " + type.getSimpleName()));
  }
}
