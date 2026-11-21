package tr.edu.etu.singleton.ecsp.api;

import io.swagger.v3.oas.annotations.media.Schema;
import tr.edu.etu.singleton.ecsp.kernel.RequirementKind;
import tr.edu.etu.singleton.ecsp.posting.Requirement;

@Schema(name = "Requirement")
public record RequirementDto(String id, String text, RequirementKind kind) {
  static RequirementDto from(Requirement r) {
    return new RequirementDto(r.id(), r.text(), r.kind());
  }
}
