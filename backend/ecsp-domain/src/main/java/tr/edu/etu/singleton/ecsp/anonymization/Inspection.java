package tr.edu.etu.singleton.ecsp.anonymization;

import java.util.List;

/** Pattern: Sanitized Channel (Gatekeeper verdict at the source) - PAT-21 */
public sealed interface Inspection {

  /** PASS / NEEDS_REVIEW / BLOCK (9.22.8). */
  GateOutcome outcome();

  record Clean() implements Inspection {
    @Override
    public GateOutcome outcome() {
      return GateOutcome.PASS;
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
