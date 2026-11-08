package tr.edu.etu.singleton.ecsp.anonymization;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import tr.edu.etu.singleton.ecsp.anonymization.rules.CandidateNameDetector;
import tr.edu.etu.singleton.ecsp.anonymization.rules.Leaves;
import tr.edu.etu.singleton.ecsp.anonymization.rules.Lexicon;
import tr.edu.etu.singleton.ecsp.anonymization.rules.NameSeed;
import tr.edu.etu.singleton.ecsp.anonymization.rules.TextFold;
import tr.edu.etu.singleton.ecsp.kernel.TokenType;
import tr.edu.etu.singleton.ecsp.profile.DocumentHints;

/**
 * Pattern: Strategy (ConcreteStrategy) - PAT-03. Detector SEED (9.22.3): candidate-name hypotheses from places outside
 * the running text (e-mail local parts, profile URL slugs incl. hyperlink targets, the upload file name, document
 * metadata) and from the header zone. harvest(..) feeds the candidate-name detection; detect(..) proposes every
 * occurrence of a seed name that the text confirms. Metadata, link targets and the file name are never copied into
 * any text, never stored, never logged.
 */
public final class SeedHarvester implements PiiDetector {

  public static final String ID = "SEED";
  static final int PRIORITY = 75; // same as the candidate name (9.12)

  private static final Pattern EMAIL =
      Pattern.compile(
          "(?<![\\p{L}\\p{N}._%+-])([\\p{L}\\p{N}._%+-]{1,64})@[\\p{L}\\p{N}.-]{1,253}");
  private static final Pattern LINKEDIN =
      Pattern.compile("linkedin\\.com/in/([\\p{L}\\p{N}_-]{3,100})");
  private static final Pattern PERSONAL_DOMAIN =
      Pattern.compile(
          "(?<![\\p{L}\\p{N}.-])(\\p{L}{2,30}(?:-\\p{L}{2,30}){1,3})\\.(?:co\\.uk|me\\.uk|com|dev|net|org|me|io)(?![\\p{L}\\p{N}])");
  private static final Pattern LOCAL_SPLIT = Pattern.compile("[._+\\-0-9]+");
  private static final Pattern WORD = Pattern.compile("\\p{L}{2,30}");
  private static final Pattern CAMEL = Pattern.compile("(?<=\\p{Ll})(?=\\p{Lu})");

  private final Lexicon lexicon;
  private final CandidateNameDetector detector;

  public SeedHarvester(Leaves leaves) {
    this.lexicon = Objects.requireNonNull(leaves).lexicon();
    this.detector = leaves.nameDetector();
  }

  @Override
  public String id() {
    return ID;
  }

  /** Every occurrence (folded, word boundaries, 1..3 blanks or one line break between words) of a text-confirmed seed. */
  @Override
  public DetectorReport detect(DetectionInput input) {
    String text = input.text(), folded = TextFold.fold(text);
    List<DetectedSpan> out = new ArrayList<>();
    for (NameSeed seed : harvest(text, input.headerEnd(), input.hints())) {
      if (seed.source() == NameSeed.Source.HEADER_ZONE
          || detector.confirmedInText(text, seed) == null) continue;
      String body =
          String.join(
              "(?:[ \\t]{1,3}|[ \\t]{0,3}\\n[ \\t]{0,3})",
              seed.tokens().stream().map(t -> Pattern.quote(TextFold.fold(t))).toList());
      Matcher m =
          Pattern.compile("(?<![\\p{L}\\p{N}_])" + body + "(?![\\p{L}\\p{N}_])").matcher(folded);
      while (m.find())
        out.add(
            DetectedSpan.of(
                m.start(),
                m.end(),
                TokenType.CANDIDATE,
                PRIORITY,
                "seed-" + seed.source().name().toLowerCase(java.util.Locale.ROOT).replace('_', '-'),
                ID,
                null));
    }
    return DetectorReport.ran(ID, out);
  }

  /**
   * Seeds in source order EMAIL_LOCAL_PART, URL_SLUG, FILE_NAME, METADATA, HEADER_ZONE; duplicates (folded) removed.
   * E-mail and URL seeds come only from the candidate's own contact data: the header zone, the hyperlink targets and,
   * when the header zone has no e-mail, the first e-mail of the text (a referee's address is never a candidate seed).
   */
  public List<NameSeed> harvest(String text, int headerEnd, DocumentHints hints) {
    Map<String, NameSeed> out = new LinkedHashMap<>();
    String header = text.substring(0, headerEnd);
    List<String> sources =
        new ArrayList<>(); // the candidate's own contact data: header zone and link targets
    sources.add(header);
    for (String link : hints.linkTargets()) sources.add(link.replaceFirst("(?i)^mailto:", ""));
    Matcher first = EMAIL.matcher(text);
    if (!EMAIL.matcher(header).find() && first.find())
      sources.add(first.group()); // no e-mail in the header: the first one
    for (String s : sources) {
      Matcher m = EMAIL.matcher(s);
      while (m.find())
        add(out, NameSeed.Source.EMAIL_LOCAL_PART, List.of(LOCAL_SPLIT.split(m.group(1))));
    }
    for (String s : sources) {
      Matcher li = LINKEDIN.matcher(TextFold.fold(s));
      while (li.find()) add(out, NameSeed.Source.URL_SLUG, List.of(li.group(1).split("[-_]")));
      Matcher pd = PERSONAL_DOMAIN.matcher(TextFold.fold(s));
      while (pd.find()) add(out, NameSeed.Source.URL_SLUG, List.of(pd.group(1).split("-")));
    }
    if (hints.fileName() != null) {
      String base = hints.fileName().replaceFirst("\\.[A-Za-z0-9]{1,5}$", "");
      List<String> parts = new ArrayList<>();
      for (String p : base.split("[_\\-.\\s]+")) parts.addAll(List.of(CAMEL.split(p)));
      add(out, NameSeed.Source.FILE_NAME, parts);
    }
    for (String value : hints.metadataValues())
      add(out, NameSeed.Source.METADATA, List.of(value.split("[\\s,;/]+")));
    for (String line : text.substring(0, headerEnd).split("\n", -1)) {
      List<String> tokens = detector.nameShape(line);
      if (tokens != null) add(out, NameSeed.Source.HEADER_ZONE, tokens);
    }
    return List.copyOf(out.values());
  }

  /** Keep words of letters only that are not noise, role, heading or allowlisted words; 2..4 left -> one seed. */
  private void add(Map<String, NameSeed> out, NameSeed.Source source, List<String> raw) {
    List<String> tokens = new ArrayList<>();
    for (String r : raw) {
      if (!WORD.matcher(r).matches()) continue;
      String f = TextFold.fold(r);
      if (f.length() < 2 || lexicon.isSeedNoise(f) || lexicon.isAllowlisted(f)) continue;
      tokens.add(
          Character.toUpperCase(r.charAt(0)) + r.substring(1).toLowerCase(java.util.Locale.ROOT));
    }
    if (tokens.size() < 2 || tokens.size() > 4) return;
    String key = TextFold.fold(String.join(" ", tokens));
    out.putIfAbsent(key, new NameSeed(tokens, source));
  }
}
