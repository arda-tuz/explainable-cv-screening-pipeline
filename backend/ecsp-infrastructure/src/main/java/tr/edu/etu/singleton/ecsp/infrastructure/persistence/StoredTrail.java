package tr.edu.etu.singleton.ecsp.infrastructure.persistence;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import tr.edu.etu.singleton.ecsp.history.MissingRecordException;
import tr.edu.etu.singleton.ecsp.history.MissingSnapshotException;
import tr.edu.etu.singleton.ecsp.history.ProfileMemento;
import tr.edu.etu.singleton.ecsp.history.ReadableTrail;
import tr.edu.etu.singleton.ecsp.history.StageRecord;
import tr.edu.etu.singleton.ecsp.infrastructure.json.DomainJson;
import tr.edu.etu.singleton.ecsp.infrastructure.json.MementoStateJson;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationStatus;
import tr.edu.etu.singleton.ecsp.kernel.LlmCallMetadata;
import tr.edu.etu.singleton.ecsp.kernel.RunId;
import tr.edu.etu.singleton.ecsp.kernel.Stage;
import tr.edu.etu.singleton.ecsp.kernel.StageStatus;
import tr.edu.etu.singleton.ecsp.profile.CandidateProfileBuilder;
import tr.edu.etu.singleton.ecsp.profile.MementoState;

/**
 * Read-only ReadableTrail over the persisted rows of one run (DEC-ARC-07, contract 7.3.3).
 * Rows are loaded eagerly by JpaHistoryRepository in the calling transaction; entries are decoded lazily on first
 * access and memoized (DEC-MEM-12); no EntityManager is held, so the trail is usable after the transaction ended.
 * Not thread-safe: one instance per request or job item (DEC-ARC-09). Not a pattern participant (no role line).
 */
public final class StoredTrail implements ReadableTrail {
  record SnapshotRow(
      long id, String before, boolean redacted, Instant createdAt, String stateJson) {}

  record RecordRow(
      long id,
      String stage,
      String status,
      String failureStatus,
      String errorCode,
      long durationMs,
      Instant finishedAt,
      int llmCallCount,
      BigDecimal costUsd,
      String llmCallsJson,
      String factsJson) {}

  private static final System.Logger LOG = System.getLogger(StoredTrail.class.getName());

  private final ApplicationId applicationId;
  private final RunId runId;
  private final Map<Stage, SnapshotRow> snapshotRows;
  private final Map<Stage, RecordRow> recordRows;
  private final MementoStateJson mementos;
  private final DomainJson json;
  private final EnumMap<Stage, ProfileMemento> decodedSnapshots = new EnumMap<>(Stage.class);
  private final EnumMap<Stage, StageRecord> decodedRecords = new EnumMap<>(Stage.class);

  StoredTrail(
      ApplicationId applicationId,
      RunId runId,
      EnumMap<Stage, SnapshotRow> snapshotRows,
      EnumMap<Stage, RecordRow> recordRows,
      MementoStateJson mementos,
      DomainJson json) {
    this.applicationId = Objects.requireNonNull(applicationId);
    this.runId = Objects.requireNonNull(runId);
    this.snapshotRows =
        Collections.unmodifiableMap(new EnumMap<>(snapshotRows)); // stage order (TR-3)
    this.recordRows = Collections.unmodifiableMap(new EnumMap<>(recordRows));
    this.mementos = Objects.requireNonNull(mementos);
    this.json = Objects.requireNonNull(json);
  }

  @Override
  public ProfileMemento snapshotBefore(Stage stage) {
    ProfileMemento done = decodedSnapshots.get(stage);
    if (done != null) return done;
    SnapshotRow row = snapshotRows.get(stage);
    if (row == null) throw new MissingSnapshotException(stage); // 7.3.3 item 4
    try {
      MementoState state = mementos.read(row.stateJson());
      boolean consistent =
          state.before() == stage
              && row.before().equals(stage.name())
              && state.applicationId().equals(applicationId)
              && state.createdAt().equals(row.createdAt())
              && (state instanceof MementoState.Redacted) == row.redacted();
      if (!consistent) throw new IllegalStateException(MementoStateJson.CORRUPT);
      ProfileMemento m = CandidateProfileBuilder.MementoCodec.decode(state);
      decodedSnapshots.put(stage, m);
      return m;
    } catch (RuntimeException e) { // 7.3.3 item 3
      logDecodeFailure("profile_snapshot", row.id(), stage, e);
      throw MissingSnapshotException.corrupt(stage);
    }
  }

  @Override
  public StageRecord recordOf(Stage stage) {
    StageRecord done = decodedRecords.get(stage);
    if (done != null) return done;
    RecordRow row = recordRows.get(stage);
    if (row == null) throw new MissingRecordException(stage);
    try {
      List<LlmCallMetadata> calls = json.readLlmCalls(row.llmCallsJson());
      StageRecord r =
          new StageRecord(
              Stage.valueOf(row.stage()),
              StageStatus.valueOf(row.status()),
              row.failureStatus() == null ? null : ApplicationStatus.valueOf(row.failureStatus()),
              row.errorCode(),
              null,
              Duration.ofMillis(row.durationMs()),
              row.finishedAt(),
              calls,
              json.readFacts(row.factsJson()));
      boolean consistent =
          r.stage() == stage
              && calls.size() == row.llmCallCount()
              && r.costUsd().compareTo(row.costUsd()) == 0;
      if (!consistent) throw new IllegalStateException(MissingRecordException.CORRUPT);
      decodedRecords.put(stage, r);
      return r;
    } catch (RuntimeException e) {
      logDecodeFailure("stage_record", row.id(), stage, e);
      throw MissingRecordException.corrupt(stage);
    }
  }

  /** All present snapshots in stage order; the first undecodable one throws (TR-7). */
  @Override
  public List<ProfileMemento> snapshots() {
    return snapshotRows.keySet().stream().map(this::snapshotBefore).toList();
  }

  /** All present records in stage order; the first undecodable one throws (TR-7). */
  @Override
  public List<StageRecord> records() {
    return recordRows.keySet().stream().map(this::recordOf).toList();
  }

  public RunId runId() {
    return runId;
  }

  private void logDecodeFailure(String table, long rowId, Stage stage, RuntimeException e) {
    LOG.log(
        System.Logger.Level.WARNING,
        "event=history.decode.failed run={0} stage={1} table={2} id={3} exception={4}",
        runId.value(),
        stage,
        table,
        rowId,
        e.getClass().getName()); // class name only (7.3.3, DEC-DB-12)
  }

  @Override
  public String toString() {
    return "StoredTrail["
        + applicationId.displayId()
        + ", run="
        + runId.value()
        + ", snapshots="
        + snapshotRows.size()
        + ", records="
        + recordRows.size()
        + "]";
  }
}
