package tr.edu.etu.singleton.ecsp.api;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import tr.edu.etu.singleton.ecsp.application.UpdatePostingCommand;

/** PUT /api/postings/{postingId} body: same shape and limits; the strategy is changed only through PUT .../strategy. */
@Schema(name = "UpdatePostingCommand")
public record UpdatePostingCommandDto(
    @NotBlank
        @Size(max = 200)
        @Pattern(regexp = ApiConstraints.SINGLE_LINE, message = ApiConstraints.SINGLE_LINE_MESSAGE)
        String title,
    @NotNull @Size(max = 5000) String description,
    @NotNull @DecimalMax("50.0") @HalfStep @Schema(maximum = "50", multipleOf = 0.5)
        Double minYearsExperience,
    @NotNull @Size(max = 30) List<@NotNull @Valid RequirementDraftDto> requirements) {

  public UpdatePostingCommand toCommand() {
    return new UpdatePostingCommand(
        title,
        description,
        minYearsExperience,
        requirements.stream().map(RequirementDraftDto::toDomain).toList());
  }
}
