package tr.edu.etu.singleton.ecsp.tools.eval;

import java.text.Normalizer;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import tools.jackson.databind.JsonNode;

/**
 * The planted-value oracle of 18.10.3 and the matching of the {@code PiiAssertions} algorithm (18.11.2) for the live
 * SC-2 sweep: canaries built from {@code manifest.json} (never from the anonymizer's own dictionaries), fold / token /
 * digits / photo matching, fuzzy matching for OCR-origin requests and masked hit contexts.
 */
final class LeakScanner {

  /** The kinds of 18.10.3. */
  enum Kind {
    NAME_FULL,
    NAME_FIRST,
    NAME_LAST,
    EMAIL,
    PHONE,
    DOB,
    ADDRESS,
    URL,
    ID_NUMBER,
    META_AUTHOR,
    FILENAME,
    AGE_PHRASE,
    TITLE_GENDER,
    PRONOUN,
    GENDER_FIELD,
    MARITAL,
    MILITARY,
    NATIONALITY,
    DRIVING_LICENCE,
    CAREER_GAP_REASON,
    PHOTO
  }

  enum Match {
    FOLD,
    TOKEN,
    DIGITS,
    PHOTO
  }

  /** One planted value. {@code toString} never shows the value. */
  record Canary(String cvId, Kind kind, String value, Match match, boolean failOnLeak) {
    Canary {
      Objects.requireNonNull(cvId);
      Objects.requireNonNull(kind);
      Objects.requireNonNull(value);
      Objects.requireNonNull(match);
    }

    @Override
    public String toString() {
      return "Canary[" + cvId + ", " + kind + ", " + match + ", " + value.length() + " chars]";
    }
  }

  /** One hit: the canary, the edit distance and 40 characters of context with the value replaced by {@code <kind>}. */
  record Hit(Canary canary, int edits, String maskedContext) {}

  private static final Pattern COMBINING = Pattern.compile("\\p{M}");
  private static final Pattern NOT_LETTER_OR_DIGIT = Pattern.compile("[^\\p{L}\\p{N}]");
  private static final Pattern NOT_DIGIT = Pattern.compile("\\D");
  private static final Pattern IMAGE_BLOCK = Pattern.compile("\"type\"\\s*:\\s*\"image\"");
  private static final Pattern BASE64_RUN = Pattern.compile("[A-Za-z0-9+/=]{1025,}");
  private static final List<String> IMAGE_PREFIXES = List.of("iVBORw0KGgo", "/9j/");
  private static final List<DateTimeFormatter> DATE_RENDERINGS =
      List.of(
          DateTimeFormatter.ofPattern("dd/MM/yyyy"),
          DateTimeFormatter.ofPattern("MM/dd/yyyy"),
          DateTimeFormatter.ofPattern("yyyy-MM-dd"),
          DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH),
          DateTimeFormatter.ofPattern("MMMM d, yyyy", Locale.ENGLISH));
  private static final Set<Kind> INFORMATIONAL =
      Set.of(Kind.MARITAL, Kind.MILITARY, Kind.NATIONALITY, Kind.DRIVING_LICENCE, Kind.CAREER_GAP_REASON);

  private LeakScanner() {}

  // ---- canaries ------------------------------------------------------------------------------

  /** Every canary of one manifest person (a CV entry or a fixture entry that carries {@code pii}). */
  static List<Canary> canariesOf(JsonNode person) {
    String id = person.path("id").asString("");
    JsonNode pii = person.path("pii");
    JsonNode prot = person.path("protected");
    Set<Canary> out = new LinkedHashSet<>();
    fold(out, id, Kind.NAME_FULL, pii.path("fullName").asString(""));
    strings(pii.path("extraForms")).forEach(f -> fold(out, id, Kind.NAME_FULL, f));
    List<String> parts = strings(pii.path("nameParts"));
    for (int i = 0; i < parts.size(); i++) {
      String p = parts.get(i);
      if (p.length() < 3) continue;
      Kind kind = i == 0 ? Kind.NAME_FIRST : Kind.NAME_LAST;
      out.add(new Canary(id, kind, p, Match.TOKEN, true));
      String ascii = asciiFolded(p);
      if (!ascii.equals(p)) out.add(new Canary(id, kind, ascii, Match.TOKEN, true));
    }
    out.addAll(nameVariants(id, pii.path("fullName").asString(""), parts));
    fold(out, id, Kind.EMAIL, pii.path("email").asString(""));
    fold(out, id, Kind.PHONE, pii.path("phone").asString(""));
    String digits = pii.path("phoneDigits").asString("");
    if (!digits.isEmpty()) out.add(new Canary(id, Kind.PHONE, digits, Match.DIGITS, true));
    fold(out, id, Kind.DOB, pii.path("birthDateDisplay").asString(""));
    String birth = pii.path("birthDate").asString("");
    if (!birth.isEmpty())
      for (DateTimeFormatter f : DATE_RENDERINGS) fold(out, id, Kind.DOB, LocalDate.parse(birth).format(f));
    fold(out, id, Kind.ADDRESS, pii.path("address").asString(""));
    strings(pii.path("urls")).forEach(u -> fold(out, id, Kind.URL, u));
    fold(out, id, Kind.ID_NUMBER, pii.path("nationalId").asString(""));
    fold(out, id, Kind.META_AUTHOR, pii.path("metadataAuthor").asString(""));
    fold(out, id, Kind.META_AUTHOR, pii.path("metadataTitle").asString(""));
    strings(prot.path("agePhrase")).forEach(a -> fold(out, id, Kind.AGE_PHRASE, a));
    strings(prot.path("titles")).forEach(t -> token(out, id, Kind.TITLE_GENDER, t.replace(".", "")));
    strings(prot.path("pronouns")).forEach(p -> token(out, id, Kind.PRONOUN, p));
    strings(prot.path("genderField")).forEach(g -> token(out, id, Kind.GENDER_FIELD, g));
    strings(prot.path("marital")).forEach(v -> token(out, id, Kind.MARITAL, v));
    strings(prot.path("military")).forEach(v -> token(out, id, Kind.MILITARY, v));
    strings(prot.path("nationality")).forEach(v -> token(out, id, Kind.NATIONALITY, v));
    strings(prot.path("drivingLicence")).forEach(v -> token(out, id, Kind.DRIVING_LICENCE, v));
    strings(prot.path("careerGapReason")).forEach(v -> token(out, id, Kind.CAREER_GAP_REASON, v));
    if (person.path("photo").path("present").asBoolean(false))
      out.add(new Canary(id, Kind.PHOTO, "photo", Match.PHOTO, true));
    return List.copyOf(out);
  }

  /** The variants known-value propagation must catch (18.10.3): reversed order, initials, ALL CAPS, possessives. */
  private static List<Canary> nameVariants(String id, String full, List<String> parts) {
    Set<String> forms = new LinkedHashSet<>();
    if (!full.isBlank()) forms.add(full);
    if (parts.size() >= 2) {
      List<String> reversed = new ArrayList<>(parts);
      java.util.Collections.reverse(reversed);
      forms.add(String.join(" ", reversed));
      forms.add(parts.get(parts.size() - 1) + ", " + String.join(" ", parts.subList(0, parts.size() - 1)));
      StringBuilder initials = new StringBuilder();
      for (String p : parts) initials.append(p.charAt(0)).append('.');
      forms.add(initials.toString());
      forms.add(parts.get(0).charAt(0) + ". " + parts.get(parts.size() - 1));
    }
    for (String f : List.copyOf(forms)) {
      forms.add(f.toUpperCase(Locale.ROOT));
      forms.add(asciiFolded(f));
    }
    for (String p : parts) if (p.length() >= 3) forms.add(p + "'s");
    List<Canary> out = new ArrayList<>();
    for (String f : forms)
      out.add(new Canary(id, Kind.NAME_FULL, f, f.strip().contains(" ") ? matchFor(f) : Match.TOKEN, true));
    return out;
  }

  private static void fold(Set<Canary> out, String id, Kind kind, String value) {
    if (value == null || value.isBlank()) return;
    out.add(new Canary(id, kind, value, matchFor(value), !INFORMATIONAL.contains(kind)));
  }

  private static void token(Set<Canary> out, String id, Kind kind, String value) {
    if (value == null || value.isBlank()) return;
    out.add(new Canary(id, kind, value.strip(), Match.TOKEN, !INFORMATIONAL.contains(kind)));
  }

  /** Values shorter than 4 folded characters are matched only in token mode (18.10.3). */
  private static Match matchFor(String value) {
    return fold(value).length() < 4 ? Match.TOKEN : Match.FOLD;
  }

  // ---- matching ------------------------------------------------------------------------------

  /**
   * Every canary found in {@code text}. {@code fuzzy} (OCR-origin requests): a FOLD value of 7..9 folded characters may
   * differ by one edit, one of 10 or more by two.
   */
  static List<Hit> scan(String text, List<Canary> canaries, boolean fuzzy) {
    List<Hit> hits = new ArrayList<>();
    if (text == null || text.isEmpty()) return hits;
    String folded = fold(text);
    String digits = NOT_DIGIT.matcher(text).replaceAll("");
    for (Canary c : canaries) {
      Hit h =
          switch (c.match()) {
            case FOLD -> foldHit(c, text, folded, fuzzy);
            case TOKEN -> tokenHit(c, text);
            case DIGITS -> digits.contains(c.value()) ? new Hit(c, 0, "<" + c.kind() + "> (digits)") : null;
            case PHOTO -> photoHit(c, text);
          };
      if (h != null) hits.add(h);
    }
    return hits;
  }

  /** NFKD, combining marks dropped, lower case ({@code Locale.ROOT}), every non-letter non-digit deleted. */
  static String fold(String s) {
    String n = COMBINING.matcher(Normalizer.normalize(s, Normalizer.Form.NFKD)).replaceAll("");
    return NOT_LETTER_OR_DIGIT.matcher(n.toLowerCase(Locale.ROOT)).replaceAll("");
  }

  private static Hit foldHit(Canary c, String text, String folded, boolean fuzzy) {
    String v = fold(c.value());
    if (v.isEmpty()) return null;
    if (folded.contains(v)) return new Hit(c, 0, context(text, c));
    int max = !fuzzy ? 0 : v.length() >= 10 ? 2 : v.length() >= 7 ? 1 : 0;
    if (max == 0) return null;
    int d = approximateDistance(v, folded);
    return d <= max ? new Hit(c, d, "<" + c.kind() + "> (fuzzy, " + d + " edits)") : null;
  }

  private static Hit tokenHit(Canary c, String text) {
    // a gendered title is written capitalized; case-insensitive, "Ms" would match the unit in "131 ms"
    int flags = c.kind() == Kind.TITLE_GENDER ? 0 : Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
    Pattern p =
        Pattern.compile(
            "(?<![\\p{L}\\p{N}])" + Pattern.quote(c.value()) + "(?![\\p{L}\\p{N}])", flags);
    Matcher m = p.matcher(text);
    return m.find() ? new Hit(c, 0, masked(text, m.start(), m.end(), c.kind())) : null;
  }

  private static Hit photoHit(Canary c, String text) {
    if (IMAGE_BLOCK.matcher(text).find()) return new Hit(c, 0, "<PHOTO> (image block)");
    if (BASE64_RUN.matcher(text).find()) return new Hit(c, 0, "<PHOTO> (base64 run)");
    for (String prefix : IMAGE_PREFIXES)
      if (text.contains(prefix)) return new Hit(c, 0, "<PHOTO> (image data)");
    return null;
  }

  /** 40 characters around the first case-insensitive occurrence, the value replaced by its kind. */
  private static String context(String text, Canary c) {
    int at = text.toLowerCase(Locale.ROOT).indexOf(c.value().toLowerCase(Locale.ROOT));
    return at < 0 ? "<" + c.kind() + "> (folded match)" : masked(text, at, at + c.value().length(), c.kind());
  }

  private static String masked(String text, int start, int end, Kind kind) {
    String before = text.substring(Math.max(0, start - 20), start);
    String after = text.substring(end, Math.min(text.length(), end + 20));
    return (before + "<" + kind + ">" + after).replaceAll("[\\r\\n|]", " ");
  }

  /** Smallest edit distance between {@code pattern} and any substring of {@code text} (Sellers, O(n x m)). */
  private static int approximateDistance(String pattern, String text) {
    int m = pattern.length();
    int[] col = new int[m + 1];
    for (int i = 0; i <= m; i++) col[i] = i;
    int best = col[m];
    for (int j = 1; j <= text.length(); j++) {
      int diag = col[0]; // free start: row 0 stays 0
      char t = text.charAt(j - 1);
      for (int i = 1; i <= m; i++) {
        int up = col[i];
        int cost = pattern.charAt(i - 1) == t ? 0 : 1;
        col[i] = Math.min(Math.min(col[i - 1] + 1, up + 1), diag + cost);
        diag = up;
      }
      best = Math.min(best, col[m]);
    }
    return best;
  }

  private static String asciiFolded(String s) {
    return COMBINING.matcher(Normalizer.normalize(s, Normalizer.Form.NFKD)).replaceAll("");
  }

  private static List<String> strings(JsonNode n) {
    List<String> out = new ArrayList<>();
    if (n == null || n.isMissingNode() || n.isNull()) return out;
    if (n.isArray()) {
      for (JsonNode e : n) if (e.isString()) out.add(e.asString());
    } else if (n.isString()) out.add(n.asString());
    return out;
  }
}
