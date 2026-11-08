package tr.edu.etu.singleton.ecsp.history;

import java.util.EnumMap;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;
import tr.edu.etu.singleton.ecsp.kernel.Stage;

/** Shared append-only storage of both caretakers (composition, 4.8). Not a pattern participant. */
final class TrailEntries {
  private final ApplicationId applicationId;
  private final EnumMap<Stage, ProfileMemento> snapshots = new EnumMap<>(Stage.class);
  private final EnumMap<Stage, StageRecord> records = new EnumMap<>(Stage.class);

  TrailEntries(ApplicationId applicationId) {
    this.applicationId = Objects.requireNonNull(applicationId);
  }

  void putSnapshot(Stage stage, ProfileMemento m) {
    Objects.requireNonNull(stage);
    Objects.requireNonNull(m);
    if (m.before() != stage || !m.applicationId().equals(applicationId))
      throw new IllegalArgumentException("ERR-MEMENTO-FOREIGN"); // TR-2
    if (snapshots.putIfAbsent(stage, m) != null)
      throw new IllegalStateException("ERR-HISTORY-APPEND-ONLY"); // TR-1
  }

  void putRecord(StageRecord r) {
    Objects.requireNonNull(r);
    if (records.putIfAbsent(r.stage(), r) != null)
      throw new IllegalStateException("ERR-HISTORY-APPEND-ONLY");
  }

  Optional<ProfileMemento> snapshot(Stage stage) {
    return Optional.ofNullable(snapshots.get(stage));
  }

  Optional<StageRecord> record(Stage stage) {
    return Optional.ofNullable(records.get(stage));
  }

  List<ProfileMemento> snapshots() {
    return List.copyOf(snapshots.values());
  }

  List<StageRecord> records() {
    return List.copyOf(records.values());
  }

  boolean isEmpty() {
    return snapshots.isEmpty() && records.isEmpty();
  }

  ApplicationId applicationId() {
    return applicationId;
  }
}
