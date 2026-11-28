package tr.edu.etu.singleton.ecsp.api;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** minYearsExperience is a multiple of 0.5 (13.3, 5.4.3). */
@Documented
@Constraint(validatedBy = HalfStepValidator.class)
@Target({ElementType.FIELD, ElementType.METHOD, ElementType.PARAMETER, ElementType.TYPE_USE})
@Retention(RetentionPolicy.RUNTIME)
public @interface HalfStep {
  String message() default "Use steps of 0.5 (for example 2 or 2.5).";

  Class<?>[] groups() default {};

  Class<? extends Payload>[] payload() default {};
}
