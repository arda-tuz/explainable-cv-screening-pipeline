package tr.edu.etu.singleton.ecsp.api;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import tr.edu.etu.singleton.ecsp.application.CreatePostingCommand;

/** POST /api/postings body -> application.CreatePostingCommand (13.3). Limits: 13.3, 5.4.1, 5.4.3, 12.7 item 4. */
@Schema(name = "CreatePostingCommand")
public record CreatePostingCommandDto(
    @NotBlank
        @Size(max = 200)
        @Pattern(regexp = ApiConstraints.SINGLE_LINE, message = ApiConstraints.SINGLE_LINE_MESSAGE)
        String title,
    @NotNull @Size(max = 5000) String description,
    @NotNull @DecimalMax("50.0") @HalfStep @Schema(maximum = "50", multipleOf = 0.5)
        Double
            minYearsExperience, // no lower bound here: PostingRules.MIN_YEARS_NON_NEGATIVE explains
    // it (5.4.3)
    @NotNull @Size(max = 30)
        List<@NotNull @Valid RequirementDraftDto>
            requirements) { // empty: ERR-POSTING-NO-REQUIRED (domain)

  public CreatePostingCommand toCommand() {
    return new CreatePostingCommand(
        title,
        description,
        minYearsExperience,
        requirements.stream().map(RequirementDraftDto::toDomain).toList());
  }
}
