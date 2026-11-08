package tr.edu.etu.singleton.ecsp.history;

import tr.edu.etu.singleton.ecsp.kernel.Invariants;
import tr.edu.etu.singleton.ecsp.kernel.RunId;
import tr.edu.etu.singleton.ecsp.kernel.Stage;

/** Who wrote the entries (snapshot before `stage` and record of `stage`) that a run references (run_entry). */
public record EntryOrigin(Stage stage, RunId writerRunId, int writerRunNumber, boolean inherited) {
  public EntryOrigin {
    Invariants.notNull(stage, "EntryOrigin.stage");
    Invariants.notNull(writerRunId, "EntryOrigin.writerRunId");
    Invariants.atLeast(writerRunNumber, 1, "EntryOrigin.writerRunNumber");
  }
}
