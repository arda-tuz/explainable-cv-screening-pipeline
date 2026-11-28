package tr.edu.etu.singleton.ecsp.application.job;

import java.util.Objects;
import tr.edu.etu.singleton.ecsp.kernel.JobId;
import tr.edu.etu.singleton.ecsp.pipeline.PipelineEvent;
import tr.edu.etu.singleton.ecsp.pipeline.PipelineListener;

/** Pattern: Observer (ConcreteObserver) - PAT-10. Written by the job thread, read by HTTP threads through the board. */
final class JobProgressTracker implements PipelineListener {
  private final JobProgressBoard board;
  private final JobId jobId;

  JobProgressTracker(JobProgressBoard board, JobId jobId) {
    this.board = Objects.requireNonNull(board);
    this.jobId = Objects.requireNonNull(jobId);
  }

  @Override
  public void on(PipelineEvent e) {
    switch (e) { // sealed events: exhaustive, no default
      case PipelineEvent.StageStarted s -> board.stageStarted(jobId, s.applicationId(), s.stage());
      case PipelineEvent.StageFinished f ->
          board.stageFinished(jobId, f.applicationId(), f.record().stage(), f.record().status());
      case PipelineEvent.RunFinished r ->
          board.itemRunFinished(jobId, r.applicationId(), r.succeeded());
    }
  }
}
