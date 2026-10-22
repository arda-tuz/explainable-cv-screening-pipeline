package tr.edu.etu.singleton.ecsp.anonymization.rules;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import tr.edu.etu.singleton.ecsp.kernel.TokenType;

/** Pattern: Composite (Leaf) - PAT-15. Regex + optional pure validator; span = the whole match or one group. */
final class PatternRule implements AnonymizationRule {
  private final String id;
  private final Pattern pattern;
  private final TokenType type;
  private final int priority;
  private final Predicate<String> validator;
  private final int group;

  PatternRule(
      String id, Pattern pattern, TokenType type, int priority, Predicate<String> validator) {
    this(id, pattern, type, priority, validator, 0);
  }

  PatternRule(
      String id,
      Pattern pattern,
      TokenType type,
      int priority,
      Predicate<String> validator,
      int group) {
    this.id = Objects.requireNonNull(id);
    this.pattern = Objects.requireNonNull(pattern);
    this.type = Objects.requireNonNull(type);
    this.priority = priority;
    this.validator = Objects.requireNonNull(validator);
    this.group = group;
  }

  static PatternRule of(String id, Pattern pattern, TokenType type, int priority) {
    return new PatternRule(id, pattern, type, priority, Validators.ANY);
  }

  @Override
  public String id() {
    return id;
  }

  @Override
  public List<Span> detect(AnonymizationInput in) {
    List<Span> spans = new ArrayList<>();
    Matcher m = pattern.matcher(BudgetedText.of(in.normalizedText()));
    while (m.find()) {
      int s = m.start(group), e = m.end(group);
      if (s < 0 || e <= s || !validator.test(m.group(group))) continue;
      spans.add(new Span(s, e, type, priority, id));
    }
    return List.copyOf(spans);
  }
}
