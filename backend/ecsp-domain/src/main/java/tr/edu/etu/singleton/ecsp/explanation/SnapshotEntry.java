package tr.edu.etu.singleton.ecsp.explanation;

import java.time.Instant;
import tr.edu.etu.singleton.ecsp.history.ProfileMemento;
import tr.edu.etu.singleton.ecsp.history.RedactedSummary;
import tr.edu.etu.singleton.ecsp.kernel.Invariants;
import tr.edu.etu.singleton.ecsp.kernel.Stage;

/** Display form of one memento (section 16 SnapshotView). */
public record SnapshotEntry(
    Stage before,
    boolean redacted,
    Instant createdAt,
    RedactedSummary redactedSummary /* present iff redacted */,
    String
        stateJson /* nullable; only when not redacted: the stored document, opaque (DEC-MEM-10) */) {
  public SnapshotEntry {
    Invariants.notNull(before, "SnapshotEntry.before");
    Invariants.notNull(createdAt, "SnapshotEntry.createdAt");
    Invariants.check(
        redacted == (redactedSummary != null),
        "SnapshotEntry.redactedSummary",
        "present iff redacted");
    Invariants.check(
        !redacted || stateJson == null,
        "SnapshotEntry.stateJson",
        "never for a redacted snapshot (FR-04.4)");
  }

  static SnapshotEntry of(ProfileMemento m, String stateJson /* nullable */) {
    return new SnapshotEntry(
        m.before(),
        m.isRedacted(),
        m.createdAt(),
        m.redactedSummary().orElse(null),
        m.isRedacted() ? null : stateJson);
  }

  @Override
  public String toString() {
    return "SnapshotEntry[" + before + ", redacted=" + redacted + "]";
  }
}
