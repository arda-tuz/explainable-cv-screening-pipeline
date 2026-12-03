package tr.edu.etu.singleton.ecsp.anonymization;

import java.util.List;

/** Pattern: Sanitized Channel (Gatekeeper verdict at the source) - PAT-21 */
public sealed interface Inspection {

  /** PASS / NEEDS_REVIEW / BLOCK (9.22.8). */
  GateOutcome outcome();

  /**
   * Nothing open in the text. `notRun` holds the ids of the gate detectors that could not run in this inspection: the
   * text is clean as far as the gate could see, but a PASS needs every detector, so the outcome is then NEEDS_REVIEW
   * (never a silent PASS, 9.22.8).
   */
  record Clean(List<String> notRun) implements Inspection {
    public Clean {
      notRun = List.copyOf(notRun);
    }

    public Clean() {
      this(List.of());
    }

    @Override
    public GateOutcome outcome() {
      return notRun.isEmpty() ? GateOutcome.PASS : GateOutcome.NEEDS_REVIEW;
    }
  }

  record Quarantined(List<PiiFinding> findings) implements Inspection {
    public Quarantined {
      findings = List.copyOf(findings);
      if (findings.isEmpty())
        throw new IllegalArgumentException("a quarantine has at least one finding");
    }

    /** A known value survived redaction: a receipt digest was found again (detail KNOWN_VALUE_SURVIVED). */
    public boolean blocks() {
      return findings.stream().anyMatch(f -> f.ruleId().equals(GuardScanner.RECEIPT_RULE));
    }

    @Override
    public GateOutcome outcome() {
      return blocks() ? GateOutcome.BLOCK : GateOutcome.NEEDS_REVIEW;
    }
  }
}
