package tr.edu.etu.singleton.ecsp.application;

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
      ScoringStrategyProvider strategies) {
    public Collaborators {
      Objects.requireNonNull(postings);
      Objects.requireNonNull(applications);
      Objects.requireNonNull(tx);
      Objects.requireNonNull(strategies);
    }
  }

  private final PostingRepository postings;
  private final ApplicationRepository applications;
  private final TransactionRunner tx;
  private final ScoringStrategyProvider strategies;

  public ScreeningService(Collaborators c) {
    Objects.requireNonNull(c);
    this.postings = c.postings();
    this.applications = c.applications();
    this.tx = c.tx();
    this.strategies = c.strategies();
  }

  // ================================================================ postings (F1-F4, F13)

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
