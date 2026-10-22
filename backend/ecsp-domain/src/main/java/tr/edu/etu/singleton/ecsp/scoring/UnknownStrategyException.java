package tr.edu.etu.singleton.ecsp.scoring;

import java.util.List;
import java.util.Objects;

/** UC-03 2a: unknown strategy name; the API answers 422 ERR-UNKNOWN-STRATEGY listing validNames. */
public final class UnknownStrategyException extends RuntimeException {
  public static final String CODE = "ERR-UNKNOWN-STRATEGY";
  private final String requestedName;
  private final List<String> validNames;

  public UnknownStrategyException(String requestedName, List<String> validNames) {
    super(CODE); // message = code only (J-9, J-14)
    this.requestedName = Objects.requireNonNull(requestedName);
    this.validNames = List.copyOf(validNames);
  }

  public String requestedName() {
    return requestedName;
  }

  public List<String> validNames() {
    return validNames;
  }
}
