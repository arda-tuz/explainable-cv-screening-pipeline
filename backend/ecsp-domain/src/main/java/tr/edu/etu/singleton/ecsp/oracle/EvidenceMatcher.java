package tr.edu.etu.singleton.ecsp.oracle;

import java.util.Optional;
import tr.edu.etu.singleton.ecsp.port.PromptRenderer;

/** Pattern: Verified Oracle (Evidence index) - PAT-20. Immutable index over exactly the text that was sent (DEC-STG-05). */
public final class EvidenceMatcher {

  public enum Kind {
    EXACT,
    FUZZY
  }

  /** start/end: UTF-16 offsets into text(); editDistance 0 for EXACT. */
  public record Match(Kind kind, int editDistance, int start, int end) {}

  public static final int MIN_KEY_CHARS = 10;
  public static final int MIN_FUZZY_KEY_CHARS = 15;
  public static final int MAX_FUZZY_KEY_CHARS = 300;
  public static final double MAX_EDIT_RATIO = 0.10;

  private final String text;
  private final TextKey doc;

  private EvidenceMatcher(String text) {
    this.text = text;
    this.doc = TextKey.of(text);
  }

  /** The haystack is PromptRenderer.neutralize(anonymizedText): byte-identical to the cv_text the model received. */
  public static EvidenceMatcher over(String anonymizedText) {
    return new EvidenceMatcher(PromptRenderer.neutralize(anonymizedText));
  }

  public String text() {
    return text;
  }

  public Optional<Match> find(String quote) {
    if (quote == null) return Optional.empty();
    String q = TextKey.of(quote).key();
    if (q.length() < MIN_KEY_CHARS) return Optional.empty();
    int at = doc.key().indexOf(q);
    if (at >= 0)
      return Optional.of(
          new Match(Kind.EXACT, 0, doc.originalStart(at), doc.originalEnd(at + q.length())));
    if (q.length() < MIN_FUZZY_KEY_CHARS || q.length() > MAX_FUZZY_KEY_CHARS)
      return Optional.empty();
    int[] best = approximate(doc.key(), q, (int) Math.floor(MAX_EDIT_RATIO * q.length()));
    return best == null
        ? Optional.empty()
        : Optional.of(
            new Match(Kind.FUZZY, best[0], doc.originalStart(best[1]), doc.originalEnd(best[2])));
  }

  /** The matched region of the haystack, stripped: verbatim CV text (DEC-STG-09). */
  public String excerpt(Match m) {
    return text.substring(m.start(), m.end()).strip();
  }

  /** Sellers' algorithm: cheapest alignment of pat against ANY substring of text. Returns {distance, startIdx, endIdxExclusive} or null. */
  static int[] approximate(String text, String pat, int maxEdits) {
    int n = text.length(), m = pat.length();
    int[] prev = new int[m + 1],
        cur = new int[m + 1],
        prevStart = new int[m + 1],
        curStart = new int[m + 1];
    for (int i = 0; i <= m; i++) prev[i] = i;
    int bestD = Integer.MAX_VALUE, bestS = -1, bestE = -1;
    for (int j = 1; j <= n; j++) {
      cur[0] = 0;
      curStart[0] = j; // an alignment may start at any text position
      char tc = text.charAt(j - 1);
      for (int i = 1; i <= m; i++) {
        int v = prev[i - 1] + (pat.charAt(i - 1) == tc ? 0 : 1), s = prevStart[i - 1];
        if (prev[i] + 1 < v) {
          v = prev[i] + 1;
          s = prevStart[i];
        } // text char not in pattern
        if (cur[i - 1] + 1 < v) {
          v = cur[i - 1] + 1;
          s = curStart[i - 1];
        } // pattern char missing in text
        cur[i] = v;
        curStart[i] = s;
      }
      if (cur[m] < bestD) {
        bestD = cur[m];
        bestS = curStart[m];
        bestE = j;
      }
      int[] t = prev;
      prev = cur;
      cur = t;
      t = prevStart;
      prevStart = curStart;
      curStart = t;
    }
    return bestD <= maxEdits && bestE > bestS ? new int[] {bestD, bestS, bestE} : null;
  }

  @Override
  public String toString() {
    return "EvidenceMatcher[" + text.length() + " chars]";
  } // J-12
}
