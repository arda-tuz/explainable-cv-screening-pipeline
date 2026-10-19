package tr.edu.etu.singleton.ecsp.kernel;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.regex.Pattern;

public record LlmCallMetadata(
    String provider,
    String model,
    String promptId,
    int promptVersion,
    String inputHash,
    String responseJson /* nullable */,
    int inputTokens,
    int outputTokens,
    int cacheReadTokens,
    int cacheWriteTokens,
    BigDecimal costUsd,
    boolean servedFromCache,
    int attempts,
    long latencyMs,
    String providerRequestId /* nullable */) {

  public static final int COST_SCALE = 6; // DECIMAL(12,6) in section 14
  private static final Pattern PROVIDER =
      Pattern.compile("[a-z][a-z0-9-]{0,31}"); // anthropic | fake
  private static final Pattern PROMPT_ID =
      Pattern.compile("[a-z][a-z0-9-]{0,63}"); // skill-extraction, ...
  private static final Pattern SHA256 = Pattern.compile("[0-9a-f]{64}");

  public LlmCallMetadata {
    Invariants.matches(provider, PROVIDER, "LlmCallMetadata.provider");
    Invariants.singleLine(model, 100, "LlmCallMetadata.model");
    Invariants.matches(promptId, PROMPT_ID, "LlmCallMetadata.promptId");
    Invariants.atLeast(promptVersion, 1, "LlmCallMetadata.promptVersion");
    Invariants.matches(
        inputHash, SHA256, "LlmCallMetadata.inputHash"); // cache key digest (section 10)
    Invariants.atLeast(inputTokens, 0, "LlmCallMetadata.inputTokens");
    Invariants.atLeast(outputTokens, 0, "LlmCallMetadata.outputTokens");
    Invariants.atLeast(cacheReadTokens, 0, "LlmCallMetadata.cacheReadTokens");
    Invariants.atLeast(cacheWriteTokens, 0, "LlmCallMetadata.cacheWriteTokens");
    Invariants.notNull(costUsd, "LlmCallMetadata.costUsd");
    Invariants.check(costUsd.signum() >= 0, "LlmCallMetadata.costUsd", "must be >= 0");
    costUsd =
        costUsd.setScale(
            COST_SCALE,
            RoundingMode.HALF_UP); // canonical scale: equality survives the DB round trip
    Invariants.check(
        !servedFromCache || costUsd.signum() == 0,
        "LlmCallMetadata.costUsd",
        "a cache hit costs 0");
    Invariants.check(
        servedFromCache ? attempts >= 0 : attempts >= 1,
        "LlmCallMetadata.attempts",
        "a transport call has at least one attempt");
    Invariants.atLeast(latencyMs, 0L, "LlmCallMetadata.latencyMs");
    if (providerRequestId != null)
      Invariants.singleLine(providerRequestId, 200, "LlmCallMetadata.providerRequestId");
  }

  public int totalTokens() {
    return inputTokens + outputTokens + cacheReadTokens + cacheWriteTokens;
  }

  public static BigDecimal totalCost(List<LlmCallMetadata> calls) {
    return calls.stream()
        .map(LlmCallMetadata::costUsd)
        .reduce(BigDecimal.ZERO.setScale(COST_SCALE), BigDecimal::add);
  }

  /** responseJson may quote CV evidence: never printed (R-DM-4). */
  @Override
  public String toString() {
    return "LlmCallMetadata["
        + provider
        + ", "
        + model
        + ", "
        + promptId
        + ".v"
        + promptVersion
        + ", cached="
        + servedFromCache
        + ", attempts="
        + attempts
        + ", tokens="
        + totalTokens()
        + "]";
  }
}
