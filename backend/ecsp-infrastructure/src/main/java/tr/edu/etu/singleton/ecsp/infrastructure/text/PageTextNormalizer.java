package tr.edu.etu.singleton.ecsp.infrastructure.text;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import tr.edu.etu.singleton.ecsp.profile.PageText;

/**
 * Stage-1 page normalization (DEC-EXT-04). Applied to every page AFTER the page chain (the gate sees raw text).
 * The stored AnonymizedCv text is normalized again by anonymization.rules.TextNormalizer (9.5.1), which is the
 * fixed point PiiFinding offsets index.
 */
final class PageTextNormalizer {

  static final int MAX_LINE_CHARS = 2_000; // anonymizer line cap (DEC-ANON-06)
  // prefer a space between 1,000 and 2,000; else cut hard
  private static final int MIN_WRAP_POSITION = 1_000;

  private PageTextNormalizer() {}

  static PageText normalize(PageText page) {
    String text = normalize(page.text());
    return text.equals(page.text())
        ? page
        : new PageText(page.pageNumber(), text, page.method(), page.ocrConfidence());
  }

  static String normalize(String raw) {
    if (raw.isEmpty()) return raw;
    // ligatures (U+FB01), decomposed accented letters, NBSP -> space
    String nfkc = Normalizer.normalize(raw, Normalizer.Form.NFKC);
    StringBuilder out = new StringBuilder(nfkc.length());
    for (int i = 0; i < nfkc.length(); ) {
      int cp = nfkc.codePointAt(i);
      i += Character.charCount(cp);
      if (cp == '\r') { // CRLF and lone CR -> LF
        if (i < nfkc.length() && nfkc.charAt(i) == '\n') i++;
        out.append('\n');
      } else if (cp == '\n'
          || cp == '\f'
          || cp == 0x0B
          || cp == 0x85
          || cp == 0x2028
          || cp == 0x2029) {
        out.append('\n');
      } else if (cp == '\t') {
        out.append(' ');
      } else if (!isInvisible(cp) && Character.getType(cp) != Character.CONTROL) {
        out.appendCodePoint(cp);
      }
    }
    return tidyLines(out.toString());
  }

  /** Format characters that render as nothing and can split names or hide instructions. */
  static boolean isInvisible(int cp) {
    return cp == 0x00AD
        || cp == 0x061C
        || cp == 0x180E
        || cp == 0xFEFF
        || (cp >= 0x200B && cp <= 0x200F) // ZWSP, ZWNJ, ZWJ, LRM, RLM
        || (cp >= 0x202A && cp <= 0x202E) // bidi embeddings and overrides
        || (cp >= 0x2060 && cp <= 0x2064) // word joiner, invisible operators
        || (cp >= 0x2066 && cp <= 0x2069) // bidi isolates
        || (cp >= 0xE0000 && cp <= 0xE007F); // Unicode tag characters ("ASCII smuggling")
  }

  /** Trailing spaces removed, at most one blank line in a row, no leading/trailing blank lines, long lines wrapped. */
  private static String tidyLines(String s) {
    StringBuilder out = new StringBuilder(s.length());
    boolean pendingBlank = false;
    for (String line : s.split("\n", -1)) {
      String l = line.stripTrailing();
      if (l.isBlank()) {
        pendingBlank = out.length() > 0;
        continue;
      }
      if (pendingBlank) {
        out.append('\n');
        pendingBlank = false;
      }
      for (String part : wrap(l)) out.append(part).append('\n');
    }
    int end = out.length();
    while (end > 0 && out.charAt(end - 1) == '\n') end--;
    return out.substring(0, end);
  }

  private static List<String> wrap(String line) {
    List<String> parts = new ArrayList<>(1);
    String rest = line;
    while (rest.length() > MAX_LINE_CHARS) {
      int cut = rest.lastIndexOf(' ', MAX_LINE_CHARS);
      if (cut < MIN_WRAP_POSITION) cut = MAX_LINE_CHARS;
      if (Character.isHighSurrogate(rest.charAt(cut - 1))) cut--; // never split a surrogate pair
      parts.add(rest.substring(0, cut).stripTrailing());
      rest = rest.substring(cut).stripLeading();
    }
    parts.add(rest);
    return parts;
  }
}
