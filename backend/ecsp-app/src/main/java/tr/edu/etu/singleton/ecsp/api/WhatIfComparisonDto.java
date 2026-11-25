package tr.edu.etu.singleton.ecsp.api;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import tr.edu.etu.singleton.ecsp.profile.CandidateProfile;
import tr.edu.etu.singleton.ecsp.sandbox.WhatIfComparison;

@Schema(name = "WhatIfComparison")
public record WhatIfComparisonDto(
    @Schema(allowableValues = "false") boolean persisted,
    WhatIfSideDto official,
    @Schema(nullable = true) WhatIfSideDto variant,
    @Schema(nullable = true) FailureViewDto failure,
    @Schema(nullable = true) Double scoreDelta,
    List<ComparisonRowDto> rows,
    List<LlmCallMetadataDto> llmCalls,
    BigDecimal costUsd) {
  /** Both sides use the one configured model (DEC-LLM-MODEL); the model of each call is in llmCalls[].model. */
  static WhatIfComparisonDto from(WhatIfComparison c, StrategyLabels labels, ErrorTexts texts) {
    Optional<CandidateProfile> variant = c.variantProfile();
    return new WhatIfComparisonDto(
        false,
        WhatIfSideDto.from(c.official(), labels),
        variant.map(v -> WhatIfSideDto.from(v, labels)).orElse(null),
        c.failure() == null ? null : FailureViewDto.from(c.failure(), texts),
        variant.isPresent() ? c.scoreDelta() : null, // null when the replay failed
        c.rows().stream().map(ComparisonRowDto::from).toList(),
        LlmCallMetadataDto.all(c.llmCalls()),
        c.costUsd());
  }
}
