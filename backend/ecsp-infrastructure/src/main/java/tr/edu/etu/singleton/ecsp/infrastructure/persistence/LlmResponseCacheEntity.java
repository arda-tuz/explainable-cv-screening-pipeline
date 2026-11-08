package tr.edu.etu.singleton.ecsp.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "llm_response_cache")
class LlmResponseCacheEntity {
  @Id
  @Column(name = "cache_key", length = 64)
  String cacheKey;

  @Column(name = "provider", nullable = false, updatable = false, length = 32)
  String provider;

  @Column(name = "model", nullable = false, updatable = false, length = 100)
  String model;

  @Column(name = "prompt_id", nullable = false, updatable = false, length = 64)
  String promptId;

  @Column(name = "prompt_version", nullable = false, updatable = false)
  int promptVersion;

  @Lob
  @Column(
      name = "response_json",
      nullable = false,
      updatable = false,
      columnDefinition = "CHARACTER LARGE OBJECT")
  String responseJson;

  @Lob
  @Column(
      name = "metadata_json",
      nullable = false,
      updatable = false,
      columnDefinition = "CHARACTER LARGE OBJECT")
  String metadataJson;

  @Column(name = "created_at", nullable = false, updatable = false)
  Instant createdAt;

  protected LlmResponseCacheEntity() {}
}
