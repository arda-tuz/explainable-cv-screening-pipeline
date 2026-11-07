package tr.edu.etu.singleton.ecsp.pipeline;

import java.time.Instant;
import java.util.Objects;
import tr.edu.etu.singleton.ecsp.history.StageRecord;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;
import tr.edu.etu.singleton.ecsp.kernel.PipelineFailure;
import tr.edu.etu.singleton.ecsp.kernel.Stage;

/** Pattern: Observer (pushed event state) - PAT-10. Ids, stages and records only: no PII. */
public sealed interface PipelineEvent {
  ApplicationId applicationId();

  record StageStarted(ApplicationId applicationId, Stage stage, Instant at)
      implements PipelineEvent {
    public StageStarted {
      Objects.requireNonNull(applicationId);
      Objects.requireNonNull(stage);
      Objects.requireNonNull(at);
    }
  }

  record StageFinished(ApplicationId applicationId, StageRecord record) implements PipelineEvent {
    public StageFinished {
      Objects.requireNonNull(applicationId);
      Objects.requireNonNull(record);
    }
  }

  record RunFinished(
      ApplicationId applicationId, PipelineFailure failure /* null = success (J-13) */)
      implements PipelineEvent {
    public RunFinished {
      Objects.requireNonNull(applicationId);
    }

    public boolean succeeded() {
      return failure == null;
    }
  }
}
