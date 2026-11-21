package tr.edu.etu.singleton.ecsp.application.job;

import java.util.Objects;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;
import tr.edu.etu.singleton.ecsp.kernel.JobId;
import tr.edu.etu.singleton.ecsp.kernel.Stage;

/** Immutable value: a reader never sees a half-updated progress. stageRunning=false: the stage's record is written. */
public record JobProgress(
    JobId jobId, ApplicationId applicationId, Stage stage, boolean stageRunning) {
  public JobProgress {
    Objects.requireNonNull(jobId);
    Objects.requireNonNull(applicationId);
    Objects.requireNonNull(stage);
  }
}
