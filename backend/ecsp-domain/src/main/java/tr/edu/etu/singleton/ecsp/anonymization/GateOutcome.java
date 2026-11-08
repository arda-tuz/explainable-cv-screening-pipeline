package tr.edu.etu.singleton.ecsp.anonymization;

/**
 * Pattern: Sanitized Channel (Gatekeeper verdict) - PAT-21. The three outcomes of the PrivacyGate re-scan (9.22.8):
 * PASS = Clean; BLOCK = Quarantined with a known value that survived redaction (receipt hit); NEEDS_REVIEW = any other
 * quarantine. BLOCK and NEEDS_REVIEW both keep the application away from every LLM until a reviewer decides.
 */
public enum GateOutcome {
  PASS,
  NEEDS_REVIEW,
  BLOCK
}
