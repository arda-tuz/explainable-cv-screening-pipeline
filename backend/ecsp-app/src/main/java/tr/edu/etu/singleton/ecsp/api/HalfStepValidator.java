package tr.edu.etu.singleton.ecsp.api;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

public final class HalfStepValidator implements ConstraintValidator<HalfStep, Double> {
  @Override
  public boolean isValid(Double value, ConstraintValidatorContext context) {
    return value == null
        || (Double.isFinite(value)
            && Math.rint(value * 2.0) == value * 2.0); // null: @NotNull reports it
  }
}
