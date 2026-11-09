package tr.edu.etu.singleton.ecsp.api;

import io.swagger.v3.oas.annotations.media.Schema;
import tr.edu.etu.singleton.ecsp.application.JobView;
import tr.edu.etu.singleton.ecsp.kernel.Stage;

@Schema(name = "JobCurrentItem")
public record JobCurrentItemDto(
    long applicationId, String displayId, Stage stage, int stageNumber, int stageCount) {
  static JobCurrentItemDto from(JobView.JobCurrentItem c) {
    return new JobCurrentItemDto(
        c.applicationId().value(),
        c.applicationId().displayId(),
        c.stage(),
        c.stageNumber(),
        c.stageCount());
  }
}
