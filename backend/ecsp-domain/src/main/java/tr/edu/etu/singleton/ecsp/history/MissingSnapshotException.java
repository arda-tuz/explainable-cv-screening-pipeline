package tr.edu.etu.singleton.ecsp.history;

import java.util.Objects;
import tr.edu.etu.singleton.ecsp.kernel.Stage;

/** Absent or undecodable snapshot (DEC-MEM-04). Message = error code only (J-9, J-14); never a chained cause. */
public final class MissingSnapshotException extends RuntimeException {
  public static final String MISSING = "ERR-SNAPSHOT-MISSING";
  public static final String CORRUPT = "ERR-MEMENTO-CORRUPT";

  private final Stage stage;
  private final String errorCode;

  public MissingSnapshotException(Stage stage) {
    this(stage, MISSING);
  }

  private MissingSnapshotException(Stage stage, String errorCode) {
    super(errorCode);
    this.stage = Objects.requireNonNull(stage);
    this.errorCode = errorCode;
  }

  /** Used by StoredTrail (section 14) when MementoStateJson rejects the stored document (5.10 JS-9). */
  public static MissingSnapshotException corrupt(Stage stage) {
    return new MissingSnapshotException(stage, CORRUPT);
  }

  public Stage stage() {
    return stage;
  }

  public String errorCode() {
    return errorCode;
  }

  public boolean isCorrupt() {
    return CORRUPT.equals(errorCode);
  }
}
