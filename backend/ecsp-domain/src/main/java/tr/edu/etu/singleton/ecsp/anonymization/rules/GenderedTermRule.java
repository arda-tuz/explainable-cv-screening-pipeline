package tr.edu.etu.singleton.ecsp.anonymization.rules;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import tr.edu.etu.singleton.ecsp.kernel.TokenType;

/** Pattern: Composite (Leaf) - PAT-15. Table-driven gendered nouns and life events, matched on the folded text. */
final class GenderedTermRule implements AnonymizationRule {
  private final String id;
  private final Pattern pattern;
  private final int priority;

  GenderedTermRule(String id, Set<String> foldedKeys, int priority) {
    this.id = Objects.requireNonNull(id);
    this.priority = priority;
    String alternation =
        foldedKeys.stream()
            .sorted(Comparator.comparingInt(String::length).reversed().thenComparing(k -> k))
            .map(
                k ->
                    Arrays.stream(k.split(" "))
                        .map(Pattern::quote)
                        .collect(Collectors.joining("[ \\t]{1,3}")))
            .collect(Collectors.joining("|"));
    this.pattern = Pattern.compile(PiiPatterns.NB + "(?:" + alternation + ")" + PiiPatterns.NA);
  }

  @Override
  public String id() {
    return id;
  }

  @Override
  public List<Span> detect(AnonymizationInput in) {
    List<Span> spans = new ArrayList<>();
    Matcher m = pattern.matcher(BudgetedText.of(TextFold.fold(in.normalizedText())));
    while (m.find()) spans.add(new Span(m.start(), m.end(), TokenType.GENDERED_TERM, priority, id));
    return List.copyOf(spans);
  }
}
