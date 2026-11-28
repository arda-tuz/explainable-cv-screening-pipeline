package tr.edu.etu.singleton.ecsp.api;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.util.List;
import tr.edu.etu.singleton.ecsp.kernel.LlmCallMetadata;

@Schema(name = "LlmCallMetadata")
public record LlmCallMetadataDto(
    String provider,
    String model,
    String promptId,
    int promptVersion,
    String inputHash,
    @Schema(nullable = true) String responseJson,
    int inputTokens,
    int outputTokens,
    int cacheReadTokens,
    int cacheWriteTokens,
    BigDecimal costUsd,
    boolean servedFromCache,
    int attempts,
    long latencyMs,
    @Schema(nullable = true) String providerRequestId) {
  static LlmCallMetadataDto from(LlmCallMetadata m) {
    return new LlmCallMetadataDto(
        m.provider(),
        m.model(),
        m.promptId(),
        m.promptVersion(),
        m.inputHash(),
        m.responseJson(),
        m.inputTokens(),
        m.outputTokens(),
        m.cacheReadTokens(),
        m.cacheWriteTokens(),
        m.costUsd(),
        m.servedFromCache(),
        m.attempts(),
        m.latencyMs(),
        m.providerRequestId());
  }

  static List<LlmCallMetadataDto> all(List<LlmCallMetadata> calls) {
    return calls.stream().map(LlmCallMetadataDto::from).toList();
  }

  @Override
  public String toString() {
    return "LlmCallMetadataDto[" + promptId + " v" + promptVersion + ", " + model + "]";
  }
}
