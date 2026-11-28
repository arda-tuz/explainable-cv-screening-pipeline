package tr.edu.etu.singleton.ecsp.api;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import tr.edu.etu.singleton.ecsp.posting.StrategyConfig;

/** PUT /api/postings/{postingId}/strategy body; also nested in WhatIfRequest and in responses (posting.StrategyConfig, 5.4.4). */
@Schema(name = "StrategyConfig")
public record StrategyConfigDto(
    @NotBlank
        @Size(max = 64)
        @Pattern(regexp = ApiConstraints.SINGLE_LINE, message = ApiConstraints.SINGLE_LINE_MESSAGE)
        String strategyName, // unknown names pass: UC-03 2a is answered by the registry (E7)
    @NotNull @Valid StrategyParametersDto parameters) {

  public StrategyConfig toDomain() {
    return new StrategyConfig(strategyName, parameters.toDomain());
  }

  public static StrategyConfigDto from(StrategyConfig c) {
    return new StrategyConfigDto(c.strategyName(), StrategyParametersDto.from(c.parameters()));
  }
}
