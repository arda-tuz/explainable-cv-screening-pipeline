package tr.edu.etu.singleton.ecsp.scoring;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Modifier;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import tr.edu.etu.singleton.ecsp.anonymization.Clearance;
import tr.edu.etu.singleton.ecsp.anonymization.PiiFingerprints;
import tr.edu.etu.singleton.ecsp.anonymization.PrivacyScope;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;
import tr.edu.etu.singleton.ecsp.kernel.PostingId;
import tr.edu.etu.singleton.ecsp.kernel.RequirementKind;
import tr.edu.etu.singleton.ecsp.kernel.Verdict;
import tr.edu.etu.singleton.ecsp.port.LlmClient;
import tr.edu.etu.singleton.ecsp.port.LlmRequest;
import tr.edu.etu.singleton.ecsp.port.LlmResponse;
import tr.edu.etu.singleton.ecsp.posting.JobPosting;
import tr.edu.etu.singleton.ecsp.posting.Requirement;
import tr.edu.etu.singleton.ecsp.posting.StrategyConfig;
import tr.edu.etu.singleton.ecsp.posting.StrategyParameters;
import tr.edu.etu.singleton.ecsp.posting.WeightedParameters;
import tr.edu.etu.singleton.ecsp.profile.MatchResult;
import tr.edu.etu.singleton.ecsp.profile.RequirementVerdict;
import tr.edu.etu.singleton.ecsp.profile.Score;
import tr.edu.etu.singleton.ecsp.testkit.RubricScoringFakes;
import tr.edu.etu.singleton.ecsp.testkit.ScriptedLlmClient;

/**
 * Demonstrates PAT-03 Strategy and H-7 Self-describing Strategy. The rubric strategy asks a fake
 * gateway that answers every request with the same complete rubric.
 */
class ScoringStrategiesTest {

  private static final Instant T0 = Instant.parse("2026-01-01T00:00:00Z");
  private static final WeightedSkillMatchStrategy WEIGHTED = new WeightedSkillMatchStrategy();
  private static final String RUBRIC_ANSWER =
      "required_skills=8;preferred_skills=6;experience_depth=7;relevant_projects=5";
  private static final LlmRubricScoringStrategy RUBRIC =
      new LlmRubricScoringStrategy(RubricScoringFakes.services(new AlwaysAnswers(RUBRIC_ANSWER)));
  private static final List<ScoringStrategy> STRATEGIES =
      List.of(RUBRIC, WEIGHTED, new MustHaveFirstStrategy(WEIGHTED));
  private static final List<ScoringStrategy> DETERMINISTIC =
      List.of(WEIGHTED, new MustHaveFirstStrategy(WEIGHTED));

  @Test
  void strategiesAreInterchangeableOnTheSameMatch() {
    for (ScoringStrategy strategy : STRATEGIES) {
      Score score = strategy.score(input(strategy, Verdict.MET));

      assertThat(score.strategyName()).isEqualTo(strategy.name());
      assertThat(score.value()).isBetween(0.0, 100.0);
    }
  }

  @Test
  void deterministicStrategiesMakeNoLlmCalls() {
    for (ScoringStrategy strategy : DETERMINISTIC) {
      assertThat(strategy.requiresLlm()).isFalse();
      assertThat(strategy.score(input(strategy, Verdict.MET)).llmCalls()).isEmpty();
    }
  }

  @Test
  void rubricStrategyAsksTheOracleOnceAndJavaComputesTheTotal() {
    assertThat(RUBRIC.requiresLlm()).isTrue();

    Score score = RUBRIC.score(input(RUBRIC, Verdict.MET));

    assertThat(score.llmCalls()).hasSize(1);
    // 40 % x 8 + 25 % x 6 + 20 % x 7 + 15 % x 5 = 6.85 of 10 -> 68.5 of 100 (F-9)
    assertThat(score.value()).isEqualTo(68.5);
  }

  @Test
  void mustHaveFirstKnocksOutAMissingRequirementAndOtherwiseMatchesWeighted() {
    ScoringStrategy mustHave = new MustHaveFirstStrategy(WEIGHTED);

    Score met = mustHave.score(input(mustHave, Verdict.MET));
    Score missing = mustHave.score(input(mustHave, Verdict.NOT_MET));

    assertThat(met.value()).isEqualTo(WEIGHTED.score(input(WEIGHTED, Verdict.MET)).value());
    assertThat(missing.value()).isZero();
    assertThat(missing.reason()).contains("R1");
  }

  @Test
  void mustHaveFirstWrapsWeightedInsteadOfExtendingIt() {
    assertThat(MustHaveFirstStrategy.class.getSuperclass()).isEqualTo(Object.class);
    assertThat(Arrays.stream(MustHaveFirstStrategy.class.getDeclaredFields()))
        .anyMatch(
            f ->
                f.getType() == WeightedSkillMatchStrategy.class
                    && Modifier.isFinal(f.getModifiers()));
  }

  @Test
  void everyNameIsUpperSnakeCaseOfAtMost64Chars() {
    for (ScoringStrategy strategy : STRATEGIES) {
      assertThat(strategy.name()).matches("[A-Z][A-Z0-9_]*").hasSizeLessThanOrEqualTo(64);
    }
  }

  @Test
  void strategiesDescribeThemselves() {
    for (ScoringStrategy strategy : STRATEGIES) {
      assertThat(strategy.description()).isNotBlank();
      assertThat(strategy.label()).isNotBlank();
      assertThat(strategy.defaultParameters()).isNotNull();
      assertThat(strategy.parameterRules()).isNotNull();
    }
  }

  private static ScoringInput input(ScoringStrategy strategy, Verdict verdict) {
    JobPosting posting =
        new JobPosting(
            new PostingId(1),
            "Backend Developer",
            "",
            List.of(new Requirement("R1", "Java", RequirementKind.REQUIRED)),
            0,
            new StrategyConfig(strategy.name(), parametersOf(strategy)),
            T0,
            T0,
            1);
    return new ScoringInput(
        new MatchResult(List.of(verdict(verdict)), 5.0, List.of(), "", List.of()),
        posting,
        new PrivacyScope(new ApplicationId(1), PiiFingerprints.empty(), Clearance.none()));
  }

  private static StrategyParameters parametersOf(ScoringStrategy strategy) {
    return strategy.requiresLlm()
        ? strategy.defaultParameters() // the rubric 40 / 25 / 20 / 15
        : new WeightedParameters(70, 20, 10);
  }

  private static RequirementVerdict verdict(Verdict verdict) {
    return verdict == Verdict.NOT_MET
        ? new RequirementVerdict("R1", verdict, 0.0, "not in the CV", null, List.of(), false)
        : new RequirementVerdict("R1", verdict, 1.0, "in the CV", "Java", List.of("S1"), false);
  }

  /** Gateway fake: every request gets the same answer, so the shared strategy can score many times. */
  private static final class AlwaysAnswers implements LlmClient {
    private final String answer;

    AlwaysAnswers(String answer) {
      this.answer = answer;
    }

    @Override
    public LlmResponse complete(LlmRequest request) {
      return new LlmResponse(answer, ScriptedLlmClient.paid(request, answer));
    }
  }
}
