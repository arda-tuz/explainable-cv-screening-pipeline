package tr.edu.etu.singleton.ecsp.api;

import io.swagger.v3.oas.annotations.media.Schema;
import tr.edu.etu.singleton.ecsp.sandbox.CriterionDelta;

@Schema(name = "ComparisonRow")
public record ComparisonRowDto(
    String key,
    String label,
    @Schema(nullable = true) Double officialPoints,
    @Schema(nullable = true) Double variantPoints,
    @Schema(nullable = true) Double deltaPoints) {
  static ComparisonRowDto from(CriterionDelta d) {
    return new ComparisonRowDto(
        d.key(), d.label(), d.officialPoints(), d.variantPoints(), d.deltaPoints());
  }
}
