package tr.edu.etu.singleton.ecsp.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;

@Entity
@Table(name = "application")
class ApplicationEntity {
  @Id
  @Column(name = "id")
  Long id;

  @Column(name = "posting_id", nullable = false, updatable = false)
  long postingId;

  @Column(name = "status", nullable = false, length = 32)
  String status;

  @Column(name = "failed_stage", length = 32)
  String failedStage;

  @Column(name = "failure_code", length = 64)
  String failureCode;

  @Column(name = "review_reasons", nullable = false, length = 256)
  String reviewReasons;

  @Column(name = "screening_attempted", nullable = false)
  boolean screeningAttempted;

  @Lob
  @Column(
      name = "acknowledged_pii_keys",
      nullable = false,
      columnDefinition = "CHARACTER LARGE OBJECT")
  String acknowledgedPiiKeys;

  @Lob
  @Column(name = "anonymized_cv_json", columnDefinition = "CHARACTER LARGE OBJECT")
  String anonymizedCvJson;

  @Lob
  @Column(name = "pii_fingerprints_json", columnDefinition = "CHARACTER LARGE OBJECT")
  String piiFingerprintsJson;

  @Lob
  @Column(name = "redactions_json", columnDefinition = "CHARACTER LARGE OBJECT")
  String redactionsJson; // DEC-ANON-25

  @Column(name = "extraction_method", length = 16)
  String extractionMethod;

  @Column(name = "ocr_confidence")
  Double ocrConfidence;

  @Column(name = "source_sha256", length = 64)
  String
      sourceSha256; // DEC-DB-16: set by insertReceived; cleared by W5 and releaseScoredSourceHashes

  @Column(name = "official_run_id")
  Long officialRunId;

  @Column(name = "created_at", nullable = false, updatable = false)
  Instant createdAt;

  @Column(name = "updated_at", nullable = false)
  Instant updatedAt;

  @Version
  @Column(name = "version", nullable = false)
  long version;

  protected ApplicationEntity() {}
}
