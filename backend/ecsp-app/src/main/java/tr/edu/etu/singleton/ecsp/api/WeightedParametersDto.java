package tr.edu.etu.singleton.ecsp.api;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import tr.edu.etu.singleton.ecsp.posting.StrategyParameters;
import tr.edu.etu.singleton.ecsp.posting.WeightedParameters;

/** WEIGHTED_SKILL_MATCH and MUST_HAVE_FIRST parameters. Per-field 0..100 here; sum and redistribution: Specification (12.7). */
@Schema(name = "WeightedParameters")
public record WeightedParametersDto(
    @Schema(allowableValues = WeightedParameters.TYPE) String type,
    @NotNull @Min(0) @Max(100) Integer requiredWeightPct,
    @NotNull @Min(0) @Max(100) Integer preferredWeightPct,
    @NotNull @Min(0) @Max(100) Integer experienceWeightPct)
    implements StrategyParametersDto {
  public WeightedParametersDto {
    type = WeightedParameters.TYPE;
  } // fixed by the subtype (Jackson chose it by "type")

  @Override
  public StrategyParameters toDomain() {
    return new WeightedParameters(requiredWeightPct, preferredWeightPct, experienceWeightPct);
  }
}
