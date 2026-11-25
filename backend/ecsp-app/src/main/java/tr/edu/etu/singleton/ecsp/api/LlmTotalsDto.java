package tr.edu.etu.singleton.ecsp.api;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.util.List;
import tr.edu.etu.singleton.ecsp.explanation.LlmTotals;

@Schema(name = "LlmTotals")
public record LlmTotalsDto(
    int calls,
    int cachedCalls,
    long inputTokens,
    long outputTokens,
    BigDecimal costUsd,
    List<String> models) {
  static LlmTotalsDto from(LlmTotals t) {
    return new LlmTotalsDto(
        t.calls(), t.cachedCalls(), t.inputTokens(), t.outputTokens(), t.costUsd(), t.models());
  }
}
