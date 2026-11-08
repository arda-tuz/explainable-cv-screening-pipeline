package tr.edu.etu.singleton.ecsp.history;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;
import tr.edu.etu.singleton.ecsp.kernel.Invariants;
import tr.edu.etu.singleton.ecsp.kernel.RunId;
import tr.edu.etu.singleton.ecsp.kernel.Stage;

/**
 * Pattern: Memento (Caretaker) - PAT-04; Audited Step (AuditTrail, official) - PAT-09. Never reads memento contents.
 *
 * <p>Teaching points (4.8, 4.25): as GoF Caretaker it stores and returns mementos without ever
 * looking inside them (only {@code before()} and {@code applicationId()} of the narrow interface);
 * the restorable state (snapshot before a stage) and the evidence of what the stage did (its
 * {@code StageRecord}) are two different entries. As the official trail of Audited Step it is
 * append-only (a second write throws, so a history that explains a score cannot be rewritten
 * later), and the trail is a sealed interface: only this class and the scratch {@code SandboxTrail}
 * may write, both in this package (the same-package rule of {@code permits} in the unnamed module).
 * Replay never copies: a RETRY or RESCORE trail inherits the parent's entries before the fork point
 * by reference, reads the fork point's snapshot from the parent until it writes its own ("own
 * entry, else parent at the fork point"), and accepts only completed parent stages; redacted early
 * snapshots are never replay points, so stages 1-2 are re-run only by a new upload.
 */
public final class ScreeningHistory implements AuditTrail {
  private final RunId runId;
  private final TrailEntries entries;
  private final EnumSet<Stage> inherited = EnumSet.noneOf(Stage.class);
  private ReadableTrail parent; // replay source (RETRY / RESCORE); null for INITIAL
  private Stage forkPoint; // first stage this run executes itself; null for INITIAL

  /** A new, empty official trail of run `runId` (INITIAL at upload; RETRY and RESCORE before inherit). */
  public ScreeningHistory(RunId runId, ApplicationId applicationId) {
    this.runId = Objects.requireNonNull(runId);
    this.entries = new TrailEntries(applicationId);
  }

  /**
   * UC-02 continuation of the INITIAL run (DEC-MEM-03): the run's own stored entries of the stages before
   * `continueAt` are loaded as own entries (not inherited; they already have rows). The stored trail must hold
   * exactly those stages, each with a snapshot and a COMPLETED record, and nothing at or after `continueAt`.
   */
  public static ScreeningHistory resume(
      RunId runId, ApplicationId applicationId, ReadableTrail storedOwn, Stage continueAt) {
    Objects.requireNonNull(storedOwn);
    Objects.requireNonNull(continueAt);
    boolean laterEntries =
        storedOwn.records().stream().anyMatch(r -> r.stage().compareTo(continueAt) >= 0)
            || storedOwn.snapshots().stream().anyMatch(m -> m.before().compareTo(continueAt) >= 0);
    if (laterEntries) throw new IllegalStateException("ERR-TRAIL-NOT-CONTINUABLE");
    ScreeningHistory h = new ScreeningHistory(runId, applicationId);
    for (Stage s : Stage.pipeline()) {
      if (s.compareTo(continueAt) >= 0) break;
      ProfileMemento m = storedOwn.snapshotBefore(s); // MissingSnapshotException propagates
      StageRecord r = storedOwn.recordOf(s); // MissingRecordException propagates
      if (!r.succeeded()) throw new IllegalStateException("ERR-TRAIL-NOT-CONTINUABLE");
      h.entries.putSnapshot(s, m);
      h.entries.putRecord(r);
    }
    return h;
  }

  @Override
  public void saveBefore(Stage stage, ProfileMemento m) {
    entries.putSnapshot(stage, m);
  }

  @Override
  public void record(StageRecord r) {
    entries.putRecord(r);
  }

  @Override
  public List<ProfileMemento> snapshots() {
    return entries.snapshots();
  }

  @Override
  public List<StageRecord> records() {
    return entries.records();
  }

  /** Entries of this trail (own or inherited); never the parent's uninherited ones. */
  @Override
  public StageRecord recordOf(Stage stage) {
    return entries.record(stage).orElseThrow(() -> new MissingRecordException(stage));
  }

  /** Own snapshot; at the fork point, the parent's (the read-only replay point; never copied, TR-5). */
  @Override
  public ProfileMemento snapshotBefore(Stage stage) {
    Optional<ProfileMemento> own = entries.snapshot(stage);
    if (own.isPresent()) return own.get();
    if (parent != null && stage == forkPoint) return parent.snapshotBefore(stage);
    throw new MissingSnapshotException(stage);
  }

  /** RETRY / RESCORE: borrow entries of the stages before upToExclusive by reference (run_entry.inherited = true). */
  public void inherit(ReadableTrail parentRun, Stage upToExclusive) {
    Objects.requireNonNull(parentRun);
    Objects.requireNonNull(upToExclusive);
    if (!entries.isEmpty() || parent != null)
      throw new IllegalStateException("ERR-HISTORY-APPEND-ONLY"); // TR-5
    if (!upToExclusive.isPipelineStage() || upToExclusive == Stage.PARSING)
      throw new IllegalArgumentException(
          Invariants.CODE
              + " ScreeningHistory.inherit.upToExclusive: must be ANONYMIZATION..JUSTIFICATION");
    List<ProfileMemento> borrowedSnapshots = new ArrayList<>();
    List<StageRecord> borrowedRecords = new ArrayList<>();
    for (Stage s : Stage.pipeline()) { // read everything first: no partial trail on failure
      if (s.compareTo(upToExclusive) >= 0) break;
      ProfileMemento m = parentRun.snapshotBefore(s);
      StageRecord r = parentRun.recordOf(s);
      if (m.before() != s || !m.applicationId().equals(entries.applicationId()))
        throw new IllegalArgumentException("ERR-MEMENTO-FOREIGN"); // TR-2, checked before any write
      if (!r.succeeded()) throw new IllegalStateException("ERR-TRAIL-NOT-CONTINUABLE");
      borrowedSnapshots.add(m);
      borrowedRecords.add(r);
    }
    for (int i = 0; i < borrowedSnapshots.size(); i++) {
      Stage s = borrowedRecords.get(i).stage();
      entries.putSnapshot(s, borrowedSnapshots.get(i));
      entries.putRecord(borrowedRecords.get(i));
      inherited.add(s);
    }
    parent = parentRun;
    forkPoint = upToExclusive;
  }

  public boolean isInherited(Stage stage) {
    return inherited.contains(stage);
  }

  public RunId runId() {
    return runId;
  }

  public ApplicationId applicationId() {
    return entries.applicationId();
  }

  /** The fork point of a RETRY/RESCORE trail; empty for INITIAL. */
  public Optional<Stage> forkPoint() {
    return Optional.ofNullable(forkPoint);
  }

  @Override
  public String toString() {
    return "ScreeningHistory[run="
        + runId.value()
        + ", "
        + entries.applicationId().displayId()
        + ", snapshots="
        + entries.snapshots().size()
        + ", records="
        + entries.records().size()
        + ", inherited="
        + inherited
        + "]";
  }
}
