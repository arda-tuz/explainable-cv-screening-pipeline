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
@Table(name = "llm_request_log")
class LlmRequestLogEntity {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "id")
  Long id;

  @Column(name = "request_id", nullable = false, updatable = false, length = 200)
  String requestId;

  @Column(name = "application_id", nullable = false, updatable = false)
  long applicationId;

  @Column(name = "stage", nullable = false, updatable = false, length = 32)
  String stage;

  @Column(name = "prompt_id", nullable = false, updatable = false, length = 64)
  String promptId;

  @Column(name = "prompt_version", nullable = false, updatable = false)
  int promptVersion;

  @Column(name = "provider", nullable = false, updatable = false, length = 32)
  String provider;

  @Column(name = "model", nullable = false, updatable = false, length = 100)
  String model;

  @Column(name = "input_hash", nullable = false, updatable = false, length = 64)
  String inputHash;

  @Lob
  @Column(
      name = "system_text",
      nullable = false,
      updatable = false,
      columnDefinition = "CHARACTER LARGE OBJECT")
  String systemText;

  @Lob
  @Column(
      name = "user_text",
      nullable = false,
      updatable = false,
      columnDefinition = "CHARACTER LARGE OBJECT")
  String userText;

  @Column(name = "started_at", nullable = false, updatable = false)
  Instant startedAt;

  @Column(name = "latency_ms", nullable = false, updatable = false)
  long latencyMs;

  @Column(name = "outcome", nullable = false, updatable = false, length = 64)
  String outcome;

  @Lob
  @Column(name = "response_json", updatable = false, columnDefinition = "CHARACTER LARGE OBJECT")
  String responseJson;

  @Column(name = "input_tokens", nullable = false, updatable = false)
  int inputTokens;

  @Column(name = "output_tokens", nullable = false, updatable = false)
  int outputTokens;

  @Column(name = "cache_read_tokens", nullable = false, updatable = false)
  int cacheReadTokens;

  @Column(name = "cache_write_tokens", nullable = false, updatable = false)
  int cacheWriteTokens;

  @Column(name = "cost_usd", nullable = false, updatable = false, precision = 12, scale = 6)
  BigDecimal costUsd;

  @Column(name = "provider_request_id", updatable = false, length = 200)
  String providerRequestId;

  protected LlmRequestLogEntity() {}
}
