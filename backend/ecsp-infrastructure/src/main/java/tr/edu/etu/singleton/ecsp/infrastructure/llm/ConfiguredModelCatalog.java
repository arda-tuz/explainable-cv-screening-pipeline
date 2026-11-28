package tr.edu.etu.singleton.ecsp.infrastructure.llm;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import tr.edu.etu.singleton.ecsp.kernel.Stage;
import tr.edu.etu.singleton.ecsp.port.ModelCatalog;
import tr.edu.etu.singleton.ecsp.port.ModelSelection;

/** Pattern: Abstract Factory (ConcreteProduct B, Anthropic family) - PAT-14. Built only by AnthropicProviderFactory. */
public final class ConfiguredModelCatalog implements ModelCatalog {
  private final String providerId;
  private final Map<Stage, ModelSelection>
      stageModels; // validated by AnthropicProviderFactory (10.5)
  private final Map<Stage, Integer> promptVersions;

  ConfiguredModelCatalog(
      String providerId,
      Map<Stage, ModelSelection> stageModels,
      Map<Stage, Integer> promptVersions) {
    this.providerId = Objects.requireNonNull(providerId);
    this.stageModels = Map.copyOf(stageModels);
    this.promptVersions = Map.copyOf(promptVersions);
  }

  @Override
  public String providerId() {
    return providerId;
  }

  @Override
  public ModelSelection select(Stage stage) {
    ModelSelection sel = stageModels.get(stage);
    if (sel == null)
      throw new IllegalArgumentException(
          "not an LLM stage: " + stage); // PARSING, ANONYMIZATION, COMPLETED
    return sel;
  }

  @Override
  public int promptVersion(Stage stage) {
    Integer v = promptVersions.get(stage);
    if (v == null) throw new IllegalArgumentException("not an LLM stage: " + stage);
    return v;
  }

  @Override
  public List<String> models() {
    return List.of(AnthropicProviderFactory.MODEL);
  } // DEC-LLM-MODEL
}
