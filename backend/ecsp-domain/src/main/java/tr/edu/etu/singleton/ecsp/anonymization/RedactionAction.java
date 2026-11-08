package tr.edu.etu.singleton.ecsp.anonymization;

import java.net.URL;
import tr.edu.etu.singleton.ecsp.anonymization.rules.NeutralWording;
import tr.edu.etu.singleton.ecsp.anonymization.rules.Span;

/** The three redaction operations; chosen by an exhaustive switch over TokenType (Strategy rejected for redaction operators, 4.29.1 row 21). */
sealed interface RedactionAction {
  record Token(String placeholder) implements RedactionAction {}

  record Neutral(String word) implements RedactionAction {}

  record Remove() implements RedactionAction {}

  static RedactionAction forSpan(Span span, String text) {
    return switch (span.type()) {
      case GENDERED_TERM -> {
        String word = NeutralWording.replacement(span, text);
        yield word.isEmpty() ? new Remove() : new Neutral(word);
      }
      case IMAGE ->
          throw new IllegalStateException("ERR-ANON-IMAGE-SPAN"); // images never appear in text
      case CANDIDATE,
          PERSON,
          EMAIL,
          PHONE,
          ADDRESS,
          DATE_OF_BIRTH,
          AGE,
          URL,
          ID_NUMBER,
          PROTECTED_FIELD ->
          new Token(span.type().placeholder().orElseThrow());
    };
  }
}
