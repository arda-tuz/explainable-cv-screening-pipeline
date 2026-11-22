package tr.edu.etu.singleton.ecsp.infrastructure.llm;

import java.net.http.HttpClient;
import java.util.Map;
import java.util.Objects;
import tr.edu.etu.singleton.ecsp.gateway.LlmProviderFactory;
import tr.edu.etu.singleton.ecsp.kernel.Stage;
import tr.edu.etu.singleton.ecsp.port.LlmClient;
import tr.edu.etu.singleton.ecsp.port.LlmRequest;
import tr.edu.etu.singleton.ecsp.port.ModelCatalog;
import tr.edu.etu.singleton.ecsp.port.ModelSelection;
import tr.edu.etu.singleton.ecsp.port.PriceTable;
import tr.edu.etu.singleton.ecsp.port.Sleeper;

/**
 * Pattern: Abstract Factory (ConcreteFactory) - PAT-14. The production family; checks its own consistency at construction.
 * One model only (DEC-LLM-MODEL): any other configured model id stops the startup.
 */
public final class AnthropicProviderFactory implements LlmProviderFactory {
  /** The only model ECSP calls. */
  public static final String MODEL = "claude-haiku-5-5";

  /** Configured per-stage output budget (thinking headroom included, 10.10); doubled once by the oracle to at most 32,000. */
  static final int MIN_STAGE_MAX_TOKENS = 4_096;

  static final int MAX_STAGE_MAX_TOKENS = 16_000;

  private final ClaudeSettings
      claude; // base URL, key file, API version, timeout, transport (10.6.1)
  private final Map<Stage, ModelSelection>
      stageModels; // the four LLM stages: ecsp.llm.model + ecsp.llm.stages.*
  private final Map<Stage, Integer> promptVersions; // ecsp.llm.stages.<stage>.prompt-version
  private final PriceTable prices; // ecsp.llm.pricing.*
  private final HttpClient http;
  private final MessagesJson json;

  /** Constructor signature fixed by section 3.5.3 (normative). Every check names its configuration key. */
  public AnthropicProviderFactory(
      ClaudeSettings claude,
      Map<Stage, ModelSelection> stageModels,
      Map<Stage, Integer> promptVersions,
      PriceTable prices,
      HttpClient http,
      MessagesJson json) {
    this.claude = Objects.requireNonNull(claude);
    this.stageModels = Map.copyOf(stageModels);
    this.promptVersions = Map.copyOf(promptVersions);
    this.prices = Objects.requireNonNull(prices);
    this.http = Objects.requireNonNull(http);
    this.json = Objects.requireNonNull(json);
    if (!this.stageModels.keySet().equals(LlmRequest.LLM_STAGES)
        || !this.promptVersions.keySet().equals(LlmRequest.LLM_STAGES))
      throw new IllegalStateException("ecsp.llm.stages must configure exactly the four LLM stages");
    this.stageModels.forEach(
        (stage, sel) -> {
          if (!MODEL.equals(sel.model()))
            throw new IllegalStateException(
                "ecsp.llm.model must be "
                    + MODEL
                    + " (the only model ECSP uses); configured: "
                    + sel.model());
          if (sel.maxTokens() < MIN_STAGE_MAX_TOKENS || sel.maxTokens() > MAX_STAGE_MAX_TOKENS)
            throw new IllegalStateException(
                "ecsp.llm.stages."
                    + stageKey(stage)
                    + ".max-tokens must be "
                    + MIN_STAGE_MAX_TOKENS
                    + ".."
                    + MAX_STAGE_MAX_TOKENS
                    + " (answer size plus thinking headroom)");
        }); // effort: checked by the ModelSelection constructor
    if (prices.isFree() || !prices.byModel().containsKey(MODEL))
      throw new IllegalStateException("ecsp.llm.pricing has no entry for model " + MODEL);
  }

  @Override
  public String providerId() {
    return "anthropic";
  }

  /** Product A: the synchronous Messages API transport, or the Message Batches transport for evaluation runs (DEC-GW-16). */
  @Override
  public LlmClient createTransport() {
    return switch (claude.transport()) {
      case SYNC -> new ClaudeLlmAdapter(http, claude, json, prices);
      case BATCH -> new ClaudeBatchLlmAdapter(http, claude, json, prices, Sleeper.SYSTEM);
    };
  }

  @Override
  public ModelCatalog createModelCatalog() {
    return new ConfiguredModelCatalog(providerId(), stageModels, promptVersions);
  }

  @Override
  public PriceTable createPriceTable() {
    return prices;
  } // immutable record: sharing is safe

  /** Configuration key segment of a stage (= the prompt id, 11.5.2). */
  static String stageKey(Stage stage) {
    return switch (stage) {
      case SKILL_EXTRACTION -> "skill-extraction";
      case MATCHING -> "requirement-matching";
      case SCORING -> "rubric-scoring";
      case JUSTIFICATION -> "justification";
      default -> throw new IllegalArgumentException("not an LLM stage: " + stage);
    };
  }
}
