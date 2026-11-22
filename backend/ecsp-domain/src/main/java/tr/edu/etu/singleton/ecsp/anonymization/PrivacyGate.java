package tr.edu.etu.singleton.ecsp.anonymization;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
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
  private static final Pattern CAPITALIZED_BIGRAM =
      Pattern.compile(
          "(?<![\\p{L}\\p{N}])(\\p{Lu}\\p{Ll}{1,30})[ \\t]"
              + "(\\p{Lu}\\p{Ll}{1,30})(?![\\p{L}\\p{N}])");

  /** A capitalized word (Inc. too) or an ampersand inside an organisation name ("Johnson &amp; Johnson"). */
  private static final Pattern RUN_WORD = Pattern.compile("\\p{Lu}[\\p{L}\\p{N}&'.-]{0,30}|&");

  /** "New York, NY": a two-letter US state code after a comma makes the bigram a place. */
  private static final Pattern US_STATE_AFTER =
      Pattern.compile(
          "[ \\t]*,[ \\t]*(?:AL|AK|AZ|AR|CA|CO|CT|DE|DC|FL|GA|HI|ID|IL|IN|IA|KS|KY|"
              + "LA|ME|MI|MN|MO|MT|NE|NV|NH|NJ|NM|NY|NC|ND|OH|OK|OR|RI|SC|SD|"
              + "TN|TX|UT|VT|VA|WA|WV|WI|WY)(?![\\p{L}\\p{N}])");

  private static final int RUN_WORDS = 3;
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
   * NER models at the gate threshold, and the capitalized-bigram heuristic. Acknowledged keys are filtered.
   */
  public Inspection inspect(PrivacyScope scope, AnonymizedCv cv) {
    Map<String, PiiFinding> all = new LinkedHashMap<>();
    for (PiiFinding f : scanner.scan(cv.text(), scope.receipt()))
      all.putIfAbsent(f.key() + "@" + f.start(), f);
    residualNames(cv.text(), all);
    List<PiiFinding> open =
        all.values().stream()
            .filter(PiiFinding::hard)
            .filter(f -> !scope.clearance().acknowledges(f))
            .sorted(Comparator.comparingInt(PiiFinding::start).thenComparing(PiiFinding::key))
            .toList();
    return open.isEmpty() ? new Inspection.Clean() : new Inspection.Quarantined(open);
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

  /** NER at the gate threshold (spans on placeholders and allowlisted-only spans ignored) and capitalized bigrams with a list name, none allowlisted. */
  private void residualNames(String text, Map<String, PiiFinding> out) {
    DetectionInput in =
        DetectionInput.of(
            text, NameProfile.none(List.of()), 0, DocumentHints.none(), gatePerThreshold);
    for (PiiDetector ner : gateNer) {
      for (DetectedSpan s : ner.detect(in).spans()) {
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
          && !organisationOrPlace(text, m.start(1), m.end(1), m.start(2), m.end(2)))
        add(out, BIGRAM_RULE, text, m.start(), m.end(), GAZETTEER);
    }
  }

  /**
   * G-4 context: the bigram is part of an organisation or place, not a person. Never for a bigram with a given name.
   * Otherwise true when a word next to it forms an
   * allowlisted phrase ("Power BI"), when the run of capitalized words on the line around it (an ampersand, and "of"
   * before the bigram only, at most RUN_WORDS on each side) holds an org word ("Sample Logistics Inc.", "University of East Anglia"),
   * or when a US state code follows ("New York, NY").
   */
  private boolean organisationOrPlace(String text, int aStart, int aEnd, int bStart, int bEnd) {
    String a = TextFold.fold(text.substring(aStart, aEnd));
    String b = TextFold.fold(text.substring(bStart, bEnd));
    if (lexicon.isFirstName(a) || lexicon.isFirstName(b))
      return false; // "Grace Hopper Foundation": still review
    if (lexicon.isAllowlisted(a + " " + b)) return true;
    List<String> before = run(text, aStart, false), after = run(text, bEnd, true);
    if (!after.isEmpty() && lexicon.isAllowlisted(b + " " + after.get(0))) return true;
    if (!before.isEmpty() && lexicon.isAllowlisted(before.get(0) + " " + a)) return true;
    for (String w : before) if (lexicon.isOrgWord(w)) return true;
    for (String w : after) if (lexicon.isOrgWord(w)) return true;
    Matcher state = US_STATE_AFTER.matcher(text).region(bEnd, text.length());
    return state.lookingAt();
  }

  /**
   * Folded run words next to offset (nearest first), one blank apart, on the same line: capitalized words, an
   * ampersand, org words in any case and, before the bigram, "of". A comma, semicolon,
   * colon or bracket ends the run ("Engineer, Sample Industrial": Engineer is not in the run of Sample).
   */
  private List<String> run(String text, int from, boolean forward) {
    List<String> out = new ArrayList<>();
    int pos = from;
    while (out.size() < RUN_WORDS) {
      int gap = pos;
      if (forward)
        while (gap < text.length() && (text.charAt(gap) == ' ' || text.charAt(gap) == '\t')) gap++;
      else while (gap > 0 && (text.charAt(gap - 1) == ' ' || text.charAt(gap - 1) == '\t')) gap--;
      if (Math.abs(gap - pos) != 1 || text.charAt(Math.min(gap, pos)) != ' ')
        break; // one space: a tab or two spaces separate table cells
      int start = gap, end = gap;
      if (forward) while (end < text.length() && !Character.isWhitespace(text.charAt(end))) end++;
      else while (start > 0 && !Character.isWhitespace(text.charAt(start - 1))) start--;
      if (start == end) break;
      String raw = text.substring(start, end);
      String word = raw.replaceAll("[.,;:)\\]]+$", "");
      boolean stop = !word.equals(raw.replaceAll("[.]+$", "")); // a , ; : ) or ] after the word
      if (!forward && stop) break; // the word before belongs to the previous phrase
      String folded = TextFold.fold(word);
      if (!RUN_WORD.matcher(word).matches()
          && !lexicon.isOrgWord(folded)
          && (forward || !word.equals("of"))) break; // "plc"; "University of"
      out.add(folded);
      if (stop) break;
      pos = forward ? end : start;
    }
    return out;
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
