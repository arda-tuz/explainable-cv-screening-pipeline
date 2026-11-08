package tr.edu.etu.singleton.ecsp.anonymization;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import tr.edu.etu.singleton.ecsp.anonymization.rules.Leaves;
import tr.edu.etu.singleton.ecsp.anonymization.rules.Lexicon;
import tr.edu.etu.singleton.ecsp.anonymization.rules.TextFold;

/**
 * Pattern: Strategy (Context) - PAT-03; Composite (Composite, flat detector set) - PAT-15. Runs every configured
 * detector in order (each sees the spans of the ones before it), discards NER-only spans below the caller's
 * per-threshold and NER "names" made only of allowlisted words, and unions the rest with provenance (SpanUnion). A
 * detector that throws is reported UNAVAILABLE (fail closed). Knows no concrete detector class.
 */
final class PiiDetectorEnsemble implements PiiDetector {

  static final String ID = "ENSEMBLE";

  private final List<PiiDetector> detectors;
  private final Lexicon lexicon;

  PiiDetectorEnsemble(List<? extends PiiDetector> detectors, Leaves leaves) {
    this.detectors = List.copyOf(detectors);
    this.lexicon = Objects.requireNonNull(leaves).lexicon();
    Set<String> ids = new TreeSet<>();
    for (PiiDetector d : this.detectors)
      if (!ids.add(d.id())) throw new IllegalArgumentException("duplicate detector id " + d.id());
  }

  @Override
  public String id() {
    return ID;
  }

  @Override
  public DetectorReport detect(DetectionInput input) {
    List<DetectedSpan> all = new ArrayList<>();
    Map<String, DetectorStatus> statuses = new TreeMap<>();
    for (PiiDetector d : detectors) {
      DetectorReport r;
      try {
        r = d.detect(input.withPrior(all));
      } catch (
          RuntimeException e) { // a broken detector never fails the stage, never passes silently
        r = DetectorReport.unavailable(d.id());
      }
      statuses.putAll(r.statuses());
      for (DetectedSpan s : r.spans())
        if (!(s.onlyStatistical()
            && allowlistedOnly(lexicon, input.text().substring(s.start(), s.end())))) all.add(s);
    }
    List<DetectedSpan> accepted = new ArrayList<>();
    for (DetectedSpan m : SpanUnion.merge(all))
      if (!m.onlyStatistical() || m.nerScore() >= input.perThreshold())
        accepted.add(m); // corroborated or confident
    DetectorStatus status =
        statuses.values().stream().allMatch(s -> s == DetectorStatus.RAN)
            ? DetectorStatus.RAN
            : DetectorStatus.DEGRADED;
    return new DetectorReport(ID, status, accepted, statuses);
  }

  /**
   * Accepted spans that only the NER model proposed, with no rule, seed, gazetteer or propagation support, while the
   * NER model ran: redacted, but DETECTOR_DISAGREEMENT forces review (9.22.6).
   */
  static List<DetectedSpan> disputed(
      List<DetectedSpan> accepted, Map<String, DetectorStatus> statuses) {
    if (statuses.get("NER") != DetectorStatus.RAN) return List.of();
    return accepted.stream().filter(DetectedSpan::onlyStatistical).toList();
  }

  /** A NER "name" made only of skill, technology, institution, role or heading words is noise (also used by the gate). */
  static boolean allowlistedOnly(Lexicon lexicon, String text) {
    String phrase = TextFold.fold(text).strip().replaceAll("[ \\t\\n]+", " ");
    if (lexicon.isAllowlisted(phrase)) return true; // "spring boot", "machine learning"
    boolean any = false;
    for (String w : phrase.split("[^\\p{L}]+")) {
      if (w.isEmpty()) continue;
      any = true;
      if (!lexicon.isAllowlisted(w)) return false;
    }
    return any;
  }
}
