package tr.edu.etu.singleton.ecsp.api;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

@Schema(name = "SkillExtractionChange")
public record SkillExtractionChangeDto(
    @Schema(allowableValues = "SKILL_EXTRACTION") String kind, List<String> skillNames, int dropped)
    implements StageChangeDto {
  @Override
  public String toString() {
    return "SkillExtractionChangeDto[" + skillNames.size() + "]";
  }
}
