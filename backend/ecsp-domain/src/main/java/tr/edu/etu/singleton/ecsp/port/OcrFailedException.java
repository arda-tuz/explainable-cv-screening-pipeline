package tr.edu.etu.singleton.ecsp.port;

import java.util.Objects;

/** Pattern: Proxy (Subject failure vocabulary) - PAT-17: thrown by RealSubject and Proxy alike. Message = code only (J-9). */
public final class OcrFailedException extends RuntimeException {
  private final String errorCode; // ERR-OCR-TIMEOUT | ERR-OCR-FAILED | ERR-OCR-INTERRUPTED

  public OcrFailedException(String errorCode) {
    super(errorCode);
    this.errorCode = Objects.requireNonNull(errorCode);
  }

  public String errorCode() {
    return errorCode;
  }
}
