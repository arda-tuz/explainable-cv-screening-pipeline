package tr.edu.etu.singleton.ecsp.pipeline;

import static org.assertj.core.api.Assertions.assertThat;
import static tr.edu.etu.singleton.ecsp.pipeline.PipelineFixtures.APP;
import static tr.edu.etu.singleton.ecsp.pipeline.PipelineFixtures.CLOCK;
import static tr.edu.etu.singleton.ecsp.pipeline.PipelineFixtures.runContext;
import static tr.edu.etu.singleton.ecsp.pipeline.PipelineFixtures.writePart;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tr.edu.etu.singleton.ecsp.history.StageRecord;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationStatus;
import tr.edu.etu.singleton.ecsp.kernel.Stage;
import tr.edu.etu.singleton.ecsp.kernel.StageStatus;
import tr.edu.etu.singleton.ecsp.oracle.OutputVerifier;
import tr.edu.etu.singleton.ecsp.oracle.Verification;
import tr.edu.etu.singleton.ecsp.oracle.VerifiedOracle;
import tr.edu.etu.singleton.ecsp.port.LlmRequest;
import tr.edu.etu.singleton.ecsp.port.UnknownModelException;
import tr.edu.etu.singleton.ecsp.testkit.ScriptedLlmClient;

/** Demonstrates PAT-01 Template Method (level 2); PAT-13 Factory Method. */
class AbstractLlmStageFilterTest {

  private static final String ANSWER = "{\"skills\":[]}";

  /** ConcreteProduct of PAT-13: built per run, records which instances verified an answer. */
  private static final class EvidenceVerifier implements OutputVerifier<String> {
    private final List<OutputVerifier<String>> used;

    EvidenceVerifier(List<OutputVerifier<String>> used) {
      this.used = used;
    }

    @Override
    public Verification<String> verify(String candidate) {
      used.add(this);
      return new Verification.Accepted<>(candidate, Map.of("droppedForMissingEvidence", "0"));
    }
  }

  /** ConcreteCreator of PAT-13 and level-3 ConcreteClass of PAT-01. */
  private static final class SkillStage extends AbstractLlmStageFilter<String> {
    private final List<OutputVerifier<String>> created = new ArrayList<>();
    private final List<OutputVerifier<String>> used = new ArrayList<>();
    private final boolean validInput;

    SkillStage(VerifiedOracle oracle, boolean validInput) {
      super(CLOCK, oracle, String.class);
      this.validInput = validInput;
    }

    @Override
    public Stage stage() {
      return Stage.SKILL_EXTRACTION;
    }

    @Override
    protected void validateInput(PipelineContext ctx) {
      if (!validInput) throw new InputValidationException("ERR-STAGE-PRECONDITION", stage());
    }

    @Override
    protected LlmRequest createRequest(PipelineContext ctx) {
      return ScriptedLlmClient.question(APP, 16_000);
    }

    @Override
    protected OutputVerifier<String> createVerifier(PipelineContext ctx) {
      EvidenceVerifier v = new EvidenceVerifier(used);
      created.add(v);
      return v;
    }

    @Override
    protected Map<String, String> apply(PipelineContext ctx, String verified) {
      writePart(ctx.builder(), stage());
      return Map.of("skills", "0");
    }
  }

  private static VerifiedOracle oracle(ScriptedLlmClient gateway) {
    return new VerifiedOracle(gateway, ScriptedLlmClient.PARSER);
  }

  // ---------------------------------------------------------------- (a) the product type

  @Test
  void theVerifierHandedToTheOracleIsTheSubclassProduct() {
    SkillStage filter = new SkillStage(oracle(new ScriptedLlmClient().answers(ANSWER)), true);
    PipelineContext ctx = runContext(PipelineEventPublisher.silent());

    filter.process(ctx);

    assertThat(filter.used).hasSize(1).first().isInstanceOf(EvidenceVerifier.class);
    assertThat(filter.used).isEqualTo(filter.created);
    StageRecord r = ctx.history().recordOf(Stage.SKILL_EXTRACTION);
    assertThat(r.status()).isEqualTo(StageStatus.COMPLETED);
    assertThat(r.facts())
        .containsEntry("droppedForMissingEvidence", "0")
        .containsEntry("skills", "0")
        .containsEntry("corrections", "0");
    assertThat(r.llmCalls()).hasSize(1);
  }

  // ---------------------------------------------------------------- (b) once per process

  @Test
  void aFreshVerifierIsCreatedForEveryProcessCall() {
    SkillStage filter =
        new SkillStage(oracle(new ScriptedLlmClient().answers(ANSWER).answers(ANSWER)), true);

    filter.process(runContext(PipelineEventPublisher.silent()));
    filter.process(runContext(PipelineEventPublisher.silent()));

    assertThat(filter.created).hasSize(2);
    assertThat(filter.created.get(0)).isNotSameAs(filter.created.get(1));
  }

  // ---------------------------------------------------------------- (c) precondition first

  @Test
  void aFailingValidateInputCreatesNoVerifierAndMakesNoOracleCall() {
    ScriptedLlmClient gateway = new ScriptedLlmClient().answers(ANSWER);
    SkillStage filter = new SkillStage(oracle(gateway), false);
    PipelineContext ctx = runContext(PipelineEventPublisher.silent());

    filter.process(ctx);

    assertThat(filter.created).isEmpty();
    assertThat(gateway.requests()).isEmpty();
    assertThat(ctx.history().recordOf(Stage.SKILL_EXTRACTION).errorCode())
        .isEqualTo("ERR-STAGE-PRECONDITION");
  }

  // ---------------------------------------------------------------- (d) unknown model (6.6.3)

  @Test
  void anUnknownModelEndsTheStageInTheDefaultBranchWithoutAttempts() {
    SkillStage filter =
        new SkillStage(
            oracle(new ScriptedLlmClient().fails(new UnknownModelException("ERR-UNKNOWN-MODEL"))),
            true);
    PipelineContext ctx = runContext(PipelineEventPublisher.silent());

    filter.process(ctx);

    StageRecord r = ctx.history().recordOf(Stage.SKILL_EXTRACTION);
    assertThat(r.failureStatus()).isEqualTo(ApplicationStatus.STAGE_FAILED);
    assertThat(r.errorCode()).isEqualTo("ERR-STAGE-FAILED");
    assertThat(r.llmCalls()).isEmpty();
  }
}
