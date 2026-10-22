package tr.edu.etu.singleton.ecsp.anonymization.rules;

import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The single home of the GENDERED_TERM vocabulary: which matches are removed (titles) and which neutral word
 * replaces the others (pronouns, gendered nouns, life events). Span carries no replacement text; the Redactor asks
 * here with the rule id, the text and the span (the following word decides "her" -> their / them).
 */
public final class NeutralWording {

  private NeutralWording() {}

  /** Folded English gendered nouns -> neutral nouns. "actor" and "steward" are deliberately absent. */
  public static final Map<String, String> GENDERED_NOUNS_EN =
      Map.ofEntries(
          Map.entry("chairman", "chair"),
          Map.entry("chairwoman", "chair"),
          Map.entry("chairmen", "chairs"),
          Map.entry("chairwomen", "chairs"),
          Map.entry("salesman", "salesperson"),
          Map.entry("saleswoman", "salesperson"),
          Map.entry("salesmen", "salespeople"),
          Map.entry("saleswomen", "salespeople"),
          Map.entry("businessman", "businessperson"),
          Map.entry("businesswoman", "businessperson"),
          Map.entry("businessmen", "businesspeople"),
          Map.entry("businesswomen", "businesspeople"),
          Map.entry("waiter", "server"),
          Map.entry("waitress", "server"),
          Map.entry("waiters", "servers"),
          Map.entry("waitresses", "servers"),
          Map.entry("actress", "performer"),
          Map.entry("actresses", "performers"),
          Map.entry("stewardess", "flight attendant"),
          Map.entry("stewardesses", "flight attendants"),
          Map.entry("policeman", "police officer"),
          Map.entry("policewoman", "police officer"),
          Map.entry("policemen", "police officers"),
          Map.entry("policewomen", "police officers"),
          Map.entry("fireman", "firefighter"),
          Map.entry("firemen", "firefighters"),
          Map.entry("foreman", "supervisor"),
          Map.entry("forewoman", "supervisor"),
          Map.entry("foremen", "supervisors"),
          Map.entry("craftsman", "craftsperson"),
          Map.entry("craftswoman", "craftsperson"),
          Map.entry("craftsmen", "craftspeople"),
          Map.entry("spokesman", "spokesperson"),
          Map.entry("spokeswoman", "spokesperson"),
          Map.entry("spokesmen", "spokespeople"),
          Map.entry("spokeswomen", "spokespeople"),
          Map.entry("headmaster", "head teacher"),
          Map.entry("headmistress", "head teacher"),
          Map.entry("husband", "spouse"),
          Map.entry("wife", "spouse"),
          Map.entry("husbands", "spouses"),
          Map.entry("wives", "spouses"),
          Map.entry("boyfriend", "partner"),
          Map.entry("girlfriend", "partner"),
          Map.entry("fiance", "partner"),
          Map.entry("fiancee", "partner"));

  /** Folded life-event phrases -> neutral wording. */
  public static final Map<String, String> LIFE_EVENTS =
      Map.ofEntries(
          Map.entry("maternity leave", "extended leave"),
          Map.entry("paternity leave", "extended leave"),
          Map.entry("parental leave", "extended leave"),
          Map.entry("pregnancy leave", "extended leave"),
          Map.entry("pregnancy", "extended leave"));

  /** After "her" / "his", one of these (or punctuation, or the end of the line) means object / independent form. */
  static final Set<String> FUNCTION_WORDS =
      Set.of(
          "and",
          "or",
          "but",
          "nor",
          "to",
          "for",
          "with",
          "on",
          "in",
          "at",
          "by",
          "from",
          "of",
          "about",
          "as",
          "into",
          "onto",
          "over",
          "after",
          "before",
          "during",
          "when",
          "while",
          "if",
          "that",
          "than",
          "then",
          "so",
          "because",
          "up",
          "out",
          "off",
          "back",
          "again",
          "the",
          "a",
          "an",
          "this",
          "these",
          "those",
          "too",
          "also",
          "very",
          "well",
          "now",
          "here",
          "there",
          "today",
          "yesterday",
          "how",
          "what",
          "why",
          "where",
          "who");

  private static final Map<String, String> VERB_AGREEMENT =
      Map.of(
          "is", "are", "was", "were", "has", "have", "does", "do", "isn't", "aren't", "wasn't",
          "weren't", "hasn't", "haven't", "doesn't", "don't");

  /** Replacement for a GENDERED_TERM span; "" means remove (Redactor then also drops one following blank). */
  public static String replacement(Span span, String text) {
    String matched = text.substring(span.start(), span.end());
    return switch (span.ruleId()) {
      case "titles-en" -> "";
      case "pronouns-en" -> pronoun(matched, text, span.end());
      case "gendered-nouns-en" -> withCase(matched, lookup(GENDERED_NOUNS_EN, matched));
      case "life-event" -> withCase(matched, lookup(LIFE_EVENTS, matched));
      default -> throw new IllegalStateException("ERR-ANON-NO-NEUTRAL-WORD: " + span.ruleId());
    };
  }

  private static String lookup(Map<String, String> table, String matched) {
    String key = TextFold.fold(matched).replaceAll("[ \\t]+", " ");
    String word = table.get(key);
    if (word == null) throw new IllegalStateException("ERR-ANON-NO-NEUTRAL-WORD");
    return word;
  }

  static String pronoun(String matched, String text, int end) {
    int cut = 0;
    while (cut < matched.length() && Character.isLetter(matched.charAt(cut))) cut++;
    String word = matched.substring(0, cut), rest = matched.substring(cut);
    String w = word.toLowerCase(Locale.ROOT);
    String neutral =
        switch (w) {
          case "he", "she" -> "they";
          case "him" -> "them";
          case "himself", "herself" -> "themselves";
          case "hers" -> "theirs";
          case "his" -> possessiveFollows(text, end) ? "their" : "theirs";
          case "her" -> possessiveFollows(text, end) ? "their" : "them";
          default -> throw new IllegalStateException("ERR-ANON-NO-NEUTRAL-WORD");
        };
    return withCase(word, neutral) + agreement(rest);
  }

  /** "'s" -> "'re", "'d"/"'ll" kept; " is" -> " are" etc. (verb keeps its own case). */
  private static String agreement(String rest) {
    if (rest.isEmpty()) return "";
    if (!Character.isWhitespace(rest.charAt(0))) { // contraction, apostrophe kept as written
      String suffix = rest.substring(1).toLowerCase(Locale.ROOT);
      return suffix.equals("s") ? rest.charAt(0) + "re" : rest;
    }
    int v = 0;
    while (v < rest.length() && Character.isWhitespace(rest.charAt(v))) v++;
    String verb = rest.substring(v);
    String normalizedVerb =
        verb.toLowerCase(Locale.ROOT)
            .replace('’', '\'')
            .replace('‘', '\'')
            .replace('ʼ', '\'')
            .replace('`', '\'')
            .replace('´', '\'');
    String agreed = VERB_AGREEMENT.get(normalizedVerb);
    return rest.substring(0, v) + (agreed == null ? verb : withCase(verb, agreed));
  }

  private static boolean possessiveFollows(String text, int end) {
    String next = TextWords.nextWord(text, end);
    int i = end;
    while (i < text.length() && (text.charAt(i) == ' ' || text.charAt(i) == '\t')) i++;
    boolean letterNext = i < text.length() && Character.isLetter(text.charAt(i));
    return letterNext && !FUNCTION_WORDS.contains(next);
  }

  /** ALL CAPS stays ALL CAPS, Capitalized stays Capitalized, else lower case. */
  static String withCase(String original, String replacement) {
    String letters = original.replaceAll("[^\\p{L}]", "");
    if (letters.length() > 1 && letters.equals(letters.toUpperCase(Locale.ROOT)))
      return replacement.toUpperCase(Locale.ROOT);
    if (!letters.isEmpty() && Character.isUpperCase(letters.charAt(0)))
      return Character.toUpperCase(replacement.charAt(0)) + replacement.substring(1);
    return replacement;
  }
}
