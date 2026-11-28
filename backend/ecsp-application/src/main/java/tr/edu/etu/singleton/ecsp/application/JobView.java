package tr.edu.etu.singleton.ecsp.application;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import tr.edu.etu.singleton.ecsp.application.job.JobProgress;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationStatus;
import tr.edu.etu.singleton.ecsp.kernel.Invariants;
import tr.edu.etu.singleton.ecsp.kernel.JobId;
import tr.edu.etu.singleton.ecsp.kernel.JobStatus;
import tr.edu.etu.singleton.ecsp.kernel.JobType;
import tr.edu.etu.singleton.ecsp.kernel.PostingId;
import tr.edu.etu.singleton.ecsp.kernel.Stage;

/**
 * GET /api/jobs/{jobId}; also the 202 body of the two submit endpoints. Components in the order of 16.5 JobView (14.7.5).
 * Counters are persisted facts written by the Invoker at item boundaries and counted by JobRepository.view (14.7.5);
 * current is the live entry of the JobProgressBoard (PAT-10), null when no item is running.
 * failures: one entry per item row whose outcome is FAILED, in list_index order (DEC-PAT-26 "reported in the job item":
 * the only place a failed RESCORE is visible, since the application stays SCORED); appended after finishedAt (R-DM-8).
 */
public record JobView(
    JobId jobId,
    JobType type,
    PostingId postingId,
    JobStatus status,
    int totalItems,
    int completedItems,
    int succeededItems,
    int failedItems,
    int skippedItems,
    int progressPercent,
    JobCurrentItem current /* nullable */,
    Instant createdAt,
    Instant startedAt /* nullable */,
    Instant finishedAt /* nullable */,
    List<JobItemFailure> failures) {

  /** A FAILED item: which application, the status the item reported (ItemOutcome.status) and the code (ItemOutcome.errorCode). */
  public record JobItemFailure(
      ApplicationId applicationId, ApplicationStatus status, String errorCode) {
    public JobItemFailure {
      Objects.requireNonNull(applicationId);
      Objects.requireNonNull(status);
      Invariants.matches(
          errorCode,
          Invariants.ERROR_CODE,
          "JobItemFailure.errorCode"); // every FAILED outcome carries a code (13.8.4)
    }
  }

  /** The item the worker is on now. stageNumber = stage.ordinal() + 1, stageCount = 6 (4.14). */
  public record JobCurrentItem(
      ApplicationId applicationId, Stage stage, int stageNumber, int stageCount) {
    public JobCurrentItem {
      Objects.requireNonNull(applicationId);
      Invariants.check(stage.isPipelineStage(), "JobCurrentItem.stage", "a pipeline stage");
    }

    public static JobCurrentItem of(JobProgress p) {
      return new JobCurrentItem(
          p.applicationId(), p.stage(), p.stage().ordinal() + 1, Stage.pipeline().size());
    }
  }

  public JobView {
    Objects.requireNonNull(jobId);
    Objects.requireNonNull(type);
    Objects.requireNonNull(postingId);
    Objects.requireNonNull(status);
    Objects.requireNonNull(createdAt);
    Invariants.atLeast(totalItems, 1, "JobView.totalItems"); // DEC-APP-04: never an empty job
    Invariants.check(
        completedItems == succeededItems + failedItems + skippedItems,
        "JobView.completedItems",
        "sum of outcomes");
    Invariants.check(completedItems <= totalItems, "JobView.completedItems", "<= totalItems");
    Invariants.check(
        progressPercent == percent(completedItems, totalItems),
        "JobView.progressPercent",
        "floor(100 * completed / total)");
    Invariants.check(
        current == null || status == JobStatus.RUNNING, "JobView.current", "only while RUNNING");
    failures = List.copyOf(failures);
    Invariants.check(
        failures.size() == failedItems, "JobView.failures", "one entry per FAILED item");
  }

  /** 0..100, integer division (14.7.5): 100 * completed / total. A job FAILED by a crash outside the loop may stay below 100. */
  public static int percent(int completedItems, int totalItems) {
    return totalItems == 0 ? 100 : (100 * completedItems) / totalItems;
  }

  /** ScreeningJobRunner.view: merge the live board entry; ignored unless RUNNING (a stale entry never leaks). */
  public JobView withCurrent(JobProgress progress /* nullable */) {
    JobCurrentItem c =
        (progress == null || status != JobStatus.RUNNING) ? null : JobCurrentItem.of(progress);
    return new JobView(
        jobId,
        type,
        postingId,
        status,
        totalItems,
        completedItems,
        succeededItems,
        failedItems,
        skippedItems,
        progressPercent,
        c,
        createdAt,
        startedAt,
        finishedAt,
        failures);
  }
}
