package tr.edu.etu.singleton.ecsp.api;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import tr.edu.etu.singleton.ecsp.application.ReviewDecision;

/**
 * POST /api/applications/{applicationId}/review body -> application.ReviewDecision. Only shape limits here; the term rules are
 * anonymization.ReviewTerms (9.17.2, ERR-REVIEW-TERM-INVALID) and the key rules 9.17.1 step 4 (ERR-REVIEW-FINDING-UNKNOWN),
 * both applied by the Facade (13.7.1 R0/R4). Null elements are rejected here (422 ERR-FIELD-REQUIRED) before the Facade runs.
 */
@Schema(name = "ReviewDecision")
public record ReviewDecisionDto(
    @NotNull ReviewDecision.Kind kind,
    @Schema(nullable = true) @Size(max = 1000)
        List<@NotNull String> extraTermsToRedact, // null = []
    @Schema(nullable = true) @Size(max = 1000)
        List<@NotNull @Size(max = 200) String> acknowledgedFindingKeys) {

  public ReviewDecision toCommand() {
    return new ReviewDecision(
        kind,
        extraTermsToRedact == null ? List.of() : extraTermsToRedact,
        acknowledgedFindingKeys == null ? List.of() : acknowledgedFindingKeys);
  }

  /** J-12: the terms are names typed by the reviewer (PII). */
  @Override
  public String toString() {
    return "ReviewDecisionDto["
        + kind
        + ", terms="
        + (extraTermsToRedact == null ? 0 : extraTermsToRedact.size())
        + "]";
  }
}
