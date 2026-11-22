package tr.edu.etu.singleton.ecsp.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.Objects;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tr.edu.etu.singleton.ecsp.application.ScreeningService;

/** GET /api/system/info (15.5.19). Also the token check of the login screen (16.6). */
@RestController
@RequestMapping(path = "/api/system/info", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "System")
public final class SystemInfoController {
  private final ScreeningService service;

  public SystemInfoController(ScreeningService service) {
    this.service = Objects.requireNonNull(service);
  }

  @GetMapping
  @Operation(
      operationId = "getSystemInfo",
      summary = "Provider, models, prompt versions, costs, availability, upload limits")
  public SystemInfoViewDto getSystemInfo() {
    return SystemInfoViewDto.from(service.systemInfo());
  }
}
