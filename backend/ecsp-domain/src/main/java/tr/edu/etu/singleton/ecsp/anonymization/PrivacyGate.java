package tr.edu.etu.singleton.ecsp.anonymization;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import tr.edu.etu.singleton.ecsp.anonymization.rules.Leaves;
import tr.edu.etu.singleton.ecsp.anonymization.rules.Lexicon;
import tr.edu.etu.singleton.ecsp.anonymization.rules.NameProfile;
import tr.edu.etu.singleton.ecsp.anonymization.rules.RuleCatalog;
import tr.edu.etu.singleton.ecsp.anonymization.rules.TextFold;
import tr.edu.etu.singleton.ecsp.kernel.Fingerprinter;
import tr.edu.etu.singleton.ecsp.kernel.TokenType;
import tr.edu.etu.singleton.ecsp.profile.AnonymizedCv;
import tr.edu.etu.singleton.ecsp.profile.DocumentHints;

/**
 * Pattern: Sanitized Channel (Gatekeeper, sole minter) - PAT-21. Imports no port type: no package cycle.
 *
 * <p>Teaching points (4.27): the idea comes from Trusted Types, the compiler itself keeps raw text out of a prompt
 * because a prompt variable only takes a SanitizedText and only this class can make one. There are two checks and they
 * are not the same thing: inspect() runs once on the stored text with the guard tree, the receipt and NER, and scan()
 * runs on every request right before it leaves, without NER, so it stays fast. A receipt hit means a name we already
 * removed is back, that's BLOCK and a person has to look at it. The gate fails closed: when in doubt the application
 * stays away from the LLM.
 */
public final class PrivacyGate {

  static final String NER_RULE = "ner-residual";
  static final String BIGRAM_RULE = "capitalized-bigram";
  static final String PAIR_RULE = "name-pair";

  /** School words of the org-word list: a school is often named after a place or a person, and is neither (G-4). */
  private static final Set<String> SCHOOL_WORDS =
      Set.of("university", "college", "school", "academy", "institute");

  private static final Pattern CAPITALIZED_BIGRAM =
      Pattern.compile(
          "(?<![\\p{L}\\p{N}])(\\p{Lu}\\p{Ll}{1,30})[ \\t]"
              + "(\\p{Lu}\\p{Ll}{1,30})(?![\\p{L}\\p{N}])");

  /** A word of two or more letters, with inner hyphens and apostrophes (G-5). */
  private static final Pattern NAME_WORD =
      Pattern.compile(
          "(?<![\\p{L}\\p{N}'\u2019-])\\p{L}[\\p{L}'\u2019-]{0,40}\\p{L}(?![\\p{L}\\p{N}])");

  private static final List<DetectorProvenance> GAZETTEER =
      List.of(new DetectorProvenance(GazetteerDetector.ID, null));

  private final GuardScanner scanner;
  private final List<PiiDetector>
      gateNer; // the NER detector again (NER), read at the gate threshold
  private final Lexicon lexicon;
  private final Fingerprinter fingerprinter;
  private final double gatePerThreshold; // ecsp.anonymization.ner.gate-per-threshold (0.3)

  PrivacyGate(
      GuardScanner scanner,
      List<PiiDetector> gateNer,
      Lexicon lexicon,
      Fingerprinter fingerprinter,
      double gatePerThreshold) {
    this.scanner = Objects.requireNonNull(scanner);
    this.gateNer = List.copyOf(gateNer);
    this.lexicon = Objects.requireNonNull(lexicon);
    this.fingerprinter = Objects.requireNonNull(fingerprinter);
    if (!(gatePerThreshold > 0.0 && gatePerThreshold <= 1.0))
      throw new IllegalArgumentException("gate-per-threshold must be in (0, 1]");
    this.gatePerThreshold = gatePerThreshold;
  }

  /** The only public way to build a gate: always the high-precision guard tree. Called by EcspAssembly only. */
  public static PrivacyGate standard(
      Leaves leaves,
      Fingerprinter fingerprinter,
      List<PiiDetector> gateNer,
      double gatePerThreshold) {
    return new PrivacyGate(
        new GuardScanner(RuleCatalog.guardTree(leaves), fingerprinter),
        gateNer,
        leaves.lexicon(),
        fingerprinter,
        gatePerThreshold);
  }

  /**
   * Rule 2: the one inspection at the source (UC-01 stage 2; the review view; again after a CONFIRM): the independent
   * re-scan of the stored text (9.22.8): guard tree + receipt (a receipt hit = a known value survived: BLOCK), both
   * NER models at the gate threshold, the capitalized-bigram heuristic and the lower-case or capitals name pair.
   * Acknowledged keys are filtered.
   */
  public Inspection inspect(PrivacyScope scope, AnonymizedCv cv) {
    Map<String, PiiFinding> all = new LinkedHashMap<>();
    for (PiiFinding f : scanner.scan(cv.text(), scope.receipt()))
      all.putIfAbsent(f.key() + "@" + f.start(), f);
    List<String> notRun = residualNames(cv.text(), all);
    List<PiiFinding> open =
        all.values().stream()
            .filter(PiiFinding::hard)
            .filter(f -> !scope.clearance().acknowledges(f))
            .sorted(Comparator.comparingInt(PiiFinding::start).thenComparing(PiiFinding::key))
            .toList();
    return open.isEmpty() ? new Inspection.Clean(notRun) : new Inspection.Quarantined(open);
  }

  /** Rule 6: re-mint the stored sanitizer output, owner-bound; no scan (the egress scan follows). */
  public SanitizedText mint(PrivacyScope scope, AnonymizedCv cv) {
    return new SanitizedText(cv.text(), scope);
  }

  /** Rule 6: an LLM-produced string forwarded to a later prompt of the same owner; no scan (the egress scan follows). */
  public SanitizedText mintDerived(PrivacyScope scope, String llmProduced) {
    return new SanitizedText(llmProduced, scope);
  }

  /** Rule 4: the egress scan (guard tree + receipt only, no NER), used only by the boundary guard. Empty = clean. */
  public List<PiiFinding> scan(SanitizedText text) {
    return scanner.scan(text.value(), text.scope().receipt()).stream()
        .filter(PiiFinding::hard)
        .filter(f -> !text.scope().clearance().acknowledges(f))
        .toList();
  }

  /**
   * NER at the gate threshold (spans on placeholders and allowlisted-only spans ignored) and capitalized bigrams with a
   * list name, none allowlisted. Returns the ids of the NER detectors that did not run.
   */
  private List<String> residualNames(String text, Map<String, PiiFinding> out) {
    DetectionInput in =
        DetectionInput.of(
            text, NameProfile.none(List.of()), 0, DocumentHints.none(), gatePerThreshold);
    List<String> notRun =
        new ArrayList<>(); // a detector that did not run found nothing, which is not "clean"
    for (PiiDetector ner : gateNer) {
      DetectorReport report = ner.detect(in);
      if (report.status() != DetectorStatus.RAN) notRun.add(ner.id());
      for (DetectedSpan s : report.spans()) {
        String part = text.substring(s.start(), s.end());
        if (s.nerScore() < gatePerThreshold
            || part.indexOf('[') >= 0
            || part.indexOf(']') >= 0
            || PiiDetectorEnsemble.allowlistedOnly(lexicon, part)) continue;
        add(out, NER_RULE, text, s.start(), s.end(), s.provenance());
      }
    }
    Matcher m = CAPITALIZED_BIGRAM.matcher(text);
    while (m.find()) {
      String a = TextFold.fold(m.group(1)), b = TextFold.fold(m.group(2));
      boolean name =
          lexicon.isFirstName(a)
              || lexicon.isSurname(a)
              || lexicon.isFirstName(b)
              || lexicon.isSurname(b);
      if (name
          && !lexicon.isAllowlisted(a)
          && !lexicon.isAllowlisted(b)
          && !skillOrOrganisation(text, m.start(1), m.end(1), m.start(2), m.end(2)))
        add(out, BIGRAM_RULE, text, m.start(), m.end(), GAZETTEER);
    }
    Matcher w = NAME_WORD.matcher(text);
    int prevStart = -1;
    int prevEnd = -1;
    while (w.find()) {
      boolean adjacent =
          prevEnd >= 0
              && w.start() == prevEnd + 1
              && (text.charAt(prevEnd) == ' ' || text.charAt(prevEnd) == '\t');
      if (adjacent && namePair(text.substring(prevStart, prevEnd), w.group()))
        add(out, PAIR_RULE, text, prevStart, w.end(), GAZETTEER);
      prevStart = w.start();
      prevEnd = w.end();
    }
    return notRun;
  }

  /**
   * G-5: a list given name followed by a list surname, both written in lower case or both in capitals ({@code emily
   * clarke}, {@code SIOBHAN O'NEILL}). The NER model hardly ever marks such a name and G-4 sees only capitalized
   * words, so without this check it stays in the text without a warning (measured on the English CV check, 9.22.13).
   */
  private boolean namePair(String a, String b) {
    boolean lower = noLetterOfCase(a, true) && noLetterOfCase(b, true);
    boolean upper = noLetterOfCase(a, false) && noLetterOfCase(b, false);
    if (!lower && !upper) return false;
    String fa = TextFold.fold(a).replace('\u2019', '\'');
    String fb = TextFold.fold(b).replace('\u2019', '\'');
    if (lexicon.isAllowlisted(fb) || lexicon.isAllowlisted(fa + " " + fb)) return false;
    boolean given = lexicon.isFirstName(fa) || lexicon.isFirstName(fa.split("-", 2)[0]);
    boolean surname =
        lexicon.isSurname(fb)
            || lexicon.isSurname(fb.replace("'", ""))
            || lexicon.isSurname(fb.substring(fb.lastIndexOf('-') + 1));
    return given && surname;
  }

  /** True when {@code word} has no upper-case letter ({@code upper = true}) or no lower-case letter. */
  private static boolean noLetterOfCase(String word, boolean upper) {
    return word.codePoints()
        .noneMatch(c -> upper ? Character.isUpperCase(c) : Character.isLowerCase(c));
  }

  /**
   * G-4 context: the bigram is a skill phrase or part of an organisation or place name, not a person. A US city of
   * the closed list before its state code ("San Antonio, TX", "New York, NY") always counts as a place and an
   * allowlisted pair ("Morgan Stanley", "English Language") always counts as a phrase; otherwise never when either
   * word is a given name, and then only (1) its second word forms an allowlisted phrase with the next word ("Power
   * BI"); (2) a school word follows directly, the first word is no list
   * surname and no "of" follows ("Placeholder Hill College"; "Hill Smith College" and "Chidi Whitlock University of
   * Leeds" stay findings); (3) the list name is on the first word only and an org word follows, directly or after one
   * more capitalized word that is not a list name ("Sample Logistics Inc.", "Sample Health Tech Ltd"; "Chidi Whitlock
   * Ltd" and "Wang Xiaoming Acme Health Ltd" stay findings); (4) an org word and "of" come directly before
   * ("University of East Anglia"). "Hui Liu, TX" and "Hill Smith, NY" stay findings.
   */
  private boolean skillOrOrganisation(String text, int aStart, int aEnd, int bStart, int bEnd) {
    String a = TextFold.fold(text.substring(aStart, aEnd));
    String b = TextFold.fold(text.substring(bStart, bEnd));
    if (Lexicon.isUsCity(a + " " + b) && Lexicon.stateCodeAt(text, bEnd)) return true;
    if (lexicon.isAllowlisted(a + " " + b))
      return true; // also "Morgan Stanley", "Johnson Controls"
    if (lexicon.isFirstName(a) || lexicon.isFirstName(b)) return false;
    int nextEnd = wordEnd(text, bEnd);
    String next = nextEnd < 0 ? null : TextFold.fold(text.substring(bEnd + 1, nextEnd));
    if (next != null && lexicon.isAllowlisted(b + " " + next)) return true;
    if (next != null
        && SCHOOL_WORDS.contains(next)
        && !lexicon.isSurname(a)
        && !text.startsWith(" of ", nextEnd)) return true;
    if (next != null && !lexicon.isSurname(b) && orgWordFollows(text, bEnd)) return true;
    int ofStart = wordStart(text, aStart);
    if (ofStart >= 0 && text.startsWith("of", ofStart) && ofStart + 2 == aStart - 1) {
      int orgStart = wordStart(text, ofStart);
      if (orgStart >= 0 && lexicon.isOrgWord(TextFold.fold(text.substring(orgStart, ofStart - 1))))
        return true;
    }
    return false;
  }

  /**
   * An org word is the next word or comes after one more word that starts with a capital and is not a list name, all
   * on one line and one space apart.
   */
  private boolean orgWordFollows(String text, int from) {
    int at = from;
    for (int words = 0; words < 2; words++) {
      int end = wordEnd(text, at);
      if (end < 0) return false;
      String word = text.substring(at + 1, end);
      String folded = TextFold.fold(word);
      if (lexicon.isOrgWord(folded)) return true;
      if (!Character.isUpperCase(word.charAt(0))
          || lexicon.isFirstName(folded)
          || lexicon.isSurname(folded)) return false;
      at = end;
    }
    return false;
  }

  /** End of the word after one space at from ("Inc." and "Ltd," without the punctuation), or -1. */
  private static int wordEnd(String text, int from) {
    if (from + 1 >= text.length() || text.charAt(from) != ' ') return -1;
    int end = from + 1;
    while (end < text.length() && Character.isLetter(text.charAt(end))) end++;
    return end > from + 1 ? end : -1;
  }

  /** Start of the letters-only word before one space at end (the word must touch the space), or -1. */
  private static int wordStart(String text, int end) {
    if (end < 2 || text.charAt(end - 1) != ' ' || !Character.isLetter(text.charAt(end - 2)))
      return -1;
    int start = end - 1;
    while (start > 0 && Character.isLetter(text.charAt(start - 1))) start--;
    return start;
  }

  private void add(
      Map<String, PiiFinding> out,
      String ruleId,
      String text,
      int s,
      int e,
      List<DetectorProvenance> detectors) {
    String key = ruleId + ":" + fingerprinter.hmacHex(TextFold.fold(text.substring(s, e)));
    out.putIfAbsent(
        key + "@" + s, new PiiFinding(ruleId, TokenType.PERSON, key, true, s, e, detectors));
  }
}
