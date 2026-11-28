package tr.edu.etu.singleton.ecsp.anonymization;

import java.net.URL;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import tr.edu.etu.singleton.ecsp.anonymization.rules.Lexicon;
import tr.edu.etu.singleton.ecsp.anonymization.rules.NameProfile;
import tr.edu.etu.singleton.ecsp.anonymization.rules.NameTokenGate;
import tr.edu.etu.singleton.ecsp.anonymization.rules.TextFold;
import tr.edu.etu.singleton.ecsp.kernel.TokenType;

/**
 * Every accepted CANDIDATE/PERSON/EMAIL/PHONE/URL value of one document, folded (TextFold), with its variants
 * (9.22.7). Lives only in memory during stage 2 (FR-01.5): never persisted, logged or returned by the API; toString
 * prints counts only (J-12). Used by the propagation, the sections and the receipt (9.15.1).
 */
public final class KnownValues {

  public static final int MAX_VALUES = 200;
  static final Set<TokenType> TYPES =
      Set.of(
          TokenType.CANDIDATE, TokenType.PERSON, TokenType.EMAIL, TokenType.PHONE, TokenType.URL);
  private static final String NB = "(?<![\\p{L}\\p{N}_])", NA = "(?![\\p{L}\\p{N}_])";
  private static final String SEP = "(?:[ \\t]{1,3}|[ \\t]{0,3}\\n[ \\t]{0,3})";

  // A name phrase must not run into an e-mail or URL. Without this, "Mary
  // Carter\nmary.carter@x.org"
  // also matches the reversed "Carter\nmary", the span union swallows the name into the [EMAIL]
  // token
  // and almost every CV goes to review with NAME_NOT_FOUND.
  private static final String NAME_NB = NB + "(?<![\\p{L}\\p{N}_][._%+@/-])";
  private static final String NAME_NA = "(?![._%+@-]?[\\p{L}\\p{N}_])";
  private static final String PHONE_SEP = "[ .()/-]{0,3}";
  private static final Pattern NAME_TOKEN = Pattern.compile("\\p{L}{2,40}(?:-\\p{L}{2,40}){0,2}");

  /** Academic and courtesy titles (folded) that rule spans such as person-title-before include: never part of a name value. */
  static final Set<String> TITLE_WORDS =
      Set.of(
          "prof",
          "professor",
          "assoc",
          "asst",
          "dr",
          "mr",
          "mrs",
          "ms",
          "miss",
          "mx",
          "mister",
          "madam",
          "madame",
          "sir",
          "dame",
          "lord",
          "lady",
          "rev",
          "hon");

  private final Map<TokenType, Set<String>> values;
  private final boolean truncated;

  private KnownValues(Map<TokenType, Set<String>> values, boolean truncated) {
    this.values = values;
    this.truncated = truncated;
  }

  public static KnownValues empty() {
    return new KnownValues(new EnumMap<>(TokenType.class), false);
  }

  /** Values of the accepted spans of text plus the candidate's own name (and maiden name) from the profile. */
  public static KnownValues from(
      String text, List<DetectedSpan> accepted, NameProfile candidate, Lexicon lexicon) {
    EnumMap<TokenType, Set<String>> v = new EnumMap<>(TokenType.class);
    for (TokenType t : TYPES) v.put(t, new LinkedHashSet<>());
    int[] count = {0};
    boolean truncated = false;
    if (!candidate.isEmpty())
      truncated |= !add(v, count, TokenType.CANDIDATE, String.join(" ", candidate.countedTokens()));
    for (String m : candidate.foldedMaidenTokens())
      truncated |= !add(v, count, TokenType.CANDIDATE, m);
    for (DetectedSpan s : accepted) {
      if (!TYPES.contains(s.type())) continue;
      String raw = text.substring(s.start(), s.end());
      String value =
          switch (s.type()) {
            case CANDIDATE, PERSON -> nameValue(raw, lexicon);
            case EMAIL -> TextFold.fold(raw.strip());
            case PHONE -> {
              String d = raw.replaceAll("[^0-9]", "");
              yield d.length() >= 7 ? d : "";
            }
            case URL -> {
              String u =
                  TextFold.fold(raw.strip())
                      .replaceFirst("^(?:https?://)?(?:www\\.)?", "")
                      .replaceFirst("/+$", "");
              yield u.length() >= 5 ? u : "";
            }
            default -> "";
          };
      if (!value.isEmpty()) truncated |= !add(v, count, s.type(), value);
    }
    return new KnownValues(v, truncated);
  }

  private static boolean add(
      Map<TokenType, Set<String>> v, int[] count, TokenType type, String value) {
    if (v.get(type).contains(value)) return true;
    if (count[0] >= MAX_VALUES) return false;
    v.get(type).add(value);
    count[0]++;
    return true;
  }

  /** Folded name tokens of a span: letters (and inner hyphens) only, apostrophe suffix cut, allowlisted words dropped. */
  static String nameValue(String raw, Lexicon lexicon) {
    List<String> tokens = new ArrayList<>();
    Matcher m = NAME_TOKEN.matcher(raw.replaceAll("['\\u2019\\u2018\\u02BC`\\u00B4]\\p{L}*", ""));
    while (m.find()) {
      String f = TextFold.fold(m.group());
      if (!lexicon.isAllowlisted(f) && !TITLE_WORDS.contains(f)) tokens.add(f);
    }
    return tokens.isEmpty() ? "" : String.join(" ", tokens);
  }

  public Set<String> of(TokenType type) {
    return values.getOrDefault(type, Set.of());
  }

  /** CANDIDATE values first, then PERSON values, each in discovery order (receipt order, 9.15.1). */
  public List<String> nameValues() {
    List<String> out = new ArrayList<>(of(TokenType.CANDIDATE));
    out.addAll(of(TokenType.PERSON));
    return out;
  }

  public int size() {
    return values.values().stream().mapToInt(Set::size).sum();
  }

  public boolean truncated() {
    return truncated;
  }

  /**
   * Every occurrence of every variant in text as a propagation span. Name variants: the full phrase, the reversed
   * order (with or without comma), first + last, "M. Carter" and "Mary C.", and every token of >= 3 letters alone
   * (single tokens pass NameTokenGate; a PERSON token must also be capitalized in the original text). Matching runs
   * on the folded text, so ALL CAPS and accent-free forms match; the right boundary stops at an apostrophe, so
   * "Carter's" becomes "[CANDIDATE]'s".
   */
  public List<DetectedSpan> occurrences(String text, NameTokenGate gate) {
    String folded = TextFold.fold(text);
    List<DetectedSpan> out = new ArrayList<>();
    for (TokenType type : List.of(TokenType.CANDIDATE, TokenType.PERSON)) {
      for (String value : of(type)) {
        String[] t = value.split(" ");
        Set<String> singles = new HashSet<>(List.of(t));
        for (String phrase : phrases(t)) find(folded, NAME_NB + phrase + NAME_NA, type, out);
        for (String token : t) {
          if (token.replace("-", "").length() < 3) continue;
          Matcher m = Pattern.compile(NB + Pattern.quote(token) + NA).matcher(folded);
          while (m.find()) {
            if (type == TokenType.PERSON && !Character.isUpperCase(text.charAt(m.start())))
              continue;
            if (gate.accept(text, m.start(), m.end(), token, singles))
              out.add(span(m.start(), m.end(), type));
          }
        }
      }
    }
    for (String email : of(TokenType.EMAIL))
      find(folded, "(?<![\\p{L}\\p{N}._%+-])" + Pattern.quote(email) + NA, TokenType.EMAIL, out);
    for (String digits : of(TokenType.PHONE))
      find(folded, "(?<!\\p{N})" + phone(digits) + "(?!\\p{N})", TokenType.PHONE, out);
    for (String url : of(TokenType.URL))
      find(
          folded,
          "(?<![\\p{L}\\p{N}._-])(?:https?://)?(?:www\\.)?" + Pattern.quote(url) + "/?" + NA,
          TokenType.URL,
          out);
    return List.copyOf(out);
  }

  private static List<String> phrases(String[] t) {
    List<String> p = new ArrayList<>();
    if (t.length < 2) return p;
    String first = Pattern.quote(t[0]), last = Pattern.quote(t[t.length - 1]);
    List<String> quoted = new ArrayList<>();
    for (String x : t) quoted.add(Pattern.quote(x));
    p.add(String.join(SEP, quoted)); // mary anne carter
    // carter, mary anne; across a line break only with the comma ("Grant\nrose garden" is no name)
    p.add(
        last
            + "(?:[ \\t]{0,3},"
            + SEP
            + "|[ \\t]{1,3})"
            + String.join(SEP, quoted.subList(0, quoted.size() - 1)));
    if (t.length >= 3) p.add(first + SEP + last); // mary carter
    p.add(Pattern.quote(t[0].substring(0, 1)) + "\\.?[ \\t]{0,3}" + last); // m. carter
    p.add(first + SEP + Pattern.quote(t[t.length - 1].substring(0, 1)) + "\\."); // mary c.
    return p;
  }

  /** National prefix (+44, 0044, +1, 0) optional; separators allowed between digits; the last 10 digits must match. */
  private static String phone(String digits) {
    String core = digits.length() > 10 ? digits.substring(digits.length() - 10) : digits;
    StringBuilder re =
        new StringBuilder(
            "(?:(?:\\+|00)[ ]?\\d{1,3}" + PHONE_SEP + "|\\(?0\\)?" + PHONE_SEP + ")?");
    for (int i = 0; i < core.length(); i++) {
      if (i > 0) re.append(PHONE_SEP);
      re.append(core.charAt(i));
    }
    return re.toString();
  }

  private static void find(String folded, String regex, TokenType type, List<DetectedSpan> out) {
    Matcher m = Pattern.compile(regex).matcher(folded);
    while (m.find()) if (m.end() > m.start()) out.add(span(m.start(), m.end(), type));
  }

  private static DetectedSpan span(int s, int e, TokenType type) {
    int priority =
        switch (type) {
          case EMAIL -> 96;
          case URL -> 93;
          case PHONE -> 85;
          case CANDIDATE -> 75;
          default -> 64;
        };
    return DetectedSpan.of(s, e, type, priority, "known-value", PropagatingPiiDetector.ID, null);
  }

  @Override
  public String toString() {
    Map<TokenType, Integer> sizes = new EnumMap<>(TokenType.class);
    values.forEach((k, s) -> sizes.put(k, s.size()));
    return "KnownValues" + sizes + (truncated ? "[truncated]" : "");
  }
}
