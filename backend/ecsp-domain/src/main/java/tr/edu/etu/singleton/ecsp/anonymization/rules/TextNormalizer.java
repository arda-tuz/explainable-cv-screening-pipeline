package tr.edu.etu.singleton.ecsp.anonymization.rules;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * The one text normalization of stage 2 and of the PII detector. Idempotent: normalize(normalize(x)) equals
 * normalize(x), so the anonymizer output is a fixed point and detector offsets index the stored text.
 */
public final class TextNormalizer {

  public static final int MAX_LINE_CHARS = 2_000;

  private static final Pattern INVISIBLE =
      Pattern.compile("[\\u200B\\u200C\\u200D\\u2060\\uFEFF\\u00AD]");
  private static final Pattern SPACES =
      Pattern.compile("[\\u00A0\\u2007\\u202F\\u2000-\\u200A\\u205F\\u3000]");
  private static final Pattern DASHES = Pattern.compile("[\\u2010-\\u2015\\u2212]");
  private static final Pattern BREAKS =
      Pattern.compile("\\r\\n|[\\r\\u2028\\u2029\\u000B\\f\\x85]");
  private static final Pattern CONTROLS = Pattern.compile("[\\p{Cc}&&[^\\n\\t]]");
  private static final Pattern GAPS = Pattern.compile("[ \\t]{2,}");
  private static final Pattern TRAILING = Pattern.compile("[ \\t]+$", Pattern.MULTILINE);
  private static final Pattern BLANK_RUNS = Pattern.compile("\\n{3,}");

  /** Rule 5b: a word hyphenated across a line break ("Wil-\nliams", "develop-\nment") is joined; the next line must start lower case. */
  private static final Pattern HYPHEN_BREAK =
      Pattern.compile("(?<=\\p{L})-[ \\t]*\\n[ \\t]*(?=\\p{Ll})");

  private static final Pattern LETTER_SPACED =
      Pattern.compile("^ {0,2}(?:\\p{L} ){3,}\\p{L}(?: {2}(?:\\p{L} )*\\p{L})* {0,2}$");

  private TextNormalizer() {}

  public static String normalize(String raw) {
    String t = Normalizer.normalize(raw, Normalizer.Form.NFKC);
    t = INVISIBLE.matcher(t).replaceAll("");
    t = SPACES.matcher(t).replaceAll(" ");
    t = DASHES.matcher(t).replaceAll("-");
    t = BREAKS.matcher(t).replaceAll("\n");
    t = HYPHEN_BREAK.matcher(t).replaceAll("");
    t = CONTROLS.matcher(t).replaceAll("");
    t = GAPS.matcher(t).replaceAll("  ");
    StringBuilder out = new StringBuilder(t.length());
    for (String line : t.split("\n", -1)) {
      wrap(despace(line), out);
      out.append('\n');
    }
    out.setLength(out.length() - 1);
    t = TRAILING.matcher(out).replaceAll("");
    return BLANK_RUNS.matcher(t).replaceAll("\n\n");
  }

  /** "J O H N  S M I T H" (letter-spaced designer header) becomes "JOHN SMITH". */
  static String despace(String line) {
    if (!LETTER_SPACED.matcher(line).matches()) return line;
    return Arrays.stream(line.strip().split(" {2}"))
        .map(w -> w.replace(" ", ""))
        .collect(Collectors.joining(" "));
  }

  /** Lines longer than MAX_LINE_CHARS are broken at the last space or tab, else hard at the limit. */
  static void wrap(String line, StringBuilder out) {
    String rest = line;
    while (rest.length() > MAX_LINE_CHARS) {
      int cut =
          Math.max(rest.lastIndexOf(' ', MAX_LINE_CHARS), rest.lastIndexOf('\t', MAX_LINE_CHARS));
      boolean atBlank = cut > 0;
      if (!atBlank) {
        cut = MAX_LINE_CHARS;
        if (Character.isHighSurrogate(rest.charAt(cut - 1))) cut--;
      }
      out.append(rest, 0, cut).append('\n');
      rest = rest.substring(atBlank ? cut + 1 : cut);
    }
    out.append(rest);
  }
}
