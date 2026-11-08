package tr.edu.etu.singleton.ecsp.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;

@Entity
@Table(name = "job_posting")
class PostingEntity {
  @Id
  @Column(name = "id")
  Long id;

  @Column(name = "title", nullable = false, length = 200)
  String title;

  @Column(name = "description", nullable = false, length = 5000)
  String description;

  @Column(name = "min_years_experience", nullable = false)
  double minYearsExperience;

  @Column(name = "strategy_name", nullable = false, length = 64)
  String strategyName;

  @Lob
  @Column(
      name = "strategy_config_json",
      nullable = false,
      columnDefinition = "CHARACTER LARGE OBJECT")
  String strategyConfigJson;

  @Column(name = "last_requirement_number", nullable = false)
  int lastRequirementNumber;

  @Column(name = "created_at", nullable = false, updatable = false)
  Instant createdAt;

  @Column(name = "updated_at", nullable = false)
  Instant updatedAt;

  @Version
  @Column(name = "version", nullable = false)
  long version;

  protected PostingEntity() {}
}
