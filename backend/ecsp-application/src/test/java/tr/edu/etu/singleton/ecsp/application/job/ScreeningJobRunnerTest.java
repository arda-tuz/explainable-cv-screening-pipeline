package tr.edu.etu.singleton.ecsp.application.job;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.function.Function;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import tr.edu.etu.singleton.ecsp.application.JobView;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationStatus;
import tr.edu.etu.singleton.ecsp.kernel.JobId;
import tr.edu.etu.singleton.ecsp.kernel.JobStatus;
import tr.edu.etu.singleton.ecsp.kernel.JobType;
import tr.edu.etu.singleton.ecsp.kernel.PostingId;
import tr.edu.etu.singleton.ecsp.kernel.Stage;
import tr.edu.etu.singleton.ecsp.port.LlmBudgetExhaustedException;
import tr.edu.etu.singleton.ecsp.port.NotFoundException;
import tr.edu.etu.singleton.ecsp.testkit.JobFakes;

/** Demonstrates PAT-11 Command; PAT-10 Observer. */
class ScreeningJobRunnerTest {

  private static final ApplicationId APP_1 = new ApplicationId(41);
  private static final ApplicationId APP_2 = new ApplicationId(42);
  private static final ApplicationId APP_3 = new ApplicationId(43);
  private static final List<ApplicationId> APPS = List.of(APP_1, APP_2, APP_3);

  private final JobFakes.Applications applications = new JobFakes.Applications();
  private final JobFakes.Histories histories = new JobFakes.Histories();
  private final InMemoryJobs jobs = new InMemoryJobs(id -> applications.lifecycleOf(id).status());
  private final JobProgressBoard board = new JobProgressBoard();
  private final ExecutorService worker =
      Executors.newSingleThreadExecutor(r -> new Thread(r, "ecsp-job-1"));
  private final List<String> executed = new CopyOnWriteArrayList<>(); // "APP-xxxxxx@thread"
  private final List<Optional<JobProgress>> liveDuringStage = new CopyOnWriteArrayList<>();
  private Consumer<ApplicationId> skillExtraction = id -> {};
  private ScreeningJobRunner runner;

  ScreeningJobRunnerTest() {
    for (ApplicationId id : APPS) {
      applications.put(JobFakes.record(id, ApplicationStatus.ANONYMIZED, null));
      histories.official(
          JobFakes.importedRun(id, ApplicationStatus.ANONYMIZED), JobFakes.importTrail(id));
    }
    ApplicationScreener receiver =
        new ApplicationScreener(
            new JobFakes.Postings(),
            applications,
            histories,
            new JobFakes.Profiles(),
            new JobFakes.Tx(),
            JobFakes.pipeline(
                id -> {
                  executed.add(id.displayId() + "@" + Thread.currentThread().getName());
                  liveDuringStage.add(board.current(jobs.lastCreated));
                  skillExtraction.accept(id);
                }),
            JobFakes.FINGERPRINTER,
            JobFakes.CLOCK,
            List.of());
    runner = new ScreeningJobRunner(worker, new JobItemCommands(receiver), jobs, board);
  }

  @AfterEach
  void stopWorker() {
    runner.close();
  }

  @Test
  void itemsExecuteInSubmissionOrderOnTheSingleWorkerThread() throws InterruptedException {
    JobView submitted = submitAll();

    JobView done = awaitFinished(submitted.jobId());
    assertThat(executed)
        .containsExactly("APP-000041@ecsp-job-1", "APP-000042@ecsp-job-1", "APP-000043@ecsp-job-1");
    assertThat(jobs.recorded)
        .extracting(ItemOutcome::applicationId)
        .containsExactlyElementsOf(APPS);
    assertThat(done.status()).isEqualTo(JobStatus.COMPLETED);
    assertThat(done.succeededItems()).isEqualTo(3);
  }

  @Test
  void receiverThrowingForOneItemIsIsolatedAndTheNextItemStillRuns() throws InterruptedException {
    applications.breakRow(APP_2); // the receiver itself throws for item 2

    JobView done = awaitFinished(submitAll().jobId());

    assertThat(jobs.recorded.get(1))
        .isEqualTo(
            new ItemOutcome(
                APP_2,
                ItemOutcome.Kind.FAILED,
                ApplicationStatus.STAGE_FAILED,
                "ERR-STAGE-FAILED"));
    assertThat(jobs.recorded.get(2).kind()).isEqualTo(ItemOutcome.Kind.SUCCEEDED); // item 3 ran
    assertThat(executed).containsExactly("APP-000041@ecsp-job-1", "APP-000043@ecsp-job-1");
    assertThat(done.status()).isEqualTo(JobStatus.COMPLETED_WITH_FAILURES);
    assertThat(done.failures())
        .containsExactly(
            new JobView.JobItemFailure(APP_2, ApplicationStatus.STAGE_FAILED, "ERR-STAGE-FAILED"));
  }

  @Test
  void budgetExhaustedOutcomeSkipsTheRemainingItemsWithoutRunningThem()
      throws InterruptedException {
    skillExtraction =
        id -> {
          if (id.equals(APP_1)) throw new LlmBudgetExhaustedException("ERR-LLM-BUDGET-EXHAUSTED");
        };

    JobView done = awaitFinished(submitAll().jobId());

    assertThat(jobs.recorded.get(0).abortsJob()).isTrue();
    assertThat(jobs.recorded.get(0).kind()).isEqualTo(ItemOutcome.Kind.FAILED);
    assertThat(jobs.skipped)
        .containsExactly(
            new ItemOutcome(
                APP_2,
                ItemOutcome.Kind.SKIPPED,
                ApplicationStatus.ANONYMIZED,
                "ERR-LLM-BUDGET-EXHAUSTED"),
            new ItemOutcome(
                APP_3,
                ItemOutcome.Kind.SKIPPED,
                ApplicationStatus.ANONYMIZED,
                "ERR-LLM-BUDGET-EXHAUSTED"));
    assertThat(executed).containsExactly("APP-000041@ecsp-job-1"); // items 2 and 3 never executed
    assertThat(done.status()).isEqualTo(JobStatus.COMPLETED_WITH_FAILURES);
    assertThat(done.skippedItems()).isEqualTo(2);
  }

  @Test
  void progressBoardShowsTheLiveStageAndIsEmptyAfterTheJob() throws InterruptedException {
    JobView submitted = submitAll();

    JobView done = awaitFinished(submitted.jobId());

    assertThat(liveDuringStage)
        .hasSize(3)
        .allSatisfy(
            p ->
                assertThat(p)
                    .hasValueSatisfying(
                        live -> {
                          assertThat(live.stage()).isEqualTo(Stage.SKILL_EXTRACTION);
                          assertThat(live.stageRunning()).isTrue();
                        }));
    assertThat(board.current(submitted.jobId())).isEmpty();
    assertThat(runner.view(submitted.jobId()).current()).isNull();
    assertThat(done.progressPercent()).isEqualTo(100);
  }

  @Test
  void emptySubmitIsRejectedAndCreatesNoJob() {
    assertThatThrownBy(() -> runner.submit(JobType.SCREENING, JobFakes.POSTING_ID, List.of()))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageStartingWith("ERR-INVARIANT");
    assertThat(jobs.lastCreated).isNull();
  }

  @Test
  void viewOfAnUnknownJobIsTheOneNotFoundType() {
    assertThatThrownBy(() -> runner.view(new JobId(UUID.randomUUID())))
        .isInstanceOfSatisfying(
            NotFoundException.class, e -> assertThat(e.errorCode()).isEqualTo("ERR-JOB-NOT-FOUND"));
  }

  // ---------------------------------------------------------------- helpers

  private JobView submitAll() {
    return runner.submit(
        JobType.SCREENING,
        JobFakes.POSTING_ID,
        APPS.stream().map(id -> new JobItemRow(JobType.SCREENING, id)).toList());
  }

  private JobView awaitFinished(JobId id) throws InterruptedException {
    assertThat(jobs.finished.await(5, SECONDS)).as("job finished").isTrue();
    return runner.view(id);
  }

  /** In-memory JobRepository: one job at a time; view builds failures from the recorded FAILED outcomes (AC-13-18). */
  private static final class InMemoryJobs implements JobRepository {
    private final Function<ApplicationId, ApplicationStatus> currentStatus;
    private final Map<JobId, JobStatus> statuses = new LinkedHashMap<>();
    private final List<JobItemRow> items = new ArrayList<>();
    final List<ItemOutcome> recorded = new CopyOnWriteArrayList<>();
    final List<ItemOutcome> skipped = new CopyOnWriteArrayList<>();
    final CountDownLatch finished = new CountDownLatch(1);
    volatile JobId lastCreated;
    private JobType type;
    private PostingId posting;

    InMemoryJobs(Function<ApplicationId, ApplicationStatus> currentStatus) {
      this.currentStatus = currentStatus;
    }

    @Override
    public synchronized JobId create(JobType type, PostingId posting, List<JobItemRow> rows) {
      JobId id = new JobId(UUID.randomUUID());
      this.type = type;
      this.posting = posting;
      items.addAll(rows);
      statuses.put(id, JobStatus.QUEUED);
      lastCreated = id;
      return id;
    }

    @Override
    public synchronized void markRunning(JobId id) {
      statuses.put(id, JobStatus.RUNNING);
    }

    @Override
    public synchronized void recordItem(JobId id, ItemOutcome outcome) {
      recorded.add(outcome);
    }

    @Override
    public synchronized void skipRemaining(JobId id, List<JobItemRow> rows, String errorCode) {
      for (JobItemRow row : rows)
        skipped.add(
            new ItemOutcome(
                row.applicationId(),
                ItemOutcome.Kind.SKIPPED,
                currentStatus.apply(row.applicationId()),
                errorCode));
    }

    @Override
    public synchronized void finish(JobId id, JobStatus status) {
      statuses.put(id, status);
      finished.countDown();
    }

    @Override
    public synchronized JobView view(JobId id) {
      JobStatus status = statuses.get(id);
      if (status == null) throw new NoSuchElementException("ERR-JOB-NOT-FOUND");
      List<ItemOutcome> all = new ArrayList<>(recorded);
      all.addAll(skipped);
      int succeeded = count(all, ItemOutcome.Kind.SUCCEEDED);
      int failed = count(all, ItemOutcome.Kind.FAILED);
      int skippedItems = count(all, ItemOutcome.Kind.SKIPPED);
      int completed = succeeded + failed + skippedItems;
      return new JobView(
          id,
          type,
          posting,
          status,
          items.size(),
          completed,
          succeeded,
          failed,
          skippedItems,
          JobView.percent(completed, items.size()),
          null,
          JobFakes.T0,
          null,
          null,
          all.stream()
              .filter(o -> o.kind() == ItemOutcome.Kind.FAILED)
              .map(o -> new JobView.JobItemFailure(o.applicationId(), o.status(), o.errorCode()))
              .toList());
    }

    private static int count(List<ItemOutcome> all, ItemOutcome.Kind kind) {
      return (int) all.stream().filter(o -> o.kind() == kind).count();
    }

    @Override
    public List<JobId> unfinished() {
      throw new UnsupportedOperationException();
    }

    @Override
    public List<JobItemRow> pendingItems(JobId id) {
      throw new UnsupportedOperationException();
    }

    @Override
    public Optional<JobId> activeJobOf(PostingId posting) {
      throw new UnsupportedOperationException();
    }
  }
}
