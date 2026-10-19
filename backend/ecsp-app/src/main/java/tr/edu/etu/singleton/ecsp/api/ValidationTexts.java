package tr.edu.etu.singleton.ecsp.api;

import jakarta.validation.ConstraintViolation;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.Map;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.validation.FieldError;

/** Bean Validation failure -> FieldErrorDto (15.4.3). Never reads or prints the rejected value. Not pattern code. */
final class ValidationTexts {
  private ValidationTexts() {}

  static FieldErrorDto fieldError(String field, FieldError fe) {
    boolean collection =
        fe.getRejectedValue() instanceof Collection<?>; // the only use of the rejected value
    Map<String, Object> attrs =
        fe.contains(ConstraintViolation.class)
            ? attributes(fe.unwrap(ConstraintViolation.class))
            : Map.of();
    return entry(field, fe.getCode(), attrs, collection);
  }

  /** unwrap() gives a raw ConstraintViolation, the wildcard keeps getAttributes() typed. */
  private static Map<String, Object> attributes(ConstraintViolation<?> violation) {
    return violation.getConstraintDescriptor().getAttributes();
  }

  static FieldErrorDto parameterError(String parameter, MessageSourceResolvable error) {
    String code =
        error.getCodes() == null || error.getCodes().length == 0
            ? null
            : error.getCodes()[error.getCodes().length - 1]; // last code = constraint simple name
    return entry(parameter, code, Map.of(), false);
  }

  private static FieldErrorDto entry(
      String field, String constraint, Map<String, Object> attrs, boolean collection) {
    String c = constraint == null ? "" : constraint;
    return switch (c) {
      case "NotNull", "NotBlank", "NotEmpty" ->
          new FieldErrorDto(field, "ERR-FIELD-REQUIRED", "This field is required.");
      case "Size" ->
          collection
              ? new FieldErrorDto(
                  field, "ERR-FIELD-TOO-MANY", "At most " + number(attrs.get("max")) + " entries.")
              : new FieldErrorDto(
                  field,
                  "ERR-FIELD-TOO-LONG",
                  "At most " + number(attrs.get("max")) + " characters.");
      case "Min" ->
          new FieldErrorDto(
              field,
              "ERR-FIELD-OUT-OF-RANGE",
              "Must be at least " + number(attrs.get("value")) + ".");
      case "Max", "DecimalMax" ->
          new FieldErrorDto(
              field,
              "ERR-FIELD-OUT-OF-RANGE",
              "Must be at most " + number(attrs.get("value")) + ".");
      case "Positive" -> new FieldErrorDto(field, "ERR-FIELD-OUT-OF-RANGE", "Must be 1 or more.");
      case "Pattern", "HalfStep" ->
          new FieldErrorDto(
              field,
              "ERR-FIELD-FORMAT",
              attrs.get("message") instanceof String m && !m.startsWith("{")
                  ? m
                  : "The value has the wrong format.");
      default -> new FieldErrorDto(field, "ERR-FIELD-FORMAT", "The value is not valid.");
    };
  }

  /** 30 -> "30", "50.0" -> "50", 0.5 -> "0.5". */
  private static String number(Object value) {
    if (value == null) return "?";
    BigDecimal d = new BigDecimal(value.toString()).stripTrailingZeros();
    return d.scale() <= 0 ? d.toBigInteger().toString() : d.toPlainString();
  }
}
