package tr.edu.etu.singleton.ecsp.anonymization.rules;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import tr.edu.etu.singleton.ecsp.kernel.TokenType;

/**
 * Pattern: Composite (Leaf) - PAT-15. Every occurrence of the candidate's name variants (from
 * AnonymizationInput.nameVariants(), never from a field: 4.19 rule 6) on the folded text, a possessive kept after the
 * token ("Smith's" -> "[CANDIDATE]'s"); single tokens are ambiguity-gated; name-derived handles become [URL].
 */
final class CandidateNameRule implements AnonymizationRule {
  static final int PRIORITY = 75;
  static final int HANDLE_PRIORITY = 74;
  private static final String SEP = "(?:[ \\t]{1,3}|[ \\t]{0,3}\\n[ \\t]{0,3})";
  private static final String TIGHT = "[ \\t]{0,3}";

  private final String id;
  private final NameTokenGate gate;

  CandidateNameRule(String id, Lexicon lexicon) {
    this.id = Objects.requireNonNull(id);
    this.gate = new NameTokenGate(lexicon);
  }

  @Override
  public String id() {
    return id;
  }

  @Override
  public List<Span> detect(AnonymizationInput in) {
    if (in.nameVariants().isEmpty()) return List.of();
    String text = in.normalizedText();
    String folded = TextFold.fold(text);
    Set<String> singles = new HashSet<>();
    for (String v : in.nameVariants()) if (!v.contains(" ")) singles.add(v);
    List<Span> spans = new ArrayList<>();
    for (String variant : in.nameVariants()) {
      boolean single = !variant.contains(" ");
      Matcher m =
          Pattern.compile("(?<![\\p{L}\\p{N}_])" + body(variant) + "(?![\\p{L}\\p{N}_])")
              .matcher(BudgetedText.of(folded));
      while (m.find()) {
        if (single && !acceptSingle(text, m.start(), m.end(), variant, singles)) continue;
        spans.add(new Span(m.start(), m.end(), TokenType.CANDIDATE, PRIORITY, id));
      }
    }
    for (String handle : NameVariants.handles(in.nameVariants())) {
      Matcher m =
          Pattern.compile(
                  "(?<![a-z0-9])" + Pattern.quote(handle) + "(?:\\.[a-z]{2,24}){0,2}(?![a-z0-9])")
              .matcher(BudgetedText.of(folded));
      while (m.find()) spans.add(new Span(m.start(), m.end(), TokenType.URL, HANDLE_PRIORITY, id));
    }
    return List.copyOf(spans);
  }

  /** Variant syntax of NameVariants -> regex over the folded text. */
  static String body(String variant) {
    String[] parts = variant.split(" ");
    StringBuilder re = new StringBuilder();
    for (int i = 0; i < parts.length; i++) {
      String p = parts[i];
      boolean comma = p.endsWith(","), initial = p.length() == 2 && p.endsWith(".");
      if (comma) re.append(Pattern.quote(p.substring(0, p.length() - 1))).append("[ \\t]{0,3},");
      else if (initial) re.append(Pattern.quote(p.substring(0, 1))).append("\\.?");
      else re.append(Pattern.quote(p));
      if (i < parts.length - 1) re.append(comma || initial ? TIGHT : SEP);
    }
    return re.toString();
  }

  /** Ambiguity gates for a single-token match (NameTokenGate, 9.10.3); phrase variants are never gated. */
  private boolean acceptSingle(String text, int s, int e, String token, Set<String> singles) {
    return gate.accept(text, s, e, token, singles);
  }
}
