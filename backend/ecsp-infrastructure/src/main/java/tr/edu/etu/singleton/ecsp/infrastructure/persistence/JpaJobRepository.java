package tr.edu.etu.singleton.ecsp.infrastructure.persistence;

import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import tr.edu.etu.singleton.ecsp.application.JobView;
import tr.edu.etu.singleton.ecsp.application.job.ItemOutcome;
import tr.edu.etu.singleton.ecsp.application.job.JobItemRow;
import tr.edu.etu.singleton.ecsp.application.job.JobRepository;
import tr.edu.etu.singleton.ecsp.infrastructure.json.DomainJson;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationStatus;
import tr.edu.etu.singleton.ecsp.kernel.Invariants;
import tr.edu.etu.singleton.ecsp.kernel.JobId;
import tr.edu.etu.singleton.ecsp.kernel.JobStatus;
import tr.edu.etu.singleton.ecsp.kernel.JobType;
import tr.edu.etu.singleton.ecsp.kernel.PostingId;

/** Pattern: Adapter (Adapter) - PAT-07. Target: application.job.JobRepository (consumer-owned, DEC-ARC-03); Adaptee: Jakarta Persistence. */
@Component
public final class JpaJobRepository implements JobRepository {
  private static final List<String> ACTIVE =
      List.of(JobStatus.QUEUED.name(), JobStatus.RUNNING.name());

  private final EntityManager em;
  private final Clock clock;
  private final Supplier<UUID> ids;

  public JpaJobRepository(
      EntityManager em,
      @Qualifier("ecspClock") Clock clock,
      @Qualifier("ecspJobIds") Supplier<UUID> ids) {
    this.em = Objects.requireNonNull(em);
    this.clock = Objects.requireNonNull(clock);
    this.ids = Objects.requireNonNull(ids);
  }

  @Override
  public JobId create(JobType type, PostingId posting, List<JobItemRow> items) {
    Objects.requireNonNull(type);
    Objects.requireNonNull(posting);
    if (items.isEmpty())
      throw new IllegalArgumentException(
          "ERR-INVARIANT JobRepository.create: a job has at least one item");
    for (JobItemRow row : items)
      if (row.type() != type)
        throw new IllegalArgumentException(
            "ERR-INVARIANT JobRepository.create: item type differs from job type");
    ScreeningJobEntity job = new ScreeningJobEntity();
    job.id = Objects.requireNonNull(ids.get());
    job.postingId = posting.value();
    job.type = type.name();
    job.status = JobStatus.QUEUED.name();
    job.totalItems = items.size();
    job.createdAt = clock.instant();
    em.persist(job);
    em.flush(); // job row before the IDENTITY item inserts (fk)
    for (int i = 0; i < items.size(); i++) {
      ScreeningJobItemEntity it = new ScreeningJobItemEntity();
      it.jobId = job.id;
      it.listIndex = i;
      it.type = type.name();
      it.applicationId = items.get(i).applicationId().value();
      em.persist(it);
    }
    return new JobId(job.id);
  }

  @Override
  public void markRunning(JobId id) {
    ScreeningJobEntity job = job(id);
    if (!job.status.equals(JobStatus.QUEUED.name()))
      throw new IllegalStateException(
          "ERR-INVARIANT JobRepository.markRunning: job is " + job.status);
    job.status = JobStatus.RUNNING.name();
    job.startedAt = clock.instant();
  }

  @Override
  public void recordItem(JobId id, ItemOutcome o) {
    ScreeningJobItemEntity it =
        openItem(id, o.applicationId())
            .orElseThrow(
                () ->
                    new IllegalStateException(
                        "ERR-INVARIANT JobRepository.recordItem: no open item for "
                            + o.applicationId().displayId()));
    close(it, o.kind(), o.status().name(), o.errorCode());
  }

  @Override
  public void skipRemaining(JobId id, List<JobItemRow> rows, String errorCode) {
    Invariants.matches(errorCode, Invariants.ERROR_CODE, "JobRepository.skipRemaining.errorCode");
    for (JobItemRow row : rows) {
      Optional<ScreeningJobItemEntity> open = openItem(id, row.applicationId());
      if (open.isEmpty()) continue; // already has an outcome: ignored
      String current =
          em.createQuery("select a.status from ApplicationEntity a where a.id = :a", String.class)
              .setParameter("a", row.applicationId().value())
              .getSingleResult();
      close(open.get(), ItemOutcome.Kind.SKIPPED, current, errorCode);
    }
  }

  @Override
  public void finish(JobId id, JobStatus status) {
    if (!status.finished())
      throw new IllegalArgumentException(
          "ERR-INVARIANT JobRepository.finish: " + status + " is not terminal");
    ScreeningJobEntity job = job(id);
    if (JobStatus.valueOf(job.status).finished())
      throw new IllegalStateException(
          "ERR-INVARIANT JobRepository.finish: job already " + job.status);
    job.status = status.name();
    job.finishedAt = clock.instant();
  }

  @Override
  public JobView view(JobId id) {
    ScreeningJobEntity job = em.find(ScreeningJobEntity.class, id.value());
    if (job == null) throw new NoSuchElementException("ERR-JOB-NOT-FOUND");
    Map<String, Long> byOutcome = new HashMap<>();
    em.createQuery(
            "select i.outcome, count(i) from ScreeningJobItemEntity i where i.jobId = :j and"
                + " i.outcome is not null group by i.outcome",
            Object[].class)
        .setParameter("j", job.id)
        .getResultList()
        .forEach(row -> byOutcome.put((String) row[0], (Long) row[1]));
    int succeeded = byOutcome.getOrDefault("SUCCEEDED", 0L).intValue();
    int failed = byOutcome.getOrDefault("FAILED", 0L).intValue();
    int skipped = byOutcome.getOrDefault("SKIPPED", 0L).intValue();
    int completed = succeeded + failed + skipped;
    List<ScreeningJobItemEntity> failedRows =
        em.createQuery(
                "select i from ScreeningJobItemEntity i where i.jobId = :j "
                    + "and i.outcome = 'FAILED' order by i.listIndex",
                ScreeningJobItemEntity.class)
            .setParameter("j", job.id)
            .getResultList();
    try {
      List<JobView.JobItemFailure> failures =
          failedRows.stream()
              .map(
                  i ->
                      new JobView.JobItemFailure(
                          new ApplicationId(i.applicationId),
                          ApplicationStatus.valueOf(i.resultStatus),
                          i.errorCode))
              .toList(); // DEC-PAT-26: every FAILED item, list order
      return new JobView(
          new JobId(job.id),
          JobType.valueOf(job.type),
          new PostingId(job.postingId),
          JobStatus.valueOf(job.status),
          job.totalItems,
          completed,
          succeeded,
          failed,
          skipped,
          JobView.percent(completed, job.totalItems),
          null,
          job.createdAt,
          job.startedAt,
          job.finishedAt,
          failures);
    } catch (RuntimeException ex) {
      throw PersistenceLog.decodeFailed("screening_job", job.id, DomainJson.STORE_CORRUPT);
    }
  }

  @Override
  public List<JobId> unfinished() {
    return em
        .createQuery(
            "select j.id from ScreeningJobEntity j where j.status in :s order by j.createdAt, j.id",
            UUID.class)
        .setParameter("s", ACTIVE)
        .getResultList()
        .stream()
        .map(JobId::new)
        .toList();
  }

  @Override
  public List<JobItemRow> pendingItems(JobId id) {
    return em
        .createQuery(
            "select i from ScreeningJobItemEntity i where i.jobId = :j and i.outcome is null order"
                + " by i.listIndex",
            ScreeningJobItemEntity.class)
        .setParameter("j", id.value())
        .getResultList()
        .stream()
        .map(i -> new JobItemRow(JobType.valueOf(i.type), new ApplicationId(i.applicationId)))
        .toList();
  }

  @Override
  public Optional<JobId> activeJobOf(PostingId posting) {
    return em
        .createQuery(
            "select j.id from ScreeningJobEntity j where j.postingId = :p and j.status in :s "
                + "order by j.createdAt, j.id",
            UUID.class) // oldest first (DEC-APP-06)
        .setParameter("p", posting.value())
        .setParameter("s", ACTIVE)
        .setMaxResults(1)
        .getResultList()
        .stream()
        .findFirst()
        .map(JobId::new);
  }

  private ScreeningJobEntity job(JobId id) {
    ScreeningJobEntity job = em.find(ScreeningJobEntity.class, id.value());
    if (job == null)
      throw new IllegalStateException("ERR-INVARIANT JobRepository: no job " + id.value());
    return job;
  }

  private Optional<ScreeningJobItemEntity> openItem(JobId id, ApplicationId applicationId) {
    return em
        .createQuery(
            "select i from ScreeningJobItemEntity i where i.jobId = :j and i.applicationId = :a "
                + "and i.outcome is null order by i.listIndex",
            ScreeningJobItemEntity.class)
        .setParameter("j", id.value())
        .setParameter("a", applicationId.value())
        .setMaxResults(1)
        .getResultList()
        .stream()
        .findFirst();
  }

  private void close(
      ScreeningJobItemEntity it, ItemOutcome.Kind kind, String resultStatus, String errorCode) {
    it.outcome = kind.name();
    it.resultStatus = resultStatus;
    it.errorCode = errorCode;
    it.finishedAt = clock.instant();
  }
}
