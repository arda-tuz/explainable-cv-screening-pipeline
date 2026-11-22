package tr.edu.etu.singleton.ecsp.application;

import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import tr.edu.etu.singleton.ecsp.application.job.JobItemRow;
import tr.edu.etu.singleton.ecsp.application.job.ScreeningJobRunner;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationStatus;
import tr.edu.etu.singleton.ecsp.kernel.JobId;
import tr.edu.etu.singleton.ecsp.kernel.JobType;
import tr.edu.etu.singleton.ecsp.kernel.PostingId;
import tr.edu.etu.singleton.ecsp.lifecycle.ApplicationAction;
import tr.edu.etu.singleton.ecsp.lifecycle.ApplicationLifecycle;
import tr.edu.etu.singleton.ecsp.lifecycle.ScreeningPlan;
import tr.edu.etu.singleton.ecsp.port.ApplicationRecord;
import tr.edu.etu.singleton.ecsp.port.ApplicationRepository;
import tr.edu.etu.singleton.ecsp.port.HistoryRepository;
import tr.edu.etu.singleton.ecsp.port.LlmAvailability;
import tr.edu.etu.singleton.ecsp.port.NotFoundException;
import tr.edu.etu.singleton.ecsp.port.PostingRepository;
import tr.edu.etu.singleton.ecsp.port.ProfileRepository;
import tr.edu.etu.singleton.ecsp.port.TransactionRunner;
import tr.edu.etu.singleton.ecsp.posting.JobPosting;
import tr.edu.etu.singleton.ecsp.posting.StrategyBinding;
import tr.edu.etu.singleton.ecsp.posting.StrategyConfig;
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

  /** Constructor parameter object; component list and order fixed by section 3.5.3. Every component non-null (J-4). */
  // MU2-FACADE holds the components of the skeleton, F4 and F6; the owner of every later F-method
  // adds the component it uses at its 3.5.3 position (responsibilities 6.1).
  public record Collaborators(
      PostingRepository postings,
      ApplicationRepository applications,
      HistoryRepository histories, // MU3-JOBS (F11)
      ProfileRepository profiles, // MU3-JOBS (F11)
      TransactionRunner tx,
      ScreeningJobRunner jobRunner, // MU3-JOBS (F9, F10, F11, F14)
      ScoringStrategyProvider strategies,
      String defaultStrategyName,
      LlmAvailability llmAvailability, // AR3-SCORING (F12)
      Clock clock) {
    public Collaborators {
      Objects.requireNonNull(postings);
      Objects.requireNonNull(applications);
      Objects.requireNonNull(histories);
      Objects.requireNonNull(profiles);
      Objects.requireNonNull(tx);
      Objects.requireNonNull(jobRunner);
      Objects.requireNonNull(strategies);
      Objects.requireNonNull(defaultStrategyName);
      Objects.requireNonNull(llmAvailability);
      Objects.requireNonNull(clock);
    }
  }

  private final PostingRepository postings;
  private final ApplicationRepository applications;
  private final HistoryRepository histories;
  private final ProfileRepository profiles;
  private final TransactionRunner tx;
  private final ScreeningJobRunner jobRunner;
  private final ScoringStrategyProvider strategies;
  private final RankingAssembler rankings;
  private final String defaultStrategyName;
  private final LlmAvailability llmAvailability;
  private final Clock clock;

  public ScreeningService(Collaborators c) {
    Objects.requireNonNull(c);
    this.postings = c.postings();
    this.applications = c.applications();
    this.histories = c.histories();
    this.profiles = c.profiles();
    this.tx = c.tx();
    this.jobRunner = c.jobRunner();
    this.strategies = c.strategies();
    this.rankings = new RankingAssembler(); // package-private helper, stateless
    this.defaultStrategyName = c.defaultStrategyName();
    this.llmAvailability = c.llmAvailability();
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

  public List<StrategyDescriptor> strategies() {
    return strategies.descriptors(llmAvailability.llmAvailable()); // UC-04 7a hint (PAT-19)
  }

  // ================================================================ UC-01 (F5-F8)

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

  // ================================================================ private helpers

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
