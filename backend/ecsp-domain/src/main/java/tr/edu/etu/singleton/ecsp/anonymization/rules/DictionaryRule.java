package tr.edu.etu.singleton.ecsp.anonymization.rules;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import tr.edu.etu.singleton.ecsp.kernel.TokenType;

/**
 * Pattern: Composite (Leaf) - PAT-15. Third-party names from the vendored CC0 lists: "FirstName Capitalized"
 * (optionally "FirstName FirstName Surname"). A dictionary hit alone never redacts a single token.
 */
final class DictionaryRule implements AnonymizationRule {
  static final int PRIORITY = 62;
  private static final Set<String> TITLE_WORDS = Set.of("esq", "phd", "msc", "bsc", "mba");

  private final String id;
  private final Lexicon lexicon;

  DictionaryRule(String id, Lexicon lexicon) {
    this.id = Objects.requireNonNull(id);
    this.lexicon = Objects.requireNonNull(lexicon);
  }

  @Override
  public String id() {
    return id;
  }

  @Override
  public List<Span> detect(AnonymizationInput in) {
    String text = in.normalizedText();
    List<TextWords.Word> w = TextWords.words(text);
    List<Span> spans = new ArrayList<>();
    for (int i = 0; i + 1 < w.size(); i++) {
      TextWords.Word a = w.get(i), b = w.get(i + 1);
      if (!TextWords.adjacent(text, a, b, 2)
          || !TextWords.isNameShaped(a.core())
          || !TextWords.isNameShaped(b.core())) continue;
      String f1 = a.foldedCore(), f2 = b.foldedCore();
      if (!lexicon.isFirstName(f1) || !acceptableSecond(f2)) continue;
      if (lexicon.isAllowlisted(f1 + " " + f2)) continue; // "Morgan Stanley", "Goldman Sachs"
      boolean weakFirst = lexicon.isAmbiguous(f1) || lexicon.isTech(f1) || f1.length() <= 2;
      int end = b.coreEnd();
      TextWords.Word after =
          i + 2 < w.size() && TextWords.adjacent(text, b, w.get(i + 2), 2) ? w.get(i + 2) : null;
      if (after != null
          && TextWords.isNameShaped(after.core())
          && lexicon.isFirstName(f2)
          && lexicon.isSurname(after.foldedCore())
          && acceptableSecond(after.foldedCore())) {
        end = after.coreEnd(); // First Middle Last
        after =
            i + 3 < w.size() && TextWords.adjacent(text, w.get(i + 2), w.get(i + 3), 2)
                ? w.get(i + 3)
                : null;
      } else if (weakFirst && !lexicon.isSurname(f2)) {
        continue; // "Mark Down", "Julia Programming"
      }
      if (after != null && lexicon.isOrgWord(after.foldedCore()))
        continue; // "Johns Hopkins University"
      if (Lexicon.isUsCity(f1 + " " + f2) && Lexicon.stateCodeAt(text, end))
        continue; // "San Antonio, TX" is a city; "Grace Hopper, TX" stays a name
      spans.add(new Span(a.start(), end, TokenType.PERSON, PRIORITY, id));
    }
    return List.copyOf(spans);
  }

  private boolean acceptableSecond(String f) {
    return !lexicon.isRoleWord(f)
        && !lexicon.isOrgWord(f)
        && !lexicon.isSectionHeading(f)
        && !TITLE_WORDS.contains(f);
  }
}
