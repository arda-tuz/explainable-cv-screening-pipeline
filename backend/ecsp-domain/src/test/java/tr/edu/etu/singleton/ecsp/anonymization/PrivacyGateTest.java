package tr.edu.etu.singleton.ecsp.anonymization;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.EnumMap;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import tr.edu.etu.singleton.ecsp.anonymization.rules.DictionarySource;
import tr.edu.etu.singleton.ecsp.anonymization.rules.Leaves;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;
import tr.edu.etu.singleton.ecsp.kernel.ExtractionMethod;
import tr.edu.etu.singleton.ecsp.kernel.Fingerprinter;
import tr.edu.etu.singleton.ecsp.kernel.SectionType;
import tr.edu.etu.singleton.ecsp.kernel.TokenType;
import tr.edu.etu.singleton.ecsp.profile.AnonymizedCv;

/** Demonstrates PAT-21 Sanitized Channel: the three outcomes of the gate. */
class PrivacyGateTest {

  private static final Leaves LEAVES =
      Leaves.standard(
          new DictionarySource() {
            @Override
            public List<String> lines(String resourceName) {
              return List.of();
            }
          });
  private static final Fingerprinter FINGERPRINTER =
      new Fingerprinter("test-only-key-test-only-key-test-only");
  private static final PrivacyScope SCOPE =
      new PrivacyScope(
          new ApplicationId(1),
          new PiiFingerprints(Set.of(FINGERPRINTER.hmacHex("mary carter"))),
          Clearance.none());

  @Test
  void receiptNameInStoredTextIsBlocked() {
    PrivacyGate gate = PrivacyGate.standard(LEAVES, FINGERPRINTER, List.of(), 0.3);

    Inspection result = gate.inspect(SCOPE, cv("Worked with Mary Carter on the billing service."));

    assertThat(result).isInstanceOf(Inspection.Quarantined.class);
    assertThat(((Inspection.Quarantined) result).blocks()).isTrue();
    assertThat(result.outcome()).isEqualTo(GateOutcome.BLOCK);
  }

  @Test
  void lowConfidenceNerHitAboveTheGateThresholdNeedsReview() {
    String text = "Built the billing service with Zed Quill last year.";
    PrivacyGate gate =
        PrivacyGate.standard(LEAVES, FINGERPRINTER, List.of(ner(text, "Zed Quill", 0.35)), 0.3);

    Inspection result = gate.inspect(SCOPE, cv(text));

    assertThat(result.outcome()).isEqualTo(GateOutcome.NEEDS_REVIEW);
    PiiFinding finding = ((Inspection.Quarantined) result).findings().get(0);
    assertThat(finding.ruleId()).isEqualTo("ner-residual");
    assertThat(finding.detectors()).extracting(DetectorProvenance::detector).containsExactly("NER");
  }

  @Test
  void cleanTextPasses() {
    PrivacyGate gate = PrivacyGate.standard(LEAVES, FINGERPRINTER, List.of(), 0.3);

    Inspection result = gate.inspect(SCOPE, cv("Built the billing service last year."));

    assertThat(result).isInstanceOf(Inspection.Clean.class);
    assertThat(result.outcome()).isEqualTo(GateOutcome.PASS);
  }

  @Test
  void nerThatCouldNotRunIsNeverASilentPass() {
    PrivacyGate gate =
        PrivacyGate.standard(LEAVES, FINGERPRINTER, List.of(new UnavailableDetector("NER")), 0.3);

    Inspection result = gate.inspect(SCOPE, cv("Built the billing service last year."));

    assertThat(result).isInstanceOf(Inspection.Clean.class);
    assertThat(((Inspection.Clean) result).notRun()).containsExactly("NER");
    assertThat(result.outcome()).isEqualTo(GateOutcome.NEEDS_REVIEW);
  }

  private static AnonymizedCv cv(String text) {
    return new AnonymizedCv(
        text,
        new EnumMap<>(SectionType.class),
        ExtractionMethod.OFFICE_TEXT,
        null,
        new EnumMap<>(TokenType.class),
        0);
  }

  /** Hand-written NER: one hit on the given words at the given score. */
  private static PiiDetector ner(String text, String words, double score) {
    int start = text.indexOf(words);
    DetectedSpan span =
        DetectedSpan.of(start, start + words.length(), TokenType.PERSON, 80, "per", "NER", score);
    return new PiiDetector() {
      @Override
      public String id() {
        return "NER";
      }

      @Override
      public DetectorReport detect(DetectionInput input) {
        return DetectorReport.ran("NER", List.of(span));
      }
    };
  }
}
