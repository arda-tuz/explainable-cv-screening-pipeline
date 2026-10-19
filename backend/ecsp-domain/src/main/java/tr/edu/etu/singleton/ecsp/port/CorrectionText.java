package tr.edu.etu.singleton.ecsp.port;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import tr.edu.etu.singleton.ecsp.spec.Violation;

/**
 * Pattern: Verified Oracle (Corrector) - PAT-20; Sanitized Channel (trusted, Java-derived input) - PAT-21.
 * The ONLY way to obtain corrective prompt text. Rendered from Violation.code, .path and .knownId (each re-validated
 * against a fixed pattern) plus constant hints; never from Violation.message, never CV content, never LLM output.
 */
public final class CorrectionText {

  public static final int MAX_LISTED = 20;
  private static final Pattern CODE = Pattern.compile("[A-Z][A-Z_]{1,40}");

  /** JSONPath-like paths built by verifiers and by the schema check: $, .name, [index], [*] only. */
  private static final Pattern PATH =
      Pattern.compile("\\$(?:\\.[a-z][a-z0-9_]{0,39}|\\[[0-9]{1,3}\\]|\\[\\*\\])*");

  /** ECSP-generated ids only: requirement R#, fact S#/E#/D#/P#, rubric key, contribution ref C:key. */
  private static final Pattern KNOWN_ID =
      Pattern.compile("R[1-9][0-9]{0,3}|[SEDP][1-9][0-9]{0,2}|(?:C:)?[a-z][a-z0-9_]{0,39}");

  static final Map<String, String> HINTS =
      Map.ofEntries(
          Map.entry(
              "EVIDENCE_NOT_FOUND",
              "Every evidence value must be a passage copied character for character from the CV"
                  + " text; omit any item for which no such passage exists."),
          Map.entry(
              "MISSING_REQUIREMENT",
              "Return exactly one entry for every requirement id listed in the posting."),
          Map.entry("UNKNOWN_REQUIREMENT", "Use only requirement ids that appear in the posting."),
          Map.entry("DUPLICATE_REQUIREMENT", "Return each requirement id only once."),
          Map.entry("SCORE_OUT_OF_RANGE", "Every score must be an integer from 0 to 10."),
          Map.entry("UNKNOWN_CRITERION", "Use only criterion ids that appear in the rubric."),
          Map.entry(
              "MISSING_CRITERION",
              "Return exactly one entry for every criterion id in the rubric."),
          Map.entry("DUPLICATE_CRITERION", "Return each criterion id only once."),
          Map.entry(
              "UNGROUNDED_CLAIM",
              "Use only ids and numbers that appear in the provided data, and give every strength"
                  + " and gap at least one id."),
          Map.entry(
              "FORBIDDEN_TERM",
              "Do not recommend a decision and do not mention or infer personal characteristics"
                  + " such as gender, age or family status."),
          Map.entry(
              "LENGTH_EXCEEDED",
              "Keep every text within the stated word, sentence and length limits."),
          Map.entry("SCHEMA", "Follow the JSON schema exactly."));

  private final String text;

  private CorrectionText(String text) {
    this.text = text;
  }

  public static CorrectionText from(List<Violation> violations) {
    if (violations.isEmpty()) throw new IllegalArgumentException("nothing to correct");
    StringBuilder sb = new StringBuilder("Your previous answer was rejected for these reasons:\n");
    Set<String> codes = new LinkedHashSet<>();
    violations.stream()
        .limit(MAX_LISTED)
        .forEach(
            v -> {
              String code = CODE.matcher(v.code()).matches() ? v.code() : "SCHEMA";
              String path = PATH.matcher(v.path()).matches() ? v.path() : "$";
              String id =
                  v.knownId() != null && KNOWN_ID.matcher(v.knownId()).matches()
                      ? " (" + v.knownId() + ")"
                      : "";
              codes.add(code);
              sb.append("- ").append(code).append(" at ").append(path).append(id).append('\n');
            });
    if (violations.size() > MAX_LISTED)
      sb.append("- and ").append(violations.size() - MAX_LISTED).append(" more\n");
    for (String code : codes) {
      String hint = HINTS.get(code);
      if (hint != null) sb.append(hint).append('\n');
    }
    return new CorrectionText(
        sb.append("Return a corrected, complete JSON object that conforms to the schema.")
            .toString());
  }

  public String text() {
    return text;
  }

  @Override
  public boolean equals(Object o) {
    return o instanceof CorrectionText c && text.equals(c.text);
  }

  @Override
  public int hashCode() {
    return text.hashCode();
  }

  @Override
  public String toString() {
    return "CorrectionText[" + text.length() + " chars]";
  }
}
