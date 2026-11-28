package tr.edu.etu.singleton.ecsp.api;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import io.swagger.v3.oas.annotations.media.DiscriminatorMapping;
import io.swagger.v3.oas.annotations.media.Schema;
import tr.edu.etu.singleton.ecsp.posting.RubricParameters;
import tr.edu.etu.singleton.ecsp.posting.StrategyParameters;
import tr.edu.etu.singleton.ecsp.posting.WeightedParameters;

/** posting.StrategyParameters on the wire: discriminator "type" first (J-API-8). */
@JsonTypeInfo(
    use = JsonTypeInfo.Id.NAME,
    include = JsonTypeInfo.As.EXISTING_PROPERTY,
    property = "type",
    visible = true)
@JsonSubTypes({
  @JsonSubTypes.Type(value = WeightedParametersDto.class, name = WeightedParameters.TYPE),
  @JsonSubTypes.Type(value = RubricParametersDto.class, name = RubricParameters.TYPE)
})
@Schema(
    name = "StrategyParameters",
    oneOf = {WeightedParametersDto.class, RubricParametersDto.class},
    discriminatorProperty = "type",
    discriminatorMapping = {
      @DiscriminatorMapping(value = WeightedParameters.TYPE, schema = WeightedParametersDto.class),
      @DiscriminatorMapping(value = RubricParameters.TYPE, schema = RubricParametersDto.class)
    })
public sealed interface StrategyParametersDto permits WeightedParametersDto, RubricParametersDto {
  String type();

  StrategyParameters toDomain();

  static StrategyParametersDto from(StrategyParameters p) {
    return switch (p) { // exhaustive over the sealed domain type
      case WeightedParameters w ->
          new WeightedParametersDto(
              WeightedParameters.TYPE,
              w.requiredWeightPct(),
              w.preferredWeightPct(),
              w.experienceWeightPct());
      case RubricParameters r ->
          new RubricParametersDto(
              RubricParameters.TYPE, r.criteria().stream().map(RubricCriterionDto::from).toList());
    };
  }
}
