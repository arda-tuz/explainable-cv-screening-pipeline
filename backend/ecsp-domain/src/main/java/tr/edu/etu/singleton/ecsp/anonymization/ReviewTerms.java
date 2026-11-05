package tr.edu.etu.singleton.ecsp.anonymization;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import tr.edu.etu.singleton.ecsp.anonymization.rules.TextFold;
import tr.edu.etu.singleton.ecsp.anonymization.rules.TextNormalizer;

/**
 * The one rule set for reviewer-supplied extra terms (UC-01 8a CONFIRM, DEC-PAT-32): used by the facade to report
 * field errors (13.7.1 R0) and re-checked by Anonymizer.redactExtraTerms. Reports indexes only, never a term (PII, J-9).
 */
public final class ReviewTerms {

  public static final int MAX_TERMS = 20;
  public static final int MIN_CHARS = 2;
  public static final int MAX_CHARS = 100;
  public static final String ERROR = "ERR-REVIEW-TERM-INVALID";

  private ReviewTerms() {}

  /** Ascending indexes of the invalid terms (rules 1-7 of 9.17.2); empty = every term valid (also for an empty list). */
  public static List<Integer> invalidIndexes(List<String> terms) {
    Objects.requireNonNull(terms);
    List<Integer> invalid = new ArrayList<>();
    Set<String> seen = new HashSet<>();
    for (int i = 0; i < terms.size(); i++) {
      String raw = terms.get(i);
      String t = raw == null ? null : normalize(raw);
      boolean ok =
          i < MAX_TERMS
              && t != null
              && t.length() >= MIN_CHARS
              && t.length() <= MAX_CHARS
              && t.indexOf('\n') < 0
              && t.indexOf('[') < 0
              && t.indexOf(']') < 0
              && t.codePoints().anyMatch(Character::isLetterOrDigit);
      if (ok && !seen.add(TextFold.fold(t))) ok = false; // a later fold duplicate is invalid
      if (!ok) invalid.add(i);
    }
    return List.copyOf(invalid);
  }

  /** The form that is matched and fingerprinted: TextNormalizer.normalize, strip, inner blanks collapsed to one space. */
  public static String normalize(String raw) {
    return TextNormalizer.normalize(raw).strip().replaceAll("[ \\t]+", " ");
  }
}
