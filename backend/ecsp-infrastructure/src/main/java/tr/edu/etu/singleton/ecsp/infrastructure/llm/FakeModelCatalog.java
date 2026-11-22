package tr.edu.etu.singleton.ecsp.infrastructure.llm;

import java.util.List;
import tr.edu.etu.singleton.ecsp.kernel.Stage;
import tr.edu.etu.singleton.ecsp.port.LlmRequest;
import tr.edu.etu.singleton.ecsp.port.ModelCatalog;
import tr.edu.etu.singleton.ecsp.port.ModelSelection;

/** Pattern: Abstract Factory (ConcreteProduct B, fake family) - PAT-14 */
final class FakeModelCatalog implements ModelCatalog {
  private static final String MODEL = "fake-model";

  @Override
  public String providerId() {
    return "fake";
  }

  @Override
  public ModelSelection select(Stage stage) {
    if (!LlmRequest.LLM_STAGES.contains(stage))
      throw new IllegalArgumentException("not an LLM stage: " + stage);
    return new ModelSelection("fake", MODEL, "high", 4096);
  }

  @Override
  public int promptVersion(Stage stage) {
    return 1;
  }

  @Override
  public List<String> models() {
    return List.of(MODEL);
  }
}
