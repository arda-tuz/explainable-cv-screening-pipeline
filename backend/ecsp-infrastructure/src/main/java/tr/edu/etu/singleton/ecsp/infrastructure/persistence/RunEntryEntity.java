package tr.edu.etu.singleton.ecsp.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import tr.edu.etu.singleton.ecsp.kernel.Stage;

@Entity
@Table(name = "run_entry")
class RunEntryEntity {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "id")
  Long id;

  @Column(name = "run_id", nullable = false, updatable = false)
  long runId;

  @Column(name = "stage", nullable = false, updatable = false, length = 32)
  String stage;

  @Column(name = "snapshot_id", updatable = false)
  Long snapshotId;

  @Column(name = "record_id", updatable = false)
  Long recordId;

  @Column(name = "inherited", nullable = false, updatable = false)
  boolean inherited;

  protected RunEntryEntity() {}

  static RunEntryEntity of(
      long runId, Stage stage, Long snapshotId, Long recordId, boolean inherited) {
    RunEntryEntity e = new RunEntryEntity();
    e.runId = runId;
    e.stage = stage.name();
    e.snapshotId = snapshotId;
    e.recordId = recordId;
    e.inherited = inherited;
    return e;
  }
}
