package tr.edu.etu.singleton.ecsp.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "screening_job")
class ScreeningJobEntity {
  @Id
  @Column(name = "id")
  UUID id;

  @Column(name = "posting_id", nullable = false, updatable = false)
  long postingId;

  @Column(name = "type", nullable = false, updatable = false, length = 16)
  String type;

  @Column(name = "status", nullable = false, length = 32)
  String status;

  @Column(name = "total_items", nullable = false, updatable = false)
  int totalItems;

  @Column(name = "created_at", nullable = false, updatable = false)
  Instant createdAt;

  @Column(name = "started_at")
  Instant startedAt;

  @Column(name = "finished_at")
  Instant finishedAt;

  protected ScreeningJobEntity() {}
}
