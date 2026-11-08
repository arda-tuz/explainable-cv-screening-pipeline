package tr.edu.etu.singleton.ecsp.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "stage_record")
class StageRecordEntity {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "id")
  Long id;

  @Column(name = "application_id", nullable = false, updatable = false)
  long applicationId;

  @Column(name = "run_id", nullable = false, updatable = false)
  long runId;

  @Column(name = "stage", nullable = false, updatable = false, length = 32)
  String stage;

  @Column(name = "status", nullable = false, updatable = false, length = 16)
  String status;

  @Column(name = "failure_status", updatable = false, length = 32)
  String failureStatus;

  @Column(name = "error_code", updatable = false, length = 64)
  String errorCode;

  @Column(name = "duration_ms", nullable = false, updatable = false)
  long durationMs;

  @Column(name = "finished_at", nullable = false, updatable = false)
  Instant finishedAt;

  @Column(name = "llm_call_count", nullable = false, updatable = false)
  int llmCallCount;

  @Column(name = "cost_usd", nullable = false, updatable = false, precision = 12, scale = 6)
  BigDecimal costUsd;

  @Lob
  @Column(
      name = "llm_calls_json",
      nullable = false,
      updatable = false,
      columnDefinition = "CHARACTER LARGE OBJECT")
  String llmCallsJson;

  @Lob
  @Column(
      name = "facts_json",
      nullable = false,
      updatable = false,
      columnDefinition = "CHARACTER LARGE OBJECT")
  String factsJson;

  protected StageRecordEntity() {}
}
