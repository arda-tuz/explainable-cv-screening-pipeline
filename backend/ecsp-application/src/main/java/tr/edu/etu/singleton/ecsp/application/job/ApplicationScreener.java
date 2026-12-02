package tr.edu.etu.singleton.ecsp.application.job;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import tr.edu.etu.singleton.ecsp.anonymization.PrivacyScope;
import tr.edu.etu.singleton.ecsp.history.OpenedRun;
import tr.edu.etu.singleton.ecsp.history.ReadableTrail;
import tr.edu.etu.singleton.ecsp.history.Runs;
import tr.edu.etu.singleton.ecsp.history.ScreeningRun;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationStatus;
import tr.edu.etu.singleton.ecsp.kernel.Fingerprinter;
import tr.edu.etu.singleton.ecsp.kernel.Invariants;
import tr.edu.etu.singleton.ecsp.kernel.PipelineFailure;
import tr.edu.etu.singleton.ecsp.kernel.PostingId;
import tr.edu.etu.singleton.ecsp.kernel.RunKind;
import tr.edu.etu.singleton.ecsp.kernel.Stage;
import tr.edu.etu.singleton.ecsp.lifecycle.ApplicationAction;
import tr.edu.etu.singleton.ecsp.lifecycle.ApplicationLifecycle;
import tr.edu.etu.singleton.ecsp.lifecycle.ScreeningPlan;
import tr.edu.etu.singleton.ecsp.pipeline.PipelineContext;
import tr.edu.etu.singleton.ecsp.pipeline.PipelineEventPublisher;
import tr.edu.etu.singleton.ecsp.pipeline.PipelineListener;
import tr.edu.etu.singleton.ecsp.pipeline.ScreeningPipeline;
import tr.edu.etu.singleton.ecsp.port.ApplicationRecord;
import tr.edu.etu.singleton.ecsp.port.ApplicationRepository;
import tr.edu.etu.singleton.ecsp.port.HistoryRepository;
import tr.edu.etu.singleton.ecsp.port.NotFoundException;
import tr.edu.etu.singleton.ecsp.port.PostingRepository;
import tr.edu.etu.singleton.ecsp.port.ProfileRepository;
import tr.edu.etu.singleton.ecsp.port.TransactionRunner;
import tr.edu.etu.singleton.ecsp.posting.JobPosting;
import tr.edu.etu.singleton.ecsp.profile.AnonymizedCv;
import tr.edu.etu.singleton.ecsp.profile.CandidateProfile;
import tr.edu.etu.singleton.ecsp.profile.CandidateProfileBuilder;

/** Pattern: Command (Receiver) - PAT-11. Knows HOW; asks the State (PAT-12) WHETHER, at execution time (DEC-PAT-31). */
public final class ApplicationScreener {

  private static final System.Logger LOG = System.getLogger(ApplicationScreener.class.getName());
  private static final String ECSP_PACKAGE = "tr.edu.etu.singleton.ecsp.";
  private static final String INVARIANTS = Invariants.class.getName();

  private final PostingRepository postings;
  private final ApplicationRepository applications;
  private final HistoryRepository histories;
  private final ProfileRepository profiles;
  private final TransactionRunner tx;
  private final ScreeningPipeline pipeline;
  private final Fingerprinter fingerprinter;
  private final Clock clock;
  private final List<PipelineListener>
      sharedListeners; // DEC-ARC-05: [MdcPipelineListener] in production

  /** Signature fixed by 3.5.3. */
  public ApplicationScreener(
      PostingRepository postings,
      ApplicationRepository applications,
      HistoryRepository histories,
      ProfileRepository profiles,
      TransactionRunner tx,
      ScreeningPipeline pipeline,
      Fingerprinter fingerprinter,
      Clock clock,
      List<PipelineListener> sharedListeners) {
    this.postings = Objects.requireNonNull(postings);
    this.applications = Objects.requireNonNull(applications);
    this.histories = Objects.requireNonNull(histories);
    this.profiles = Objects.requireNonNull(profiles);
    this.tx = Objects.requireNonNull(tx);
    this.pipeline = Objects.requireNonNull(pipeline);
    this.fingerprinter = Objects.requireNonNull(fingerprinter);
    this.clock = Objects.requireNonNull(clock);
    this.sharedListeners = List.copyOf(sharedListeners);
  }

  /** Unit A result: either the prepared work or a final outcome (refusal). */
  private sealed interface Start permits Go, Stop {}

  private record Go(OpenedRun opened, JobPosting posting, AnonymizedCv cv, PrivacyScope scope)
      implements Start {
    @Override
    public String toString() {
      return "Go[" + opened.run().id().value() + "]"; // J-12: holds the CV
    }
  }

  private record Stop(ItemOutcome outcome) implements Start {}

  // ================================================================ UC-02

  public ItemOutcome screen(ApplicationId id, PipelineListener progress) {
    Objects.requireNonNull(id);
    Objects.requireNonNull(progress);
    Start start;
    try {
      start = tx.inTransaction(() -> beginScreening(id)); // unit A
    } catch (RuntimeException e) {
      return notStarted(id, e);
    }
    return switch (start) {
      case Stop s -> s.outcome();
      case Go g -> runScreening(id, g, progress);
    };
  }

  private Start beginScreening(ApplicationId id) {
    ApplicationRecord rec = requireRecord(id);
    ApplicationLifecycle lifecycle = rec.lifecycle();
    JobPosting posting = requirePosting(rec.postingId()); // current content and strategy
    return switch (lifecycle.planScreening()) { // the State decides (DEC-PAT-31)
      case ScreeningPlan.Refused r ->
          new Stop(new ItemOutcome(id, ItemOutcome.Kind.SKIPPED, rec.status(), r.errorCode()));
      case ScreeningPlan.ResumeInitialRun r -> { // T8, AnonymizedState(false)
        OpenedRun opened =
            Runs.continueInitial(officialRun(id), officialTrail(id), posting.strategyConfig());
        histories.saveRun(opened.run()); // finished_at / outcome cleared: running again
        yield started(rec, lifecycle, RunKind.INITIAL, opened, posting);
      }
      case ScreeningPlan.StartRetryRun r -> { // T8 with AnonymizedState(true), T9
        OpenedRun opened =
            Runs.retry(
                histories.nextRunId(),
                histories.nextRunNumber(id),
                officialRun(id),
                officialTrail(id),
                posting.strategyConfig(),
                clock.instant());
        histories.saveRun(opened.run());
        histories.save(opened.trail()); // inherited PARSING, ANONYMIZATION entries
        histories.makeOfficial(id, opened.run().id()); // RETRY is official at creation (7.4.5)
        yield started(rec, lifecycle, RunKind.RETRY, opened, posting);
      }
    };
  }

  private Start started(
      ApplicationRecord rec,
      ApplicationLifecycle lifecycle,
      RunKind kind,
      OpenedRun opened,
      JobPosting posting) {
    if (rec.anonymizedCv() == null)
      throw new IllegalStateException("ERR-STAGE-PRECONDITION"); // screenable implies stage 2 done
    lifecycle.screeningStarted(kind);
    applications.saveLifecycle(lifecycle, null); // SCREENING visible before the pipeline starts
    return new Go(opened, posting, rec.anonymizedCv(), rec.privacyScope());
  }

  private ItemOutcome runScreening(ApplicationId id, Go g, PipelineListener progress) {
    CandidateProfileBuilder builder =
        CandidateProfileBuilder.resume(id, g.cv(), clock, fingerprinter); // PAT-02, AD-6
    PipelineContext ctx =
        PipelineContext.forRun(
            id, g.posting(), builder, g.opened().trail(), g.scope(), publisherFor(progress));
    try {
      pipeline.run(ctx, Stage.SKILL_EXTRACTION, Stage.JUSTIFICATION); // no transaction (DEC-APP-01)
      return tx.inTransaction(() -> finishScreening(id, g.opened(), ctx, builder)); // unit B
    } catch (RuntimeException e) {
      logPersistFailure(id, e);
      String code = ErrorCodes.of(e);
      // Unit C. The trail of this attempt is NOT persisted (unit B rolled back): its paid attempts
      // survive only in llm_request_log and the spend ledger (section 10); failed_stage is
      // SKILL_EXTRACTION by convention (a retry restarts at stage 3). histories.save is
      // deliberately not retried here: the failure is usually the database.
      return tx.inTransaction(
          () -> {
            PipelineFailure f =
                PipelineFailure.of(Stage.SKILL_EXTRACTION, ApplicationStatus.STAGE_FAILED, code);
            ApplicationLifecycle lifecycle =
                requireRecord(id).lifecycle(); // still SCREENING (B rolled back)
            lifecycle.screeningFailed(f); // T12-like: retryable
            applications.saveLifecycle(lifecycle, f);
            histories.saveRun(
                g.opened().run().finished(ApplicationStatus.STAGE_FAILED, clock.instant()));
            return new ItemOutcome(id, ItemOutcome.Kind.FAILED, lifecycle.status(), code);
          });
    }
  }

  private ItemOutcome finishScreening(
      ApplicationId id, OpenedRun opened, PipelineContext ctx, CandidateProfileBuilder builder) {
    Instant now = clock.instant();
    histories.save(opened.trail()); // only the new entries (7.4.4)
    ApplicationLifecycle lifecycle = requireRecord(id).lifecycle(); // TX-6
    Optional<PipelineFailure> failure = ctx.failure();
    if (failure.isEmpty()) {
      profiles.save(
          opened.run().id(), builder.build()); // immutable CandidateProfile (UC-02 step 6)
      histories.saveRun(opened.run().finished(ApplicationStatus.SCORED, now));
      lifecycle.screeningSucceeded(); // T10
      applications.saveLifecycle(lifecycle, null);
      return new ItemOutcome(id, ItemOutcome.Kind.SUCCEEDED, ApplicationStatus.SCORED, null);
    }
    PipelineFailure f = failure.get(); // no partial score stored (FR-02.8)
    histories.saveRun(opened.run().finished(f.status(), now));
    lifecycle.screeningFailed(f); // T11 (guard) or T12 (retryable)
    applications.saveLifecycle(lifecycle, f);
    return new ItemOutcome(id, ItemOutcome.Kind.FAILED, lifecycle.status(), f.errorCode());
  }

  // ================================================================ UC-03

  public ItemOutcome rescore(ApplicationId id, PipelineListener progress) {
    Objects.requireNonNull(id);
    Objects.requireNonNull(progress);
    Start start;
    try {
      start = tx.inTransaction(() -> beginRescore(id)); // unit A
    } catch (RuntimeException e) {
      return notStarted(id, e);
    }
    return switch (start) {
      case Stop s -> s.outcome();
      case Go g -> runRescore(id, g, progress);
    };
  }

  private Start beginRescore(ApplicationId id) {
    ApplicationRecord rec = requireRecord(id);
    if (!rec.lifecycle().allows(ApplicationAction.RESCORE)) { // the State decides (SCORED only)
      return new Stop(
          new ItemOutcome(id, ItemOutcome.Kind.SKIPPED, rec.status(), "ERR-INVALID-STATE"));
    }
    JobPosting posting = requirePosting(rec.postingId()); // the NEW strategy (UC-03)
    ScreeningRun official = officialRun(id);
    CandidateProfile officialProfile =
        profiles
            .profileOf(official.id()) // absent / corrupt: unit A throws
            .orElseThrow(
                () ->
                    new IllegalStateException(
                        "ERR-PROFILE-MISSING")); // (ERR-PROFILE-MISSING / -CORRUPT)
    if (MatchCoverage.missesRequirement(officialProfile, posting)) { // 13.10: added requirement
      return new Stop(
          new ItemOutcome(
              id, ItemOutcome.Kind.FAILED, rec.status(), MatchCoverage.ERROR)); // no run row
    }
    OpenedRun opened =
        Runs.rescore(
            histories.nextRunId(),
            histories.nextRunNumber(id),
            official,
            officialTrail(id),
            posting.strategyConfig(),
            clock.instant());
    histories.saveRun(opened.run()); // official = false until success
    histories.save(opened.trail()); // inherited PARSING..MATCHING entries
    return new Go(
        opened,
        posting,
        rec.anonymizedCv(),
        rec.privacyScope()); // no lifecycle transition (DEC-PAT-26)
  }

  private ItemOutcome runRescore(ApplicationId id, Go g, PipelineListener progress) {
    CandidateProfileBuilder builder =
        CandidateProfileBuilder.start(id, clock, fingerprinter); // restored by replayFrom
    PipelineContext ctx =
        PipelineContext.forRun(
            id, g.posting(), builder, g.opened().trail(), g.scope(), publisherFor(progress));
    try {
      pipeline.replayFrom(Stage.SCORING, ctx); // Memento restore + stages 5-6 (FR-03.5)
      return tx.inTransaction(() -> finishRescore(id, g.opened(), ctx, builder)); // unit B
    } catch (RuntimeException e) { // e.g. ERR-SNAPSHOT-MISSING, persistence failure
      logPersistFailure(id, e);
      String code = ErrorCodes.of(e);
      // Unit C: the application stays SCORED; the trail of this attempt is not persisted (as in
      // screen).
      return tx.inTransaction(
          () -> {
            histories.saveRun(
                g.opened().run().finished(ApplicationStatus.STAGE_FAILED, clock.instant()));
            return new ItemOutcome(
                id, ItemOutcome.Kind.FAILED, ApplicationStatus.STAGE_FAILED, code);
          });
    }
  }

  private ItemOutcome finishRescore(
      ApplicationId id, OpenedRun opened, PipelineContext ctx, CandidateProfileBuilder builder) {
    Instant now = clock.instant();
    histories.save(opened.trail());
    Optional<PipelineFailure> failure = ctx.failure();
    if (failure.isEmpty()) { // T14
      profiles.save(opened.run().id(), builder.build());
      histories.saveRun(opened.run().finished(ApplicationStatus.SCORED, now));
      histories.makeOfficial(id, opened.run().id()); // the official score changes only here
      return new ItemOutcome(id, ItemOutcome.Kind.SUCCEEDED, ApplicationStatus.SCORED, null);
    }
    PipelineFailure f = failure.get(); // T15: kept for audit, pointer unchanged
    histories.saveRun(opened.run().finished(f.status(), now));
    return new ItemOutcome(
        id,
        ItemOutcome.Kind.FAILED,
        f.status(),
        f.errorCode()); // status = run outcome (4.15 rule 3)
  }

  // ================================================================ helpers

  /** The per-run subject: the job's tracker first, then the shared listeners (PAT-10 rule 3, DEC-ARC-05). */
  private PipelineEventPublisher publisherFor(PipelineListener progress) {
    List<PipelineListener> all = new ArrayList<>(1 + sharedListeners.size());
    all.add(progress);
    all.addAll(sharedListeners);
    return new PipelineEventPublisher(all);
  }

  /** Unit A threw: nothing was written; report the unchanged status. */
  private ItemOutcome notStarted(ApplicationId id, RuntimeException e) {
    String code = ErrorCodes.of(e);
    LOG.log(
        System.Logger.Level.WARNING,
        "event=job.item.not_started app="
            + id.displayId()
            + " code="
            + code
            + " exception="
            + e.getClass().getName());
    ApplicationStatus status =
        tx.readOnly(
            () ->
                applications
                    .find(id)
                    .map(ApplicationRecord::status)
                    .orElse(ApplicationStatus.STAGE_FAILED));
    return new ItemOutcome(id, ItemOutcome.Kind.FAILED, status, code);
  }

  private static void logPersistFailure(ApplicationId id, RuntimeException e) {
    LOG.log(
        System.Logger.Level.ERROR,
        "event=job.item.persist_failed app="
            + id.displayId()
            + " exception="
            + e.getClass().getName()
            + " at="
            + throwSite(e));
  }

  /**
   * The first ECSP frame that threw, below the invariant helpers, as {@code Class.method:line}: an identifier, never the
   * message (13.17, change request #211); {@code unknown} without one.
   */
  static String throwSite(Throwable e) {
    for (StackTraceElement f : e.getStackTrace()) {
      String c = f.getClassName();
      if (c.startsWith(ECSP_PACKAGE) && !c.equals(INVARIANTS)) {
        return c.substring(c.lastIndexOf('.') + 1)
            + "."
            + f.getMethodName()
            + ":"
            + f.getLineNumber();
      }
    }
    return "unknown";
  }

  private ApplicationRecord requireRecord(ApplicationId id) {
    return applications
        .find(id)
        .orElseThrow(() -> new NotFoundException("ERR-APPLICATION-NOT-FOUND"));
  }

  private JobPosting requirePosting(PostingId id) {
    return postings.find(id).orElseThrow(() -> new NotFoundException("ERR-POSTING-NOT-FOUND"));
  }

  private ScreeningRun officialRun(ApplicationId id) {
    return histories
        .officialRun(id)
        .orElseThrow(() -> new IllegalStateException("ERR-RECORD-MISSING"));
  }

  private ReadableTrail officialTrail(ApplicationId id) {
    return histories
        .officialTrail(id)
        .orElseThrow(() -> new IllegalStateException("ERR-RECORD-MISSING"));
  }
}
