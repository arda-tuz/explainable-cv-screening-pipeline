package tr.edu.etu.singleton.ecsp.anonymization.rules;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Matcher;
import tr.edu.etu.singleton.ecsp.kernel.TokenType;

/**
 * Pattern: Composite (Leaf) - PAT-15. English third-person pronouns (with an agreeing verb or a contraction).
 * An ALL CAPS "HE"/"HER" on a mixed-case line is an abbreviation, kept.
 */
final class PronounRule implements AnonymizationRule {
  static final int PRIORITY = 50;
  private final String id;

  PronounRule(String id) {
    this.id = Objects.requireNonNull(id);
  }

  @Override
  public String id() {
    return id;
  }

  @Override
  public List<Span> detect(AnonymizationInput in) {
    String text = in.normalizedText();
    List<Span> spans = new ArrayList<>();
    Matcher m = PiiPatterns.PRONOUN_EN.matcher(BudgetedText.of(text));
    while (m.find()) {
      String word = m.group().replaceAll("[^\\p{L}].*$", "");
      if (word.length() > 1
          && word.equals(word.toUpperCase(Locale.ROOT))
          && !lineIsUpperCase(text, m.start())) continue;
      spans.add(new Span(m.start(), m.end(), TokenType.GENDERED_TERM, PRIORITY, id));
    }
    return List.copyOf(spans);
  }

  private static boolean lineIsUpperCase(String text, int at) {
    int s = text.lastIndexOf('\n', at - 1) + 1, e = text.indexOf('\n', at);
    String line = text.substring(s, e < 0 ? text.length() : e);
    return line.equals(line.toUpperCase(Locale.ROOT));
  }
}
