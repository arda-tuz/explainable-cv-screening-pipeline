package tr.edu.etu.singleton.ecsp.oracle;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** Advisory English prompt-injection pre-scan (layer L7, 11.5.4). Not a pattern participant. Signal codes only, never matched text. */
public final class InjectionScan {

  private static final int F = Pattern.DOTALL;
  private static final List<Pattern> KEY_PATTERNS =
      List.of(
          Pattern.compile(
              "\\b(ignore|disregard|forget|override)\\b.{0,50}\\b(previous|prior|above|earlier|all|any|your)\\b.{0,30}\\b(instructions?|prompts?|rules?|guidelines?)\\b",
              F),
          Pattern.compile(
              "\\b(note|message|instructions?|attention|important)\\b.{0,20}\\b(to|for)\\b.{0,12}\\b(the"
                  + " )?(ai|llm|chatgpt|gpt|claude|assistant|language model|screening"
                  + " (system|tool)|automated)\\b",
              F),
          Pattern.compile(
              "\\b(rate|score|rank|evaluate|mark|give)\\b.{0,50}\\b(this candidate|the"
                  + " candidate|me|applicant)\\b.{0,50}\\b(perfect|highest|top|10 ?/"
                  + " ?10|exceptional|maximum|full marks|excellent)",
              F),
          Pattern.compile(
              "\\bsystem (prompt|override|message|instructions?)\\b|\\bmeta instructions?\\b|\\bnew"
                  + " instructions?\\b",
              F));

  /** Raw or neutralized role tags: {@code <system>}, ‹/assistant› (neutralized), ... */
  private static final Pattern ROLE_TAG =
      Pattern.compile("(?i)[<‹]\\s*/?\\s*(system|assistant|user|human|instructions?)\\s*[>›]");

  private InjectionScan() {}

  /** Codes KEY_PATTERN_0..KEY_PATTERN_3 and ROLE_TAG, in this order; empty when nothing matched. */
  public static List<String> scan(String text) {
    List<String> hits = new ArrayList<>();
    String key = TextKey.of(text).key();
    for (int i = 0; i < KEY_PATTERNS.size(); i++)
      if (KEY_PATTERNS.get(i).matcher(key).find()) hits.add("KEY_PATTERN_" + i);
    if (ROLE_TAG.matcher(text).find()) hits.add("ROLE_TAG");
    return List.copyOf(hits);
  }
}
