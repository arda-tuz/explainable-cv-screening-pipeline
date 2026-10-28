package tr.edu.etu.singleton.ecsp.history;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;
import tr.edu.etu.singleton.ecsp.kernel.Invariants;
import tr.edu.etu.singleton.ecsp.kernel.Stage;

/** Pattern: Audited Step (ScratchTrail, Sandboxed variant) - PAT-09; Memento (Caretaker) - PAT-04. Never persisted. */
public final class SandboxTrail implements AuditTrail {
  private final ReadableTrail official;
  private final Stage forkPoint;
  private final TrailEntries local;

  private SandboxTrail(ReadableTrail official, Stage forkPoint, ApplicationId applicationId) {
    this.official = official;
    this.forkPoint = forkPoint;
    this.local = new TrailEntries(applicationId);
  }

  /** Reads the fork point's snapshot once to learn the application: a missing restore point fails here, before any LLM call. */
  public static SandboxTrail forkOf(ReadableTrail official, Stage forkPoint) {
    Objects.requireNonNull(official);
    Objects.requireNonNull(forkPoint);
    if (!forkPoint.isPipelineStage())
      throw new IllegalArgumentException(
          Invariants.CODE + " SandboxTrail.forkPoint: must be a pipeline stage");
    return new SandboxTrail(
        official, forkPoint, official.snapshotBefore(forkPoint).applicationId());
  }

  @Override
  public void saveBefore(Stage stage, ProfileMemento m) {
    requireLocal(stage);
    local.putSnapshot(stage, m);
  }

  @Override
  public void record(StageRecord r) {
    requireLocal(r.stage());
    local.putRecord(r);
  }

  /** Own, else official for stages up to and including the fork point (the replay point). */
  @Override
  public ProfileMemento snapshotBefore(Stage stage) {
    return local
        .snapshot(stage)
        .orElseGet(
            () -> {
              if (stage.compareTo(forkPoint) > 0) throw new MissingSnapshotException(stage);
              return official.snapshotBefore(stage);
            });
  }

  @Override
  public StageRecord recordOf(Stage stage) {
    return local
        .record(stage)
        .orElseGet(
            () -> {
              if (stage.compareTo(forkPoint) >= 0) throw new MissingRecordException(stage);
              return official.recordOf(stage);
            });
  }

  @Override
  public List<StageRecord> records() {
    List<StageRecord> all =
        new ArrayList<>(
            official.records().stream().filter(r -> r.stage().compareTo(forkPoint) < 0).toList());
    all.addAll(local.records());
    return List.copyOf(all);
  }

  @Override
  public List<ProfileMemento> snapshots() {
    List<ProfileMemento> all =
        new ArrayList<>(
            official.snapshots().stream()
                .filter(m -> m.before().compareTo(forkPoint) < 0)
                .toList());
    all.addAll(local.snapshots());
    return List.copyOf(all);
  }

  /** Only what the sandbox itself wrote (stages >= fork point): the what-if's own evidence and cost. */
  public List<StageRecord> localRecords() {
    return local.records();
  }

  private void requireLocal(Stage stage) {
    if (stage.compareTo(forkPoint) < 0)
      throw new IllegalStateException("ERR-HISTORY-APPEND-ONLY"); // TR-6
  }

  @Override
  public String toString() {
    return "SandboxTrail["
        + local.applicationId().displayId()
        + ", fork="
        + forkPoint
        + ", local records="
        + local.records().size()
        + "]";
  }
}
