package tr.edu.etu.singleton.ecsp.anonymization.rules;

import java.util.Objects;
import tr.edu.etu.singleton.ecsp.kernel.TokenType;

/** One detected span. Offsets are into AnonymizationInput.normalizedText(); end exclusive. */
public record Span(int start, int end, TokenType type, int priority, String ruleId) {
  public Span {
    if (start < 0 || end <= start) throw new IllegalArgumentException("0 <= start < end");
    Objects.requireNonNull(type);
    Objects.requireNonNull(ruleId);
  }

  public int length() {
    return end - start;
  }

  public Span shifted(int offset) {
    return new Span(start + offset, end + offset, type, priority, ruleId);
  }
}
