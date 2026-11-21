package tr.edu.etu.singleton.ecsp.application;

import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationStatus;
import tr.edu.etu.singleton.ecsp.kernel.PostingId;
import tr.edu.etu.singleton.ecsp.lifecycle.ApplicationLifecycle;
import tr.edu.etu.singleton.ecsp.port.ApplicationRecord;
import tr.edu.etu.singleton.ecsp.port.ApplicationRepository;
import tr.edu.etu.singleton.ecsp.port.NotFoundException;
import tr.edu.etu.singleton.ecsp.port.PostingRepository;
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
      TransactionRunner tx,
      ScoringStrategyProvider strategies,
      String defaultStrategyName,
      Clock clock) {
    public Collaborators {
      Objects.requireNonNull(postings);
      Objects.requireNonNull(applications);
      Objects.requireNonNull(tx);
      Objects.requireNonNull(strategies);
      Objects.requireNonNull(defaultStrategyName);
      Objects.requireNonNull(clock);
    }
  }

  private final PostingRepository postings;
  private final ApplicationRepository applications;
  private final TransactionRunner tx;
  private final ScoringStrategyProvider strategies;
  private final String defaultStrategyName;
  private final Clock clock;

  public ScreeningService(Collaborators c) {
    Objects.requireNonNull(c);
    this.postings = c.postings();
    this.applications = c.applications();
    this.tx = c.tx();
    this.strategies = c.strategies();
    this.defaultStrategyName = c.defaultStrategyName();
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

  // ================================================================ private helpers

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
