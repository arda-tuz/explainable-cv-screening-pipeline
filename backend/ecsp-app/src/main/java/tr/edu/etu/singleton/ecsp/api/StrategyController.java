package tr.edu.etu.singleton.ecsp.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.Objects;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tr.edu.etu.singleton.ecsp.application.ScreeningService;

/** GET /api/strategies (15.5.12). */
@RestController
@RequestMapping(path = "/api/strategies", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Strategies")
public final class StrategyController {
  private final ScreeningService service;

  public StrategyController(ScreeningService service) {
    this.service = Objects.requireNonNull(service);
  }

  @GetMapping
  @Operation(
      operationId = "listStrategies",
      summary = "Registered scoring strategies with defaults and availability")
  public List<StrategyDescriptorDto> listStrategies() {
    return service.strategies().stream().map(StrategyDescriptorDto::from).toList();
  }
}
