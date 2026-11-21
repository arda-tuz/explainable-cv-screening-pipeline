package tr.edu.etu.singleton.ecsp.api;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.List;
import tr.edu.etu.singleton.ecsp.application.ScreeningRequest;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;

/** POST /api/postings/{postingId}/screenings body (optional). applicationIds null or absent = all pending; [] reaches the Facade (409 ERR-NOTHING-TO-QUEUE, DEC-APP-04). */
@Schema(name = "ScreeningRequest")
public record ScreeningRequestDto(
    @Schema(nullable = true) @Size(max = 500) List<@NotNull @Positive Long> applicationIds) {

  public ScreeningRequest toCommand() {
    return applicationIds == null
        ? ScreeningRequest.allPending()
        : new ScreeningRequest(applicationIds.stream().map(ApplicationId::new).toList());
  }
}
