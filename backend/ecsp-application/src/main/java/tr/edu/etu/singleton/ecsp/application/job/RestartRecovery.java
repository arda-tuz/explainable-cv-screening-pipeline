package tr.edu.etu.singleton.ecsp.application.job;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import tr.edu.etu.singleton.ecsp.history.ScreeningRun;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationStatus;
import tr.edu.etu.singleton.ecsp.kernel.JobId;
import tr.edu.etu.singleton.ecsp.kernel.JobStatus;
import tr.edu.etu.singleton.ecsp.kernel.PipelineFailure;
import tr.edu.etu.singleton.ecsp.kernel.Stage;
import tr.edu.etu.singleton.ecsp.lifecycle.ApplicationLifecycle;
import tr.edu.etu.singleton.ecsp.port.ApplicationRecord;
import tr.edu.etu.singleton.ecsp.port.ApplicationRepository;
import tr.edu.etu.singleton.ecsp.port.HistoryRepository;
import tr.edu.etu.singleton.ecsp.port.TransactionRunner;

/** DEC-PAT-45: jobs are never resumed; leftovers of a crash are closed so every row is consistent before the first request. */
public final class RestartRecovery {

  /** Counts for the event=startup.recovery line (3.5.2). RECEIVED rows are not counted (4.16 rule 4). */
  public record Result(int failedJobs, int skippedItems, int retryableApplications) {}

  private final JobRepository jobs;
  private final ApplicationRepository applications;
  private final HistoryRepository histories;
  private final TransactionRunner tx;
  private final Clock clock;

  public RestartRecovery(
      JobRepository jobs,
      ApplicationRepository applications,
      HistoryRepository histories,
      TransactionRunner tx,
      Clock clock) {
    this.jobs = Objects.requireNonNull(jobs);
    this.applications = Objects.requireNonNull(applications);
    this.histories = Objects.requireNonNull(histories);
    this.tx = Objects.requireNonNull(tx);
    this.clock = Objects.requireNonNull(clock);
  }

  public Result run() {
    return tx.inTransaction(
        () -> {
          Instant now = clock.instant();
          int failedJobs = 0, skippedItems = 0, retryable = 0;
          for (JobId id : jobs.unfinished()) { // 1. QUEUED / RUNNING jobs
            List<JobItemRow> pending = jobs.pendingItems(id);
            jobs.skipRemaining(id, pending, "ERR-STAGE-FAILED");
            jobs.finish(id, JobStatus.FAILED);
            failedJobs++;
            skippedItems += pending.size();
          }
          for (ScreeningRun run :
              histories.runningRuns()) { // 2. runs left running (any kind, 14.12 DB-AC-16)
            histories.saveRun(run.finished(ApplicationStatus.STAGE_FAILED, now));
          }
          for (ApplicationId id :
              applications.idsWithStatus(ApplicationStatus.SCREENING)) { // 3. T13
            PipelineFailure f =
                PipelineFailure.of(
                    Stage.SKILL_EXTRACTION, ApplicationStatus.STAGE_FAILED, "ERR-STAGE-FAILED");
            ApplicationLifecycle lifecycle =
                requireRecord(id).lifecycle(); // TX-6: entity loaded in this unit
            lifecycle.screeningFailed(f); // RetryableFailureState(STAGE_FAILED, SKILL_EXTRACTION)
            applications.saveLifecycle(lifecycle, f);
            retryable++;
          }
          for (ApplicationId id :
              applications.idsWithStatus(ApplicationStatus.RECEIVED)) { // 4. T5 (DEC-APP-02)
            PipelineFailure f =
                PipelineFailure.of(
                    Stage.PARSING, ApplicationStatus.STAGE_FAILED, "ERR-IMPORT-INTERRUPTED");
            ApplicationLifecycle lifecycle = requireRecord(id).lifecycle();
            lifecycle.importFailed(f); // TerminalState(STAGE_FAILED), failed_stage PARSING
            applications.saveLifecycle(lifecycle, f);
          }
          return new Result(failedJobs, skippedItems, retryable);
        });
  }

  private ApplicationRecord requireRecord(ApplicationId id) {
    return applications
        .find(id)
        .orElseThrow(
            () -> new IllegalStateException("ERR-APPLICATION-NOT-FOUND")); // listed a moment ago
  }
}
