package tr.edu.etu.singleton.ecsp.anonymization;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tr.edu.etu.singleton.ecsp.anonymization.rules.DictionarySource;
import tr.edu.etu.singleton.ecsp.anonymization.rules.Leaves;
import tr.edu.etu.singleton.ecsp.anonymization.rules.NameProfile;
import tr.edu.etu.singleton.ecsp.kernel.TokenType;
import tr.edu.etu.singleton.ecsp.profile.DocumentHints;

/** Demonstrates PAT-03 Strategy (detector set), the Null Object idiom and PAT-08 Decorator (propagation). */
@Tag("locale-sensitive")
class PiiDetectorEnsembleTest {

  private static final Leaves LEAVES = Leaves.standard(new EmptyDictionarySource());

  @Test
  void runsDetectorsInOrderAndHoldsNoConcreteDetectorField() {
    List<String> calls = new ArrayList<>();
    PiiDetector first = new FakeDetector("RULES", calls, List.of());
    PiiDetector second = new FakeDetector("SEED", calls, List.of());

    new PiiDetectorEnsemble(List.of(first, second), LEAVES).detect(input("no names here"));

    assertThat(calls).containsExactly("RULES", "SEED");
    for (Field f : PiiDetectorEnsemble.class.getDeclaredFields()) {
      assertThat(f.getType().getSimpleName())
          .isNotIn(
              "RuleTreeDetector",
              "SeedHarvester",
              "GazetteerDetector",
              "UnavailableDetector",
              "PropagatingPiiDetector");
    }
  }

  @Test
  void unavailableDetectorAddsNoSpanAndDegradesTheReport() {
    String text = "Mary Carter wrote this";
    DetectedSpan name = DetectedSpan.of(0, 11, TokenType.PERSON, 80, "per", "NER", 0.99);
    PiiDetector working = new FakeDetector("NER", new ArrayList<>(), List.of(name));

    DetectorReport withModel =
        new PiiDetectorEnsemble(List.of(working), LEAVES).detect(input(text));
    DetectorReport withoutModel =
        new PiiDetectorEnsemble(List.of(new UnavailableDetector("NER")), LEAVES)
            .detect(input(text));

    assertThat(withModel.spans()).hasSize(1);
    assertThat(withoutModel.spans()).isEmpty();
    assertThat(withoutModel.status()).isEqualTo(DetectorStatus.DEGRADED);
    assertThat(withoutModel.statuses().get("NER")).isEqualTo(DetectorStatus.UNAVAILABLE);
  }

  @Test
  void detectorThatThrowsIsReportedUnavailable() {
    PiiDetector broken =
        new PiiDetector() {
          @Override
          public String id() {
            return "NER";
          }

          @Override
          public DetectorReport detect(DetectionInput input) {
            throw new IllegalStateException("model crashed");
          }
        };

    DetectorReport report = new PiiDetectorEnsemble(List.of(broken), LEAVES).detect(input("text"));

    assertThat(report.status()).isEqualTo(DetectorStatus.DEGRADED);
    assertThat(report.statuses().get("NER")).isEqualTo(DetectorStatus.UNAVAILABLE);
  }

  @Test
  void overlappingSpansBecomeOneSpanWithBothProvenances() {
    DetectedSpan fromRules = DetectedSpan.of(0, 11, TokenType.PERSON, 80, "known", "RULES", null);
    DetectedSpan fromModel = DetectedSpan.of(5, 11, TokenType.PERSON, 80, "per", "NER", 0.9);
    PiiDetector rules = new FakeDetector("RULES", new ArrayList<>(), List.of(fromRules));
    PiiDetector ner = new FakeDetector("NER", new ArrayList<>(), List.of(fromModel));

    DetectorReport report =
        new PiiDetectorEnsemble(List.of(rules, ner), LEAVES)
            .detect(input("Mary Carter wrote this"));

    assertThat(report.spans()).hasSize(1);
    DetectedSpan merged = report.spans().get(0);
    assertThat(merged.start()).isZero();
    assertThat(merged.end()).isEqualTo(11);
    assertThat(merged.provenance())
        .extracting(DetectorProvenance::detector)
        .containsExactlyInAnyOrder("RULES", "NER");
  }

  @Test
  void propagationFindsTheOtherSpellingsAndKeepsTheWrappedSpans() {
    String text =
        "Mary Carter signed it. Ask MARY CARTER first; the list says Carter, Mary and M. Carter."
            + " Carter's work";
    DetectedSpan once = DetectedSpan.of(0, 11, TokenType.PERSON, 80, "per", "RULES", null);
    PiiDetector finder = new FakeDetector("RULES", new ArrayList<>(), List.of(once));

    DetectorReport report = new PropagatingPiiDetector(finder, LEAVES).detect(input(text));

    List<String> found =
        report.spans().stream().map(s -> text.substring(s.start(), s.end())).toList();
    assertThat(found).contains("Mary Carter", "MARY CARTER", "Carter, Mary", "M. Carter");
    // the possessive stays outside the span
    assertThat(found).contains("Carter").doesNotContain("Carter's");
    assertThat(report.spans()).anyMatch(s -> s.covers(once.start(), once.end()));
    assertThat(report.statuses().get(PropagatingPiiDetector.ID)).isEqualTo(DetectorStatus.RAN);
  }

  @Test
  void nameAboveTheEmailStaysAPersonSpan() {
    String text = "Mary Carter\nmary.carter@example.com\nBackend developer";
    DetectedSpan name = DetectedSpan.of(0, 11, TokenType.PERSON, 80, "per", "RULES", null);
    DetectedSpan email = DetectedSpan.of(12, 35, TokenType.EMAIL, 90, "email", "RULES", null);
    PiiDetector finder = new FakeDetector("RULES", new ArrayList<>(), List.of(name, email));

    DetectorReport report = new PropagatingPiiDetector(finder, LEAVES).detect(input(text));

    assertThat(report.spans())
        .anyMatch(s -> s.type() == TokenType.PERSON && s.start() == 0 && s.end() == 11);
    assertThat(report.spans())
        .anyMatch(s -> s.type() == TokenType.EMAIL && s.start() == 12 && s.end() == 35);
  }

  private static DetectionInput input(String text) {
    return DetectionInput.of(text, NameProfile.none(List.of()), 0, DocumentHints.none(), 0.5);
  }

  /** Hand-written detector: records the call and answers with fixed spans. */
  private record FakeDetector(String id, List<String> calls, List<DetectedSpan> spans)
      implements PiiDetector {
    @Override
    public DetectorReport detect(DetectionInput input) {
      calls.add(id);
      return DetectorReport.ran(id, spans);
    }
  }

  private static final class EmptyDictionarySource implements DictionarySource {
    @Override
    public List<String> lines(String resourceName) {
      return List.of();
    }
  }
}
