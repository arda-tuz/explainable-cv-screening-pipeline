package tr.edu.etu.singleton.ecsp.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "posting_requirement")
class PostingRequirementEntity {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "id")
  Long id;

  @Column(name = "posting_id", nullable = false)
  long postingId;

  @Column(name = "list_index", nullable = false)
  int listIndex;

  @Column(name = "requirement_id", nullable = false, length = 8)
  String requirementId;

  @Column(name = "requirement_text", nullable = false, length = 300)
  String requirementText;

  @Column(name = "kind", nullable = false, length = 16)
  String kind;

  protected PostingRequirementEntity() {}
}
