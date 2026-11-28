package tr.edu.etu.singleton.ecsp.port;

/** A row changed since this transaction read it (optimistic lock, DEC-DB-10). HTTP 409 (section 15). Message = code (J-9). */
public final class ConcurrentUpdateException extends RuntimeException {
  public static final String CODE = "ERR-CONCURRENT-UPDATE";

  public ConcurrentUpdateException() {
    super(CODE);
  }

  public String errorCode() {
    return CODE;
  }
}
