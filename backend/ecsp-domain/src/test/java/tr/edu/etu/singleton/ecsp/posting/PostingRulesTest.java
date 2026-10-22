package tr.edu.etu.singleton.ecsp.posting;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import tr.edu.etu.singleton.ecsp.kernel.PostingId;
import tr.edu.etu.singleton.ecsp.kernel.RequirementKind;
import tr.edu.etu.singleton.ecsp.spec.Specification;
import tr.edu.etu.singleton.ecsp.spec.Violation;

/** Demonstrates PAT-18 Specification; H-7 Self-describing Strategy. */
class PostingRulesTest {

  private static final Instant T0 = Instant.parse("2026-10-21T09:00:00Z");

  private static final Requirement REQUIRED_R1 =
      new Requirement("R1", "Java backend development", RequirementKind.REQUIRED);
  private static final Requirement PREFERRED_R2 =
      new Requirement("R2", "Kubernetes", RequirementKind.PREFERRED);

  /** One leaf rule of 12.7.2: a candidate it accepts, a candidate it rejects, and that violation. */
  record Row(
      String rule,
      Supplier<List<Violation>> satisfying,
      Supplier<List<Violation>> violating,
      String code,
      String path,
      String message) {
    @Override
    public String toString() {
      return rule;
    }
  }

  static Stream<Row> leafRules() {
    return Stream.of(
        new Row(
            "P-1 HAS_REQUIRED_REQUIREMENT",
            () -> PostingRules.HAS_REQUIRED_REQUIREMENT.violationsOf(posting(5, REQUIRED_R1)),
            () -> PostingRules.HAS_REQUIRED_REQUIREMENT.violationsOf(posting(5, PREFERRED_R2)),
            "ERR-POSTING-NO-REQUIRED",
            "requirements",
            "a posting needs at least one REQUIRED requirement"),
        new Row(
            "P-2 UNIQUE_REQUIREMENT_IDS",
            () ->
                PostingRules.UNIQUE_REQUIREMENT_IDS.violationsOf(
                    posting(5, REQUIRED_R1, PREFERRED_R2)),
            () ->
                PostingRules.UNIQUE_REQUIREMENT_IDS.violationsOf(
                    posting(
                        5,
                        REQUIRED_R1,
                        new Requirement("R1", "Spring Boot", RequirementKind.PREFERRED))),
            "ERR-POSTING-DUPLICATE-REQUIREMENT-ID",
            "requirements",
            "requirement ids must be unique within a posting"),
        new Row(
            "P-3 MIN_YEARS_NON_NEGATIVE",
            () -> PostingRules.MIN_YEARS_NON_NEGATIVE.violationsOf(posting(0, REQUIRED_R1)),
            () -> PostingRules.MIN_YEARS_NON_NEGATIVE.violationsOf(posting(-1, REQUIRED_R1)),
            "ERR-POSTING-MIN-YEARS",
            "minYearsExperience",
            "minimum years of experience must not be negative"),
        new Row(
            "W-1 WEIGHTS_NON_NEGATIVE",
            () -> PostingRules.WEIGHTS_NON_NEGATIVE.violationsOf(WeightedParameters.DEFAULT),
            () ->
                PostingRules.WEIGHTS_NON_NEGATIVE.violationsOf(new WeightedParameters(-10, 95, 15)),
            "ERR-WEIGHT-NEGATIVE",
            "strategyConfig.parameters",
            "weights must not be negative"),
        new Row(
            "W-2 WEIGHTS_SUM_100",
            () -> PostingRules.WEIGHTS_SUM_100.violationsOf(WeightedParameters.DEFAULT),
            () -> PostingRules.WEIGHTS_SUM_100.violationsOf(new WeightedParameters(70, 25, 15)),
            "ERR-WEIGHT-SUM",
            "strategyConfig.parameters",
            "weights must sum to exactly 100 % but sum to 110 %"),
        new Row(
            "W-3 REDISTRIBUTABLE",
            () ->
                PostingRules.REDISTRIBUTABLE.violationsOf(
                    new StrategyBinding(posting(5, REQUIRED_R1), WeightedParameters.DEFAULT)),
            () ->
                PostingRules.REDISTRIBUTABLE.violationsOf(
                    new StrategyBinding(
                        posting(5, REQUIRED_R1), new WeightedParameters(0, 100, 0))),
            "ERR-WEIGHT-REDISTRIBUTION",
            "strategyConfig.parameters",
            "without preferred requirements, required + experience weight must be > 0"),
        new Row(
            "B-1 RUBRIC_NOT_EMPTY",
            () -> PostingRules.RUBRIC_NOT_EMPTY.violationsOf(RubricParameters.DEFAULT),
            () -> PostingRules.RUBRIC_NOT_EMPTY.violationsOf(new RubricParameters(List.of())),
            "ERR-RUBRIC-EMPTY",
            "strategyConfig.parameters.criteria",
            "a rubric needs at least one criterion"),
        new Row(
            "B-2 RUBRIC_KEYS_UNIQUE",
            () -> PostingRules.RUBRIC_KEYS_UNIQUE.violationsOf(RubricParameters.DEFAULT),
            () ->
                PostingRules.RUBRIC_KEYS_UNIQUE.violationsOf(
                    new RubricParameters(
                        List.of(
                            criterion("required_skills", 50), criterion("required_skills", 50)))),
            "ERR-RUBRIC-DUPLICATE-KEY",
            "strategyConfig.parameters.criteria",
            "rubric criterion keys must be unique"),
        new Row(
            "B-3 RUBRIC_WEIGHTS_SUM_100",
            () -> PostingRules.RUBRIC_WEIGHTS_SUM_100.violationsOf(RubricParameters.DEFAULT),
            () ->
                PostingRules.RUBRIC_WEIGHTS_SUM_100.violationsOf(
                    new RubricParameters(
                        List.of(criterion("required_skills", 110), criterion("projects", -10)))),
            "ERR-RUBRIC-WEIGHT-SUM",
            "strategyConfig.parameters.criteria",
            "rubric weights must be non-negative and sum to exactly 100 %"),
        new Row(
            "T-1 parametersOf",
            () ->
                PostingRules.parametersOf(RubricParameters.class, PostingRules.RUBRIC_NOT_EMPTY)
                    .violationsOf(
                        new StrategyBinding(posting(5, REQUIRED_R1), RubricParameters.DEFAULT)),
            () ->
                PostingRules.parametersOf(RubricParameters.class, PostingRules.RUBRIC_NOT_EMPTY)
                    .violationsOf(
                        new StrategyBinding(posting(5, REQUIRED_R1), WeightedParameters.DEFAULT)),
            "ERR-STRATEGY-PARAMS",
            "strategyConfig.parameters",
            "parameters must be RubricParameters"));
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("leafRules")
  void eachLeafRuleAcceptsOneCandidateAndRejectsAnotherWithItsCodePathAndMessage(Row row) {
    assertThat(row.satisfying().get()).as("%s on a satisfying candidate", row.rule()).isEmpty();
    assertThat(row.violating().get())
        .as("%s on a violating candidate", row.rule())
        .containsExactly(new Violation(row.code(), row.path(), row.message()));
  }

  @Test
  void weightedOnACandidateWithThreeFaultsReturnsThreeViolationsInCompositionOrder() {
    // no REQUIRED requirement (P-1), negative minimum (P-3), weights summing to 110 (W-2)
    StrategyBinding threeFaults =
        new StrategyBinding(posting(-1, PREFERRED_R2), new WeightedParameters(70, 25, 15));

    assertThat(PostingRules.WEIGHTED.violationsOf(threeFaults))
        .extracting(Violation::code)
        .containsExactly("ERR-POSTING-NO-REQUIRED", "ERR-POSTING-MIN-YEARS", "ERR-WEIGHT-SUM");
  }

  @Test
  void rubricOnAnEmptyRubricCollectsEveryBrokenRuleWithoutShortCircuit() {
    StrategyBinding emptyRubric =
        new StrategyBinding(posting(5, REQUIRED_R1), new RubricParameters(List.of()));

    assertThat(PostingRules.RUBRIC.violationsOf(emptyRubric))
        .extracting(Violation::code)
        .containsExactly("ERR-RUBRIC-EMPTY", "ERR-RUBRIC-WEIGHT-SUM");
  }

  @Test
  void eachStrategyRuleSetRejectsTheOtherParameterTypeOnlyWithTheTypeGate() {
    JobPosting posting = posting(5, REQUIRED_R1, PREFERRED_R2);

    assertThat(
            PostingRules.RUBRIC.violationsOf(
                new StrategyBinding(posting, WeightedParameters.DEFAULT)))
        .containsExactly(
            new Violation(
                "ERR-STRATEGY-PARAMS",
                "strategyConfig.parameters",
                "parameters must be RubricParameters"));
    assertThat(
            PostingRules.WEIGHTED.violationsOf(
                new StrategyBinding(posting, RubricParameters.DEFAULT)))
        .containsExactly(
            new Violation(
                "ERR-STRATEGY-PARAMS",
                "strategyConfig.parameters",
                "parameters must be WeightedParameters"));
  }

  @Test
  void defaultConfigurationsSatisfyTheirStrategyRuleSets() {
    JobPosting posting = posting(5, REQUIRED_R1, PREFERRED_R2);

    assertThat(
            PostingRules.WEIGHTED.isSatisfiedBy(
                new StrategyBinding(posting, WeightedParameters.DEFAULT)))
        .isTrue();
    assertThat(
            PostingRules.RUBRIC.isSatisfiedBy(
                new StrategyBinding(posting, RubricParameters.DEFAULT)))
        .isTrue();
  }

  @Test
  void classInitializationLeavesNoNullRule() throws IllegalAccessException {
    List<Field> rules =
        Arrays.stream(PostingRules.class.getFields())
            .filter(f -> Modifier.isStatic(f.getModifiers()))
            .filter(f -> Specification.class.isAssignableFrom(f.getType()))
            .toList();

    assertThat(rules)
        .extracting(Field::getName)
        .containsExactlyInAnyOrder(
            "HAS_REQUIRED_REQUIREMENT",
            "UNIQUE_REQUIREMENT_IDS",
            "MIN_YEARS_NON_NEGATIVE",
            "WEIGHTS_NON_NEGATIVE",
            "WEIGHTS_SUM_100",
            "REDISTRIBUTABLE",
            "RUBRIC_NOT_EMPTY",
            "RUBRIC_KEYS_UNIQUE",
            "RUBRIC_WEIGHTS_SUM_100",
            "POSTING",
            "WEIGHTED",
            "RUBRIC");
    for (Field rule : rules) {
      assertThat(Modifier.isFinal(rule.getModifiers())).as("%s is final", rule.getName()).isTrue();
      assertThat(rule.get(null)).as("%s after class initialization", rule.getName()).isNotNull();
    }
  }

  private static JobPosting posting(double minYears, Requirement... requirements) {
    List<Requirement> list = List.of(requirements);
    int last = list.stream().mapToInt(Requirement::number).max().orElse(0);
    return new JobPosting(
        new PostingId(1),
        "Backend Developer",
        "",
        list,
        minYears,
        new StrategyConfig("LLM_RUBRIC", RubricParameters.DEFAULT),
        T0,
        T0,
        last);
  }

  private static RubricCriterion criterion(String key, int weightPct) {
    return new RubricCriterion(key, "Criterion " + key, "", weightPct);
  }
}
