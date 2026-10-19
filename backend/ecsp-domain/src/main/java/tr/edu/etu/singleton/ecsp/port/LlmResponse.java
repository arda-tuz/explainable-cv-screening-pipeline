package tr.edu.etu.singleton.ecsp.port;

import java.math.BigDecimal;
import tr.edu.etu.singleton.ecsp.kernel.Invariants;
import tr.edu.etu.singleton.ecsp.kernel.LlmCallMetadata;

/** The answer of one logical call: the provider's JSON text and the metadata of the call that produced it. */
public record LlmResponse(String json, LlmCallMetadata metadata) {

  public LlmResponse {
    Invariants.notNull(json, "LlmResponse.json");
    Invariants.notNull(metadata, "LlmResponse.metadata");
    Invariants.check(
        json.equals(metadata.responseJson()),
        "LlmResponse.json",
        "must equal metadata.responseJson");
  }

  /** CachingLlmClient hit (10.4.4): same text and token counts; cost 0, servedFromCache, 0 attempts, 0 ms. */
  public LlmResponse asServedFromCache() {
    LlmCallMetadata m = metadata;
    return new LlmResponse(
        json,
        new LlmCallMetadata(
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
            BigDecimal.ZERO,
            true,
            0,
            0L,
            m.providerRequestId()));
  }

  /** RetryingLlmClient (DEC-GW-05): the answer needed `attempts` HTTP attempts and `latencyMs` in total. */
  public LlmResponse withAttempts(int attempts, long latencyMs) {
    LlmCallMetadata m = metadata;
    return new LlmResponse(
        json,
        new LlmCallMetadata(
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
            attempts,
            latencyMs,
            m.providerRequestId()));
  }

  /** J-12: the JSON may quote CV evidence. */
  @Override
  public String toString() {
    return "LlmResponse[" + json.length() + " chars, " + metadata + "]";
  }
}
