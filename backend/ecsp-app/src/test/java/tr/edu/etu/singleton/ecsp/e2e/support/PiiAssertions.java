package tr.edu.etu.singleton.ecsp.e2e.support;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The leak matcher of SC-2 (18.10.3, 18.11.2): fold, token, digits and photo matching, with the Levenshtein tolerance
 * of OCR-origin text when {@code maxEdits > 0}. Not pattern code.
 */
public final class PiiAssertions {
  private static final Pattern NOT_LETTER_OR_DIGIT = Pattern.compile("[^\\p{L}\\p{N}]");
  private static final Pattern COMBINING = Pattern.compile("\\p{M}");
  private static final Pattern NOT_DIGIT = Pattern.compile("[^0-9]");
  private static final Pattern LONG_BASE64 = Pattern.compile("[A-Za-z0-9+/=]{1025,}");
  private static final int CONTEXT = 40;
  private static final Pattern IMAGE_BLOCK = Pattern.compile("\"type\"\\s*:\\s*\"image\"");
  private static final Pattern LETTER_OR_DIGIT = Pattern.compile("[\\p{L}\\p{N}]");

  private PiiAssertions() {}

  /** Fails with every FAIL-class hit in {@code text}, each named by channel, CV and kind with masked context. */
  public static void assertNoLeak(String channel, String text, List<Canary> canaries) {
    List<Hit> fail =
        leaks(text, canaries, 0).stream().filter(h -> h.canary().failOnLeak()).toList();
    if (fail.isEmpty()) return;
    StringBuilder b =
        new StringBuilder("PII leak in channel " + channel + ": " + fail.size() + " hit(s)");
    for (Hit h : fail)
      b.append("\n  ")
          .append(h.canary().cvId())
          .append(' ')
          .append(h.canary().kind())
          .append(" ...")
          .append(h.maskedContext())
          .append("...");
    throw new AssertionError(b.toString());
  }

  /**
   * Every canary found in {@code text}. {@code maxEdits} = 0 is exact matching; above 0 a FOLD value of 7..9 folded
   * characters may differ by up to 1 edit and one of 10 or more by up to 2 (never more than {@code maxEdits}).
   */
  public static List<Hit> leaks(String text, List<Canary> canaries, int maxEdits) {
    List<Hit> hits = new ArrayList<>();
    if (text == null || text.isEmpty()) return hits;
    String folded = fold(text);
    String digits = NOT_DIGIT.matcher(text).replaceAll("");
    for (Canary c : canaries) {
      Hit h =
          switch (c.match()) {
            case FOLD -> foldHit(c, folded, maxEdits);
            case TOKEN -> tokenHit(c, text);
            case DIGITS -> plainHit(c, digits, c.value());
            case PHOTO -> photoHit(c, text);
          };
      if (h != null) hits.add(h);
    }
    return hits;
  }

  /** NFKD, combining marks dropped, lower case ({@code Locale.ROOT}), every non-letter non-digit deleted. */
  public static String fold(String s) {
    String n = Normalizer.normalize(s, Normalizer.Form.NFKD);
    n = COMBINING.matcher(n).replaceAll("").toLowerCase(Locale.ROOT);
    return NOT_LETTER_OR_DIGIT.matcher(n).replaceAll("");
  }

  private static Hit foldHit(Canary c, String folded, int maxEdits) {
    String v = fold(c.value());
    if (v.isEmpty()) return null;
    int idx = folded.indexOf(v);
    if (idx >= 0) return new Hit(c, 0, mask(folded, idx, idx + v.length()));
    int allowed = v.length() >= 10 ? 2 : v.length() >= 7 ? 1 : 0;
    allowed = Math.min(allowed, maxEdits);
    if (allowed == 0) return null;
    int[] best = approximate(folded, v, allowed);
    return best == null ? null : new Hit(c, best[0], mask(folded, best[1], best[2]));
  }

  private static Hit tokenHit(Canary c, String text) {
    // a gendered title is written capitalized; case-insensitive, "Ms" would hit the unit of "42 ms"
    // (18.10.3, CR #210)
    int flags =
        c.kind() == Canary.Kind.TITLE_GENDER ? 0 : Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
    Pattern p =
        Pattern.compile(
            "(?<![\\p{L}\\p{N}])" + Pattern.quote(c.value()) + "(?![\\p{L}\\p{N}])", flags);
    Matcher m = p.matcher(text);
    return m.find() ? new Hit(c, 0, mask(text, m.start(), m.end())) : null;
  }

  private static Hit plainHit(Canary c, String haystack, String value) {
    int idx = haystack.indexOf(value);
    return idx < 0 ? null : new Hit(c, 0, mask(haystack, idx, idx + value.length()));
  }

  private static Hit photoHit(Canary c, String text) {
    int idx = IMAGE_BLOCK.matcher(text).find() ? 0 : -1;
    if (idx < 0) idx = text.indexOf("iVBORw0KGgo");
    if (idx < 0) idx = text.indexOf("/9j/");
    if (idx >= 0) return new Hit(c, 0, "image data");
    Matcher m = LONG_BASE64.matcher(text);
    return m.find() ? new Hit(c, 0, "base64 run of " + (m.end() - m.start()) + " chars") : null;
  }

  /**
   * Sellers' approximate substring search: {edits, start, end} of the best match of {@code pattern} in {@code text}
   * with at most {@code k} edits, or null.
   */
  private static int[] approximate(String text, String pattern, int k) {
    int m = pattern.length();
    int[] prev = new int[m + 1];
    int[] cur = new int[m + 1];
    int[] startPrev = new int[m + 1];
    int[] startCur = new int[m + 1];
    for (int i = 0; i <= m; i++) prev[i] = i;
    int[] best = null;
    for (int j = 1; j <= text.length(); j++) {
      cur[0] = 0;
      startCur[0] = j;
      for (int i = 1; i <= m; i++) {
        int cost = pattern.charAt(i - 1) == text.charAt(j - 1) ? 0 : 1;
        int sub = prev[i - 1] + cost, del = prev[i] + 1, ins = cur[i - 1] + 1;
        if (sub <= del && sub <= ins) {
          cur[i] = sub;
          startCur[i] = i == 1 ? j - 1 : startPrev[i - 1];
        } else if (del <= ins) {
          cur[i] = del;
          startCur[i] = startPrev[i];
        } else {
          cur[i] = ins;
          startCur[i] = startCur[i - 1];
        }
      }
      if (cur[m] <= k && (best == null || cur[m] < best[0]))
        best = new int[] {cur[m], startCur[m], j};
      int[] t = prev;
      prev = cur;
      cur = t;
      t = startPrev;
      startPrev = startCur;
      startCur = t;
    }
    return best;
  }

  private static String mask(String haystack, int start, int end) {
    int from = Math.max(0, start - CONTEXT / 2),
        to = Math.min(haystack.length(), end + CONTEXT / 2);
    String before = LETTER_OR_DIGIT.matcher(haystack.substring(from, start)).replaceAll("x");
    String after = LETTER_OR_DIGIT.matcher(haystack.substring(end, to)).replaceAll("x");
    return before + "***" + after; // shape only: no character of any planted value
  }
}
