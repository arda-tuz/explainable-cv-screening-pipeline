package tr.edu.etu.singleton.ecsp.oracle;

import java.text.Normalizer;
import java.util.Arrays;

/** Pattern: Verified Oracle (Evidence index) - PAT-20. Canonical matching key of a text plus a map back to original offsets. */
public final class TextKey {

  private final String key;
  private final int[]
      start; // start[i] = offset (UTF-16) in the original text of the code point that produced key
  // char i
  private final int[] end; // end[i]   = exclusive end offset of that code point

  private TextKey(String key, int[] start, int[] end) {
    this.key = key;
    this.start = start;
    this.end = end;
  }

  public String key() {
    return key;
  }

  public int length() {
    return key.length();
  }

  public int originalStart(int keyIndex) {
    return start[keyIndex];
  }

  public int originalEnd(int keyIndexExclusive) {
    return end[keyIndexExclusive - 1];
  }

  public static TextKey of(String s) {
    Builder b = new Builder(s.length());
    int i = 0;
    while (i < s.length()) {
      final int from = i;
      final int cp = s.codePointAt(i);
      i += Character.charCount(cp);
      int type = Character.getType(cp);
      if (type == Character.FORMAT) continue; // K-1
      if (type == Character.DASH_PUNCTUATION || cp == 0x2212) {
        int j = skipBlanks(s, i);
        if (j < s.length() && isLineBreak(s.charAt(j)) && b.endsWithLetter()) {
          int k = skipWhitespace(s, j);
          if (k < s.length() && Character.isLowerCase(s.codePointAt(k))) {
            i = k;
            continue;
          } // K-2
        }
        b.space(from, i); // K-3
        continue;
      }
      if (Character.isWhitespace(cp) || Character.isSpaceChar(cp) || isBulletLike(cp)) {
        b.space(from, i);
        continue;
      } // K-4
      if (isQuoteLike(cp, type)) continue; // K-5
      String decomposed = Normalizer.normalize(Character.toString(cp), Normalizer.Form.NFKD); // K-6
      for (int d = 0; d < decomposed.length(); ) {
        int c = decomposed.codePointAt(d);
        d += Character.charCount(c);
        int t = Character.getType(c);
        if (t == Character.NON_SPACING_MARK
            || t == Character.COMBINING_SPACING_MARK
            || t == Character.ENCLOSING_MARK) continue;
        c = Character.toLowerCase(c);
        if (Character.isWhitespace(c) || Character.isSpaceChar(c)) b.space(from, i);
        else b.codePoint(c, from, i);
      }
    }
    return b.build();
  }

  private static int skipBlanks(String s, int i) {
    while (i < s.length() && (s.charAt(i) == ' ' || s.charAt(i) == '\t' || s.charAt(i) == ' ')) i++;
    return i;
  }

  private static int skipWhitespace(String s, int i) {
    while (i < s.length()
        && (Character.isWhitespace(s.charAt(i)) || Character.isSpaceChar(s.charAt(i)))) i++;
    return i;
  }

  private static boolean isLineBreak(char c) {
    return c == '\n' || c == '\r' || c == ' ' || c == ' ';
  }

  private static boolean isBulletLike(int cp) {
    return cp == 0x2022
        || cp == 0x00B7
        || cp == 0x2023
        || cp == 0x2043
        || cp == 0x2219
        || cp == '*'
        || cp == 0x25CF
        || cp == 0x25AA
        || cp == 0x25A0
        || cp == 0x25E6
        || cp == 0x25CB
        || cp == 0x25BA
        || cp == 0x2713
        || cp == 0x27A2
        || cp == 0xF0B7;
  }

  private static boolean isQuoteLike(int cp, int type) {
    return cp == '\''
        || cp == '"'
        || cp == '`'
        || cp == 0x00B4
        || cp == 0x201A
        || cp == 0x201E
        || type == Character.INITIAL_QUOTE_PUNCTUATION
        || type == Character.FINAL_QUOTE_PUNCTUATION;
  }

  /** Growable key + offset arrays (NFKD may expand a code point to many characters). */
  private static final class Builder {
    private final StringBuilder key;
    private int[] start;
    private int[] end;

    Builder(int capacity) {
      key = new StringBuilder(capacity);
      start = new int[Math.max(16, capacity)];
      end = new int[start.length];
    }

    boolean endsWithLetter() {
      return key.length() > 0 && Character.isLetter(key.charAt(key.length() - 1));
    }

    void space(int from, int to) {
      if (key.length() == 0 || key.charAt(key.length() - 1) == ' ')
        return; // collapse runs, no leading space
      add(' ', from, to);
    }

    void codePoint(int c, int from, int to) {
      for (char ch : Character.toChars(c)) add(ch, from, to);
    }

    private void add(char ch, int from, int to) {
      int n = key.length();
      if (n == start.length) {
        start = Arrays.copyOf(start, n * 2);
        end = Arrays.copyOf(end, n * 2);
      }
      key.append(ch);
      start[n] = from;
      end[n] = to;
    }

    TextKey build() {
      int n = key.length();
      if (n > 0 && key.charAt(n - 1) == ' ') n--; // no trailing space
      return new TextKey(key.substring(0, n), Arrays.copyOf(start, n), Arrays.copyOf(end, n));
    }
  }

  @Override
  public String toString() {
    return "TextKey[" + key.length() + " chars]";
  } // J-12
}
