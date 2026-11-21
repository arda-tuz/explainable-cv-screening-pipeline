package tr.edu.etu.singleton.ecsp.api;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import tr.edu.etu.singleton.ecsp.posting.RubricParameters;
import tr.edu.etu.singleton.ecsp.posting.StrategyParameters;

/** LLM_RUBRIC parameters; empty criteria pass (ERR-RUBRIC-EMPTY, domain); at most RubricParameters.MAX_CRITERIA (10). */
@Schema(name = "RubricParameters")
public record RubricParametersDto(
    @Schema(allowableValues = RubricParameters.TYPE) String type,
    @NotNull @Size(max = 10) List<@NotNull @Valid RubricCriterionDto> criteria)
    implements StrategyParametersDto {
  public RubricParametersDto {
    type = RubricParameters.TYPE;
  }

  @Override
  public StrategyParameters toDomain() {
    return new RubricParameters(criteria.stream().map(RubricCriterionDto::toDomain).toList());
  }
}
