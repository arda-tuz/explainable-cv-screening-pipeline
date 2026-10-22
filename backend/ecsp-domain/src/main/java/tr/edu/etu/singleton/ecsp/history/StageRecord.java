package tr.edu.etu.singleton.ecsp.history;

import static tr.edu.etu.singleton.ecsp.kernel.Invariants.*;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationStatus;
import tr.edu.etu.singleton.ecsp.kernel.Invariants;
import tr.edu.etu.singleton.ecsp.kernel.LlmCallMetadata;
import tr.edu.etu.singleton.ecsp.kernel.Stage;
import tr.edu.etu.singleton.ecsp.kernel.StageStatus;

/** Pattern: Audited Step (StepRecord) - PAT-09. Immutable record written right after a stage (FR-02.2, FR-04.3). */
public record StageRecord(
    Stage stage,
    StageStatus status,
    ApplicationStatus failureStatus /* nullable */,
    String errorCode /* nullable */,
    String errorMessage /* always null, see below */,
    Duration duration,
    Instant finishedAt,
    List<LlmCallMetadata> llmCalls,
    Map<String, String> facts) {

  public static final int MAX_FACTS = 32, MAX_FACT_VALUE = 200, MAX_CALLS = 64;
  private static final Pattern FACT_KEY = Pattern.compile("[a-z][A-Za-z0-9.]{0,63}");

  public StageRecord {
    notNull(stage, "StageRecord.stage");
    check(
        stage.isPipelineStage(),
        "StageRecord.stage",
        "COMPLETED labels a snapshot, never a record");
    notNull(status, "StageRecord.status");
    if (status == StageStatus.COMPLETED) {
      check(
          failureStatus == null && errorCode == null,
          "StageRecord.status",
          "a completed record has no failure");
    } else {
      notNull(failureStatus, "StageRecord.failureStatus");
      check(
          failureStatus.isStageFailure(),
          "StageRecord.failureStatus",
          "must be a stage failure status");
      matches(errorCode, Invariants.ERROR_CODE, "StageRecord.errorCode");
    }
    check(
        errorMessage == null,
        "StageRecord.errorMessage",
        "must be null: the API renders text from errorCode (DEC-PAT-36, J-9)");
    notNull(duration, "StageRecord.duration");
    check(!duration.isNegative(), "StageRecord.duration", "must not be negative");
    notNull(finishedAt, "StageRecord.finishedAt");
    llmCalls = listCopy(llmCalls, MAX_CALLS, "StageRecord.llmCalls");
    check(
        !stage.isLocal() || llmCalls.isEmpty(),
        "StageRecord.llmCalls",
        "stages 1-2 never call an LLM (FR-01.4)");
    facts = sortedMapCopy(facts, "StageRecord.facts");
    check(facts.size() <= MAX_FACTS, "StageRecord.facts", "at most 32 facts");
    facts.forEach(
        (k, v) -> {
          matches(k, FACT_KEY, "StageRecord.facts.key");
          lineOrEmpty(v, MAX_FACT_VALUE, "StageRecord.facts.value");
        });
  }

  /** DEC-PAT-36: kernel and JDK types only, so history never imports pipeline.StageOutput. */
  public static StageRecord completed(
      Stage stage,
      List<LlmCallMetadata> llmCalls,
      Map<String, String> facts,
      Duration duration,
      Instant finishedAt) {
    return new StageRecord(
        stage, StageStatus.COMPLETED, null, null, null, duration, finishedAt, llmCalls, facts);
  }

  /** Every paid attempt is kept (DEC-PAT-12): attempts = LlmException.attempts() or empty. */
  public static StageRecord failed(
      Stage stage,
      ApplicationStatus failureStatus,
      String errorCode,
      Duration duration,
      Instant finishedAt,
      List<LlmCallMetadata> attempts) {
    return new StageRecord(
        stage,
        StageStatus.FAILED,
        failureStatus,
        errorCode,
        null,
        duration,
        finishedAt,
        attempts,
        Map.of());
  }

  public boolean succeeded() {
    return status == StageStatus.COMPLETED;
  }

  public Instant startedAt() {
    return finishedAt.minus(duration);
  }

  public BigDecimal costUsd() {
    return LlmCallMetadata.totalCost(llmCalls);
  }
}
