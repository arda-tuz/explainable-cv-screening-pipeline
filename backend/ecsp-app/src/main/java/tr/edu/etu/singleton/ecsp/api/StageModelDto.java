package tr.edu.etu.singleton.ecsp.api;

import io.swagger.v3.oas.annotations.media.Schema;
import tr.edu.etu.singleton.ecsp.application.SystemInfoView;
import tr.edu.etu.singleton.ecsp.kernel.Stage;

@Schema(name = "StageModelInfo")
public record StageModelDto(
    Stage stage, String promptId, int promptVersion, String effort, int maxTokens) {
  static StageModelDto from(SystemInfoView.StageModelInfo s) {
    return new StageModelDto(s.stage(), s.promptId(), s.promptVersion(), s.effort(), s.maxTokens());
  }
}
