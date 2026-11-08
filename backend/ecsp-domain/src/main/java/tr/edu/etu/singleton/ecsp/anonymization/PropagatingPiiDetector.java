package tr.edu.etu.singleton.ecsp.anonymization;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import tr.edu.etu.singleton.ecsp.anonymization.rules.Leaves;
import tr.edu.etu.singleton.ecsp.anonymization.rules.Lexicon;
import tr.edu.etu.singleton.ecsp.anonymization.rules.NameTokenGate;

/**
 * Pattern: Decorator (ConcreteDecorator) - PAT-08. Detector PROPAGATION: wraps a PiiDetector (in production the
 * PiiDetectorEnsemble over the detector set) and adds known-value propagation to a fixed point: every accepted value
 * is expanded to its variants and the whole text is re-scanned until no new span appears ("found once" becomes
 * "removed everywhere"). Same interface, same input; never removes a span of the wrapped detector. More than
 * MAX_ROUNDS rounds or KnownValues.MAX_VALUES values -> status DEGRADED.
 */
public final class PropagatingPiiDetector implements PiiDetector {

  public static final String ID = "PROPAGATION";
  static final int MAX_ROUNDS = 4;

  private final PiiDetector inner;
  private final Lexicon lexicon;
  private final NameTokenGate gate;

  public PropagatingPiiDetector(PiiDetector inner, Leaves leaves) {
    this.inner = Objects.requireNonNull(inner);
    this.lexicon = Objects.requireNonNull(leaves).lexicon();
    this.gate = new NameTokenGate(lexicon);
  }

  /** The production form (3.5.2): the decorator around the ensemble of the given detectors, in this order. */
  public PropagatingPiiDetector(List<? extends PiiDetector> detectors, Leaves leaves) {
    this(new PiiDetectorEnsemble(detectors, leaves), leaves);
  }

  @Override
  public String id() {
    return ID;
  }

  @Override
  public DetectorReport detect(DetectionInput input) {
    DetectorReport base = inner.detect(input);
    List<DetectedSpan> spans = base.spans();
    DetectorStatus own = DetectorStatus.DEGRADED; // until a round finds nothing new
    for (int round = 1; round <= MAX_ROUNDS; round++) {
      KnownValues known = KnownValues.from(input.text(), spans, input.candidate(), lexicon);
      List<DetectedSpan> fresh = new ArrayList<>();
      for (DetectedSpan s : known.occurrences(input.text(), gate))
        if (!covered(spans, s)) fresh.add(s);
      if (fresh.isEmpty()) {
        own = known.truncated() ? DetectorStatus.DEGRADED : DetectorStatus.RAN;
        break;
      }
      List<DetectedSpan> all = new ArrayList<>(spans);
      all.addAll(fresh);
      spans = SpanUnion.merge(all);
    }
    Map<String, DetectorStatus> statuses = new TreeMap<>(base.statuses());
    statuses.put(ID, own);
    DetectorStatus status =
        base.status() == DetectorStatus.RAN && own == DetectorStatus.RAN
            ? DetectorStatus.RAN
            : DetectorStatus.DEGRADED;
    return new DetectorReport(ID, status, spans, statuses);
  }

  private static boolean covered(List<DetectedSpan> spans, DetectedSpan s) {
    for (DetectedSpan c : spans) if (c.covers(s.start(), s.end())) return true;
    return false;
  }
}
