package tr.edu.etu.singleton.ecsp.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "screening_job_item")
class ScreeningJobItemEntity {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "id")
  Long id;

  @Column(name = "job_id", nullable = false, updatable = false)
  UUID jobId;

  @Column(name = "list_index", nullable = false, updatable = false)
  int listIndex;

  @Column(name = "type", nullable = false, updatable = false, length = 16)
  String type;

  @Column(name = "application_id", nullable = false, updatable = false)
  long applicationId;

  @Column(name = "outcome", length = 16)
  String outcome;

  @Column(name = "result_status", length = 32)
  String resultStatus;

  @Column(name = "error_code", length = 64)
  String errorCode;

  @Column(name = "finished_at")
  Instant finishedAt;

  protected ScreeningJobItemEntity() {}
}
