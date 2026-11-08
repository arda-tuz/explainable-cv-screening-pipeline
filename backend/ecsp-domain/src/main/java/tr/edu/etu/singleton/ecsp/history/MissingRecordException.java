package tr.edu.etu.singleton.ecsp.history;

import java.util.Objects;
import tr.edu.etu.singleton.ecsp.kernel.Stage;

/** Absent or undecodable stage record (DEC-MEM-04). */
public final class MissingRecordException extends RuntimeException {
  public static final String MISSING = "ERR-RECORD-MISSING";
  public static final String CORRUPT = "ERR-RECORD-CORRUPT";

  private final Stage stage;
  private final String errorCode;

  public MissingRecordException(Stage stage) {
    this(stage, MISSING);
  }

  private MissingRecordException(Stage stage, String errorCode) {
    super(errorCode);
    this.stage = Objects.requireNonNull(stage);
    this.errorCode = errorCode;
  }

  public static MissingRecordException corrupt(Stage stage) {
    return new MissingRecordException(stage, CORRUPT);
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
