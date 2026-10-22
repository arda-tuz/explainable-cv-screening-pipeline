package tr.edu.etu.singleton.ecsp.anonymization.rules;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import tr.edu.etu.singleton.ecsp.kernel.TokenType;

/**
 * Pattern: Composite (Leaf) - PAT-15. Whole-line redaction: the label AND its value become one token, because a
 * label alone can leak (a "Military service" line reveals gender and age). The pattern is MULTILINE and never consumes the final '\n'.
 */
final class ProtectedFieldLineRule implements AnonymizationRule {
  private final String id;
  private final Pattern linePattern;
  private final TokenType type;
  private final int priority;

  ProtectedFieldLineRule(String id, Pattern linePattern, TokenType type, int priority) {
    this.id = Objects.requireNonNull(id);
    this.linePattern = Objects.requireNonNull(linePattern);
    this.type = Objects.requireNonNull(type);
    this.priority = priority;
  }

  @Override
  public String id() {
    return id;
  }

  @Override
  public List<Span> detect(AnonymizationInput in) {
    List<Span> spans = new ArrayList<>();
    Matcher m = linePattern.matcher(BudgetedText.of(in.normalizedText()));
    while (m.find()) {
      int s = m.start(), e = m.end();
      while (e > s && in.normalizedText().charAt(e - 1) == '\n') e--;
      if (e > s && !in.normalizedText().substring(s, e).isBlank())
        spans.add(new Span(s, e, type, priority, id));
    }
    return List.copyOf(spans);
  }
}
