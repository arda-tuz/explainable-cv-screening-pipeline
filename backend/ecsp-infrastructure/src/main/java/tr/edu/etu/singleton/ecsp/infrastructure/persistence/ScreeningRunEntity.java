package tr.edu.etu.singleton.ecsp.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "screening_run")
class ScreeningRunEntity {
  @Id
  @Column(name = "id")
  Long id;

  @Column(name = "application_id", nullable = false, updatable = false)
  long applicationId;

  @Column(name = "run_number", nullable = false, updatable = false)
  int runNumber;

  @Column(name = "kind", nullable = false, updatable = false, length = 16)
  String kind;

  @Column(name = "parent_run_id", updatable = false)
  Long parentRunId;

  @Lob
  @Column(
      name = "strategy_config_json",
      nullable = false,
      columnDefinition = "CHARACTER LARGE OBJECT")
  String strategyConfigJson;

  @Column(name = "official", nullable = false, updatable = false)
  boolean official; // mirror; written by makeOfficial only (DEC-DB-09)

  @Column(name = "started_at", nullable = false, updatable = false)
  Instant startedAt;

  @Column(name = "finished_at")
  Instant finishedAt;

  @Column(name = "outcome", length = 32)
  String outcome;

  protected ScreeningRunEntity() {}
}
