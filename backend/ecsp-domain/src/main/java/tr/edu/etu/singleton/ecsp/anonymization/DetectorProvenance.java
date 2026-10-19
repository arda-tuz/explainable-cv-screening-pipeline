package tr.edu.etu.singleton.ecsp.anonymization;

import java.util.Set;
import java.util.regex.Pattern;

/**
 * One detector that proposed (part of) a span: its id (RULES, SEED, NER, GAZETTEER, PROPAGATION) and, for
 * the statistical NER detectors only, the score 0..1 (null for deterministic detectors). Never holds text: it is
 * persisted with the redaction spans and shown to the reviewer (DetectorChip, 16).
 */
public record DetectorProvenance(String detector, Double score /* nullable */) {

  public static final Pattern ID = Pattern.compile("[A-Z][A-Z0-9_]{0,31}");

  /** The six detector ids of the ensemble (16 PiiDetectorId). */
  public static final Set<String> DETECTORS =
      Set.of("RULES", "SEED", "NER", "GAZETTEER", "PROPAGATION");

  public DetectorProvenance {
    if (detector == null || !DETECTORS.contains(detector))
      throw new IllegalArgumentException("ERR-ANON-PROVENANCE-ID");
    if (score != null && !(score >= 0.0 && score <= 1.0))
      throw new IllegalArgumentException("ERR-ANON-PROVENANCE-SCORE");
    if ((score != null) != detector.startsWith("NER_"))
      throw new IllegalArgumentException("ERR-ANON-PROVENANCE-SCORE");
  }

  /** Statistical evidence (a NER model) as opposed to a deterministic detector. */
  public boolean statistical() {
    return score != null;
  }
}
