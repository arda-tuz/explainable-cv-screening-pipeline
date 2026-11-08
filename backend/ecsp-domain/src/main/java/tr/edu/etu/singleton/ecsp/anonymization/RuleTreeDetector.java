package tr.edu.etu.singleton.ecsp.anonymization;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import tr.edu.etu.singleton.ecsp.anonymization.rules.AnonymizationInput;
import tr.edu.etu.singleton.ecsp.anonymization.rules.AnonymizationRule;
import tr.edu.etu.singleton.ecsp.anonymization.rules.RuleBudgetExceededException;
import tr.edu.etu.singleton.ecsp.anonymization.rules.Span;
import tr.edu.etu.singleton.ecsp.kernel.TokenType;

/**
 * Pattern: Strategy (ConcreteStrategy) - PAT-03; Composite (Client) - PAT-15. The deterministic rule detectors: one
 * call on the root of the anonymizer tree (9.6). On a step-budget or stack failure the tree is re-run line by line; a
 * line that still fails becomes one [REDACTED] span and the status is DEGRADED (DEC-ANON-05).
 */
public final class RuleTreeDetector implements PiiDetector {

  public static final String ID = "RULES";
  static final int FALLBACK_PRIORITY = 1_000;
  static final String FALLBACK_RULE = "anonymizer-fallback";
  private final AnonymizationRule tree;

  public RuleTreeDetector(AnonymizationRule tree) {
    this.tree = Objects.requireNonNull(tree);
  }

  @Override
  public String id() {
    return ID;
  }

  @Override
  public DetectorReport detect(DetectionInput input) {
    AnonymizationInput in = input.ruleInput();
    try {
      return DetectorReport.ran(ID, convert(tree.detect(in)));
    } catch (RuleBudgetExceededException | StackOverflowError e) {
      List<Span> spans = new ArrayList<>();
      String[] lines = in.normalizedText().split("\n", -1);
      int offset = 0;
      for (int i = 0; i < lines.length; i++) {
        String line = lines[i];
        try {
          AnonymizationInput one = new AnonymizationInput(line, in.nameVariants());
          for (Span s : tree.detect(one)) spans.add(s.shifted(offset));
        } catch (RuleBudgetExceededException | StackOverflowError lineFailure) {
          if (!line.isEmpty())
            spans.add(
                new Span(
                    offset,
                    offset + line.length(),
                    TokenType.PROTECTED_FIELD,
                    FALLBACK_PRIORITY,
                    FALLBACK_RULE));
        }
        offset += line.length() + 1;
      }
      return DetectorReport.of(ID, DetectorStatus.DEGRADED, convert(spans));
    }
  }

  private static List<DetectedSpan> convert(List<Span> spans) {
    return spans.stream()
        .map(s -> DetectedSpan.of(s.start(), s.end(), s.type(), s.priority(), s.ruleId(), ID, null))
        .toList();
  }
}
