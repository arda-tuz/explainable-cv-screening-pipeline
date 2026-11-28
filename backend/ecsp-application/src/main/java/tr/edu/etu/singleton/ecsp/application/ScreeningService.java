package tr.edu.etu.singleton.ecsp.application;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import tr.edu.etu.singleton.ecsp.anonymization.AnonymizationResult;
import tr.edu.etu.singleton.ecsp.anonymization.Anonymizer;
import tr.edu.etu.singleton.ecsp.anonymization.Clearance;
import tr.edu.etu.singleton.ecsp.anonymization.Inspection;
import tr.edu.etu.singleton.ecsp.anonymization.PiiFinding;
import tr.edu.etu.singleton.ecsp.anonymization.PiiFingerprints;
import tr.edu.etu.singleton.ecsp.anonymization.PrivacyGate;
import tr.edu.etu.singleton.ecsp.anonymization.PrivacyScope;
import tr.edu.etu.singleton.ecsp.anonymization.RedactionSpan;
import tr.edu.etu.singleton.ecsp.anonymization.ReviewTerms;
import tr.edu.etu.singleton.ecsp.application.export.MarkdownExporter;
import tr.edu.etu.singleton.ecsp.application.export.RankingDocument;
import tr.edu.etu.singleton.ecsp.application.job.ErrorCodes;
import tr.edu.etu.singleton.ecsp.application.job.JobItemRow;
import tr.edu.etu.singleton.ecsp.application.job.MatchCoverage;
import tr.edu.etu.singleton.ecsp.application.job.ScreeningJobRunner;
import tr.edu.etu.singleton.ecsp.explanation.ExplanationAssembler;
import tr.edu.etu.singleton.ecsp.explanation.ExplanationReport;
import tr.edu.etu.singleton.ecsp.extraction.OcrStats;
import tr.edu.etu.singleton.ecsp.history.MissingRecordException;
import tr.edu.etu.singleton.ecsp.history.ReadableTrail;
import tr.edu.etu.singleton.ecsp.history.ScreeningRun;
import tr.edu.etu.singleton.ecsp.history.StageRecord;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationStatus;
import tr.edu.etu.singleton.ecsp.kernel.JobId;
import tr.edu.etu.singleton.ecsp.kernel.JobType;
import tr.edu.etu.singleton.ecsp.kernel.PostingId;
import tr.edu.etu.singleton.ecsp.kernel.RunId;
import tr.edu.etu.singleton.ecsp.kernel.Stage;
import tr.edu.etu.singleton.ecsp.kernel.StageStatus;
import tr.edu.etu.singleton.ecsp.lifecycle.ApplicationAction;
import tr.edu.etu.singleton.ecsp.lifecycle.ApplicationLifecycle;
import tr.edu.etu.singleton.ecsp.lifecycle.ScreeningPlan;
import tr.edu.etu.singleton.ecsp.oracle.LlmRequestFactory;
import tr.edu.etu.singleton.ecsp.port.ApplicationRecord;
import tr.edu.etu.singleton.ecsp.port.ApplicationRepository;
import tr.edu.etu.singleton.ecsp.port.HistoryRepository;
import tr.edu.etu.singleton.ecsp.port.LlmAvailability;
import tr.edu.etu.singleton.ecsp.port.ModelSelection;
import tr.edu.etu.singleton.ecsp.port.NotFoundException;
import tr.edu.etu.singleton.ecsp.port.PostingRepository;
import tr.edu.etu.singleton.ecsp.port.ProfileRepository;
import tr.edu.etu.singleton.ecsp.port.RankingEntry;
import tr.edu.etu.singleton.ecsp.port.SpendLedger;
import tr.edu.etu.singleton.ecsp.port.TransactionRunner;
import tr.edu.etu.singleton.ecsp.posting.JobPosting;
import tr.edu.etu.singleton.ecsp.posting.StrategyBinding;
import tr.edu.etu.singleton.ecsp.posting.StrategyConfig;
import tr.edu.etu.singleton.ecsp.profile.AnonymizedCv;
import tr.edu.etu.singleton.ecsp.profile.CandidateProfile;
import tr.edu.etu.singleton.ecsp.sandbox.OfficialRun;
import tr.edu.etu.singleton.ecsp.sandbox.SandboxRefusedException;
import tr.edu.etu.singleton.ecsp.sandbox.WhatIfComparison;
import tr.edu.etu.singleton.ecsp.sandbox.WhatIfSandbox;
import tr.edu.etu.singleton.ecsp.scoring.ScoringStrategyProvider;
import tr.edu.etu.singleton.ecsp.scoring.StrategyDescriptor;
import tr.edu.etu.singleton.ecsp.spec.Violation;

/**
 * Pattern: Facade (Facade) - PAT-05; Facade over Pipes and Filters (+ Command Client) - H-5.
 * The only entry point of the api package (ArchUnit A13). Orchestrates; owns no business rule: every decision about an
 * application's state is asked from ApplicationLifecycle (PAT-12), every validity decision from a Specification (PAT-18).
 */
public final class ScreeningService {

  private static final System.Logger LOG = System.getLogger(ScreeningService.class.getName());
  private static final List<Stage> LLM_STAGES = // AR3-UC01 (F19)
      List.of(Stage.SKILL_EXTRACTION, Stage.MATCHING, Stage.SCORING, Stage.JUSTIFICATION);
  private static final String FINDING_UNKNOWN = "ERR-REVIEW-FINDING-UNKNOWN"; // 9.17 step 4

  /** Constructor parameter object; component list and order fixed by section 3.5.3. Every component non-null (J-4). */
  // MU2-FACADE holds the components of the skeleton, F4 and F6; the owner of every later F-method
  // adds the component it uses at its 3.5.3 position (responsibilities 6.1).
  public record Collaborators(
      PostingRepository postings,
      ApplicationRepository applications,
      HistoryRepository histories, // MU3-JOBS (F11)
      ProfileRepository profiles, // MU3-JOBS (F11)
      TransactionRunner tx,
      ApplicationImporter importer, // AR3-UC01 (F5)
      ScreeningJobRunner jobRunner, // MU3-JOBS (F9, F10, F11, F14)
      ScoringStrategyProvider strategies,
      String defaultStrategyName,
      ExplanationAssembler explanations, // BE3-UC04 (F15, F18)
      MarkdownExporter markdown, // BE3-UC04 (F18)
      WhatIfSandbox sandbox, // BE3-UC04 (F16)
      Anonymizer anonymizer, // AR3-UC01 (F8)
      PrivacyGate privacyGate, // AR3-UC01 (F7, F8)
      LlmAvailability llmAvailability, // AR3-SCORING (F12)
      SpendLedger spendLedger, // AR3-UC01 (F19)
      SystemFacts systemFacts, // AR3-UC01 (F19)
      Clock clock) {
    public Collaborators {
      Objects.requireNonNull(postings);
      Objects.requireNonNull(applications);
      Objects.requireNonNull(histories);
      Objects.requireNonNull(profiles);
      Objects.requireNonNull(tx);
      Objects.requireNonNull(importer);
      Objects.requireNonNull(jobRunner);
      Objects.requireNonNull(strategies);
      Objects.requireNonNull(defaultStrategyName);
      Objects.requireNonNull(explanations);
      Objects.requireNonNull(markdown);
      Objects.requireNonNull(sandbox);
      Objects.requireNonNull(anonymizer);
      Objects.requireNonNull(privacyGate);
      Objects.requireNonNull(llmAvailability);
      Objects.requireNonNull(spendLedger);
      Objects.requireNonNull(systemFacts);
      Objects.requireNonNull(clock);
    }
  }

  private final PostingRepository postings;
  private final ApplicationRepository applications;
  private final HistoryRepository histories;
  private final ProfileRepository profiles;
  private final TransactionRunner tx;
  private final ApplicationImporter importer;
  private final ScreeningJobRunner jobRunner;
  private final ScoringStrategyProvider strategies;
  private final RankingAssembler rankings;
  private final String defaultStrategyName;
  private final ExplanationAssembler explanations;
  private final MarkdownExporter markdown;
  private final WhatIfSandbox sandbox;
  private final Anonymizer anonymizer;
  private final PrivacyGate privacyGate;
  private final LlmAvailability llmAvailability;
  private final SpendLedger spendLedger;
  private final SystemFacts systemFacts;
  private final Clock clock;

  public ScreeningService(Collaborators c) {
    Objects.requireNonNull(c);
    this.postings = c.postings();
    this.applications = c.applications();
    this.histories = c.histories();
    this.profiles = c.profiles();
    this.tx = c.tx();
    this.importer = c.importer();
    this.jobRunner = c.jobRunner();
    this.strategies = c.strategies();
    this.rankings = new RankingAssembler(); // package-private helper, stateless
    this.defaultStrategyName = c.defaultStrategyName();
    this.explanations = c.explanations();
    this.markdown = c.markdown();
    this.sandbox = c.sandbox();
    this.anonymizer = c.anonymizer();
    this.privacyGate = c.privacyGate();
    this.llmAvailability = c.llmAvailability();
    this.spendLedger = c.spendLedger();
    this.systemFacts = c.systemFacts();
    this.clock = c.clock();
  }

  // ================================================================ postings (F1-F4, F13)

  public PostingView createPosting(CreatePostingCommand cmd) {
    Objects.requireNonNull(cmd);
    StrategyDescriptor d = descriptor(defaultStrategyName); // LLM_RUBRIC by default
    StrategyConfig config = new StrategyConfig(d.name(), d.defaultParameters());
    JobPosting created =
        tx.inTransaction(
            () -> {
              JobPosting p =
                  JobPosting.create(
                      postings.nextId(),
                      cmd.title(),
                      cmd.description(),
                      cmd.minYearsExperience(),
                      cmd.requirements(),
                      config,
                      clock.instant());
              requireValid(StrategyBinding.of(p), config); // POSTING rules incl. (5.4.5)
              postings.save(p); // insert (no row with this id yet)
              return p;
            });
    LOG.log(
        System.Logger.Level.INFO,
        "event=posting.created postingId="
            + created.id().value()
            + " requirements="
            + created.requirements().size());
    return postingView(created, List.of()); // no application yet
  }

  public PostingView updatePosting(PostingId id, UpdatePostingCommand cmd) {
    Objects.requireNonNull(id);
    Objects.requireNonNull(cmd);
    return tx.inTransaction(
        () -> {
          JobPosting current = requirePosting(id);
          JobPosting updated =
              current.withContent(
                  cmd.title(),
                  cmd.description(),
                  cmd.minYearsExperience(),
                  cmd.requirements(),
                  clock.instant());
          requireValid(
              StrategyBinding.of(updated),
              updated.strategyConfig()); // e.g. ERR-WEIGHT-REDISTRIBUTION
          postings.save(updated); // update; requirement rows replaced
          if (!current
              .requirementIds()
              .containsAll(updated.requirementIds())) { // a requirement was added (13.10)
            applications.releaseScoredSourceHashes(id); // DEC-APP-15 (b): re-upload allowed
          }
          return postingView(updated, lifecyclesOf(id));
        });
  }

  public List<PostingSummary> listPostings() {
    return tx.readOnly(
        () -> {
          Map<String, String> labels = labels();
          return postings.findAll().stream()
              .map(
                  p -> {
                    Map<CountBucket, Integer> b =
                        CountBucket.tally(lifecyclesOf(p.id())); // header rows only (DEC-DB-13)
                    return new PostingSummary(
                        p.id(),
                        p.title(),
                        p.strategyConfig().strategyName(),
                        labels.getOrDefault(
                            p.strategyConfig().strategyName(), p.strategyConfig().strategyName()),
                        p.requirements().size(),
                        p.required().size(),
                        p.preferred().size(),
                        CountBucket.total(b),
                        b.get(CountBucket.SCORED),
                        b.get(CountBucket.PENDING),
                        b.get(CountBucket.NEEDS_REVIEW),
                        b.get(CountBucket.FAILED),
                        p.updatedAt());
                  })
              .toList();
        });
  }

  public PostingView getPosting(PostingId id) {
    Objects.requireNonNull(id);
    return tx.readOnly(() -> postingView(requirePosting(id), lifecyclesOf(id)));
  }

  public PostingView setStrategy(PostingId id, StrategyConfig config) {
    Objects.requireNonNull(id);
    Objects.requireNonNull(config);
    return tx.inTransaction(
        () -> {
          JobPosting current = requirePosting(id);
          requireValid(
              StrategyBinding.of(current, config),
              config); // 2a unknown name, 3a invalid parameters
          JobPosting saved = current;
          if (!config.equals(current.strategyConfig())) { // idempotent PUT: no updatedAt bump
            saved = current.withStrategyConfig(config, clock.instant());
            postings.save(saved);
            LOG.log(
                System.Logger.Level.INFO,
                "event=posting.strategy.changed postingId="
                    + id.value()
                    + " strategy="
                    + config.strategyName());
          }
          return postingView(saved, lifecyclesOf(id));
        });
  }

  // ================================================================ UC-01 (F5-F8)

  public ImportResult importApplications(PostingId postingId, List<UploadedFile> files) {
    Objects.requireNonNull(postingId);
    Objects.requireNonNull(files);
    JobPosting posting =
        tx.readOnly(() -> requirePosting(postingId)); // 404 before any file is touched
    return importer.importAll(posting, files); // own units per file (TX-1)
  }

  public List<ApplicationSummary> listApplications(
      PostingId postingId, Set<ApplicationStatus> statuses) {
    Objects.requireNonNull(postingId);
    Objects.requireNonNull(statuses);
    return tx.readOnly(
        () -> {
          requirePosting(postingId);
          return applications.headers(postingId, Set.copyOf(statuses)).stream()
              .map(ApplicationSummary::of)
              .toList();
        });
  }

  public ApplicationView getApplication(ApplicationId id) {
    Objects.requireNonNull(id);
    return tx.readOnly(() -> applicationView(requireApplication(id)));
  }

  public ApplicationView reviewApplication(ApplicationId id, ReviewDecision decision) {
    Objects.requireNonNull(id);
    Objects.requireNonNull(decision);
    requireWellFormed(decision); // DEC-APP-08 / 9.17 step 4, before any read
    ApplicationView view =
        tx.inTransaction(
            () -> {
              ApplicationRecord rec = requireApplication(id);
              ApplicationLifecycle lifecycle = rec.lifecycle();
              lifecycle.requireAllowed(ApplicationAction.REVIEW); // PAT-12, else 409
              switch (decision.kind()) {
                case REJECT -> {
                  lifecycle.reviewRejected(); // T7
                  applications.saveLifecycle(lifecycle, null);
                }
                case CONFIRM ->
                    confirm(
                        rec,
                        lifecycle,
                        decision.extraTermsToRedact(),
                        decision.acknowledgedFindingKeys());
              }
              return applicationView(requireApplication(id)); // re-read: the persisted truth
            });
    LOG.log(
        System.Logger.Level.INFO,
        "event=application.reviewed app="
            + id.displayId()
            + " decision="
            + decision.kind()
            + " status="
            + view.status()
            + " openFindings="
            + view.piiFindings().size());
    return view;
  }

  // ================================================================ UC-02 / UC-03 jobs and ranking
  // (F9-F11, F14)

  public JobView startScreening(PostingId postingId, ScreeningRequest request) {
    Objects.requireNonNull(postingId);
    Objects.requireNonNull(request);
    Optional<List<ApplicationId>> explicit = request.explicitIds();
    List<JobItemRow> rows =
        tx.readOnly(
            () -> {
              requirePosting(postingId); // 404 first
              if (explicit.isPresent() && explicit.get().isEmpty()) { // [] never means "all"
                throw new JobRefusedException("ERR-NOTHING-TO-QUEUE"); // (DEC-APP-04)
              }
              List<ApplicationLifecycle> found =
                  applications.lifecycles(postingId, explicit.orElse(List.of())); // empty = all
              if (explicit.isEmpty()) { // "all pending" (DEC-APP-04)
                List<JobItemRow> pending =
                    found.stream()
                        // SCREEN or RETRY (DEC-PAT-44)
                        .filter(ApplicationLifecycle::acceptsScreeningJob)
                        .map(lc -> new JobItemRow(JobType.SCREENING, lc.id()))
                        .toList();
                if (pending.isEmpty()) throw new JobRefusedException("ERR-NOTHING-TO-QUEUE");
                return pending;
              }
              Map<ApplicationId, ApplicationLifecycle> byId = new LinkedHashMap<>();
              found.forEach(lc -> byId.put(lc.id(), lc));
              List<JobItemRow> accepted = new ArrayList<>();
              for (ApplicationId appId : explicit.get()) {
                ApplicationLifecycle lc = byId.get(appId);
                if (lc == null)
                  throw new NotFoundException(
                      "ERR-APPLICATION-NOT-FOUND"); // unknown or other posting
                if (lc.acceptsScreeningJob())
                  accepted.add(new JobItemRow(JobType.SCREENING, appId)); // DEC-PAT-44
              }
              if (accepted.isEmpty() // ruling N-15: say why, create no job
                  && byId.get(explicit.get().get(0)).planScreening()
                      instanceof ScreeningPlan.Refused r) {
                throw new JobRefusedException(r.errorCode());
              }
              return accepted;
            });
    return jobRunner.submit(
        JobType.SCREENING, postingId, rows); // Command Client -> Invoker (PAT-11)
  }

  public JobView getJob(JobId jobId) {
    Objects.requireNonNull(jobId);
    return jobRunner.view(jobId); // persisted counters + live stage
  }

  public JobView startRescoring(PostingId postingId) {
    Objects.requireNonNull(postingId);
    List<JobItemRow> rows =
        tx.readOnly(
            () -> {
              requirePosting(postingId);
              List<JobItemRow> scored = // lifecycles(.., List.of()) = every application
                  applications.lifecycles(postingId, List.of()).stream()
                      .filter(lc -> lc.allows(ApplicationAction.RESCORE))
                      .map(lc -> new JobItemRow(JobType.RESCORING, lc.id()))
                      .toList();
              if (scored.isEmpty()) throw new JobRefusedException("ERR-NOTHING-TO-QUEUE");
              return scored;
            });
    return jobRunner.submit(JobType.RESCORING, postingId, rows);
  }

  public RankingView ranking(PostingId postingId) {
    Objects.requireNonNull(postingId);
    JobId active =
        jobRunner.activeJob(postingId).orElse(null); // own readOnly unit (DEC-APP-07, TX-1)
    return tx.readOnly(() -> rankingOf(requirePosting(postingId), active));
  }

  public List<StrategyDescriptor> strategies() {
    return strategies.descriptors(llmAvailability.llmAvailable()); // UC-04 7a hint (PAT-19)
  }

  // ================================================================ UC-04 (F15, F16)

  public ExplanationReport explain(ApplicationId id) {
    Objects.requireNonNull(id);
    return tx.readOnly(() -> explanations.assemble(id)); // no LLM call (NFR-02 < 1 s, AT-09)
  }

  public WhatIfComparison whatIf(ApplicationId id, WhatIfRequest request) {
    Objects.requireNonNull(id);
    Objects.requireNonNull(request);
    OfficialRun official = tx.readOnly(() -> officialRun(id)); // DEC-ARC-04: the facade loads
    WhatIfComparison result =
        sandbox.run(official, request.substitution()); // outside any transaction (FR-04.5)
    LOG.log(
        System.Logger.Level.INFO,
        "event=whatif.finished app="
            + id.displayId()
            + " strategy="
            + request.strategyConfig().strategyName()
            + " failed="
            + result.variantProfile().isEmpty()
            + " costUsd="
            + result.costUsd());
    return result;
  }

  // ================================================================ exports (F17, F18) and system
  // info (F19)

  public String exportRankingMarkdown(PostingId postingId) {
    Objects.requireNonNull(postingId);
    Instant now = clock.instant();
    return tx.readOnly(
        () -> {
          JobPosting posting = requirePosting(postingId);
          List<RankingEntry> entries = profiles.rankingEntries(postingId);
          RankingView view =
              rankings.assemble(
                  posting, entries, labels(), null, histories.postingCostUsd(postingId));
          Map<ApplicationId, RunId> officialRuns = new HashMap<>();
          entries.forEach(
              e -> {
                if (e.score() != null) officialRuns.put(e.application().id(), e.score().runId());
              });
          List<RankingDocument.Row> ranked = new ArrayList<>(), unscored = new ArrayList<>();
          for (RankingRow r : view.rows()) { // ranked rows first, then unscored (14.10.1)
            CandidateProfile profile =
                r.rank() == null ? null : readableProfile(officialRuns.get(r.applicationId()));
            if (profile != null) {
              ranked.add(
                  new RankingDocument.Row(
                      r.rank(),
                      r.applicationId(),
                      r.status(),
                      profile,
                      r.scoredWithStrategyLabel(),
                      r.strategyOutdated()));
            } else { // unscored, or profile unreadable (14.10.1)
              unscored.add(
                  new RankingDocument.Row(
                      null,
                      r.applicationId(),
                      r.status(),
                      null,
                      r.scoredWithStrategyLabel(),
                      r.strategyOutdated()));
            }
          }
          List<RankingDocument.Row> rows = new ArrayList<>(ranked);
          rows.addAll(unscored);
          String name = posting.strategyConfig().strategyName();
          return markdown.ranking(
              new RankingDocument(
                  posting.id(),
                  posting.title(),
                  name,
                  labels().getOrDefault(name, name),
                  now,
                  rows));
        });
  }

  public String exportExplanationMarkdown(ApplicationId id) {
    Objects.requireNonNull(id);
    Instant now = clock.instant();
    return tx.readOnly(() -> markdown.explanation(explanations.assemble(id), now));
  }

  public SystemInfoView systemInfo() {
    SystemFacts f = systemFacts;
    List<SystemInfoView.StageModelInfo> stages =
        LLM_STAGES.stream()
            .map(
                s -> {
                  ModelSelection m = f.models().select(s);
                  return new SystemInfoView.StageModelInfo(
                      s,
                      LlmRequestFactory.promptIdOf(s),
                      f.models().promptVersion(s),
                      m.effort(),
                      m.maxTokens());
                })
            .toList();
    OcrStats ocr = f.ocr().stats(); // Proxy counters (PAT-17 rule 7)
    return new SystemInfoView(
        f.providerId(),
        f.models().models().get(0),
        f.llmTransport(),
        stages,
        llmAvailability.llmAvailable(),
        f.ocrEnabled() && f.ocr().isAvailable(),
        ocr.total(),
        ocr.timeouts(),
        f.unavailableDetectors().isEmpty(),
        f.unavailableDetectors(),
        spendLedger.totalUsd(),
        f.budgetLimitUsd(),
        f.uploadMaxFileBytes(),
        f.uploadMaxPages(),
        f.appVersion());
  }

  // ================================================================ private helpers

  /**
   * UC-04 what-if input (7.6.2): requireAllowed(WHAT_IF) BEFORE anything else is loaded (409 first). The sandbox
   * repeats the same check as its guard 1 (7.6.2) on the loaded lifecycle; the duplicate is deliberate and harmless.
   * A posting that gained a requirement after the official match is refused here (13.10): the replay from SCORING would
   * meet a MatchResult without a verdict for it and fail with a generic ERR-INVARIANT.
   */
  private OfficialRun officialRun(ApplicationId id) {
    ApplicationRecord rec = requireApplication(id);
    ApplicationLifecycle lifecycle = rec.lifecycle();
    lifecycle.requireAllowed(ApplicationAction.WHAT_IF); // SCORED only (T16)
    JobPosting posting =
        postings
            .find(rec.postingId())
            .orElseThrow(
                () -> new IllegalStateException("ERR-POSTING-NOT-FOUND")); // FK guarantees it
    ReadableTrail trail =
        histories
            .officialTrail(id)
            .orElseThrow(() -> new IllegalStateException("ERR-RECORD-MISSING"));
    ScreeningRun run =
        histories
            .officialRun(id)
            .orElseThrow(() -> new IllegalStateException("ERR-RECORD-MISSING"));
    CandidateProfile profile =
        profiles
            .profileOf(run.id())
            .orElseThrow(() -> new IllegalStateException("ERR-PROFILE-MISSING"));
    if (MatchCoverage.missesRequirement(
        profile, posting)) // 13.10: a new requirement has no verdict
    throw new SandboxRefusedException(
          List.of(
              Violation.of(
                  MatchCoverage.ERROR,
                  "requirements",
                  "a requirement was added after this application was matched")));
    return new OfficialRun(id, posting, trail, profile, lifecycle, rec.privacyScope());
  }

  /** DEC-APP-08 / 9.17 step 4, shape checks that need no database read (422 before the transaction). */
  private static void requireWellFormed(ReviewDecision d) {
    List<Violation> violations = new ArrayList<>();
    if (d.kind() == ReviewDecision.Kind.REJECT) { // 9.17 REJECT: both lists empty
      if (!d.extraTermsToRedact().isEmpty())
        violations.add(
            Violation.of(ReviewTerms.ERROR, "extraTermsToRedact", "REJECT takes no terms"));
      if (!d.acknowledgedFindingKeys().isEmpty())
        violations.add(
            Violation.of(
                FINDING_UNKNOWN, "acknowledgedFindingKeys", "REJECT takes no finding keys"));
    } else {
      for (int i :
          ReviewTerms.invalidIndexes(d.extraTermsToRedact())) // never echoes a term (PII, J-9)
      violations.add(
            Violation.of(
                ReviewTerms.ERROR,
                "extraTermsToRedact[" + i + "]",
                "a term is one line of "
                    + ReviewTerms.MIN_CHARS
                    + " to "
                    + ReviewTerms.MAX_CHARS
                    + " characters with a letter or digit, no brackets, not repeated, at most "
                    + ReviewTerms.MAX_TERMS
                    + " terms"));
      List<String> keys = d.acknowledgedFindingKeys();
      for (int i = 0; i < keys.size(); i++)
        if (!PiiFinding.KEY.matcher(keys.get(i)).matches())
          violations.add(
              Violation.of(
                  FINDING_UNKNOWN, "acknowledgedFindingKeys[" + i + "]", "not a finding key"));
    }
    if (!violations.isEmpty()) throw new RuleViolationException(violations);
  }

  /** DEC-PAT-32 CONFIRM inside the review transaction; algorithm 13.7.1 = 9.17 steps 2-8. */
  private void confirm(
      ApplicationRecord rec,
      ApplicationLifecycle lifecycle,
      List<String> terms,
      List<String> keys) {
    AnonymizedCv cv = rec.anonymizedCv();
    PiiFingerprints receipt = rec.receipt();
    List<RedactionSpan> redactions = rec.redactions();
    Set<String> open =
        findingKeys(
            privacyGate.inspect(rec.privacyScope(), cv)); // R3: findings open in the STORED text
    List<Violation> unknown = new ArrayList<>();
    for (int i = 0; i < keys.size(); i++)
      if (!open.contains(keys.get(i)))
        unknown.add(
            Violation.of(
                FINDING_UNKNOWN,
                "acknowledgedFindingKeys[" + i + "]",
                "no open finding has this key"));
    if (!unknown.isEmpty())
      throw new RuleViolationException(unknown); // R4: nothing written (rollback)
    if (!terms.isEmpty()) { // R5: local re-redaction, never logged
      AnonymizationResult r = anonymizer.redactExtraTerms(cv, receipt, redactions, terms);
      cv = r.cv();
      receipt = r.fingerprints();
      redactions = r.redactions(); // old spans moved, reviewer spans added (9.17.1 step 5)
    }
    Set<String> acknowledged = new TreeSet<>(rec.clearance().acknowledgedKeys());
    acknowledged.addAll(keys); // R6: clearance accumulates
    Clearance clearance =
        Clearance.confirmedByReviewer(acknowledged); // only caller in application (A35)
    applications.saveReview(
        rec.id(), cv, receipt, redactions, clearance); // R7: persisted before the final inspect
    Inspection last = privacyGate.inspect(new PrivacyScope(rec.id(), receipt, clearance), cv);
    if (last instanceof Inspection.Clean) { // R8
      lifecycle.reviewConfirmed(); // T6: ANONYMIZED, hadScreeningAttempt kept
      applications.saveLifecycle(lifecycle, null);
    } // Quarantined: stays NEEDS_REVIEW (DEC-APP-08)
  }

  /** The official profile for the ranking export; an unreadable one is exported unscored (14.10.1) and logged by code. */
  private CandidateProfile readableProfile(RunId runId) {
    try {
      return profiles.profileOf(runId).orElse(null);
    } catch (IllegalStateException e) { // ERR-PROFILE-CORRUPT (DEC-DB-12)
      LOG.log(
          System.Logger.Level.WARNING,
          "event=export.profile_unreadable runId=" + runId.value() + " code=" + ErrorCodes.of(e));
      return null;
    }
  }

  private static Set<String> findingKeys(Inspection inspection) {
    return switch (inspection) {
      case Inspection.Clean c -> Set.of();
      case Inspection.Quarantined q ->
          q.findings().stream().map(PiiFinding::key).collect(Collectors.toCollection(TreeSet::new));
    };
  }

  private ApplicationView applicationView(ApplicationRecord rec) {
    JobPosting posting =
        postings
            .find(rec.postingId())
            .orElseThrow(() -> new IllegalStateException("ERR-POSTING-NOT-FOUND"));
    ApplicationLifecycle lifecycle = rec.lifecycle();
    AnonymizedCv cv = rec.anonymizedCv();
    List<PiiFinding> findings = List.of();
    if (lifecycle.allows(ApplicationAction.REVIEW)
        && cv != null
        && rec.receipt() != null) { // display only, decides nothing
      findings =
          switch (privacyGate.inspect(rec.privacyScope(), cv)) {
            case Inspection.Clean c -> List.of();
            case Inspection.Quarantined q -> q.findings();
          };
    }
    List<String> details =
        lifecycle.allows(ApplicationAction.REVIEW)
            ? reviewDetails(rec.id())
            : List.of(); // DEC-APP-09
    List<RedactionSpan> redactions =
        lifecycle.allows(ApplicationAction.REVIEW) ? rec.redactions() : List.of(); // DEC-ANON-25
    return new ApplicationView(
        rec.id(),
        rec.postingId(),
        posting.title(),
        rec.status(),
        rec.reviewReasons(),
        details,
        lifecycle.allowedActions(),
        cv == null ? null : cv.method(),
        cv == null ? null : cv.ocrConfidence(),
        cv == null ? null : cv.text(),
        findings,
        redactions,
        cv == null ? Map.of() : cv.replacementCounts(),
        cv == null ? 0 : cv.imagesRemoved(),
        failureView(rec),
        rec.createdAt(),
        rec.updatedAt());
  }

  /** DEC-APP-03: code from the row; stage from failed_stage, else the official trail's last failed record, else PARSING. */
  private FailureView failureView(ApplicationRecord rec) {
    if (rec.failureCode() == null) return null;
    Stage stage =
        rec.failedStage() != null
            ? rec.failedStage()
            : lastFailedStage(rec.id()).orElse(Stage.PARSING);
    return new FailureView(stage, rec.status(), rec.failureCode());
  }

  private Optional<Stage> lastFailedStage(ApplicationId id) {
    return officialRecords(id).stream()
        .filter(r -> r.status() == StageStatus.FAILED)
        .map(StageRecord::stage)
        .reduce((a, b) -> b);
  }

  /**
   * DEC-APP-09: the review detail codes, from the official trail (no column of their own). Order: the reviewDetail fact of
   * the completed PARSING record, then of the completed ANONYMIZATION record (comma-joined by StageFacts.putList, absent
   * when empty), then the errorCode of each failed record with failureStatus NEEDS_REVIEW (guard block, 2c).
   */
  private List<String> reviewDetails(ApplicationId id) {
    List<StageRecord> records = officialRecords(id);
    List<String> details = new ArrayList<>();
    for (Stage local : List.of(Stage.PARSING, Stage.ANONYMIZATION)) {
      records.stream()
          .filter(r -> r.stage() == local && r.succeeded())
          .map(r -> r.facts().get("reviewDetail"))
          .filter(Objects::nonNull)
          .forEach(v -> details.addAll(Arrays.asList(v.split(","))));
    }
    records.stream()
        .filter(r -> !r.succeeded() && r.failureStatus() == ApplicationStatus.NEEDS_REVIEW)
        .map(StageRecord::errorCode)
        .forEach(details::add); // ERR-PII-BLOCKED / ERR-PII-PROVENANCE
    return List.copyOf(details);
  }

  /** Records of the official trail in stage order; empty when there is none or a record is corrupt (the explanation shows the gap). */
  private List<StageRecord> officialRecords(ApplicationId id) {
    try {
      return histories.officialTrail(id).map(ReadableTrail::records).orElse(List.of());
    } catch (MissingRecordException e) { // records() decodes lazily (DEC-MEM-12)
      return List.of();
    }
  }

  private RankingView rankingOf(JobPosting posting, JobId activeJob /* nullable */) {
    PostingId id = posting.id();
    return rankings.assemble(
        posting, profiles.rankingEntries(id), labels(), activeJob, histories.postingCostUsd(id));
  }

  private PostingView postingView(JobPosting p, List<ApplicationLifecycle> lifecycles) {
    Map<CountBucket, Integer> b = CountBucket.tally(lifecycles);
    String name = p.strategyConfig().strategyName();
    return new PostingView(
        p.id(),
        p.title(),
        p.description(),
        p.minYearsExperience(),
        p.requirements(),
        p.strategyConfig(),
        labels().getOrDefault(name, name),
        CountBucket.total(b),
        b.get(CountBucket.SCORED),
        b.get(CountBucket.PENDING),
        p.createdAt(),
        p.updatedAt());
  }

  /** Every application of the posting, from the light rows (lifecycles(.., List.of()) = all, 14.4.3); input of CountBucket. */
  private List<ApplicationLifecycle> lifecyclesOf(PostingId id) {
    return applications.lifecycles(id, List.of());
  }

  /** Strategy name -> display label, registry order (H-7). */
  private Map<String, String> labels() {
    Map<String, String> m = new LinkedHashMap<>();
    strategies.descriptors(true).forEach(d -> m.put(d.name(), d.label()));
    return m;
  }

  private StrategyDescriptor descriptor(String name) {
    return strategies.descriptors(true).stream()
        .filter(d -> d.name().equals(name))
        .findFirst()
        .orElseThrow(
            () ->
                new IllegalStateException(
                    "ERR-UNKNOWN-STRATEGY")); // EcspAssembly passes a registered name
  }

  /** UC-03 2a (UnknownStrategyException from get) and 3a / posting rules (RuleViolationException). */
  private void requireValid(StrategyBinding binding, StrategyConfig config) {
    List<Violation> violations = strategies.get(config).parameterRules().violationsOf(binding);
    if (!violations.isEmpty()) throw new RuleViolationException(violations);
  }

  private JobPosting requirePosting(PostingId id) {
    return postings.find(id).orElseThrow(() -> new NotFoundException("ERR-POSTING-NOT-FOUND"));
  }

  private ApplicationRecord requireApplication(ApplicationId id) {
    return applications
        .find(id)
        .orElseThrow(() -> new NotFoundException("ERR-APPLICATION-NOT-FOUND"));
  }
}
