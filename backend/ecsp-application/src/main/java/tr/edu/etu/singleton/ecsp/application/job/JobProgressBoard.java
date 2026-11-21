package tr.edu.etu.singleton.ecsp.application.job;

import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;
import tr.edu.etu.singleton.ecsp.kernel.JobId;
import tr.edu.etu.singleton.ecsp.kernel.Stage;
import tr.edu.etu.singleton.ecsp.kernel.StageStatus;

/** Live, in-memory progress per running job. Mutators package-private (only the tracker and the Invoker call them); the reader is public. */
public final class JobProgressBoard {
  private final ConcurrentHashMap<JobId, JobProgress> live = new ConcurrentHashMap<>();

  // ConcurrentHashMap.put/remove are atomic per key; each value is immutable, so a reader sees
  // either the old or the new record.
  void stageStarted(JobId job, ApplicationId app, Stage stage) {
    live.put(job, new JobProgress(job, app, stage, true));
  }

  void stageFinished(JobId job, ApplicationId app, Stage stage, StageStatus status) {
    if (status == StageStatus.FAILED)
      live.remove(job); // fail-stop: no later stage of this item will run
    else live.put(job, new JobProgress(job, app, stage, false));
  }

  void itemRunFinished(JobId job, ApplicationId app, boolean succeeded) {
    live.remove(job); // between items: no "current"
  }

  void clear(JobId job) {
    live.remove(job); // Invoker: after a crashed item and in finally
  }

  public Optional<JobProgress> current(JobId job) {
    return Optional.ofNullable(live.get(job));
  }
}
