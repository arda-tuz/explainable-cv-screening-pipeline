package tr.edu.etu.singleton.ecsp.oracle;

import java.text.Normalizer;
import java.util.Optional;
import java.util.regex.Pattern;

/** Sanitization of LLM-produced short strings (not a pattern participant). */
public final class ShortText {

  public static final Pattern ALLOWED = Pattern.compile("[\\p{L}\\p{M}\\p{N} .,:;!?+#/&()'%_-]*");
  private static final Pattern DISALLOWED_CHAR =
      Pattern.compile("[^\\p{L}\\p{M}\\p{N} .,:;!?+#/&()'%_-]");
  private static final Pattern CONTROL = Pattern.compile("[\\p{Cc}\\p{Cf}&&[^\\t\\n\\r]]");
  private static final Pattern APOSTROPHES = Pattern.compile("[\u2018\u2019\u02BC\u00B4]");
  private static final Pattern DASHES = Pattern.compile("[\u2010-\u2015\u2212]");
  private static final Pattern SPACES = Pattern.compile("[\\s\\p{Z}]+");

  private ShortText() {}

  /** Required stored field: empty Optional when blank, longer than max, or containing a disallowed character. */
  public static Optional<String> clean(String raw, int max) {
    String s = normalize(raw);
    return s.isEmpty() ? Optional.empty() : check(s, max);
  }

  /** Optional stored field: "" when blank; empty Optional only when too long or disallowed. */
  public static Optional<String> cleanOrEmpty(String raw, int max) {
    String s = normalize(raw);
    return s.isEmpty() ? Optional.of("") : check(s, max);
  }

  /** Forwarded text: never fails; disallowed characters become spaces; cut to max. */
  public static String forward(String raw, int max) {
    String s =
        SPACES
            .matcher(DISALLOWED_CHAR.matcher(normalize(raw)).replaceAll(" "))
            .replaceAll(" ")
            .strip();
    if (s.length() <= max) return s;
    int cut = Character.isHighSurrogate(s.charAt(max - 1)) ? max - 1 : max;
    return s.substring(0, cut).strip();
  }

  private static Optional<String> check(String s, int max) {
    return s.length() <= max && ALLOWED.matcher(s).matches() ? Optional.of(s) : Optional.empty();
  }

  private static String normalize(String raw) {
    if (raw == null) return "";
    String s = Normalizer.normalize(raw, Normalizer.Form.NFC);
    s = CONTROL.matcher(s).replaceAll("");
    s = APOSTROPHES.matcher(s).replaceAll("'");
    s = DASHES.matcher(s).replaceAll("-");
    return SPACES.matcher(s).replaceAll(" ").strip();
  }
}
