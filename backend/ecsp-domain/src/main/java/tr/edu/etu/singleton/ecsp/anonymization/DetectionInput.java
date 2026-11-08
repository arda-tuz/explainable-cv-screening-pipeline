package tr.edu.etu.singleton.ecsp.anonymization;

import java.util.List;
import java.util.Objects;
import tr.edu.etu.singleton.ecsp.anonymization.rules.AnonymizationInput;
import tr.edu.etu.singleton.ecsp.anonymization.rules.NameProfile;
import tr.edu.etu.singleton.ecsp.anonymization.rules.NameVariants;
import tr.edu.etu.singleton.ecsp.profile.DocumentHints;

/**
 * Pattern: Strategy (request shared by every strategy) - PAT-03. Everything a detector may read for one text: the
 * normalized text (9.5.1), the candidate's name profile, the end of the header zone (9.22.2),
 * the document hints (seeds only, 9.22.3), the NER acceptance threshold of the caller (per-threshold in stage 2) and
 * the spans of the detectors that ran before (prior; read only by the gazetteer). Memory only.
 */
public record DetectionInput(
    String text,
    NameProfile candidate,
    int headerEnd,
    DocumentHints hints,
    double perThreshold,
    List<DetectedSpan> prior) {

  public DetectionInput {
    Objects.requireNonNull(text);
    Objects.requireNonNull(candidate);
    Objects.requireNonNull(hints);
    prior = List.copyOf(prior);
    if (headerEnd < 0 || headerEnd > text.length())
      throw new IllegalArgumentException("0 <= headerEnd <= length");
    if (!(perThreshold >= 0.0 && perThreshold <= 1.0))
      throw new IllegalArgumentException("0 <= perThreshold <= 1");
  }

  public static DetectionInput of(
      String text, NameProfile candidate, int headerEnd, DocumentHints hints, double perThreshold) {
    return new DetectionInput(text, candidate, headerEnd, hints, perThreshold, List.of());
  }

  /** The request of the rule Composite (PAT-15): same text, the candidate's name variants (9.10.2). */
  public AnonymizationInput ruleInput() {
    return new AnonymizationInput(text, NameVariants.of(candidate));
  }

  public DetectionInput withPrior(List<DetectedSpan> spans) {
    return new DetectionInput(text, candidate, headerEnd, hints, perThreshold, spans);
  }

  @Override
  public String toString() {
    return "DetectionInput[chars="
        + text.length()
        + ", headerEnd="
        + headerEnd
        + ", prior="
        + prior.size()
        + "]";
  }
}
