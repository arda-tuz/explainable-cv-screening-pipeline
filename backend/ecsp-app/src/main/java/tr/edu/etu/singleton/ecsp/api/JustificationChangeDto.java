package tr.edu.etu.singleton.ecsp.api;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "JustificationChange")
public record JustificationChangeDto(
    @Schema(allowableValues = "JUSTIFICATION") String kind, String summary)
    implements StageChangeDto {
  @Override
  public String toString() {
    return "JustificationChangeDto[" + summary.length() + " chars]";
  } // J-12
}
