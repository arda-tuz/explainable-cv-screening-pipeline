package tr.edu.etu.singleton.ecsp.anonymization;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import tr.edu.etu.singleton.ecsp.anonymization.rules.Leaves;
import tr.edu.etu.singleton.ecsp.anonymization.rules.Lexicon;
import tr.edu.etu.singleton.ecsp.anonymization.rules.NameProfile;
import tr.edu.etu.singleton.ecsp.anonymization.rules.NameSeed;
import tr.edu.etu.singleton.ecsp.anonymization.rules.Span;
import tr.edu.etu.singleton.ecsp.anonymization.rules.TextFold;
import tr.edu.etu.singleton.ecsp.anonymization.rules.TextNormalizer;
import tr.edu.etu.singleton.ecsp.kernel.Fingerprinter;
import tr.edu.etu.singleton.ecsp.kernel.SectionType;
import tr.edu.etu.singleton.ecsp.kernel.TokenType;
import tr.edu.etu.singleton.ecsp.profile.AnonymizedCv;
import tr.edu.etu.singleton.ecsp.profile.ExtractedText;

/**
 * Pattern: Sanitized Channel (Sanitizer) - PAT-21; Strategy (Context of the detector Strategy) - PAT-03. Stage 2 of the
 * pipeline, local only: normalize page by page, harvest name seeds, detect the candidate's name, run the detector set
 * (wrapped by the propagation Decorator), redact once, redact the sections consistently, issue the keyed receipt and
 * the redaction provenance. Never logs; never throws for content (problems become uncertainty codes).
 */
public final class Anonymizer {

  public static final int MAX_INPUT_CHARS = NormalizedDocument.MAX_CHARS;
  static final String EXTRA_TERM_RULE = "review-extra-term";
  static final int MIN_LITERAL_CHARS = 3;

  private final PiiDetector detectors; // PropagatingPiiDetector(RULES, SEED, NER, GAZETTEER)
  private final Leaves leaves;
  private final Lexicon lexicon;
  private final SeedHarvester seeds;
  private final Fingerprinter fingerprinter;
  private final double perThreshold; // ecsp.anonymization.ner.per-threshold (0.5)

  public Anonymizer(
      PiiDetector detectors, Leaves leaves, Fingerprinter fingerprinter, double perThreshold) {
    this.detectors = Objects.requireNonNull(detectors);
    this.leaves = Objects.requireNonNull(leaves);
    this.lexicon = leaves.lexicon();
    this.seeds = new SeedHarvester(leaves);
    this.fingerprinter = Objects.requireNonNull(fingerprinter);
    if (!(perThreshold > 0.0 && perThreshold <= 1.0))
      throw new IllegalArgumentException("ecsp.anonymization.ner.per-threshold must be in (0, 1]");
    this.perThreshold = perThreshold;
  }

  public AnonymizationResult anonymize(ExtractedText extracted) {
    Objects.requireNonNull(extracted);
    NormalizedDocument doc = NormalizedDocument.of(extracted); // step 0 (9.22.1)
    String text = doc.text();
    int headerEnd = HeaderZone.end(text, lexicon);
    List<NameSeed> nameSeeds = seeds.harvest(text, headerEnd, extracted.hints()); // step 2 (9.22.3)
    NameProfile profile = leaves.nameDetector().detect(text, nameSeeds);
    DetectorReport report =
        detectors.detect( // steps 1, 3-6
            DetectionInput.of(text, profile, headerEnd, extracted.hints(), perThreshold));
    List<DetectedSpan> accepted = report.spans();

    Redactor.Redaction redaction =
        Redactor.redact(text, accepted.stream().map(DetectedSpan::toSpan).toList());
    Map<SectionType, String> sections =
        redactSections(extracted, profile, literals(text, accepted));
    AnonymizedCv cv =
        new AnonymizedCv(
            redaction.text(),
            sections,
            extracted.method(),
            extracted.ocrConfidence(),
            new EnumMap<>(redaction.counts()),
            extracted.imageCount());
    KnownValues known = KnownValues.from(text, accepted, profile, lexicon);
    PiiFingerprints receipt = PiiFingerprints.issue(known, lexicon, fingerprinter);

    Set<String> u = new HashSet<>();
    boolean headerName =
        accepted.stream()
            .anyMatch(
                s ->
                    s.start() < headerEnd
                        && (s.type() == TokenType.CANDIDATE || s.type() == TokenType.PERSON));
    // a name read off the e-mail address has no header line of its own, but it is a name
    boolean fromEmail = profile.source() == NameProfile.Source.EMAIL_LOCAL_PART;
    if (profile.isEmpty() || (!headerName && !fromEmail)) u.add(AnonymizationResult.NAME_NOT_FOUND);
    else if (profile.confidence() < NameProfile.MIN_CONFIDENCE)
      u.add(AnonymizationResult.NAME_LOW_CONFIDENCE);
    if (doc.truncated()
        || report.statuses().containsValue(DetectorStatus.DEGRADED)
        || known.truncated()
        || receipt.size() == PiiFingerprints.MAX_DIGESTS)
      u.add(AnonymizationResult.ANONYMIZER_ERROR);
    if (report.statuses().containsValue(DetectorStatus.UNAVAILABLE))
      u.add(AnonymizationResult.DETECTOR_UNAVAILABLE);
    if (!PiiDetectorEnsemble.disputed(accepted, report.statuses()).isEmpty())
      u.add(AnonymizationResult.DETECTOR_DISAGREEMENT);
    if (!doc.ocrPages().isEmpty()) u.add(AnonymizationResult.OCR_ORIGIN);
    List<String> uncertainties = AnonymizationResult.ORDER.stream().filter(u::contains).toList();
    List<String> ran =
        AnonymizationResult.DETECTOR_ORDER.stream()
            .filter(
                id ->
                    report.statuses().containsKey(id)
                        && report.statuses().get(id) != DetectorStatus.UNAVAILABLE)
            .toList();
    return new AnonymizationResult(
        cv, receipt, uncertainties, redactionSpans(accepted, redaction), ran);
  }

  /**
   * Review CONFIRM (DEC-PAT-32): literal reviewer terms become [REDACTED] in text and sections; their digests join the
   * receipt (the whole term and its words alone, except a word of an organisation's name that the CV also writes as
   * an ordinary word); the stored redaction spans move with the text and every new token gets a span with no detector
   * (the reviewer). The facade validates first with ReviewTerms (13.7.1 R0, DEC-APP-08); the same rules are re-checked here.
   */
  public AnonymizationResult redactExtraTerms(
      AnonymizedCv stored,
      PiiFingerprints receipt,
      List<RedactionSpan> redactions,
      List<String> terms) {
    List<String> clean = cleanTerms(terms);
    Redactor.Redaction text = redactTerms(stored.text(), clean);
    Map<SectionType, String> sections = new EnumMap<>(SectionType.class);
    stored
        .sections()
        .forEach((type, value) -> sections.put(type, redactTerms(value, clean).text()));
    Set<String> digests = new TreeSet<>();
    for (String term : clean) {
      String folded = TextFold.fold(term).replaceAll("[ \\t]+", " ");
      digests.add(fingerprinter.hmacHex(folded));
      List<String> words = List.of(folded.split("[^\\p{L}]+"));
      // "Example Streaming Platform Ltd" names a company, and the same CV writes "platform" as
      // an ordinary word. With a digest of its own that word came back as a removed value on
      // every line that uses it. Only such a word of an organisation's name is left out. A CV
      // that writes its names in lower case can lose a surname's digest this way (9.17.1).
      boolean organisation = words.stream().anyMatch(lexicon::isOrgWord);
      for (String word : words)
        if (PiiFingerprints.digestable(word, lexicon)
            && !lexicon.isRoleWord(word)
            && !(organisation && ordinaryWord(text.text(), word)))
          digests.add(fingerprinter.hmacHex(word));
    }
    List<RedactionSpan> moved = new ArrayList<>();
    for (RedactionSpan r : redactions) {
      int s = text.offsets()[r.start()], e = text.offsets()[r.end()];
      if (e > s) moved.add(new RedactionSpan(s, e, r.type(), r.detectors()));
    }
    for (Redactor.TokenRange r : new LinkedHashSet<>(text.tokens()))
      if (r != null)
        moved.add(
            new RedactionSpan(
                r.start(), r.end(), TokenType.PROTECTED_FIELD, List.of())); // reviewer
    moved.sort(Comparator.comparingInt(RedactionSpan::start));
    return new AnonymizationResult(
        stored.withAdditionalRedactions(text.text(), sections, text.counts()),
        receipt.extendedWith(digests),
        List.of(),
        moved,
        List.of());
  }

  /**
   * The text writes the folded word in lower case inside a sentence: after a lower-case word and one blank, and not as
   * the start of an address or a handle ("platform.io", "platform_team").
   */
  private static boolean ordinaryWord(String text, String word) {
    return Pattern.compile(
            "(?<=\\p{Ll}[ \\t])"
                + Pattern.quote(word)
                + "(?![\\p{L}\\p{N}_])(?![.@/-][\\p{L}\\p{N}])")
        .matcher(text)
        .find();
  }

  /** Defensive re-check with the one rule set (ReviewTerms, 9.17.2): 1..20 valid terms. Output: ReviewTerms.normalize(term). */
  static List<String> cleanTerms(List<String> terms) {
    if (terms.isEmpty() || !ReviewTerms.invalidIndexes(terms).isEmpty())
      throw new IllegalArgumentException(ReviewTerms.ERROR);
    return terms.stream().map(ReviewTerms::normalize).toList();
  }

  private Redactor.Redaction redactTerms(String text, List<String> terms) {
    String n = TextNormalizer.normalize(text);
    String folded = TextFold.fold(n);
    List<Span> spans = new ArrayList<>();
    for (String term : terms) {
      String body =
          String.join(
              "[ \\t\\n]{1,3}",
              Arrays.stream(TextFold.fold(term).split("[ \\t]+")).map(Pattern::quote).toList());
      String left = Character.isLetterOrDigit(term.charAt(0)) ? "(?<![\\p{L}\\p{N}_])" : "";
      String right =
          Character.isLetterOrDigit(term.charAt(term.length() - 1)) ? "(?![\\p{L}\\p{N}_])" : "";
      Matcher m = Pattern.compile(left + body + right).matcher(folded);
      while (m.find())
        spans.add(new Span(m.start(), m.end(), TokenType.PROTECTED_FIELD, 100, EXTRA_TERM_RULE));
    }
    return Redactor.redact(n, OverlapResolver.resolve(spans));
  }

  /** One RedactionSpan per output token; spans merged into one [ADDRESS] token share it (detectors united). */
  private static List<RedactionSpan> redactionSpans(
      List<DetectedSpan> accepted, Redactor.Redaction r) {
    Map<Redactor.TokenRange, RedactionSpan> byToken = new LinkedHashMap<>();
    for (int i = 0; i < accepted.size(); i++) {
      Redactor.TokenRange range = r.tokens().get(i);
      if (range == null) continue;
      DetectedSpan s = accepted.get(i);
      RedactionSpan old = byToken.get(range);
      List<DetectorProvenance> d = new ArrayList<>(old == null ? List.of() : old.detectors());
      d.addAll(s.provenance());
      byToken.put(
          range,
          new RedactionSpan(
              range.start(), range.end(), old == null ? s.type() : old.type(), SpanUnion.unite(d)));
    }
    return List.copyOf(byToken.values());
  }

  /** Literal texts removed from the full text (longest first), so no section can keep what the text lost. */
  private static Map<String, TokenType> literals(String normalized, List<DetectedSpan> accepted) {
    Map<String, TokenType> out = new LinkedHashMap<>();
    accepted.stream()
        .filter(s -> s.type() != TokenType.GENDERED_TERM)
        .sorted(
            Comparator.comparingInt((DetectedSpan s) -> s.end() - s.start())
                .reversed()
                .thenComparingInt(DetectedSpan::start))
        .forEach(
            s -> {
              String literal = normalized.substring(s.start(), s.end()).strip();
              if (literal.length() >= MIN_LITERAL_CHARS)
                out.putIfAbsent(TextFold.fold(literal), s.type());
            });
    return out;
  }

  /**
   * Sections (DEC-ANON-04): every section runs through the same detector set (rules, seeds, NER, gazetteer,
   * propagation) with the candidate's profile, is redacted once and then swept for every literal removed from the
   * full text, so no section can keep what the text lost.
   */
  private Map<SectionType, String> redactSections(
      ExtractedText extracted, NameProfile profile, Map<String, TokenType> literals) {
    Map<SectionType, String> out = new EnumMap<>(SectionType.class);
    extracted
        .sections()
        .forEach(
            (type, value) -> {
              String n = TextNormalizer.normalize(value);
              if (n.length() > MAX_INPUT_CHARS) n = n.substring(0, MAX_INPUT_CHARS);
              List<DetectedSpan> spans =
                  detectors
                      .detect(DetectionInput.of(n, profile, 0, extracted.hints(), perThreshold))
                      .spans();
              String once =
                  Redactor.redact(n, spans.stream().map(DetectedSpan::toSpan).toList()).text();
              out.put(type, sweep(once, literals));
            });
    return out;
  }

  /** Replace any remaining occurrence of a removed literal (folded, boundary-matched) by its token. */
  private static String sweep(String text, Map<String, TokenType> literals) {
    String folded = TextFold.fold(text);
    List<Span> spans = new ArrayList<>();
    for (Map.Entry<String, TokenType> e : literals.entrySet()) {
      Matcher m =
          Pattern.compile(
                  "(?<![\\p{L}\\p{N}_])" + Pattern.quote(e.getKey()) + "(?![\\p{L}\\p{N}_])")
              .matcher(folded);
      while (m.find())
        spans.add(
            new Span(
                m.start(), m.end(), e.getValue(), e.getKey().length(), "section-literal-sweep"));
    }
    return spans.isEmpty() ? text : Redactor.redact(text, OverlapResolver.resolve(spans)).text();
  }
}
