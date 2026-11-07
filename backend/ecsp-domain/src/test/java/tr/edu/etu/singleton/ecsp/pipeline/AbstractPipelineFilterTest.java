package tr.edu.etu.singleton.ecsp.pipeline;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static tr.edu.etu.singleton.ecsp.pipeline.PipelineFixtures.APP;
import static tr.edu.etu.singleton.ecsp.pipeline.PipelineFixtures.CALL;
import static tr.edu.etu.singleton.ecsp.pipeline.PipelineFixtures.T0;
import static tr.edu.etu.singleton.ecsp.pipeline.PipelineFixtures.call;
import static tr.edu.etu.singleton.ecsp.pipeline.PipelineFixtures.runContext;

import java.lang.reflect.Modifier;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import tr.edu.etu.singleton.ecsp.history.StageRecord;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationStatus;
import tr.edu.etu.singleton.ecsp.kernel.LlmCallMetadata;
import tr.edu.etu.singleton.ecsp.kernel.PipelineFailure;
import tr.edu.etu.singleton.ecsp.kernel.ReviewReason;
import tr.edu.etu.singleton.ecsp.kernel.Stage;
import tr.edu.etu.singleton.ecsp.kernel.StageStatus;
import tr.edu.etu.singleton.ecsp.pipeline.PipelineFixtures.ScriptedFilter;
import tr.edu.etu.singleton.ecsp.port.LlmBudgetExhaustedException;
import tr.edu.etu.singleton.ecsp.port.LlmInvalidOutputException;
import tr.edu.etu.singleton.ecsp.port.LlmSchemaViolationException;
import tr.edu.etu.singleton.ecsp.port.LlmTransientException;
import tr.edu.etu.singleton.ecsp.port.LlmTruncatedException;
import tr.edu.etu.singleton.ecsp.port.LlmUnavailableException;
import tr.edu.etu.singleton.ecsp.port.PiiLeakBlockedException;
import tr.edu.etu.singleton.ecsp.spec.Violation;

/** Demonstrates PAT-01 Template Method; PAT-09 Audited Step; H-1; Pipes and filters. */
class AbstractPipelineFilterTest {

  private static final Stage STAGE = Stage.SKILL_EXTRACTION;
  private static final LlmCallMetadata RETRY = call("skill-extraction-c1");

  // ---------------------------------------------------------------- (a) structure (AC-6-01)

  @Test
  void onlyTheTemplateMayImplementTheFilterContractAndBothTemplateMethodsAreFinal()
      throws Exception {
    assertThat(PipelineFilter.class.isSealed()).isTrue();
    assertThat(PipelineFilter.class.getPermittedSubclasses())
        .containsExactly(AbstractPipelineFilter.class);
    assertThat(
            Modifier.isFinal(
                AbstractPipelineFilter.class
                    .getMethod("process", PipelineContext.class)
                    .getModifiers()))
        .isTrue();
    assertThat(
            Modifier.isFinal(
                AbstractLlmStageFilter.class
                    .getDeclaredMethod("doProcess", PipelineContext.class)
                    .getModifiers()))
        .isTrue();
  }

  // ---------------------------------------------------------------- (b) failure mapping (AC-6-02)

  /** One row of the 6.6.3 mapping: what doProcess throws and what the template records. */
  record Row(
      String name,
      RuntimeException thrown,
      ApplicationStatus status,
      String errorCode,
      ReviewReason review /* null = no review flag */,
      List<LlmCallMetadata> attempts) {
    @Override
    public String toString() {
      return name;
    }
  }

  /** A RuntimeException no branch of classify knows: falls to the default branch. */
  private static final class UnknownFailure extends RuntimeException {
    UnknownFailure() {
      super("not a code");
    }
  }

  static Stream<Row> mapping() {
    return Stream.of(
        new Row(
            "LlmUnavailableException",
            new LlmUnavailableException("ERR-LLM-CIRCUIT-OPEN", List.of(CALL)),
            ApplicationStatus.LLM_UNAVAILABLE,
            "ERR-LLM-CIRCUIT-OPEN",
            null,
            List.of(CALL)),
        new Row(
            "LlmBudgetExhaustedException",
            new LlmBudgetExhaustedException("ERR-LLM-BUDGET-EXHAUSTED", List.of(CALL)),
            ApplicationStatus.LLM_UNAVAILABLE,
            "ERR-LLM-BUDGET-EXHAUSTED",
            null,
            List.of(CALL)),
        new Row(
            "LlmTransientException (leaked, code normalized)",
            new LlmTransientException("ERR-LLM-TIMEOUT", null).withPriorAttempts(List.of(CALL)),
            ApplicationStatus.LLM_UNAVAILABLE,
            "ERR-LLM-UNAVAILABLE",
            null,
            List.of(CALL)),
        new Row(
            "LlmInvalidOutputException",
            new LlmInvalidOutputException(
                "ERR-LLM-INVALID-OUTPUT", "EVIDENCE_NOT_FOUND", List.of(CALL, RETRY)),
            ApplicationStatus.LLM_INVALID_OUTPUT,
            "ERR-LLM-INVALID-OUTPUT",
            null,
            List.of(CALL, RETRY)),
        new Row(
            "LlmSchemaViolationException",
            new LlmSchemaViolationException(
                List.of(new Violation("SCHEMA", "$.skills", "required")), List.of(CALL)),
            ApplicationStatus.LLM_INVALID_OUTPUT,
            "ERR-LLM-INVALID-OUTPUT",
            null,
            List.of(CALL)),
        new Row(
            "LlmTruncatedException",
            new LlmTruncatedException(List.of(CALL, RETRY)),
            ApplicationStatus.LLM_INVALID_OUTPUT,
            "ERR-LLM-TRUNCATED",
            null,
            List.of(CALL, RETRY)),
        new Row(
            "PiiLeakBlockedException",
            new PiiLeakBlockedException("ERR-PII-BLOCKED", "candidateCv", List.of("email.strict")),
            ApplicationStatus.NEEDS_REVIEW,
            "ERR-PII-BLOCKED",
            ReviewReason.PII_BLOCKED_BY_GUARD,
            List.of()),
        new Row(
            "InputValidationException",
            new InputValidationException("ERR-STAGE-PRECONDITION", STAGE),
            ApplicationStatus.STAGE_FAILED,
            "ERR-STAGE-PRECONDITION",
            null,
            List.of()),
        new Row(
            "UnparseableDocumentException",
            new UnparseableDocumentException("ERR-NO-TEXT"),
            ApplicationStatus.REJECTED_UNPARSEABLE,
            "ERR-NO-TEXT",
            null,
            List.of()),
        new Row(
            "ReviewRequiredException",
            new ReviewRequiredException(ReviewReason.ANONYMIZATION_UNCERTAIN, "ERR-PII-RESIDUAL"),
            ApplicationStatus.NEEDS_REVIEW,
            "ERR-PII-RESIDUAL",
            ReviewReason.ANONYMIZATION_UNCERTAIN,
            List.of()),
        new Row(
            "IllegalStateException",
            new IllegalStateException("ERR-HISTORY-APPEND-ONLY"),
            ApplicationStatus.STAGE_FAILED,
            "ERR-STAGE-FAILED",
            null,
            List.of()),
        new Row(
            "IllegalArgumentException",
            new IllegalArgumentException("ERR-INVARIANT Skill.name"),
            ApplicationStatus.STAGE_FAILED,
            "ERR-STAGE-FAILED",
            null,
            List.of()),
        new Row(
            "unknown RuntimeException",
            new UnknownFailure(),
            ApplicationStatus.STAGE_FAILED,
            "ERR-STAGE-FAILED",
            null,
            List.of()));
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("mapping")
  void everyFailureIsRecordedOnceWithItsStatusCodeAndPaidAttempts(Row row) {
    PipelineContext ctx = runContext(PipelineEventPublisher.silent());

    ScriptedFilter.throwing(STAGE, row.thrown(), new ArrayList<>()).process(ctx);

    StageRecord r = ctx.history().recordOf(STAGE);
    assertThat(ctx.history().records()).containsExactly(r);
    assertThat(r.status()).isEqualTo(StageStatus.FAILED);
    assertThat(r.failureStatus()).isEqualTo(row.status());
    assertThat(r.errorCode()).isEqualTo(row.errorCode());
    assertThat(r.errorMessage()).isNull();
    assertThat(r.facts()).isEmpty();
    assertThat(r.llmCalls()).isEqualTo(row.attempts());
    assertThat(ctx.failure()).contains(PipelineFailure.of(STAGE, row.status(), row.errorCode()));
    assertThat(ctx.reviewFlags())
        .isEqualTo(
            row.review() == null
                ? List.of()
                : List.of(new ReviewFlag(row.review(), row.errorCode())));
    assertThat(ctx.builder().hasSkills()).as("no builder part after a failure").isFalse();
  }

  @Test
  void anErrorIsNotCaughtAndLeavesNoRecord() {
    PipelineContext ctx = runContext(PipelineEventPublisher.silent());

    assertThatThrownBy(() -> ScriptedFilter.raising(STAGE, new AssertionError("bug")).process(ctx))
        .isInstanceOf(AssertionError.class);

    assertThat(ctx.history().records()).isEmpty();
    assertThat(ctx.isFailed()).isFalse();
  }

  // ---------------------------------------------------------------- (c) precondition (AC-6-03)

  @Test
  void aFailingValidateInputWritesAFailedRecordAndNoSnapshot() {
    PipelineContext ctx = runContext(PipelineEventPublisher.silent());
    List<Stage> calls = new ArrayList<>();

    ScriptedFilter.invalid(STAGE, calls).process(ctx);

    assertThat(calls).as("doProcess never ran").isEmpty();
    assertThat(ctx.history().snapshots()).isEmpty();
    assertThat(ctx.history().recordOf(STAGE).errorCode()).isEqualTo("ERR-STAGE-PRECONDITION");
    assertThat(ctx.history().recordOf(STAGE).failureStatus())
        .isEqualTo(ApplicationStatus.STAGE_FAILED);
  }

  // ---------------------------------------------------------------- (d) success path

  @Test
  void successWritesTheSnapshotBeforeThenTheCompletedRecordWithTheOutputFacts() {
    PipelineContext ctx = runContext(PipelineEventPublisher.silent());
    List<Stage> calls = new ArrayList<>();

    ScriptedFilter.writing(STAGE, calls).process(ctx);

    assertThat(calls).containsExactly(STAGE);
    assertThat(ctx.history().snapshots()).hasSize(1);
    assertThat(ctx.history().snapshotBefore(STAGE).before()).isEqualTo(STAGE);
    assertThat(ctx.history().snapshotBefore(STAGE).applicationId()).isEqualTo(APP);
    StageRecord r = ctx.history().recordOf(STAGE);
    assertThat(r.status()).isEqualTo(StageStatus.COMPLETED);
    assertThat(r.facts()).isEqualTo(Map.of("stage", STAGE.name()));
    assertThat(r.duration()).isEqualTo(Duration.ZERO);
    assertThat(r.finishedAt()).isEqualTo(T0);
    assertThat(ctx.builder().hasSkills()).isTrue();
    assertThat(ctx.isFailed()).isFalse();
  }
}
