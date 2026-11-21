package tr.edu.etu.singleton.ecsp.application.job;

import java.util.List;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import tr.edu.etu.singleton.ecsp.application.JobView;
import tr.edu.etu.singleton.ecsp.kernel.JobId;
import tr.edu.etu.singleton.ecsp.kernel.JobStatus;
import tr.edu.etu.singleton.ecsp.kernel.JobType;
import tr.edu.etu.singleton.ecsp.kernel.PostingId;
import tr.edu.etu.singleton.ecsp.pipeline.PipelineListener;
import tr.edu.etu.singleton.ecsp.port.NotFoundException;

/**
 * Pattern: Command (Invoker) - PAT-11. One application at a time (NFR-02); per-item isolation (FR-02.8).
 *
 * <p>Teaching points (4.15): the Client (the Facade) decides which items, the Command binds which action, which
 * application and which receiver, the Invoker schedules and supervises and only ever calls {@code execute()}, the
 * Receiver knows how. Because this class never switches on {@code JobType}, a new job type changes only the sealed
 * Command family and {@code JobItemCommands.create}; commands carry identity, which is what makes queuing, per-item
 * bookkeeping ({@code screening_job_item}), isolation and the budget abort possible. There is no undo: the audit
 * trail is append-only by design.
 */
public final class ScreeningJobRunner implements AutoCloseable {

  private static final System.Logger LOG = System.getLogger(ScreeningJobRunner.class.getName());

  private final ExecutorService
      worker; // EcspAssembly: fixed pool of exactly 1 thread "ecsp-job-1" (DEC-ARC-09)
  private final JobItemCommands commands;
  private final JobRepository
      jobs; // EcspAssembly passes the TransactionalJobRepository (DEC-APP-07)
  private final JobProgressBoard board;

  public ScreeningJobRunner(
      ExecutorService worker,
      JobItemCommands commands,
      JobRepository jobs,
      JobProgressBoard board) {
    this.worker = Objects.requireNonNull(worker);
    this.commands = Objects.requireNonNull(commands);
    this.jobs = Objects.requireNonNull(jobs);
    this.board = Objects.requireNonNull(board);
  }

  /** HTTP thread: persist the request (QUEUED), enqueue, answer 202 with the persisted view. */
  public JobView submit(JobType type, PostingId posting, List<JobItemRow> items) {
    List<JobItemRow> queued = List.copyOf(items);
    if (queued.isEmpty())
      throw new IllegalArgumentException(
          "ERR-INVARIANT ScreeningJobRunner.submit: no items"); // DEC-APP-04
    JobId id = jobs.create(type, posting, queued);
    try {
      worker.execute(() -> runAll(id, type, posting, queued));
    } catch (RejectedExecutionException e) { // shutdown in progress: the job can never run
      jobs.skipRemaining(id, queued, "ERR-SERVER-STOPPING");
      jobs.finish(id, JobStatus.FAILED);
      throw e; // 15 E20: 503 ERR-SERVER-STOPPING, Retry-After 30
    }
    return jobs.view(id);
  }

  /** ScreeningService.getJob: persisted counters merged with the live stage (PAT-10). */
  public JobView view(JobId id) {
    JobView persisted;
    try {
      persisted = jobs.view(id);
    } catch (NoSuchElementException e) { // port contract of 4.15 / 14.4.6
      throw new NotFoundException("ERR-JOB-NOT-FOUND"); // DEC-APP-10: one 404 type
    }
    return persisted.withCurrent(board.current(id).orElse(null));
  }

  /** RankingView.activeJobId (DEC-APP-06). */
  public Optional<JobId> activeJob(PostingId posting) {
    return jobs.activeJobOf(posting);
  }

  private void runAll(JobId id, JobType type, PostingId posting, List<JobItemRow> rows) {
    int succeeded = 0, failed = 0, skipped = 0;
    try {
      jobs.markRunning(id);
      LOG.log(
          System.Logger.Level.INFO,
          "event=job.started jobId="
              + id.value()
              + " type="
              + type
              + " postingId="
              + posting.value()
              + " items="
              + rows.size());
      PipelineListener progress =
          new JobProgressTracker(board, id); // Observer (PAT-10), one per job
      boolean anyFailed = false;
      for (int i = 0; i < rows.size(); i++) {
        JobItemCommand c =
            commands.create(rows.get(i), progress); // receiver bound here, not by the Invoker
        ItemOutcome o;
        try {
          o = c.execute();
        } catch (RuntimeException e) { // isolation (FR-02.8)
          LOG.log(
              System.Logger.Level.ERROR,
              "event=job.item.crashed jobId="
                  + id.value()
                  + " app="
                  + c.applicationId().displayId()
                  + " exception="
                  + e.getClass().getName());
          o = ItemOutcome.crashed(c.applicationId());
          board.clear(id); // PAT-10 rule 7
        }
        jobs.recordItem(id, o);
        board.clear(id); // no stale "current" after any item (PAT-10 rule 7)
        switch (o.kind()) {
          case SUCCEEDED -> succeeded++;
          case FAILED -> failed++;
          case SKIPPED -> skipped++;
        }
        LOG.log(
            System.Logger.Level.INFO,
            "event=job.item jobId="
                + id.value()
                + " app="
                + o.applicationId().displayId()
                + " outcome="
                + o.kind()
                + " status="
                + o.status()
                + " code="
                + o.errorCode());
        anyFailed |= o.kind() == ItemOutcome.Kind.FAILED;
        if (o.abortsJob()) { // remaining items untouched (still ANONYMIZED / SCORED)
          List<JobItemRow> rest = rows.subList(i + 1, rows.size());
          jobs.skipRemaining(id, rest, "ERR-LLM-BUDGET-EXHAUSTED");
          skipped += rest.size();
          anyFailed = true;
          break;
        }
      }
      JobStatus status = anyFailed ? JobStatus.COMPLETED_WITH_FAILURES : JobStatus.COMPLETED;
      jobs.finish(id, status);
      LOG.log(
          System.Logger.Level.INFO,
          "event=job.finished jobId="
              + id.value()
              + " status="
              + status
              + " succeeded="
              + succeeded
              + " failed="
              + failed
              + " skipped="
              + skipped);
    } catch (RuntimeException e) { // job-level crash: never stays RUNNING
      LOG.log(
          System.Logger.Level.ERROR,
          "event=job.failed jobId=" + id.value() + " exception=" + e.getClass().getName());
      jobs.finish(id, JobStatus.FAILED); // pending rows are skipped at the next start
    } finally {
      board.clear(id);
    }
  }

  @Override
  public void close() {
    worker.shutdown(); // EcspAssembly.close(): await 30 s, then shutdownNow
  }
}
