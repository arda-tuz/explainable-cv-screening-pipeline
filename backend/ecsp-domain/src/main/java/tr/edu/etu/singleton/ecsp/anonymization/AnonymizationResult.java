package tr.edu.etu.singleton.ecsp.anonymization;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import tr.edu.etu.singleton.ecsp.profile.AnonymizedCv;

/**
 * Sanitizer output: the anonymized CV, the keyed receipt, the uncertainty codes (each becomes an 8a review detail,
 * 9.16), the redaction spans with their detector provenance (review evidence, 9.22.9) and the ids of the detectors
 * that ran, in the fixed order RULES, SEED, NER, GAZETTEER, PROPAGATION (an unavailable detector is absent).
 */
public record AnonymizationResult(
    AnonymizedCv cv,
    PiiFingerprints fingerprints,
    List<String> uncertainties,
    List<RedactionSpan> redactions,
    List<String> detectorsRun) {

  public static final String NAME_NOT_FOUND = "NAME_NOT_FOUND";
  public static final String NAME_LOW_CONFIDENCE = "NAME_LOW_CONFIDENCE";
  public static final String ANONYMIZER_ERROR = "ANONYMIZER_ERROR";
  public static final String DETECTOR_UNAVAILABLE = "DETECTOR_UNAVAILABLE";
  public static final String DETECTOR_DISAGREEMENT = "DETECTOR_DISAGREEMENT";
  public static final String OCR_ORIGIN = "OCR_ORIGIN";

  /** Canonical order of the codes in uncertainties (9.16). */
  public static final List<String> ORDER =
      List.of(
          NAME_NOT_FOUND,
          NAME_LOW_CONFIDENCE,
          ANONYMIZER_ERROR,
          DETECTOR_UNAVAILABLE,
          DETECTOR_DISAGREEMENT,
          OCR_ORIGIN);

  public static final Set<String> CODES = Set.copyOf(ORDER);

  /** Fixed reporting order of detectorsRun. */
  public static final List<String> DETECTOR_ORDER =
      List.of("RULES", "SEED", "NER", "GAZETTEER", "PROPAGATION");

  public AnonymizationResult {
    Objects.requireNonNull(cv);
    Objects.requireNonNull(fingerprints);
    uncertainties = List.copyOf(uncertainties);
    if (!CODES.containsAll(uncertainties)
        || Set.copyOf(uncertainties).size() != uncertainties.size())
      throw new IllegalArgumentException("ERR-ANON-UNCERTAINTY-CODE");
    redactions =
        List.copyOf(
            redactions.size() > RedactionSpan.MAX_SPANS
                ? redactions.subList(0, RedactionSpan.MAX_SPANS)
                : redactions);
    detectorsRun = List.copyOf(detectorsRun);
    if (!DETECTOR_ORDER.containsAll(detectorsRun))
      throw new IllegalArgumentException("ERR-ANON-PROVENANCE-ID");
  }

  @Override
  public String toString() {
    return "AnonymizationResult["
        + cv
        + ", "
        + fingerprints
        + ", uncertainties="
        + uncertainties
        + ", redactions="
        + redactions.size()
        + ", detectorsRun="
        + detectorsRun
        + "]";
  }
}
