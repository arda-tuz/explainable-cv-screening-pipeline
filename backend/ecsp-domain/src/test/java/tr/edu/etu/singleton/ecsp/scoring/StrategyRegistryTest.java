package tr.edu.etu.singleton.ecsp.scoring;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import java.lang.reflect.Modifier;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import tr.edu.etu.singleton.ecsp.posting.RubricParameters;
import tr.edu.etu.singleton.ecsp.posting.StrategyConfig;
import tr.edu.etu.singleton.ecsp.posting.WeightedParameters;
import tr.edu.etu.singleton.ecsp.testkit.RubricScoringFakes;
import tr.edu.etu.singleton.ecsp.testkit.ScriptedLlmClient;

/** Demonstrates PAT-06 Singleton; H-4 Strategy + Singleton. */
class StrategyRegistryTest {

  @Test
  void registryIsAnEnumWithExactlyOneInstance() {
    assertThat(StrategyRegistry.class.isEnum()).isTrue();
    assertThat(StrategyRegistry.values()).hasSize(1);
  }

  @Test
  void registryHasNoMutableInstanceState() {
    assertThat(Arrays.stream(StrategyRegistry.class.getDeclaredFields()))
        .filteredOn(f -> !f.isEnumConstant() && !f.isSynthetic())
        .filteredOn(f -> !Modifier.isStatic(f.getModifiers()))
        .isNotEmpty()
        .allMatch(f -> Modifier.isFinal(f.getModifiers()), "every instance field is final");
  }

  @Test
  void everyBindingGetsItsOwnStrategyInstances() {
    ScoringStrategyProvider first =
        StrategyRegistry.INSTANCE.bind(RubricScoringFakes.services(new ScriptedLlmClient()));
    ScoringStrategyProvider second =
        StrategyRegistry.INSTANCE.bind(RubricScoringFakes.services(new ScriptedLlmClient()));
    StrategyConfig rubric =
        new StrategyConfig(LlmRubricScoringStrategy.NAME, RubricParameters.DEFAULT);

    assertThat(first.get(rubric)).isNotSameAs(second.get(rubric));
  }

  @Test
  void unknownNameNamesTheValidStrategiesInCatalogOrder() {
    ScoringStrategyProvider provider =
        StrategyRegistry.INSTANCE.bind(RubricScoringFakes.services(new ScriptedLlmClient()));

    UnknownStrategyException e =
        catchThrowableOfType(
            UnknownStrategyException.class,
            () -> provider.get(new StrategyConfig("NO_SUCH", WeightedParameters.DEFAULT)));

    assertThat(e.getMessage()).isEqualTo("ERR-UNKNOWN-STRATEGY");
    // the shipped catalog in its order; a strategy added later comes after these (15.5.12, SC-5)
    assertThat(e.validNames())
        .startsWith(
            LlmRubricScoringStrategy.NAME,
            WeightedSkillMatchStrategy.NAME,
            MustHaveFirstStrategy.NAME);
  }

  @Test
  void defaultStrategyIsTheLlmRubric() {
    assertThat(StrategyRegistry.INSTANCE.defaultName()).isEqualTo(LlmRubricScoringStrategy.NAME);
  }

  @Test
  void descriptorsFollowTheCatalogAndOnlyTheLlmStrategyCanBeUnavailable() {
    ScoringStrategyProvider provider =
        StrategyRegistry.INSTANCE.bind(RubricScoringFakes.services(new ScriptedLlmClient()));

    assertThat(provider.descriptors(true))
        .extracting(StrategyDescriptor::name)
        .startsWith(
            LlmRubricScoringStrategy.NAME,
            WeightedSkillMatchStrategy.NAME,
            MustHaveFirstStrategy.NAME);
    assertThat(provider.descriptors(true)).allMatch(StrategyDescriptor::available);
    assertThat(provider.descriptors(false))
        .filteredOn(d -> !d.available())
        .extracting(StrategyDescriptor::name)
        .containsExactly(LlmRubricScoringStrategy.NAME);
  }
}
