package tr.edu.etu.singleton.ecsp.anonymization.rules;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import tr.edu.etu.singleton.ecsp.kernel.TokenType;

/**
 * Pattern: Composite (Leaf) - PAT-15. Inside a references zone (from a references heading to the next known
 * heading) the leading run of 2..4 name-shaped words of every line, with an optional title, becomes [PERSON].
 */
final class ReferenceLineRule implements AnonymizationRule {
  static final int PRIORITY = 64;
  private static final Pattern HEADING_TRIM =
      Pattern.compile("^[ \\t\\u2022\\u00B7*#0-9.)-]{0,8}|[ \\t]*:?[ \\t]*$");
  private static final Pattern LEAD =
      Pattern.compile("^[ \\t\\u2022\\u25CF\\u25AA\\u25E6\\u00B7*0-9.)-]{0,8}");
  private static final Pattern TITLE =
      Pattern.compile(
          "^(?:Prof\\.[ \\t]*Dr\\.|Assoc\\.[ \\t]*Prof\\.|Asst\\.[ \\t]*Prof\\."
              + "|Prof\\.|Professor|Dr\\.|Mrs\\.?|Mr\\.?|Ms\\.?|Miss|Mx\\.?)[ \\t]+");

  private final String id;
  private final Lexicon lexicon;

  ReferenceLineRule(String id, Lexicon lexicon) {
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
    List<Span> spans = new ArrayList<>();
    boolean inZone = false;
    int offset = 0;
    for (String line : text.split("\n", -1)) {
      String key = Lexicon.entryKey(HEADING_TRIM.matcher(line).replaceAll(""));
      if (lexicon.isReferenceHeading(key)) inZone = true;
      else if (lexicon.isSectionHeading(key)) inZone = false;
      else if (inZone && !line.isBlank()) personAtLineStart(line, offset, spans);
      offset += line.length() + 1;
    }
    return List.copyOf(spans);
  }

  private void personAtLineStart(String line, int offset, List<Span> spans) {
    Matcher lead = LEAD.matcher(line);
    int start = lead.find() ? lead.end() : 0;
    Matcher title = TITLE.matcher(line.substring(start));
    int nameStart = start + (title.find() ? title.end() : 0);
    List<TextWords.Word> words = TextWords.words(line.substring(nameStart));
    int run = 0, end = -1;
    for (int i = 0; i < words.size() && run < 4; i++) {
      TextWords.Word w = words.get(i);
      if (i > 0 && !TextWords.adjacent(line.substring(nameStart), words.get(i - 1), w, 2)) break;
      if (!TextWords.isNameShaped(w.core())) break;
      String f = w.foldedCore();
      if (lexicon.isRoleWord(f) || lexicon.isOrgWord(f) || lexicon.isSectionHeading(f)) break;
      run++;
      end = nameStart + w.coreEnd();
      if (w.coreEnd() != w.end()) break; // a suffix ends the name
    }
    if (run >= 2) spans.add(new Span(offset + start, offset + end, TokenType.PERSON, PRIORITY, id));
  }
}
