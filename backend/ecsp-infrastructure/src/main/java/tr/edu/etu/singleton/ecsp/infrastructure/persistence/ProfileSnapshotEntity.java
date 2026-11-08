package tr.edu.etu.singleton.ecsp.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "profile_snapshot")
class ProfileSnapshotEntity {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "id")
  Long id;

  @Column(name = "application_id", nullable = false, updatable = false)
  long applicationId;

  @Column(name = "run_id", nullable = false, updatable = false)
  long runId;

  @Column(name = "before_stage", nullable = false, updatable = false, length = 32)
  String beforeStage;

  @Column(name = "redacted", nullable = false, updatable = false)
  boolean redacted;

  @Column(name = "created_at", nullable = false, updatable = false)
  Instant createdAt;

  @Lob
  @Column(
      name = "state_json",
      nullable = false,
      updatable = false,
      columnDefinition = "CHARACTER LARGE OBJECT")
  String stateJson;

  protected ProfileSnapshotEntity() {}
}
