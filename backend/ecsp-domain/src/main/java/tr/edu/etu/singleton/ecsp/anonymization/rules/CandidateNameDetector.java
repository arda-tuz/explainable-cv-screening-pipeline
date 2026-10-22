package tr.edu.etu.singleton.ecsp.anonymization.rules;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds the candidate's own name in the document itself (labeled field, header scoring, e-mail local part).
 * Dictionaries only add score. Stateless; holds the immutable lexicon.
 */
public final class CandidateNameDetector {

  public static final int HEADER_LINES = 12;
  public static final double HEADER_MIN_SCORE = 5.0;
  public static final double HEADER_MIN_MARGIN = 1.5;
  public static final double HEADER_SCORE_FOR_FULL_CONFIDENCE = 12.0;
  public static final double LABEL_CONFIDENCE = 0.95;
  public static final double EMAIL_CONFIDENCE = 0.5;
  public static final double SEED_CONFIDENCE = 0.7;
  public static final double SEED_FEATURE = 3.0;

  private static final Set<String> PARTICLES =
      Set.of(
          "van", "von", "de", "del", "der", "den", "da", "di", "du", "bin", "ibn", "el", "al",
          "ben", "la", "le");
  private static final Pattern CAP =
      Pattern.compile("\\p{Lu}\\p{Ll}{1,30}(?:[-'\\u2019]\\p{L}{1,30})?");
  private static final Pattern CAPS = Pattern.compile("\\p{Lu}{2,30}(?:[-'\\u2019]\\p{Lu}{1,30})?");
  private static final Pattern INITIAL = Pattern.compile("\\p{Lu}\\.");
  private static final Pattern HEADER_FORBIDDEN =
      Pattern.compile("[\\d@:/|\\u2022\\u00B7,;()\\[\\]]");
  private static final Pattern EMAIL_SPLIT = Pattern.compile("[._+\\-0-9]+");

  private final Lexicon lexicon;

  public CandidateNameDetector(Lexicon lexicon) {
    this.lexicon = Objects.requireNonNull(lexicon);
  }

  /** Document-only detection (no seeds): used for sections and by tests. */
  public NameProfile detect(String normalizedText) {
    return detect(normalizedText, List.of());
  }

  /**
   * Order (first hit wins, 9.10.1): labeled field; header scoring (seed tokens add SEED_FEATURE); a seed confirmed by
   * the text; the e-mail local part; none.
   */
  public NameProfile detect(String normalizedText, List<NameSeed> seeds) {
    List<String> maiden = maidenTokens(normalizedText);
    Matcher label = PiiPatterns.LABELED_NAME.matcher(normalizedText);
    while (label.find()) {
      List<String> tokens = nameTokens(label.group(1).strip());
      if (tokens != null)
        return new NameProfile(tokens, maiden, LABEL_CONFIDENCE, NameProfile.Source.LABEL);
    }
    String emailLocal = firstEmailLocalPart(normalizedText);
    Set<String> seedTokens = new HashSet<>();
    for (NameSeed seed : seeds)
      if (seed.source() != NameSeed.Source.HEADER_ZONE)
        for (String t : seed.tokens()) seedTokens.add(TextFold.fold(t));
    List<String> lines =
        Arrays.stream(normalizedText.split("\n"))
            .map(String::strip)
            .filter(l -> !l.isEmpty())
            .toList();
    double best = Double.NEGATIVE_INFINITY, second = Double.NEGATIVE_INFINITY;
    List<String> bestTokens = null;
    for (int i = 0; i < Math.min(HEADER_LINES, lines.size()); i++) {
      String line = lines.get(i);
      if (line.length() > 40 || HEADER_FORBIDDEN.matcher(line).find()) continue;
      List<String> tokens = nameTokens(line);
      if (tokens == null) continue;
      double score = headerScore(i, line, tokens, emailLocal, seedTokens);
      if (score > best) {
        second = best;
        best = score;
        bestTokens = tokens;
      } else if (score > second) second = score;
    }
    if (bestTokens != null && best >= HEADER_MIN_SCORE && best - second >= HEADER_MIN_MARGIN)
      return new NameProfile(
          bestTokens,
          maiden,
          Math.min(0.99, best / HEADER_SCORE_FOR_FULL_CONFIDENCE),
          NameProfile.Source.HEADER);
    for (NameSeed seed : seeds) {
      List<String> confirmed = confirmedInText(normalizedText, seed);
      if (confirmed != null)
        return new NameProfile(confirmed, maiden, SEED_CONFIDENCE, NameProfile.Source.SEED);
    }
    if (emailLocal != null) {
      List<String> parts =
          Arrays.stream(EMAIL_SPLIT.split(emailLocal)).filter(p -> p.length() >= 3).toList();
      if (parts.size() >= 2 && parts.size() <= 3) {
        List<String> tokens =
            parts.stream().map(p -> Character.toUpperCase(p.charAt(0)) + p.substring(1)).toList();
        return new NameProfile(
            tokens, maiden, EMAIL_CONFIDENCE, NameProfile.Source.EMAIL_LOCAL_PART);
      }
    }
    return NameProfile.none(maiden);
  }

  /**
   * A seed is confirmed iff every token occurs in the text as a whole word whose first letter is upper case (case and
   * diacritics folded for the comparison); the result uses the text's own spelling of the first occurrence.
   */
  public List<String> confirmedInText(String normalizedText, NameSeed seed) {
    String folded = TextFold.fold(normalizedText);
    List<String> spelled = new ArrayList<>();
    for (String token : seed.tokens()) {
      Matcher m =
          Pattern.compile(
                  "(?<![\\p{L}\\p{N}_])"
                      + Pattern.quote(TextFold.fold(token))
                      + "(?![\\p{L}\\p{N}_])")
              .matcher(folded);
      String found = null;
      while (m.find() && found == null)
        if (Character.isUpperCase(normalizedText.charAt(m.start())))
          found = normalizedText.substring(m.start(), m.end());
      if (found == null) return null;
      spelled.add(found);
    }
    return nameTokens(String.join(" ", spelled));
  }

  /** The name-shape test of the header scoring (2..4 counted tokens, ...), public for the seed harvester; null if not a name. */
  public List<String> nameShape(String line) {
    String l = line.strip();
    if (l.isEmpty() || l.length() > 40 || HEADER_FORBIDDEN.matcher(l).find()) return null;
    return nameTokens(l);
  }

  /** Header score: position, dictionaries, e-mail and seed features, ALL CAPS. Maximum 16. */
  private double headerScore(
      int index, String line, List<String> tokens, String emailLocal, Set<String> seedTokens) {
    List<String> counted =
        tokens.stream()
            .filter(t -> !isParticle(t) && !isInitial(t))
            .map(t -> TextFold.fold(t))
            .toList();
    double score = Math.max(0.0, 3.0 - 0.5 * index);
    if (lexicon.isFirstName(counted.get(0))) score += 3.0;
    if (lexicon.isSurname(counted.get(counted.size() - 1))) score += 2.0;
    if (emailLocal != null
        && counted.stream().anyMatch(t -> t.length() > 2 && emailLocal.contains(t))) score += 4.0;
    if (counted.stream().anyMatch(t -> t.length() > 2 && seedTokens.contains(t)))
      score += SEED_FEATURE;
    if (line.equals(line.toUpperCase(Locale.ROOT))) score += 1.0;
    return score;
  }

  /** 2..4 counted tokens, each Capitalized, ALL CAPS or an initial, particles between them, none a role or heading word. */
  private List<String> nameTokens(String value) {
    String[] raw = value.split("[ \\t]+");
    List<String> tokens = new ArrayList<>();
    int counted = 0;
    for (int i = 0; i < raw.length; i++) {
      String t = raw[i];
      boolean particle = isParticle(t) && i > 0 && i < raw.length - 1;
      if (particle) {
        tokens.add(t);
        continue;
      }
      if (!(CAP.matcher(t).matches() || CAPS.matcher(t).matches() || INITIAL.matcher(t).matches()))
        return null;
      String folded = TextFold.fold(t.replace(".", ""));
      if (lexicon.isRoleWord(folded)
          || lexicon.isSectionHeading(folded)
          || lexicon.isOrgWord(folded)) return null;
      if (!isInitial(t)) counted++;
      tokens.add(t);
    }
    if (counted < 2 || counted > 4 || isInitial(tokens.get(tokens.size() - 1))) return null;
    return tokens;
  }

  private static String firstEmailLocalPart(String text) {
    Matcher m = PiiPatterns.EMAIL.matcher(text);
    return m.find() ? TextFold.fold(m.group().substring(0, m.group().indexOf('@'))) : null;
  }

  private static List<String> maidenTokens(String text) {
    Matcher m = PiiPatterns.MAIDEN_VALUE.matcher(text);
    if (!m.find()) return List.of();
    List<String> out = new ArrayList<>();
    for (int g = 1; g <= 2; g++) if (m.group(g) != null) out.add(m.group(g));
    return out;
  }

  static boolean isParticle(String token) {
    return PARTICLES.contains(token);
  }

  static boolean isInitial(String token) {
    return INITIAL.matcher(token).matches();
  }
}
