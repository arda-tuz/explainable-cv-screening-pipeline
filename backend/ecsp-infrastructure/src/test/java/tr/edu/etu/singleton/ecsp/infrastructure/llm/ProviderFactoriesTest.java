package tr.edu.etu.singleton.ecsp.infrastructure.llm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tr.edu.etu.singleton.ecsp.gateway.LlmProviderFactory;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;
import tr.edu.etu.singleton.ecsp.kernel.Stage;
import tr.edu.etu.singleton.ecsp.port.LlmRequest;
import tr.edu.etu.singleton.ecsp.port.ModelCatalog;
import tr.edu.etu.singleton.ecsp.port.ModelSelection;
import tr.edu.etu.singleton.ecsp.port.PriceTable;
import tr.edu.etu.singleton.ecsp.port.PromptRenderer;
import tr.edu.etu.singleton.ecsp.port.PromptTemplate;
import tr.edu.etu.singleton.ecsp.port.PromptVariable;

/** Demonstrates PAT-14 Abstract Factory; H-3; Ports and adapters (18.7.3, 4.18). */
class ProviderFactoriesTest {

  private static final PriceTable.ModelPrice HAIKU =
      new PriceTable.ModelPrice(
          new BigDecimal("0.10"),
          new BigDecimal("0.50"),
          new BigDecimal("0.01"),
          new BigDecimal("0.125"));

  /** A Messages API answer as the local stand-in returns it (10.6.4); no request leaves the machine. */
  private static final String MESSAGE =
      "{\"id\":\"msg_test\",\"type\":\"message\",\"role\":\"assistant\","
          + "\"model\":\"claude-haiku-5-5\",\"content\":[{\"type\":\"text\",\"text\":\"{}\"}],"
          + "\"stop_reason\":\"end_turn\",\"usage\":{\"input_tokens\":10,\"output_tokens\":5}}";

  private final HttpClient http = HttpClient.newHttpClient();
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
  void eachFamilysTransportReportsTheFamilysProviderId(@TempDir Path dir) throws IOException {
    HttpServer messagesApi = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    messagesApi.createContext(
        "/v1/messages",
        exchange -> {
          byte[] body = MESSAGE.getBytes(StandardCharsets.UTF_8);
          exchange.getResponseHeaders().add("content-type", "application/json");
          exchange.sendResponseHeaders(200, body.length);
          try (var out = exchange.getResponseBody()) {
            out.write(body);
          }
        });
    messagesApi.start();
    try {
      Path keyFile = Files.writeString(dir.resolve("test.apikey"), "offline-test-value\n");
      URI local = URI.create("http://127.0.0.1:" + messagesApi.getAddress().getPort());
      List<LlmProviderFactory> families =
          List.of(
              new AnthropicProviderFactory(
                  settings(local, keyFile, ClaudeSettings.Transport.SYNC),
                  stageModels(AnthropicProviderFactory.MODEL, 16_000),
                  promptVersions(),
                  new PriceTable(Map.of(AnthropicProviderFactory.MODEL, HAIKU)),
                  http,
                  json),
              new FakeProviderFactory(FakeResponses.load()));

      for (LlmProviderFactory family : families) {
        LlmRequest question = question(family.createModelCatalog().select(Stage.SKILL_EXTRACTION));
        assertThat(family.createTransport().complete(question).metadata().provider())
            .isEqualTo(family.providerId());
      }
    } finally {
      messagesApi.stop(0);
    }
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
  void aStageOutputBudgetAboveTheModelMaximumIsRejected() {
    assertThatThrownBy(
            () ->
                anthropic(
                    ClaudeSettings.Transport.SYNC,
                    stageModels(AnthropicProviderFactory.MODEL, 128_001)))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("ModelSelection.maxTokens: must be 1..128000");
  }

  @Test
  void theModelMaximumIsAValidStageOutputBudget() {
    assertThat(
            anthropic(
                    ClaudeSettings.Transport.SYNC,
                    stageModels(AnthropicProviderFactory.MODEL, 128_000))
                .createModelCatalog()
                .models())
        .containsExactly("claude-haiku-5-5");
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
    return settings(
        URI.create("https://api.anthropic.com"),
        Path.of("target", "never-read.apikey"), // read lazily, never here (DEC-GW-15)
        transport);
  }

  private static ClaudeSettings settings(
      URI baseUrl, Path keyFile, ClaudeSettings.Transport transport) {
    return new ClaudeSettings(
        baseUrl,
        new ApiKeyFile(keyFile),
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

  /** A stage-3 question for the given selection, built the way LlmRequestFactory builds it. */
  private static LlmRequest question(ModelSelection model) {
    PromptTemplate template =
        new PromptTemplate(
            "skill-extraction",
            1,
            Stage.SKILL_EXTRACTION,
            "skill-extraction.v1",
            "test question",
            "Extract the skills.",
            "CV: {{cv_text}}",
            Set.of("cv_text"),
            Set.of());
    return LlmRequest.of(
        new ApplicationId(1),
        Stage.SKILL_EXTRACTION,
        template,
        new PromptRenderer()
            .render(
                template,
                List.of(
                    new PromptVariable.Trusted(
                        "cv_text", "Java and SQL", PromptVariable.TrustedOrigin.JAVA_DERIVED))),
        model);
  }

  private static Map<Stage, Integer> promptVersions() {
    Map<Stage, Integer> m = new EnumMap<>(Stage.class);
    for (Stage stage : LlmRequest.LLM_STAGES) m.put(stage, 1);
    return m;
  }
}
