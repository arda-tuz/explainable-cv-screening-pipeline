package tr.edu.etu.singleton.ecsp.api;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import tr.edu.etu.singleton.ecsp.posting.RubricCriterion;

@Schema(name = "RubricCriterion")
public record RubricCriterionDto(
    @NotNull
        @Pattern(
            regexp = "[a-z][a-z0-9_]{0,39}",
            message =
                "Use 1 to 40 lower-case letters, digits or underscores, starting with a letter.")
        String key,
    @NotBlank
        @Size(max = 80)
        @Pattern(regexp = ApiConstraints.SINGLE_LINE, message = ApiConstraints.SINGLE_LINE_MESSAGE)
        String label,
    @NotNull @Size(max = 500) String description,
    @NotNull @Min(0) @Max(100) Integer weightPct) {
  public RubricCriterion toDomain() {
    return new RubricCriterion(key, label, description, weightPct);
  }

  static RubricCriterionDto from(RubricCriterion c) {
    return new RubricCriterionDto(c.key(), c.label(), c.description(), c.weightPct());
  }
}
