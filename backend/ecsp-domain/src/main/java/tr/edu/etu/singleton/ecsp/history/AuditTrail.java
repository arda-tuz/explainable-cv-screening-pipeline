package tr.edu.etu.singleton.ecsp.history;

import tr.edu.etu.singleton.ecsp.kernel.Stage;

/** Pattern: Audited Step (AuditTrail, sealed) - PAT-09; Memento (Caretaker) - PAT-04. Append-only write side (TR-1). */
public sealed interface AuditTrail extends ReadableTrail permits ScreeningHistory, SandboxTrail {
  void saveBefore(
      Stage stage,
      ProfileMemento memento); // IllegalStateException("ERR-HISTORY-APPEND-ONLY") on a second write

  void record(StageRecord record); // same rule, keyed by record.stage()
}
