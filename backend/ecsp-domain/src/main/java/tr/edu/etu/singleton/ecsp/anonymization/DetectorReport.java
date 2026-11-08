package tr.edu.etu.singleton.ecsp.anonymization;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * Result of one PiiDetector call: the proposed spans and the status of every detector that took part, by id (one entry
 * for a leaf detector, all members for the ensemble and the propagation decorator). toString prints counts only.
 */
public record DetectorReport(
    String detectorId,
    DetectorStatus status,
    List<DetectedSpan> spans,
    Map<String, DetectorStatus> statuses) {

  public DetectorReport {
    Objects.requireNonNull(detectorId);
    Objects.requireNonNull(status);
    spans = List.copyOf(spans);
    statuses = Collections.unmodifiableMap(new TreeMap<>(statuses));
  }

  public static DetectorReport of(String id, DetectorStatus status, List<DetectedSpan> spans) {
    return new DetectorReport(id, status, spans, Map.of(id, status));
  }

  public static DetectorReport ran(String id, List<DetectedSpan> spans) {
    return of(id, DetectorStatus.RAN, spans);
  }

  /** The Null Object answer: no spans and the status UNAVAILABLE (never "nothing found"). */
  public static DetectorReport unavailable(String id) {
    return of(id, DetectorStatus.UNAVAILABLE, List.of());
  }

  @Override
  public String toString() {
    return "DetectorReport[" + detectorId + ", " + status + ", spans=" + spans.size() + "]";
  }
}
