package tr.edu.etu.singleton.ecsp.port;

import java.util.Objects;

/** Message = error code only (J-9). Thrown only by PriceTable.priceOf for an unpriced model (unreachable after startup, 10.5). */
public final class UnknownModelException extends RuntimeException {
  private final String errorCode;

  public UnknownModelException(String errorCode) {
    super(errorCode);
    this.errorCode = Objects.requireNonNull(errorCode);
  }

  public String errorCode() {
    return errorCode;
  }
}
