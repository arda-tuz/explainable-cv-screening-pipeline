package tr.edu.etu.singleton.ecsp.history;

import java.util.List;
import tr.edu.etu.singleton.ecsp.kernel.Stage;

/** Pattern: Audited Step (ReadableTrail) - PAT-09; Memento (Caretaker, read side) - PAT-04. Read side for explanation and replay; never inspects snapshot contents. */
public interface ReadableTrail {
  /** Own snapshot labelled `stage`; MissingSnapshotException (ERR-SNAPSHOT-MISSING / ERR-MEMENTO-CORRUPT). */
  ProfileMemento snapshotBefore(Stage stage);

  /** Record of `stage`; MissingRecordException (ERR-RECORD-MISSING / ERR-RECORD-CORRUPT). Never called with COMPLETED. */
  StageRecord recordOf(Stage stage);

  /** All snapshots in stage order (TR-3). */
  List<ProfileMemento> snapshots();

  /** All records in stage order (TR-3). */
  List<StageRecord> records();
}
