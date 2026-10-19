package tr.edu.etu.singleton.ecsp.port;

import java.util.List;
import tr.edu.etu.singleton.ecsp.kernel.Stage;

/** Pattern: Abstract Factory (AbstractProduct B) - PAT-14. Stage -> model selection for ONE provider. Not a functional interface. */
public interface ModelCatalog {
  String providerId();

  ModelSelection select(
      Stage stage); // ecsp.llm.model + ecsp.llm.stages.<stage>.{effort, max-tokens} (or

  // ecsp.llm.effort)

  int promptVersion(Stage stage); // ecsp.llm.stages.<stage>.prompt-version

  List<String> models(); // the family's one model; GET /api/system/info
}
