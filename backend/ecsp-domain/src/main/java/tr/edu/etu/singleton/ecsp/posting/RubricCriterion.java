package tr.edu.etu.singleton.ecsp.posting;

import static tr.edu.etu.singleton.ecsp.kernel.Invariants.*;

import java.util.regex.Pattern;

public record RubricCriterion(String key, String label, String description, int weightPct) {
  public static final Pattern KEY = Pattern.compile("[a-z][a-z0-9_]{0,39}");

  public RubricCriterion {
    matches(key, KEY, "RubricCriterion.key");
    label =
        singleLine(notNull(label, "RubricCriterion.label").strip(), 80, "RubricCriterion.label");
    description =
        maxLength(
            notNull(description, "RubricCriterion.description").strip(),
            500,
            "RubricCriterion.description");
    // weightPct unchecked: PostingRules.RUBRIC_WEIGHTS_SUM_100 (non-negative, sum 100) explains it
    // (R-DM-2)
  }
}
