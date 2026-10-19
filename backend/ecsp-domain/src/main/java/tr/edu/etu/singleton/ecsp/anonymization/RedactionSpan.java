package tr.edu.etu.singleton.ecsp.anonymization;

import java.util.List;
import java.util.Objects;
import tr.edu.etu.singleton.ecsp.kernel.TokenType;

/**
 * One placeholder of AnonymizedCv.text ([start, end) are the offsets of e.g. "[CANDIDATE]") and every detector that
 * proposed the span it replaced (the union, never only the winning one). Review evidence of DEC-ANON-ENSEMBLE step 5:
 * persisted next to the CV (application.redactions_json) and returned as ApplicationView.redactions. No text.
 * An empty detector list marks a reviewer redaction (extra term, 9.17.1).
 */
public record RedactionSpan(
    int start, int end, TokenType type, List<DetectorProvenance> detectors) {

  public static final int MAX_SPANS = 2_000;

  public RedactionSpan {
    if (start < 0 || end <= start) throw new IllegalArgumentException("ERR-ANON-REDACTION-OFFSETS");
    Objects.requireNonNull(type);
    detectors = List.copyOf(detectors);
  }
}
