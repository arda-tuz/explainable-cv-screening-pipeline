package tr.edu.etu.singleton.ecsp.infrastructure.text;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import tr.edu.etu.singleton.ecsp.kernel.SectionType;
import tr.edu.etu.singleton.ecsp.profile.DocumentHints;
import tr.edu.etu.singleton.ecsp.profile.ExtractedText;
import tr.edu.etu.singleton.ecsp.profile.PageText;

/** Sections (FR-01.3) of the extracted text; final assembly of ExtractedText. Not a pattern participant. */
public final class SectionSplitter {

  // 8.13.4 constants
  static final int MAX_HEADING_TOKENS = 6,
      MAX_HEADING_CHARS = 60,
      MAX_LABEL_CHARS = 40,
      MAX_FUZZY_TOKENS = 4,
      MAX_FUZZY_CHARS = 40,
      MIN_FUZZY_KEY = 6,
      LONG_KEY = 12,
      MAX_CANDIDATE_CHARS = 200;

  // Declaration order matters: MARKS and NON_ALNUM (8.13.3) and the patterns below are declared
  // BEFORE DICTIONARY, because buildDictionary() calls headingKey(..) during class initialization.
  private static final Pattern MARKS = Pattern.compile("\\p{M}+");
  private static final Pattern NON_ALNUM = Pattern.compile("[^\\p{L}\\p{N}]+");
  private static final Pattern BOX_DRAWING = Pattern.compile("[\\u2500-\\u259F]");
  private static final Pattern LEADING_DECORATION =
      Pattern.compile(
          "^(?:[\\p{Pd}\\u2022\\u2023\\u25A0-\\u25FF\\u2794-\\u27BF*#>|=_~.\\s]+|\\(?\\d{1,2}[.)]\\s*|\\(?[IVXivx]{1,4}[.)]\\s+)+");
  private static final Pattern TRAILING_DECORATION =
      Pattern.compile("[\\s\\p{Pd}:|=_~.\\u2022\\u25A0-\\u25FF]+$");
  // headingKey(phrase) -> kind (8.13.2)
  private static final Map<String, SectionKind> DICTIONARY = buildDictionary();

  private record Block(SectionKind kind, List<String> lines) {}

  public SectionSplitter() {} // the heading dictionary is built in (8.13.2)

  /**
   * pages: normalized PageTexts 1..n; imageCount per DEC-EXT-14; hints: file name, metadata values, link targets
   * (DocumentHints, 5.5.1; never part of the text). Text and method are derived by ExtractedText.of (5.5.1).
   */
  public ExtractedText assemble(List<PageText> pages, int imageCount, DocumentHints hints) {
    String fullText = ExtractedText.join(pages); // pages joined with PAGE_SEPARATOR "\n\n"
    return ExtractedText.of(pages, split(fullText), imageCount, hints);
  }

  public Map<SectionType, String> split(String fullText) {
    List<Block> blocks = new ArrayList<>();
    Block current = new Block(SectionKind.HEADER, new ArrayList<>());
    int headings = 0;
    for (String line : fullText.split("\n", -1)) {
      Optional<SectionKind> heading = classify(line);
      if (heading.isPresent()) {
        headings++;
        if (heading.get()
            != current.kind()) { // same kind (e.g. consecutive labels) continues the block
          blocks.add(current);
          current = new Block(heading.get(), new ArrayList<>());
        }
      }
      current.lines().add(line);
    }
    blocks.add(current);
    EnumMap<SectionType, String> out = new EnumMap<>(SectionType.class);
    if (headings == 0) {
      if (!fullText.isBlank()) out.put(SectionType.OTHER, fullText.strip());
      return out;
    }
    for (Block b : blocks) {
      String text = String.join("\n", b.lines()).strip();
      if (!text.isEmpty()) out.merge(b.kind().bucket(), text, (a, c) -> a + "\n\n" + c);
    }
    return out;
  }

  static Optional<SectionKind> classify(String line) {
    String t = BOX_DRAWING.matcher(line).replaceAll(" ").strip();
    if (t.isEmpty() || t.length() > MAX_CANDIDATE_CHARS) return Optional.empty();
    t = LEADING_DECORATION.matcher(t).replaceFirst("");
    int colon = t.indexOf(':'); // H-1
    if (colon >= 1 && colon <= MAX_LABEL_CHARS) {
      SectionKind k = DICTIONARY.get(headingKey(t.substring(0, colon)));
      if (k != null) return Optional.of(k);
    }
    String core = TRAILING_DECORATION.matcher(t).replaceFirst("");
    if (core.isEmpty() || core.codePoints().noneMatch(Character::isLetter)) return Optional.empty();
    String[] tokens = core.split("\\s+");
    if (tokens.length <= MAX_HEADING_TOKENS && core.length() <= MAX_HEADING_CHARS) { // H-2
      SectionKind k = DICTIONARY.get(headingKey(core));
      if (k != null) return Optional.of(k);
    }
    for (int n = Math.min(MAX_HEADING_TOKENS, tokens.length - 1); n >= 1; n--) { // H-3
      String prefix = String.join(" ", Arrays.copyOf(tokens, n));
      if (isAllCaps(prefix)) {
        SectionKind k = DICTIONARY.get(headingKey(prefix));
        if (k != null) return Optional.of(k);
      }
    }
    if (tokens.length <= MAX_FUZZY_TOKENS
        && core.length() <= MAX_FUZZY_CHARS // H-4
        && (isAllCaps(core) || isTitleCase(tokens))) return fuzzy(headingKey(core));
    return Optional.empty();
  }

  /** Canonical key for heading matching only. Never apply to stored CV text. */
  static String fold(String s) {
    String t = Normalizer.normalize(s, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
    t = Normalizer.normalize(t, Normalizer.Form.NFD);
    t = MARKS.matcher(t).replaceAll("");
    return t.replaceAll("[\\s\\u00A0]+", " ").trim();
  }

  /** fold + punctuation to spaces: "Licenses &amp; Certifications:" -> "licenses certifications", "driver's license" -> "driver s license". */
  static String headingKey(String s) {
    return NON_ALNUM.matcher(fold(s)).replaceAll(" ").trim();
  }

  private static Optional<SectionKind> fuzzy(String key) {
    if (key.length() < MIN_FUZZY_KEY) return Optional.empty();
    int limit = key.length() >= LONG_KEY ? 2 : 1;
    int best = Integer.MAX_VALUE;
    SectionKind bestKind = null;
    boolean ambiguous = false;
    for (Map.Entry<String, SectionKind> e :
        DICTIONARY.entrySet()) { // result independent of map order
      int d = levenshtein(key, e.getKey(), limit);
      if (d > limit) continue;
      if (d < best) {
        best = d;
        bestKind = e.getValue();
        ambiguous = false;
      } else if (d == best && e.getValue() != bestKind) ambiguous = true;
    }
    return bestKind == null || ambiguous ? Optional.empty() : Optional.of(bestKind);
  }

  /** Classic dynamic-programming edit distance; returns limit + 1 as soon as the length difference exceeds limit. */
  static int levenshtein(String a, String b, int limit) {
    if (Math.abs(a.length() - b.length()) > limit) return limit + 1;
    int[] prev = new int[b.length() + 1], cur = new int[b.length() + 1];
    for (int j = 0; j <= b.length(); j++) prev[j] = j;
    for (int i = 1; i <= a.length(); i++) {
      cur[0] = i;
      for (int j = 1; j <= b.length(); j++) {
        int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
        cur[j] = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
      }
      int[] swap = prev;
      prev = cur;
      cur = swap;
    }
    return prev[b.length()];
  }

  private static boolean isAllCaps(String s) {
    return s.codePoints().anyMatch(Character::isUpperCase)
        && s.codePoints().noneMatch(Character::isLowerCase);
  }

  private static boolean isTitleCase(String[] tokens) {
    for (String token : tokens) {
      int first = token.codePoints().filter(Character::isLetter).findFirst().orElse(-1);
      if (first != -1 && !Character.isUpperCase(first) && !Character.isTitleCase(first))
        return false;
    }
    return true;
  }

  /** Exactly the phrases of the 8.13.2 table. */
  private static Map<String, SectionKind> buildDictionary() {
    Map<String, SectionKind> keys = new HashMap<>();
    add(
        keys,
        SectionKind.CONTACT,
        "contact",
        "contact information",
        "contact details",
        "contact info",
        "address");
    add(
        keys,
        SectionKind.PERSONAL_DETAILS,
        "personal details",
        "personal information",
        "personal data",
        "date of birth",
        "birth date",
        "place of birth",
        "marital status",
        "nationality",
        "gender",
        "military service",
        "driving licence",
        "driving license",
        "driver's license");
    add(
        keys,
        SectionKind.SUMMARY,
        "summary",
        "professional summary",
        "career summary",
        "profile",
        "professional profile",
        "about me",
        "about",
        "objective",
        "career objective",
        "personal statement");
    add(
        keys,
        SectionKind.EXPERIENCE,
        "work experience",
        "professional experience",
        "experience",
        "employment history",
        "work history",
        "career history",
        "employment",
        "internship",
        "internships",
        "internship experience",
        "relevant experience");
    add(
        keys,
        SectionKind.EDUCATION,
        "education",
        "education and training",
        "educational background",
        "academic background",
        "academic qualifications");
    add(
        keys,
        SectionKind.SKILLS,
        "skills",
        "technical skills",
        "key skills",
        "core competencies",
        "competencies",
        "technologies",
        "tech stack",
        "technical expertise",
        "expertise",
        "computer skills",
        "tools");
    add(
        keys,
        SectionKind.PROJECTS,
        "projects",
        "personal projects",
        "selected projects",
        "academic projects",
        "side projects");
    add(
        keys,
        SectionKind.CERTIFICATIONS,
        "certifications",
        "certification",
        "certificates",
        "licenses",
        "licenses and certifications",
        "licenses & certifications",
        "certifications and courses",
        "courses",
        "training",
        "professional training");
    add(
        keys,
        SectionKind.LANGUAGES,
        "languages",
        "language",
        "language skills",
        "foreign languages");
    add(
        keys,
        SectionKind.AWARDS_ACTIVITIES,
        "awards",
        "honors",
        "honours",
        "achievements",
        "awards and achievements",
        "volunteer experience",
        "volunteering",
        "extracurricular activities",
        "activities",
        "memberships",
        "interests",
        "hobbies",
        "publications");
    add(keys, SectionKind.REFERENCES, "references", "reference", "referees");
    return Map.copyOf(keys);
  }

  private static void add(Map<String, SectionKind> keys, SectionKind kind, String... phrases) {
    for (String phrase : phrases) {
      SectionKind previous = keys.putIfAbsent(headingKey(phrase), kind);
      if (previous != null && previous != kind)
        throw new IllegalStateException(
            "heading '" + phrase + "' maps to " + previous + " and " + kind);
    }
  }
}
