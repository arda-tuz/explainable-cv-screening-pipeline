package tr.edu.etu.singleton.ecsp.port;

/**
 * insertReceived lost the race on uq_application_source: a concurrent upload of the same file to the same posting committed
 * first (DEC-DB-16). ApplicationImporter answers the part with ERR-UPLOAD-DUPLICATE (13.6). Message = code (J-9).
 */
public final class DuplicateDocumentException extends RuntimeException {
  public static final String CODE = "ERR-UPLOAD-DUPLICATE";

  public DuplicateDocumentException() {
    super(CODE);
  }

  public String errorCode() {
    return CODE;
  }
}
