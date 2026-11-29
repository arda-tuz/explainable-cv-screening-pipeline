package tr.edu.etu.singleton.ecsp.port;

import java.util.Set;
import java.util.regex.Pattern;
import tr.edu.etu.singleton.ecsp.kernel.Invariants;

/**
 * Resolved model settings of one LLM call (DEC-LLM-MODEL, DEC-LLM-EFFORT). Value object. Thinking is not a component:
 * the only model runs adaptive thinking when the request omits the field, and ECSP never sends it.
 */
public record ModelSelection(String provider, String model, String effort, int maxTokens) {

  /** The efforts ECSP may send (DEC-LLM-EFFORT): high is the default, max only for an evaluation run. */
  public static final Set<String> EFFORTS = Set.of("high", "max");

  /** Largest output of claude-haiku-5-5 (the API rejects more); the default max_tokens of every stage (10.10). */
  public static final int MAX_TOKENS_LIMIT = 128_000;

  private static final Pattern PROVIDER =
      Pattern.compile("[a-z][a-z0-9-]{0,31}"); // anthropic | fake
  private static final Pattern MODEL =
      Pattern.compile("[A-Za-z0-9][A-Za-z0-9._:/-]{0,99}"); // claude-haiku-5-5, fake-model

  public ModelSelection {
    Invariants.matches(provider, PROVIDER, "ModelSelection.provider");
    Invariants.matches(model, MODEL, "ModelSelection.model");
    Invariants.notNull(effort, "ModelSelection.effort"); // always sent (DEC-LLM-EFFORT)
    Invariants.check(EFFORTS.contains(effort), "ModelSelection.effort", "must be high or max");
    Invariants.check(
        maxTokens >= 1 && maxTokens <= MAX_TOKENS_LIMIT,
        "ModelSelection.maxTokens",
        "must be 1..128000");
  }

  /** Truncation retry (DEC-PAT-38): the oracle passes 2 x maxTokens; values above the limit are clamped. */
  public ModelSelection withMaxTokens(int newMaxTokens) {
    return new ModelSelection(provider, model, effort, Math.min(newMaxTokens, MAX_TOKENS_LIMIT));
  }
}
