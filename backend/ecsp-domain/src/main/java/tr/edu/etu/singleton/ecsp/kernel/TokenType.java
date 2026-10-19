package tr.edu.etu.singleton.ecsp.kernel;

import java.util.Optional;

public enum TokenType {
  CANDIDATE("[CANDIDATE]"),
  PERSON("[PERSON]"),
  EMAIL("[EMAIL]"),
  PHONE("[PHONE]"),
  ADDRESS("[ADDRESS]"),
  DATE_OF_BIRTH("[DATE_OF_BIRTH]"),
  AGE("[AGE]"),
  URL("[URL]"),
  ID_NUMBER("[ID_NUMBER]"),
  PROTECTED_FIELD("[REDACTED]"),
  GENDERED_TERM(null),
  IMAGE(null);

  private final String
      placeholder; // nullable: GENDERED_TERM is replaced by a neutral word, IMAGE is removed

  TokenType(String placeholder) {
    this.placeholder = placeholder;
  }

  /** The bracket token rendered into the anonymized text; empty for GENDERED_TERM and IMAGE. */
  public Optional<String> placeholder() {
    return Optional.ofNullable(placeholder);
  }
}
