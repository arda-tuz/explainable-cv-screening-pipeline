package tr.edu.etu.singleton.ecsp.api;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import tr.edu.etu.singleton.ecsp.application.WhatIfRequest;

/**
 * POST /api/applications/{applicationId}/what-if body -> application.WhatIfRequest. Strategy and parameters only: there is no
 * model field (DEC-LLM-MODEL); a body that still sends "model" is an unknown property -> 400 ERR-MALFORMED-REQUEST (DEC-API-10).
 */
@Schema(name = "WhatIfRequest")
public record WhatIfRequestDto(@NotNull @Valid StrategyConfigDto strategyConfig) {

  public WhatIfRequest toCommand() {
    return new WhatIfRequest(strategyConfig.toDomain());
  }
}
