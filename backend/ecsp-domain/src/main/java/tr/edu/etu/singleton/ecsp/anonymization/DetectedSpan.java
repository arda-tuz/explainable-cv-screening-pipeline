package tr.edu.etu.singleton.ecsp.anonymization;

import java.util.List;
import java.util.Objects;
import tr.edu.etu.singleton.ecsp.anonymization.rules.Span;
import tr.edu.etu.singleton.ecsp.kernel.TokenType;

/**
 * A span proposed by one or more detectors: offsets into DetectionInput.text() (end exclusive), the token category,
 * the redaction priority (9.12), the rule id of its strongest proposal and the provenance of every detector that
 * proposed (part of) it. Memory only; never holds text.
 */
public record DetectedSpan(
    int start,
    int end,
    TokenType type,
    int priority,
    String ruleId,
    List<DetectorProvenance> provenance) {

  public DetectedSpan {
    if (start < 0 || end <= start) throw new IllegalArgumentException("0 <= start < end");
    Objects.requireNonNull(type);
    Objects.requireNonNull(ruleId);
    provenance = List.copyOf(provenance);
    if (provenance.isEmpty())
      throw new IllegalArgumentException("a span has at least one provenance");
  }

  public static DetectedSpan of(
      int start,
      int end,
      TokenType type,
      int priority,
      String ruleId,
      String detector,
      Double score) {
    return new DetectedSpan(
        start, end, type, priority, ruleId, List.of(new DetectorProvenance(detector, score)));
  }

  public boolean covers(int s, int e) {
    return start <= s && e <= end;
  }

  /** Highest NER score of the span, 0.0 if no NER detector proposed it. */
  public double nerScore() {
    return provenance.stream()
        .filter(DetectorProvenance::statistical)
        .mapToDouble(DetectorProvenance::score)
        .max()
        .orElse(0.0);
  }

  /** Only the NER model proposed it (no rule, seed, gazetteer or propagation support). */
  public boolean onlyStatistical() {
    return provenance.stream().allMatch(DetectorProvenance::statistical);
  }

  /** The redaction unit of 9.12. */
  public Span toSpan() {
    return new Span(start, end, type, priority, ruleId);
  }
}
