package tr.edu.etu.singleton.ecsp.infrastructure.persistence;

import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import org.springframework.stereotype.Component;
import tr.edu.etu.singleton.ecsp.history.EntryOrigin;
import tr.edu.etu.singleton.ecsp.history.ProfileMemento;
import tr.edu.etu.singleton.ecsp.history.ReadableTrail;
import tr.edu.etu.singleton.ecsp.history.ScreeningHistory;
import tr.edu.etu.singleton.ecsp.history.ScreeningRun;
import tr.edu.etu.singleton.ecsp.history.StageRecord;
import tr.edu.etu.singleton.ecsp.infrastructure.json.DomainJson;
import tr.edu.etu.singleton.ecsp.infrastructure.json.MementoStateJson;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationStatus;
import tr.edu.etu.singleton.ecsp.kernel.LlmCallMetadata;
import tr.edu.etu.singleton.ecsp.kernel.PostingId;
import tr.edu.etu.singleton.ecsp.kernel.RunId;
import tr.edu.etu.singleton.ecsp.kernel.RunKind;
import tr.edu.etu.singleton.ecsp.kernel.Stage;
import tr.edu.etu.singleton.ecsp.port.HistoryRepository;
import tr.edu.etu.singleton.ecsp.profile.CandidateProfileBuilder;

/** Pattern: Adapter (Adapter) - PAT-07. Target: port.HistoryRepository (Audited Step DurableStore); Adaptee: Jakarta Persistence. */
@Component
public final class JpaHistoryRepository implements HistoryRepository {
  private final EntityManager em;
  private final MementoStateJson mementos;
  private final DomainJson json;

  public JpaHistoryRepository(EntityManager em, MementoStateJson mementos, DomainJson json) {
    this.em = Objects.requireNonNull(em);
    this.mementos = Objects.requireNonNull(mementos);
    this.json = Objects.requireNonNull(json);
  }

  // ------------------------------------------------------------------ trail write (7.4.4)
  @Override
  public void save(ScreeningHistory trail) {
    long runId = trail.runId().value();
    ScreeningRunEntity run = em.find(ScreeningRunEntity.class, runId);
    if (run == null)
      throw new IllegalStateException("ERR-INVARIANT HistoryRepository.save: run row missing");
    if (run.applicationId != trail.applicationId().value())
      throw new IllegalStateException(
          "ERR-INVARIANT HistoryRepository.save: trail of another application");
    em.flush(); // a run row saved earlier in this unit is inserted
    // before the IDENTITY inserts below (fk_*_run)
    Map<Stage, RunEntryEntity> existing = entriesOf(runId);
    Map<Stage, RunEntryEntity> parentEntries =
        run.parentRunId == null ? Map.of() : entriesOf(run.parentRunId);
    Map<Stage, ProfileMemento> snapshots = new EnumMap<>(Stage.class);
    trail.snapshots().forEach(m -> snapshots.put(m.before(), m));
    Map<Stage, StageRecord> records = new EnumMap<>(Stage.class);
    trail.records().forEach(r -> records.put(r.stage(), r));

    for (Stage stage : Stage.values()) { // PARSING .. COMPLETED
      if (existing.containsKey(stage)) continue; // idempotent; resume(..) entries are skipped here
      if (trail.isInherited(stage)) { // reference the parent's rows, never copy
        RunEntryEntity from = parentEntries.get(stage);
        if (from == null)
          throw new IllegalStateException(
              "ERR-INVARIANT HistoryRepository.save: parent has no entry for " + stage);
        em.persist(RunEntryEntity.of(runId, stage, from.snapshotId, from.recordId, true));
        continue;
      }
      ProfileMemento m = snapshots.get(stage);
      StageRecord r = records.get(stage);
      if (m == null && r == null) continue; // stage not reached
      if (r == null && stage != Stage.COMPLETED) // ck_run_entry_shape, reported by code
      throw new IllegalStateException(
            "ERR-INVARIANT HistoryRepository.save: snapshot without record for " + stage);
      Long snapshotId = m == null ? null : insertSnapshot(run, m);
      Long recordId = r == null ? null : insertRecord(run, r);
      em.persist(RunEntryEntity.of(runId, stage, snapshotId, recordId, false));
    }
  }

  private Long insertSnapshot(ScreeningRunEntity run, ProfileMemento m) {
    ProfileSnapshotEntity e = new ProfileSnapshotEntity();
    e.applicationId = run.applicationId;
    e.runId = run.id;
    e.beforeStage = m.before().name();
    e.redacted = m.isRedacted();
    e.createdAt = m.createdAt();
    e.stateJson =
        mementos.write(
            CandidateProfileBuilder.MementoCodec.encode(m)); // the one controlled opening (PAT-04)
    em.persist(e); // IDENTITY: id assigned now
    return e.id;
  }

  private Long insertRecord(ScreeningRunEntity run, StageRecord r) {
    if (r.duration().toNanos() % 1_000_000 != 0)
      throw new IllegalStateException(
          "ERR-INVARIANT HistoryRepository.save: sub-millisecond duration (R-DM-7)");
    StageRecordEntity e = new StageRecordEntity();
    e.applicationId = run.applicationId;
    e.runId = run.id;
    e.stage = r.stage().name();
    e.status = r.status().name();
    e.failureStatus = r.failureStatus() == null ? null : r.failureStatus().name();
    e.errorCode = r.errorCode(); // errorMessage has no column (always null)
    e.durationMs = r.duration().toMillis();
    e.finishedAt = r.finishedAt();
    e.llmCallCount = r.llmCalls().size();
    e.costUsd = r.costUsd();
    e.llmCallsJson = json.writeLlmCalls(r.llmCalls());
    e.factsJson = json.writeFacts(r.facts());
    em.persist(e);
    return e.id;
  }

  // ------------------------------------------------------------------ trail read (7.3.3)
  @Override
  public Optional<ReadableTrail> officialTrail(ApplicationId id) {
    return officialRunId(id).map(runId -> loadTrail(id, runId));
  }

  private StoredTrail loadTrail(ApplicationId appId, long runId) {
    Map<Stage, RunEntryEntity> entries = entriesOf(runId);
    List<Long> snapshotIds =
        entries.values().stream().map(e -> e.snapshotId).filter(Objects::nonNull).toList();
    List<Long> recordIds =
        entries.values().stream().map(e -> e.recordId).filter(Objects::nonNull).toList();
    Map<Long, ProfileSnapshotEntity> snaps =
        byId(rowsById(ProfileSnapshotEntity.class, snapshotIds), s -> s.id);
    Map<Long, StageRecordEntity> recs =
        byId(rowsById(StageRecordEntity.class, recordIds), r -> r.id);
    EnumMap<Stage, StoredTrail.SnapshotRow> snapshotRows = new EnumMap<>(Stage.class);
    EnumMap<Stage, StoredTrail.RecordRow> recordRows = new EnumMap<>(Stage.class);
    entries.forEach(
        (stage, e) -> {
          ProfileSnapshotEntity s = e.snapshotId == null ? null : snaps.get(e.snapshotId);
          if (s != null)
            snapshotRows.put(
                stage,
                new StoredTrail.SnapshotRow(
                    s.id, s.beforeStage, s.redacted, s.createdAt, s.stateJson));
          StageRecordEntity r = e.recordId == null ? null : recs.get(e.recordId);
          if (r != null)
            recordRows.put(
                stage,
                new StoredTrail.RecordRow(
                    r.id,
                    r.stage,
                    r.status,
                    r.failureStatus,
                    r.errorCode,
                    r.durationMs,
                    r.finishedAt,
                    r.llmCallCount,
                    r.costUsd,
                    r.llmCallsJson,
                    r.factsJson));
        });
    return new StoredTrail(
        appId,
        new RunId(runId),
        snapshotRows,
        recordRows,
        mementos,
        json); // rows copied: no session kept
  }

  @Override
  public Optional<ScreeningRun> officialRun(ApplicationId id) {
    return officialRunId(id)
        .map(runId -> toDomain(em.find(ScreeningRunEntity.class, runId), runId));
  }

  @Override
  public List<EntryOrigin> entryOrigins(RunId runId) {
    Map<Stage, RunEntryEntity> entries = entriesOf(runId.value());
    List<Long> recordIds =
        entries.values().stream().map(e -> e.recordId).filter(Objects::nonNull).toList();
    List<Long> snapshotIds =
        entries.values().stream().map(e -> e.snapshotId).filter(Objects::nonNull).toList();
    Map<Long, Long> writerOfRecord =
        pairs("select r.id, r.runId from StageRecordEntity r where r.id in :ids", recordIds);
    Map<Long, Long> writerOfSnapshot =
        pairs("select s.id, s.runId from ProfileSnapshotEntity s where s.id in :ids", snapshotIds);
    Set<Long> writers = new HashSet<>(writerOfRecord.values());
    writers.addAll(writerOfSnapshot.values());
    Map<Long, Long> runNumbers =
        pairs(
            "select x.id, x.runNumber from ScreeningRunEntity x where x.id in :ids",
            List.copyOf(writers));
    List<EntryOrigin> out = new ArrayList<>();
    entries.forEach(
        (stage, e) -> { // EnumMap: stage order (7.4.4 item 4)
          long writer =
              e.recordId != null
                  ? writerOfRecord.get(e.recordId)
                  : writerOfSnapshot.get(e.snapshotId);
          out.add(
              new EntryOrigin(
                  stage, new RunId(writer), runNumbers.get(writer).intValue(), e.inherited));
        });
    return List.copyOf(out);
  }

  @Override
  public Optional<String> snapshotDocument(RunId runId, Stage before) {
    List<Object[]> rows =
        em.createQuery(
                "select s.stateJson, s.redacted from RunEntryEntity e, ProfileSnapshotEntity s "
                    + "where e.runId = :run and e.stage = :stage and s.id = e.snapshotId",
                Object[].class)
            .setParameter("run", runId.value())
            .setParameter("stage", before.name())
            .getResultList();
    if (rows.isEmpty() || (Boolean) rows.get(0)[1])
      return Optional.empty(); // redacted: never shown (FR-04.4)
    return Optional.of((String) rows.get(0)[0]); // the stored text, unchanged (DEC-MEM-10)
  }

  // ------------------------------------------------------------------ runs (7.4.5)
  @Override
  public RunId nextRunId() {
    return new RunId(Sequences.next(em, "run_seq"));
  }

  @Override
  public int nextRunNumber(ApplicationId id) {
    Integer max =
        em.createQuery(
                "select max(r.runNumber) from ScreeningRunEntity r where r.applicationId = :a",
                Integer.class)
            .setParameter("a", id.value())
            .getSingleResult();
    return max == null ? 1 : max + 1;
  }

  @Override
  public void saveRun(ScreeningRun run) {
    ScreeningRunEntity e = em.find(ScreeningRunEntity.class, run.id().value());
    if (e == null) {
      e = new ScreeningRunEntity();
      e.id = run.id().value();
      e.applicationId = run.applicationId().value();
      e.runNumber = run.runNumber();
      e.kind = run.kind().name();
      e.parentRunId = run.parentRunId() == null ? null : run.parentRunId().value();
      e.official = false; // always FALSE on insert (DEC-DB-09); INITIAL and RETRY:
      // the caller's makeOfficial in the same unit sets TRUE
      e.startedAt = run.startedAt();
      copyMutable(run, e);
      em.persist(e);
      return;
    }
    boolean sameIdentity =
        e.applicationId == run.applicationId().value()
            && e.runNumber == run.runNumber()
            && e.kind.equals(run.kind().name())
            && Objects.equals(
                e.parentRunId, run.parentRunId() == null ? null : run.parentRunId().value())
            && e.startedAt.equals(run.startedAt());
    if (!sameIdentity)
      throw new IllegalStateException(
          "ERR-INVARIANT HistoryRepository.saveRun: immutable run column changed");
    copyMutable(run, e); // never the official flag (7.4.5)
  }

  private void copyMutable(ScreeningRun run, ScreeningRunEntity e) {
    e.strategyConfigJson = json.writeStrategyConfig(run.strategyConfig());
    e.finishedAt = run.finishedAt();
    e.outcome = run.outcome() == null ? null : run.outcome().name();
  }

  @Override
  public void makeOfficial(ApplicationId id, RunId runId) {
    ScreeningRunEntity run = em.find(ScreeningRunEntity.class, runId.value());
    if (run == null || run.applicationId != id.value())
      throw new IllegalStateException(
          "ERR-INVARIANT HistoryRepository.makeOfficial: run of another application");
    ApplicationEntity app = em.find(ApplicationEntity.class, id.value());
    if (app == null)
      throw new IllegalStateException(
          "ERR-INVARIANT HistoryRepository.makeOfficial: no row " + id.displayId());
    em.flush(); // pending inserts of this unit (the run saved just before)
    // must be visible to the native statements below
    em.createNativeQuery(
            "UPDATE screening_run SET official = FALSE WHERE application_id = ?1 AND id <> ?2 AND"
                + " official")
        .setParameter(1, id.value())
        .setParameter(2, runId.value())
        .executeUpdate(); // first clear (uq_screening_run_one_official)
    em.createNativeQuery("UPDATE screening_run SET official = TRUE WHERE id = ?1")
        .setParameter(1, runId.value())
        .executeUpdate(); // then set
    app.officialRunId = runId.value(); // managed entity: version++ (DEC-DB-10)
  }

  @Override
  public List<ScreeningRun> runningRuns() {
    return em
        .createQuery(
            "select r, a.officialRunId from ScreeningRunEntity r, ApplicationEntity a "
                + "where a.id = r.applicationId and r.finishedAt is null order by r.id",
            Object[].class)
        .getResultList()
        .stream()
        .map(row -> toDomain((ScreeningRunEntity) row[0], (Long) row[1]))
        .toList();
  }

  @Override
  public BigDecimal postingCostUsd(PostingId postingId) {
    BigDecimal sum =
        em.createQuery(
                "select sum(s.costUsd) from StageRecordEntity s where s.applicationId in "
                    + "(select a.id from ApplicationEntity a where a.postingId = :p)",
                BigDecimal.class)
            .setParameter("p", postingId.value())
            .getSingleResult(); // null when no row matches
    return (sum == null ? BigDecimal.ZERO : sum)
        .setScale(LlmCallMetadata.COST_SCALE, RoundingMode.HALF_UP);
  }

  // ------------------------------------------------------------------ helpers
  private Optional<Long> officialRunId(ApplicationId id) {
    List<Long> ids =
        em.createQuery(
                "select a.officialRunId from ApplicationEntity a where a.id = :id", Long.class)
            .setParameter("id", id.value())
            .getResultList();
    return ids.isEmpty() ? Optional.empty() : Optional.ofNullable(ids.get(0));
  }

  private Map<Stage, RunEntryEntity> entriesOf(long runId) {
    Map<Stage, RunEntryEntity> out = new EnumMap<>(Stage.class);
    em.createQuery("select e from RunEntryEntity e where e.runId = :r", RunEntryEntity.class)
        .setParameter("r", runId)
        .getResultList()
        .forEach(e -> out.put(Stage.valueOf(e.stage), e));
    return out;
  }

  /** The rows of one entity type with the given ids (any order); an empty id list issues no query. */
  private <T> List<T> rowsById(Class<T> type, List<Long> ids) {
    if (ids.isEmpty()) return List.of();
    return em.createQuery(
            "select x from " + type.getSimpleName() + " x where x.id in :ids",
            type) // entity name = class name
        .setParameter("ids", ids)
        .getResultList();
  }

  private Map<Long, Long> pairs(String jpql, List<Long> ids) {
    if (ids.isEmpty()) return Map.of();
    Map<Long, Long> out = new HashMap<>();
    em.createQuery(jpql, Object[].class)
        .setParameter("ids", ids)
        .getResultList()
        .forEach(row -> out.put((Long) row[0], ((Number) row[1]).longValue()));
    return out;
  }

  private static <T> Map<Long, T> byId(List<T> rows, Function<T, Long> id) {
    Map<Long, T> out = new HashMap<>();
    rows.forEach(r -> out.put(id.apply(r), r));
    return out;
  }

  private ScreeningRun toDomain(ScreeningRunEntity e, Long officialRunId) {
    try {
      return new ScreeningRun(
          new RunId(e.id),
          new ApplicationId(e.applicationId),
          e.runNumber,
          RunKind.valueOf(e.kind),
          e.parentRunId == null ? null : new RunId(e.parentRunId),
          json.readStrategyConfig(e.strategyConfigJson),
          e.id.equals(officialRunId), // derived from the pointer (DEC-DB-09)
          e.startedAt,
          e.finishedAt,
          e.outcome == null ? null : ApplicationStatus.valueOf(e.outcome));
    } catch (RuntimeException ex) {
      throw PersistenceLog.decodeFailed("screening_run", e.id, DomainJson.STORE_CORRUPT);
    }
  }
}
