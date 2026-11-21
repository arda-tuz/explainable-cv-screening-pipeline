package tr.edu.etu.singleton.ecsp.infrastructure.persistence;

import jakarta.persistence.EntityManager;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import tr.edu.etu.singleton.ecsp.infrastructure.json.DomainJson;
import tr.edu.etu.singleton.ecsp.kernel.PostingId;
import tr.edu.etu.singleton.ecsp.kernel.RequirementKind;
import tr.edu.etu.singleton.ecsp.port.PostingRepository;
import tr.edu.etu.singleton.ecsp.posting.JobPosting;
import tr.edu.etu.singleton.ecsp.posting.Requirement;

/** Pattern: Adapter (Adapter) - PAT-07. Target: port.PostingRepository; Adaptee: Jakarta Persistence / Hibernate. */
@Component
public final class JpaPostingRepository implements PostingRepository {
  private final EntityManager em;
  private final DomainJson json;

  public JpaPostingRepository(EntityManager em, DomainJson json) {
    this.em = Objects.requireNonNull(em);
    this.json = Objects.requireNonNull(json);
  }

  @Override
  public PostingId nextId() {
    return new PostingId(Sequences.next(em, "posting_seq"));
  }

  @Override
  public void save(JobPosting p) {
    PostingEntity e = em.find(PostingEntity.class, p.id().value());
    if (e == null) {
      e = new PostingEntity();
      e.id = p.id().value();
      e.createdAt = p.createdAt();
      copy(p, e);
      em.persist(e); // assigned id: queued until flush
      em.flush(); // parent row first: fk_posting_requirement_posting
    } else {
      if (!e.createdAt.equals(p.createdAt()))
        throw new IllegalStateException(
            "ERR-INVARIANT PostingRepository.save: createdAt is immutable");
      copy(p, e); // version incremented at flush (DEC-DB-10)
      em.createQuery("delete from PostingRequirementEntity r where r.postingId = :id")
          .setParameter("id", p.id().value())
          .executeUpdate(); // executes now; the IDENTITY persists below insert
      // immediately, so the delete always precedes them: keep this order
    }
    List<Requirement> reqs = p.requirements();
    for (int i = 0; i < reqs.size(); i++) {
      PostingRequirementEntity r = new PostingRequirementEntity();
      r.postingId = p.id().value();
      r.listIndex = i;
      r.requirementId = reqs.get(i).id();
      r.requirementText = reqs.get(i).text();
      r.kind = reqs.get(i).kind().name();
      em.persist(r);
    }
  }

  @Override
  public Optional<JobPosting> find(PostingId id) {
    PostingEntity e = em.find(PostingEntity.class, id.value());
    return e == null
        ? Optional.empty()
        : Optional.of(toDomain(e, requirementsOf(List.of(e.id)).getOrDefault(e.id, List.of())));
  }

  @Override
  public List<JobPosting> findAll() {
    List<PostingEntity> rows =
        em.createQuery("select p from PostingEntity p order by p.id", PostingEntity.class)
            .getResultList();
    Map<Long, List<PostingRequirementEntity>> reqs =
        requirementsOf(rows.stream().map(r -> r.id).toList());
    return rows.stream().map(e -> toDomain(e, reqs.getOrDefault(e.id, List.of()))).toList();
  }

  private void copy(JobPosting p, PostingEntity e) {
    e.title = p.title();
    e.description = p.description();
    e.minYearsExperience = p.minYearsExperience();
    e.strategyName = p.strategyConfig().strategyName();
    e.strategyConfigJson = json.writeStrategyConfig(p.strategyConfig());
    e.lastRequirementNumber = p.lastRequirementNumber();
    e.updatedAt = p.updatedAt();
  }

  private Map<Long, List<PostingRequirementEntity>> requirementsOf(List<Long> postingIds) {
    if (postingIds.isEmpty()) return Map.of();
    return em
        .createQuery(
            "select r from PostingRequirementEntity r where r.postingId in :ids order by"
                + " r.postingId, r.listIndex",
            PostingRequirementEntity.class)
        .setParameter("ids", postingIds)
        .getResultList()
        .stream()
        .collect(Collectors.groupingBy(r -> r.postingId, LinkedHashMap::new, Collectors.toList()));
  }

  private JobPosting toDomain(PostingEntity e, List<PostingRequirementEntity> rows) {
    try {
      List<Requirement> reqs =
          rows.stream()
              .map(
                  r ->
                      new Requirement(
                          r.requirementId, r.requirementText, RequirementKind.valueOf(r.kind)))
              .toList();
      return new JobPosting(
          new PostingId(e.id),
          e.title,
          e.description,
          reqs,
          e.minYearsExperience,
          json.readStrategyConfig(e.strategyConfigJson),
          e.createdAt,
          e.updatedAt,
          e.lastRequirementNumber);
    } catch (RuntimeException ex) {
      throw PersistenceLog.decodeFailed("job_posting", e.id, DomainJson.STORE_CORRUPT);
    }
  }
}
