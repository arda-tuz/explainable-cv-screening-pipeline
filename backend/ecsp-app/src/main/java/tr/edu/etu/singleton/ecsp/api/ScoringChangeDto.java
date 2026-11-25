package tr.edu.etu.singleton.ecsp.api;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ScoringChange")
public record ScoringChangeDto(
    @Schema(allowableValues = "SCORING") String kind,
    double value,
    String strategyName,
    String strategyLabel)
    implements StageChangeDto {}
