package tr.edu.etu.singleton.ecsp.anonymization;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import tr.edu.etu.singleton.ecsp.anonymization.rules.Leaves;
import tr.edu.etu.singleton.ecsp.anonymization.rules.Lexicon;
import tr.edu.etu.singleton.ecsp.anonymization.rules.TextFold;
import tr.edu.etu.singleton.ecsp.kernel.TokenType;

/**
 * Pattern: Strategy (ConcreteStrategy) - PAT-03. Given names and surnames from the committed CC0 lists (9.14). Because
 * many English names are ordinary words (Rose, Grant, Hunter), it proposes a name only (a) as a run of 2..4 capitalized
 * words in the header zone, or (b) as a capitalized word directly next to a name another detector found; (c) elsewhere
 * it only corroborates a NER span whose words are all list names (the span then has non-NER support and is kept
 * whatever its NER score).
 * Runs after the NER detectors (it reads DetectionInput.prior()).
 */
public final class GazetteerDetector implements PiiDetector {

  public static final String ID = "GAZETTEER";
  static final int PRIORITY = 62;
  private static final Pattern CAPITALIZED = Pattern.compile("\\p{Lu}\\p{Ll}{1,30}|\\p{Lu}{2,30}");
  private static final Pattern WORD_GAP = Pattern.compile("[ \\t]{1,2}");

  private final Lexicon lexicon;

  public GazetteerDetector(Leaves leaves) {
    this.lexicon = Objects.requireNonNull(leaves).lexicon();
  }

  @Override
  public String id() {
    return ID;
  }

  @Override
  public DetectorReport detect(DetectionInput in) {
    String text = in.text();
    List<int[]> words = new ArrayList<>(); // capitalized words {start, end}
    Matcher m = CAPITALIZED.matcher(text);
    while (m.find())
      if (boundary(text, m.start(), m.end())) words.add(new int[] {m.start(), m.end()});
    List<DetectedSpan> out = new ArrayList<>();
    headerRuns(text, words, in.headerEnd(), in.prior(), out);
    adjacentToNames(text, words, in.prior(), out);
    corroborate(text, in.prior(), out);
    return DetectorReport.ran(ID, out);
  }

  /**
   * (a) runs of 2..4 capitalized words on one header-zone line, at least one a list name, none allowlisted, and not
   * inside a span a rule already typed as something else ("27 Sample Lane" is an [ADDRESS], not a person).
   */
  private void headerRuns(
      String text,
      List<int[]> words,
      int headerEnd,
      List<DetectedSpan> prior,
      List<DetectedSpan> out) {
    int i = 0;
    while (i < words.size() && words.get(i)[0] < headerEnd) {
      int j = i;
      while (j + 1 < words.size()
          && words.get(j + 1)[1] <= headerEnd
          && j + 1 - i < 4
          && WORD_GAP.matcher(text.substring(words.get(j)[1], words.get(j + 1)[0])).matches()) j++;
      int count = j - i + 1;
      boolean anyName = false, anyAllowlisted = false;
      for (int k = i; k <= j; k++) {
        String w = fold(text, words.get(k));
        anyName |= isName(w);
        anyAllowlisted |= lexicon.isAllowlisted(w);
      }
      if (count >= 2
          && anyName
          && !anyAllowlisted
          && !otherType(prior, words.get(i)[0], words.get(j)[1]))
        out.add(
            DetectedSpan.of(
                words.get(i)[0],
                words.get(j)[1],
                TokenType.PERSON,
                PRIORITY,
                "header-zone",
                ID,
                null));
      i = j + 1;
    }
  }

  /** (b) a capitalized list name directly before or after a PERSON/CANDIDATE span: the span is extended over it. */
  private void adjacentToNames(
      String text, List<int[]> words, List<DetectedSpan> prior, List<DetectedSpan> out) {
    for (DetectedSpan p : prior) {
      if (p.type() != TokenType.PERSON && p.type() != TokenType.CANDIDATE) continue;
      for (int[] w : words) {
        boolean before =
            w[1] <= p.start() && WORD_GAP.matcher(text.substring(w[1], p.start())).matches();
        boolean after =
            w[0] >= p.end() && WORD_GAP.matcher(text.substring(p.end(), w[0])).matches();
        if (!before && !after) continue;
        String f = fold(text, w);
        if (!isName(f) || lexicon.isAllowlisted(f)) continue;
        out.add(
            DetectedSpan.of(
                Math.min(w[0], p.start()),
                Math.max(w[1], p.end()),
                p.type(),
                p.priority(),
                "adjacent",
                ID,
                null));
      }
    }
  }

  /** (c) a NER span whose letter words are all list names gets a corroborating (non-statistical) provenance. */
  private void corroborate(String text, List<DetectedSpan> prior, List<DetectedSpan> out) {
    for (DetectedSpan p : prior) {
      if (!p.onlyStatistical()) continue;
      String[] ws = TextFold.fold(text.substring(p.start(), p.end())).split("[^\\p{L}]+");
      boolean all = ws.length > 0;
      for (String w : ws)
        if (!w.isEmpty() && !isName(w)) {
          all = false;
          break;
        }
      if (all)
        out.add(
            DetectedSpan.of(
                p.start(), p.end(), TokenType.PERSON, PRIORITY, "corroborate", ID, null));
    }
  }

  /** True if a prior span of a non-name type (ADDRESS, EMAIL, URL, ...) overlaps [s, e). */
  private static boolean otherType(List<DetectedSpan> prior, int s, int e) {
    for (DetectedSpan p : prior)
      if (p.start() < e
          && s < p.end()
          && p.type() != TokenType.PERSON
          && p.type() != TokenType.CANDIDATE
          && p.type() != TokenType.GENDERED_TERM) return true;
    return false;
  }

  private boolean isName(String folded) {
    return folded.length() >= 2 && (lexicon.isFirstName(folded) || lexicon.isSurname(folded));
  }

  private static String fold(String text, int[] w) {
    return TextFold.fold(text.substring(w[0], w[1]));
  }

  /** Whole words only (no letter or digit directly around; an apostrophe suffix after the word is fine). */
  private static boolean boundary(String text, int s, int e) {
    return (s == 0 || !Character.isLetterOrDigit(text.charAt(s - 1)))
        && (e == text.length() || !Character.isLetterOrDigit(text.charAt(e)));
  }
}
