package tr.edu.etu.singleton.ecsp.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;

@Entity
@Table(name = "candidate_profile")
class CandidateProfileEntity {
  @Id
  @Column(name = "run_id")
  Long runId;

  @Column(name = "application_id", nullable = false, updatable = false)
  long applicationId;

  @Column(name = "score_value", nullable = false, updatable = false)
  double scoreValue;

  @Column(name = "strategy_name", nullable = false, updatable = false, length = 64)
  String strategyName;

  @Column(name = "knocked_out", nullable = false, updatable = false)
  boolean knockedOut;

  @Column(name = "summary", nullable = false, updatable = false, length = 200)
  String summary;

  @Lob
  @Column(
      name = "profile_json",
      nullable = false,
      updatable = false,
      columnDefinition = "CHARACTER LARGE OBJECT")
  String profileJson;

  protected CandidateProfileEntity() {}
}
