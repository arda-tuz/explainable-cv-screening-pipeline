package tr.edu.etu.singleton.ecsp.testkit;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.function.Supplier;
import tr.edu.etu.singleton.ecsp.anonymization.Clearance;
import tr.edu.etu.singleton.ecsp.anonymization.PiiFingerprints;
import tr.edu.etu.singleton.ecsp.anonymization.RedactionSpan;
import tr.edu.etu.singleton.ecsp.history.EntryOrigin;
import tr.edu.etu.singleton.ecsp.history.ReadableTrail;
import tr.edu.etu.singleton.ecsp.history.ScreeningHistory;
import tr.edu.etu.singleton.ecsp.history.ScreeningRun;
import tr.edu.etu.singleton.ecsp.history.StageRecord;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationStatus;
import tr.edu.etu.singleton.ecsp.kernel.ExtractionMethod;
import tr.edu.etu.singleton.ecsp.kernel.Fingerprinter;
import tr.edu.etu.singleton.ecsp.kernel.PipelineFailure;
import tr.edu.etu.singleton.ecsp.kernel.PostingId;
import tr.edu.etu.singleton.ecsp.kernel.RunId;
import tr.edu.etu.singleton.ecsp.kernel.RunKind;
import tr.edu.etu.singleton.ecsp.kernel.SectionType;
import tr.edu.etu.singleton.ecsp.kernel.Stage;
import tr.edu.etu.singleton.ecsp.kernel.TokenType;
import tr.edu.etu.singleton.ecsp.lifecycle.ApplicationLifecycle;
import tr.edu.etu.singleton.ecsp.pipeline.AbstractPipelineFilter;
import tr.edu.etu.singleton.ecsp.pipeline.PipelineContext;
import tr.edu.etu.singleton.ecsp.pipeline.PipelineFilter;
import tr.edu.etu.singleton.ecsp.pipeline.ScreeningPipeline;
import tr.edu.etu.singleton.ecsp.pipeline.StageOutput;
import tr.edu.etu.singleton.ecsp.port.ApplicationHeader;
import tr.edu.etu.singleton.ecsp.port.ApplicationRecord;
import tr.edu.etu.singleton.ecsp.port.ApplicationRepository;
import tr.edu.etu.singleton.ecsp.port.HistoryRepository;
import tr.edu.etu.singleton.ecsp.port.PostingRepository;
import tr.edu.etu.singleton.ecsp.port.ProfileRepository;
import tr.edu.etu.singleton.ecsp.port.RankingEntry;
import tr.edu.etu.singleton.ecsp.port.TransactionRunner;
import tr.edu.etu.singleton.ecsp.posting.JobPosting;
import tr.edu.etu.singleton.ecsp.posting.RubricParameters;
import tr.edu.etu.singleton.ecsp.posting.StrategyConfig;
import tr.edu.etu.singleton.ecsp.posting.WeightedParameters;
import tr.edu.etu.singleton.ecsp.profile.AnonymizedCv;
import tr.edu.etu.singleton.ecsp.profile.CandidateProfile;
import tr.edu.etu.singleton.ecsp.profile.CandidateProfileBuilder;
import tr.edu.etu.singleton.ecsp.profile.ExtractedText;
import tr.edu.etu.singleton.ecsp.profile.Justification;
import tr.edu.etu.singleton.ecsp.profile.MatchResult;
import tr.edu.etu.singleton.ecsp.profile.PageText;
import tr.edu.etu.singleton.ecsp.profile.Score;
import tr.edu.etu.singleton.ecsp.profile.SkillSet;

/**
 * Hand-written in-memory fakes of the ports the job machinery uses (18.7 PD-1: no Spring, no Mockito), shared by the
 * application.job demonstration tests. Every CV text is English (GR-13).
 */
public final class JobFakes {

  public static final Instant T0 = Instant.parse("2026-11-02T09:00:00Z");
  public static final Clock CLOCK = Clock.fixed(T0, ZoneOffset.UTC);
  public static final Fingerprinter FINGERPRINTER =
      new Fingerprinter("test-only-hmac-key-0123456789abcdef");
  public static final PostingId POSTING_ID = new PostingId(7);
  public static final JobPosting POSTING =
      JobPosting.create(
          POSTING_ID,
          "Backend Developer (Java)",
          "Builds Java services",
          2.0,
          List.of(),
          new StrategyConfig("LLM_RUBRIC", RubricParameters.DEFAULT),
          T0);
  public static final AnonymizedCv CV =
      new AnonymizedCv(
          "[CANDIDATE]\nJava developer",
          Map.of(SectionType.CONTACT, "[CANDIDATE]", SectionType.SKILLS, "Java developer"),
          ExtractionMethod.PDF_TEXT_LAYER,
          null,
          Map.of(TokenType.CANDIDATE, 1),
          0);

  private JobFakes() {}

  // ---------------------------------------------------------------- rows and runs

  /** The application row in the given lifecycle projection, with its stage-2 result stored. */
  public static ApplicationRecord record(
      ApplicationId id, ApplicationStatus status, Stage failedStage /* nullable */) {
    return new ApplicationRecord(
        id,
        POSTING_ID,
        status,
        failedStage,
        Set.of(),
        failedStage != null,
        CV,
        PiiFingerprints.empty(),
        Clearance.none(),
        failedStage == null ? null : "ERR-LLM-UNAVAILABLE",
        runOne(id),
        T0,
        T0,
        List.<RedactionSpan>of());
  }

  public static RunId runOne(ApplicationId id) {
    return new RunId(id.value() * 100);
  }

  /** Run 1 of the application after an import (UC-01) or after a failed stage-3 attempt. */
  public static ScreeningRun importedRun(ApplicationId id, ApplicationStatus outcome) {
    return new ScreeningRun(
        runOne(id), id, 1, RunKind.INITIAL, null, POSTING.strategyConfig(), true, T0, T0, outcome);
  }

  /** The stored own entries of run 1 after UC-01: snapshots and completed records of PARSING and ANONYMIZATION. */
  public static ScreeningHistory importTrail(ApplicationId id) {
    return importTrail(id, true);
  }

  /** As importTrail, but with ANONYMIZATION recorded as failed: such a trail is not continuable (7.4). */
  public static ScreeningHistory damagedImportTrail(ApplicationId id) {
    return importTrail(id, false);
  }

  private static ScreeningHistory importTrail(ApplicationId id, boolean anonymizationSucceeded) {
    ScreeningHistory trail = new ScreeningHistory(runOne(id), id);
    CandidateProfileBuilder b = CandidateProfileBuilder.start(id, CLOCK, FINGERPRINTER);
    trail.saveBefore(Stage.PARSING, b.createMemento(Stage.PARSING));
    b.withExtractedText(
        ExtractedText.of(
            List.of(
                new PageText(
                    1, "Alex Sample\nJava developer", ExtractionMethod.PDF_TEXT_LAYER, null)),
            Map.of(SectionType.CONTACT, "Alex Sample", SectionType.SKILLS, "Java developer"),
            0));
    trail.record(StageRecord.completed(Stage.PARSING, List.of(), Map.of(), Duration.ZERO, T0));
    trail.saveBefore(Stage.ANONYMIZATION, b.createMemento(Stage.ANONYMIZATION));
    trail.record(
        anonymizationSucceeded
            ? StageRecord.completed(Stage.ANONYMIZATION, List.of(), Map.of(), Duration.ZERO, T0)
            : StageRecord.failed(
                Stage.ANONYMIZATION,
                ApplicationStatus.STAGE_FAILED,
                "ERR-STAGE-FAILED",
                Duration.ZERO,
                T0,
                List.of()));
    return trail;
  }

  // ---------------------------------------------------------------- pipeline

  /**
   * The six-stage engine with scripted filters. Every filter writes its builder part; before that, the
   * SKILL_EXTRACTION filter calls {@code onSkillExtraction} with the application id (it may record, inspect or throw).
   */
  public static ScreeningPipeline pipeline(Consumer<ApplicationId> onSkillExtraction) {
    List<PipelineFilter> filters = new ArrayList<>();
    for (Stage s : Stage.pipeline()) filters.add(new ScriptedFilter(s, onSkillExtraction));
    return new ScreeningPipeline(filters, CLOCK);
  }

  /** ConcreteClass of PAT-01 for the tests: writes the one builder part its stage produces (6.9). */
  private static final class ScriptedFilter extends AbstractPipelineFilter {
    private final Stage stage;
    private final Consumer<ApplicationId> onSkillExtraction;

    ScriptedFilter(Stage stage, Consumer<ApplicationId> onSkillExtraction) {
      super(CLOCK);
      this.stage = stage;
      this.onSkillExtraction = onSkillExtraction;
    }

    @Override
    public Stage stage() {
      return stage;
    }

    @Override
    protected StageOutput doProcess(PipelineContext ctx) {
      CandidateProfileBuilder b = ctx.builder();
      switch (stage) {
        case PARSING, ANONYMIZATION, COMPLETED ->
            throw new IllegalStateException("ERR-PIPELINE-RANGE"); // never run by a job
        case SKILL_EXTRACTION -> {
          onSkillExtraction.accept(ctx.applicationId());
          b.withSkills(SkillSet.empty(0, YearMonth.of(2026, 11)));
        }
        case MATCHING ->
            b.withMatch(
                new MatchResult(
                    List.of(), 0.0, List.of(), "No relevant experience found", List.of()));
        case SCORING ->
            b.withScore(
                Score.knockOut(
                    "MUST_HAVE_FIRST", WeightedParameters.DEFAULT, "Missing required: R1"));
        case JUSTIFICATION ->
            b.withJustification(
                new Justification(
                    "No required skill is evidenced",
                    "The CV evidences none of the required skills.",
                    List.of(),
                    List.of()));
      }
      return StageOutput.none();
    }
  }

  // ---------------------------------------------------------------- ports

  /** Pass-through TransactionRunner that counts units and tells whether a unit is open (DEC-APP-01 checks). */
  public static final class Tx implements TransactionRunner {
    private int depth;
    public int writeUnits;

    @Override
    public <T> T inTransaction(Supplier<T> work) {
      writeUnits++;
      return unit(work);
    }

    @Override
    public <T> T readOnly(Supplier<T> work) {
      return unit(work);
    }

    private <T> T unit(Supplier<T> work) {
      depth++;
      try {
        return work.get();
      } finally {
        depth--;
      }
    }

    public boolean inUnit() {
      return depth > 0;
    }
  }

  public static final class Postings implements PostingRepository {
    @Override
    public PostingId nextId() {
      throw new UnsupportedOperationException();
    }

    @Override
    public void save(JobPosting posting) {
      throw new UnsupportedOperationException();
    }

    @Override
    public Optional<JobPosting> find(PostingId id) {
      return id.equals(POSTING_ID) ? Optional.of(POSTING) : Optional.empty();
    }

    @Override
    public List<JobPosting> findAll() {
      return List.of(POSTING);
    }
  }

  /** Rows by id; saveLifecycle writes the 5.8.5 projection back, so the next unit reads the new state (TX-6). */
  public static final class Applications implements ApplicationRepository {
    private final Map<ApplicationId, ApplicationRecord> rows = new HashMap<>();
    private final Set<ApplicationId> broken = new HashSet<>();
    public final List<ApplicationStatus> savedStatuses = new CopyOnWriteArrayList<>();

    public Applications put(ApplicationRecord r) {
      rows.put(r.id(), r);
      return this;
    }

    /** Every read of this row throws, inside and outside a unit (the receiver itself then throws). */
    public void breakRow(ApplicationId id) {
      broken.add(id);
    }

    public ApplicationLifecycle lifecycleOf(ApplicationId id) {
      return rows.get(id).lifecycle();
    }

    @Override
    public synchronized Optional<ApplicationRecord> find(ApplicationId id) {
      if (broken.contains(id)) throw new IllegalStateException("ERR-STORE-CORRUPT");
      return Optional.ofNullable(rows.get(id));
    }

    @Override
    public synchronized void saveLifecycle(
        ApplicationLifecycle lifecycle, PipelineFailure cause /* nullable */) {
      ApplicationRecord r = rows.get(lifecycle.id());
      rows.put(
          r.id(),
          new ApplicationRecord(
              r.id(),
              r.postingId(),
              lifecycle.status(),
              cause == null ? null : cause.stage(),
              r.reviewReasons(),
              r.screeningAttempted(),
              r.anonymizedCv(),
              r.receipt(),
              r.clearance(),
              cause == null ? null : cause.errorCode(),
              r.officialRunId(),
              r.createdAt(),
              T0,
              r.redactions()));
      savedStatuses.add(lifecycle.status());
    }

    @Override
    public ApplicationId insertReceived(PostingId postingId, String sourceSha256) {
      throw new UnsupportedOperationException();
    }

    @Override
    public Optional<ApplicationId> findBySourceHash(PostingId postingId, String sourceSha256) {
      throw new UnsupportedOperationException();
    }

    @Override
    public int releaseScoredSourceHashes(PostingId postingId) {
      throw new UnsupportedOperationException();
    }

    @Override
    public List<ApplicationHeader> headers(PostingId postingId, Set<ApplicationStatus> statuses) {
      throw new UnsupportedOperationException();
    }

    @Override
    public List<ApplicationLifecycle> lifecycles(PostingId postingId, List<ApplicationId> ids) {
      throw new UnsupportedOperationException();
    }

    @Override
    public List<ApplicationId> idsWithStatus(ApplicationStatus status) {
      throw new UnsupportedOperationException();
    }

    @Override
    public void saveAnonymization(
        ApplicationId id,
        AnonymizedCv cv,
        PiiFingerprints receipt,
        List<RedactionSpan> redactions) {
      throw new UnsupportedOperationException();
    }

    @Override
    public void saveReview(
        ApplicationId id,
        AnonymizedCv cv,
        PiiFingerprints receipt,
        List<RedactionSpan> redactions,
        Clearance clearance) {
      throw new UnsupportedOperationException();
    }
  }

  /** Official run and trail per application; records every write; save(trail) can be made to throw. */
  public static final class Histories implements HistoryRepository {
    private final Map<ApplicationId, ScreeningRun> officialRuns = new HashMap<>();
    private final Map<ApplicationId, ReadableTrail> officialTrails = new HashMap<>();
    private long nextRun = 10_000;
    public final List<ScreeningRun> savedRuns = new CopyOnWriteArrayList<>();
    public final List<ScreeningHistory> savedTrails = new CopyOnWriteArrayList<>();
    public final List<RunId> madeOfficial = new CopyOnWriteArrayList<>();
    public RuntimeException failSave; // nullable: thrown by save(trail)

    public Histories official(ScreeningRun run, ReadableTrail trail) {
      officialRuns.put(run.applicationId(), run);
      officialTrails.put(run.applicationId(), trail);
      return this;
    }

    public int writes() {
      return savedRuns.size() + savedTrails.size() + madeOfficial.size();
    }

    @Override
    public void save(ScreeningHistory officialTrail) {
      if (failSave != null) throw failSave;
      savedTrails.add(officialTrail);
    }

    @Override
    public synchronized Optional<ReadableTrail> officialTrail(ApplicationId id) {
      return Optional.ofNullable(officialTrails.get(id));
    }

    @Override
    public synchronized Optional<ScreeningRun> officialRun(ApplicationId id) {
      return Optional.ofNullable(officialRuns.get(id));
    }

    @Override
    public synchronized RunId nextRunId() {
      return new RunId(nextRun++);
    }

    @Override
    public int nextRunNumber(ApplicationId id) {
      return 2;
    }

    @Override
    public void saveRun(ScreeningRun run) {
      savedRuns.add(run);
    }

    @Override
    public void makeOfficial(ApplicationId id, RunId runId) {
      madeOfficial.add(runId);
    }

    @Override
    public List<EntryOrigin> entryOrigins(RunId runId) {
      throw new UnsupportedOperationException();
    }

    @Override
    public Optional<String> snapshotDocument(RunId runId, Stage before) {
      throw new UnsupportedOperationException();
    }

    @Override
    public List<ScreeningRun> runningRuns() {
      throw new UnsupportedOperationException();
    }

    @Override
    public BigDecimal postingCostUsd(PostingId postingId) {
      throw new UnsupportedOperationException();
    }
  }

  public static final class Profiles implements ProfileRepository {
    public final Map<RunId, CandidateProfile> saved = new HashMap<>();

    @Override
    public synchronized void save(RunId runId, CandidateProfile profile) {
      saved.put(runId, profile);
    }

    @Override
    public synchronized Optional<CandidateProfile> profileOf(RunId runId) {
      return Optional.ofNullable(saved.get(runId));
    }

    @Override
    public List<RankingEntry> rankingEntries(PostingId postingId) {
      throw new UnsupportedOperationException();
    }
  }
}
