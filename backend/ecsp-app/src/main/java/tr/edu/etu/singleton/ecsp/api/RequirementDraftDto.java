package tr.edu.etu.singleton.ecsp.api;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import tr.edu.etu.singleton.ecsp.kernel.RequirementKind;
import tr.edu.etu.singleton.ecsp.posting.RequirementDraft;

/** One edited requirement; id null = new row (posting.RequirementDraft, 5.4.1; ids assigned by Requirements.assign). */
@Schema(name = "RequirementDraft")
public record RequirementDraftDto(
    @Schema(nullable = true)
        @Pattern(regexp = "R[1-9][0-9]{0,3}", message = "Must be a requirement id such as R1.")
        String id,
    @NotBlank
        @Size(max = 300)
        @Pattern(regexp = ApiConstraints.SINGLE_LINE, message = ApiConstraints.SINGLE_LINE_MESSAGE)
        String text,
    @NotNull RequirementKind kind) {

  public RequirementDraft toDomain() {
    return new RequirementDraft(id, text, kind);
  }
}
