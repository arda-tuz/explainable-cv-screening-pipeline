package tr.edu.etu.singleton.ecsp.anonymization;

/**
 * Pattern: Strategy (ConcreteStrategy, Null Object idiom) - PAT-03. Stands in for a detector that cannot run (NER
 * disabled, ONNX natives missing, model file missing or checksum mismatch). It finds nothing and SAYS so: its report
 * is UNAVAILABLE, which forces NEEDS_REVIEW with DETECTOR_UNAVAILABLE (9.22.10); a missing detector can never look
 * like "no personal data".
 */
public final class UnavailableDetector implements PiiDetector {

  private final String detectorId;

  public UnavailableDetector(String detectorId) {
    if (detectorId == null || !DetectorProvenance.ID.matcher(detectorId).matches())
      throw new IllegalArgumentException("ERR-ANON-PROVENANCE-ID");
    this.detectorId = detectorId;
  }

  @Override
  public String id() {
    return detectorId;
  }

  @Override
  public DetectorReport detect(DetectionInput input) {
    return DetectorReport.unavailable(detectorId);
  }
}
