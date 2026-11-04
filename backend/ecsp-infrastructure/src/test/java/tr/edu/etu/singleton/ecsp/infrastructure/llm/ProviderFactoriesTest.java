package tr.edu.etu.singleton.ecsp.infrastructure.llm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.file.Path;
import java.time.Duration;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tr.edu.etu.singleton.ecsp.gateway.LlmProviderFactory;
import tr.edu.etu.singleton.ecsp.kernel.Stage;
import tr.edu.etu.singleton.ecsp.port.LlmRequest;
import tr.edu.etu.singleton.ecsp.port.ModelCatalog;
import tr.edu.etu.singleton.ecsp.port.ModelSelection;
import tr.edu.etu.singleton.ecsp.port.PriceTable;

/** Demonstrates PAT-14 Abstract Factory; H-3; Ports and adapters (18.7.3, 4.18). */
class ProviderFactoriesTest {

  private static final PriceTable.ModelPrice HAIKU =
      new PriceTable.ModelPrice(
          new BigDecimal("0.10"),
          new BigDecimal("0.50"),
          new BigDecimal("0.01"),
          new BigDecimal("0.125"));

  private final HttpClient http = HttpClient.newHttpClient(); // never used: no call is made
  private final MessagesJson json = new MessagesJson(new SchemaTransformer("schemas/"), true);

  @Test
  void bothFamiliesAreInterchangeableBehindTheAbstractFactory() {
    List<LlmProviderFactory> families =
        List.of(
            anthropic(
                ClaudeSettings.Transport.SYNC, stageModels(AnthropicProviderFactory.MODEL, 16_000)),
            new FakeProviderFactory(FakeResponses.load()));

    for (LlmProviderFactory family : families) {
      ModelCatalog catalog = family.createModelCatalog();
      assertThat(catalog.providerId()).isEqualTo(family.providerId());
      for (Stage stage : LlmRequest.LLM_STAGES)
        assertThat(catalog.select(stage).provider()).isEqualTo(family.providerId());
      assertThat(family.createTransport()).isNotNull();
      assertThat(family.createPriceTable()).isNotNull();
    }
    assertThat(families)
        .extracting(LlmProviderFactory::providerId)
        .containsExactly("anthropic", "fake");
  }

  @Test
  void theAnthropicFamilyHasOneModelThatIsAlsoTheOnlyPricedModel() {
    LlmProviderFactory f =
        anthropic(
            ClaudeSettings.Transport.SYNC, stageModels(AnthropicProviderFactory.MODEL, 16_000));

    assertThat(f.createModelCatalog().models()).containsExactly("claude-haiku-5-5");
    assertThat(f.createModelCatalog().models()).isEqualTo(f.createPriceTable().pricedModels());
    assertThat(f.createTransport()).isInstanceOf(ClaudeLlmAdapter.class);
  }

  @Test
  void theBatchTransportIsAProductOfTheSameAnthropicFamily() {
    LlmProviderFactory f =
        anthropic(
            ClaudeSettings.Transport.BATCH, stageModels(AnthropicProviderFactory.MODEL, 16_000));

    assertThat(f.createTransport()).isInstanceOf(ClaudeBatchLlmAdapter.class);
    assertThat(f.createModelCatalog().models()).containsExactly("claude-haiku-5-5");
  }

  @Test
  void theFakeFamilyIsOfflineAndFree() {
    LlmProviderFactory f = new FakeProviderFactory(FakeResponses.load());

    assertThat(f.createModelCatalog().models()).containsExactly("fake-model");
    assertThat(f.createPriceTable()).isEqualTo(PriceTable.free());
    assertThat(f.createPriceTable().isFree()).isTrue();
    assertThat(f.createTransport()).isInstanceOf(FakeLlmClient.class);
  }

  @Test
  void anotherConfiguredModelStopsTheStartup() {
    assertThatThrownBy(
            () -> anthropic(ClaudeSettings.Transport.SYNC, stageModels("claude-haiku-4-5", 16_000)))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage(
            "ecsp.llm.model must be claude-haiku-5-5 (the only model ECSP uses); configured:"
                + " claude-haiku-4-5");
  }

  @Test
  void anUnpricedModelStopsTheStartup() {
    PriceTable otherModelOnly = new PriceTable(Map.of("claude-haiku-4-5", HAIKU));

    assertThatThrownBy(
            () ->
                new AnthropicProviderFactory(
                    settings(ClaudeSettings.Transport.SYNC),
                    stageModels(AnthropicProviderFactory.MODEL, 16_000),
                    promptVersions(),
                    otherModelOnly,
                    http,
                    json))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("ecsp.llm.pricing has no entry for model claude-haiku-5-5");
  }

  @Test
  void aStageOutputBudgetOutsideTheAllowedRangeStopsTheStartup() {
    assertThatThrownBy(
            () ->
                anthropic(
                    ClaudeSettings.Transport.SYNC,
                    stageModels(AnthropicProviderFactory.MODEL, 16_001)))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("max-tokens must be 4096..16000");
  }

  @Test
  void costIsComputedFromThePricePerMillionTokens() {
    assertThat(HAIKU.costUsd(1000, 500, 0, 0)).isEqualByComparingTo("0.000350");
    assertThat(HAIKU.costUsd(1000, 500, 0, 0).scale()).isEqualTo(6);
  }

  private AnthropicProviderFactory anthropic(
      ClaudeSettings.Transport transport, Map<Stage, ModelSelection> stageModels) {
    return new AnthropicProviderFactory(
        settings(transport),
        stageModels,
        promptVersions(),
        new PriceTable(Map.of(AnthropicProviderFactory.MODEL, HAIKU)),
        http,
        json);
  }

  private static ClaudeSettings settings(ClaudeSettings.Transport transport) {
    return new ClaudeSettings(
        URI.create("https://api.anthropic.com"),
        new ApiKeyFile(
            Path.of("target", "never-read.apikey")), // read lazily, never here (DEC-GW-15)
        "2023-06-01",
        Duration.ofSeconds(60),
        transport,
        Duration.ofSeconds(30),
        Duration.ofHours(24));
  }

  private static Map<Stage, ModelSelection> stageModels(String model, int maxTokens) {
    Map<Stage, ModelSelection> m = new EnumMap<>(Stage.class);
    for (Stage stage : LlmRequest.LLM_STAGES)
      m.put(stage, new ModelSelection("anthropic", model, "high", maxTokens));
    return m;
  }

  private static Map<Stage, Integer> promptVersions() {
    Map<Stage, Integer> m = new EnumMap<>(Stage.class);
    for (Stage stage : LlmRequest.LLM_STAGES) m.put(stage, 1);
    return m;
  }
}
