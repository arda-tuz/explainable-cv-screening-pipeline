package tr.edu.etu.singleton.ecsp.infrastructure.json;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import tr.edu.etu.singleton.ecsp.posting.RubricParameters;
import tr.edu.etu.singleton.ecsp.posting.WeightedParameters;

@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, include = JsonTypeInfo.As.PROPERTY, property = "type")
@JsonSubTypes({
  @JsonSubTypes.Type(value = WeightedParameters.class, name = WeightedParameters.TYPE),
  @JsonSubTypes.Type(value = RubricParameters.class, name = RubricParameters.TYPE)
})
abstract class StrategyParametersMixin {}
