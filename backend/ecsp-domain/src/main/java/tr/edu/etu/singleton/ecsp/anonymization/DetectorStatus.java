package tr.edu.etu.singleton.ecsp.anonymization;

/** RAN: the detector ran completely. DEGRADED: it ran with a fallback (rule budget, propagation cap). UNAVAILABLE: it did not run. */
public enum DetectorStatus {
  RAN,
  DEGRADED,
  UNAVAILABLE
}
