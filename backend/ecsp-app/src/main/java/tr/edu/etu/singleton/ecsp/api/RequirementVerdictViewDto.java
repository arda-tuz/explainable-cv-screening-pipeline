package tr.edu.etu.singleton.ecsp.api;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import tr.edu.etu.singleton.ecsp.explanation.ExplainedVerdict;
import tr.edu.etu.singleton.ecsp.kernel.RequirementKind;
import tr.edu.etu.singleton.ecsp.kernel.Verdict;
import tr.edu.etu.singleton.ecsp.profile.RequirementVerdict;

@Schema(name = "RequirementVerdictView")
public record RequirementVerdictViewDto(
    String requirementId,
    @Schema(nullable = true) String requirementText,
    @Schema(nullable = true) RequirementKind kind,
    Verdict verdict,
    double strength,
    String reason,
    @Schema(nullable = true) String evidence,
    List<String> evidenceRefs,
    boolean downgraded) {
  static RequirementVerdictViewDto from(ExplainedVerdict e) {
    RequirementVerdict v = e.verdict();
    return new RequirementVerdictViewDto(
        v.requirementId(),
        e.requirementText(),
        e.kind(),
        v.verdict(),
        v.strength(),
        v.reason(),
        v.evidence(),
        v.evidenceRefs(),
        v.downgraded());
  }
}
