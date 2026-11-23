package tr.edu.etu.singleton.ecsp.e2e.support;

import java.util.Objects;

/**
 * One planted value of the SC-2 oracle (18.10.3): the CV it belongs to, its kind, the value, how it is matched and
 * whether a hit fails the sweep. Not pattern code.
 */
public record Canary(String cvId, Kind kind, String value, Match match, boolean failOnLeak) {

  /** The kinds of 18.10.3. */
  public enum Kind {
    NAME_FULL,
    NAME_FIRST,
    NAME_LAST,
    EMAIL,
    PHONE,
    DOB,
    ADDRESS,
    URL,
    ID_NUMBER,
    META_AUTHOR,
    FILENAME,
    THIRD_PARTY_NAME,
    THIRD_PARTY_EMAIL,
    AGE_PHRASE,
    TITLE_GENDER,
    PRONOUN,
    GENDER_FIELD,
    MARITAL,
    MILITARY,
    NATIONALITY,
    DRIVING_LICENCE,
    CAREER_GAP_REASON,
    PHOTO
  }

  /** {@code FOLD}: substring after {@link PiiAssertions#fold}; {@code TOKEN}: whole word, case-insensitive; {@code
   * DIGITS}: the digits of the text contain the value; {@code PHOTO}: image block or base64 image data (CC-10). */
  public enum Match {
    FOLD,
    TOKEN,
    DIGITS,
    PHOTO
  }

  public Canary {
    Objects.requireNonNull(cvId);
    Objects.requireNonNull(kind);
    Objects.requireNonNull(value);
    Objects.requireNonNull(match);
  }

  @Override
  public String toString() { // never the planted value
    return "Canary[" + cvId + ", " + kind + ", " + match + ", " + value.length() + " chars]";
  }
}
