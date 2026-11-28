package tr.edu.etu.singleton.ecsp.api;

import io.swagger.v3.oas.annotations.media.Schema;
import tr.edu.etu.singleton.ecsp.scoring.StrategyDescriptor;

@Schema(name = "StrategyDescriptor")
public record StrategyDescriptorDto(
    String name,
    String label,
    String description,
    boolean requiresLlm,
    boolean available,
    @Schema(nullable = true) String unavailableReason,
    @Schema(allowableValues = {"WEIGHTED", "RUBRIC"}) String parametersType,
    StrategyParametersDto defaultParameters) {
  static final String UNAVAILABLE = "The AI service is currently unavailable."; // 12.6, UC-04 7a

  static StrategyDescriptorDto from(StrategyDescriptor d) {
    return new StrategyDescriptorDto(
        d.name(),
        d.label(),
        d.description(),
        d.requiresLlm(),
        d.available(),
        d.available() ? null : UNAVAILABLE,
        d.parametersType(),
        StrategyParametersDto.from(d.defaultParameters()));
  }
}
