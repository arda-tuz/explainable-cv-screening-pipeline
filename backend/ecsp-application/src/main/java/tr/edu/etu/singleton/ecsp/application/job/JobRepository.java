package tr.edu.etu.singleton.ecsp.application.job;

import java.util.List;
import java.util.Optional;
import tr.edu.etu.singleton.ecsp.application.JobView;
import tr.edu.etu.singleton.ecsp.kernel.JobId;
import tr.edu.etu.singleton.ecsp.kernel.JobStatus;
import tr.edu.etu.singleton.ecsp.kernel.JobType;
import tr.edu.etu.singleton.ecsp.kernel.PostingId;

/**
 * Pattern: Adapter (Target) - PAT-07. Persistence of jobs and job items (tables screening_job, screening_job_item).
 * Consumer-owned port (DEC-ARC-03); callers reach it only through TransactionalJobRepository (DEC-APP-07, 13.8.1).
 */
public interface JobRepository {
  JobId create(
      JobType type,
      PostingId posting,
      List<JobItemRow> items); // status QUEUED, items in list order, outcome null

  void markRunning(JobId id); // QUEUED -> RUNNING, startedAt

  void recordItem(
      JobId id, ItemOutcome outcome); // the first item row of that application without outcome

  void skipRemaining(
      JobId id,
      List<JobItemRow> rows,
      String errorCode); // outcome SKIPPED for each listed row without outcome

  void finish(JobId id, JobStatus status); // terminal status, finishedAt

  // persisted counters and FAILED items; current = null; unknown id -> NoSuchElementException
  JobView view(JobId id);

  List<JobId> unfinished(); // QUEUED or RUNNING, oldest first (created_at, then id), DEC-PAT-45

  List<JobItemRow> pendingItems(JobId id); // rows without outcome, in list order (RestartRecovery)

  // ---- added by section 14 ----
  /** The OLDEST QUEUED or RUNNING job of the posting: smallest created_at, then smallest id (RankingView.activeJobId, DEC-APP-06). */
  Optional<JobId> activeJobOf(PostingId posting);
}
