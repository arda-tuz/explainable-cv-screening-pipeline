package tr.edu.etu.singleton.ecsp.sandbox;

import java.time.Clock;
import java.util.List;
import java.util.Objects;
import tr.edu.etu.singleton.ecsp.history.SandboxTrail;
import tr.edu.etu.singleton.ecsp.history.StageRecord;
import tr.edu.etu.singleton.ecsp.kernel.Fingerprinter;
import tr.edu.etu.singleton.ecsp.kernel.Stage;
import tr.edu.etu.singleton.ecsp.lifecycle.ApplicationAction;
import tr.edu.etu.singleton.ecsp.pipeline.PipelineContext;
import tr.edu.etu.singleton.ecsp.pipeline.PipelineEventPublisher;
import tr.edu.etu.singleton.ecsp.pipeline.ScreeningPipeline;
import tr.edu.etu.singleton.ecsp.port.LlmAvailability;
import tr.edu.etu.singleton.ecsp.posting.JobPosting;
import tr.edu.etu.singleton.ecsp.posting.StrategyBinding;
import tr.edu.etu.singleton.ecsp.profile.CandidateProfileBuilder;
import tr.edu.etu.singleton.ecsp.scoring.ScoringStrategy;
import tr.edu.etu.singleton.ecsp.scoring.ScoringStrategyProvider;
import tr.edu.etu.singleton.ecsp.spec.Violation;

/** Pattern: Audited Step (Sandbox, Sandboxed variant) - PAT-09. Holds NO repository reference: there is nothing it could persist with. */
public final class WhatIfSandbox {
  private final ScreeningPipeline pipeline;
  private final ScoringStrategyProvider strategies;
  private final LlmAvailability llm;
  private final Clock clock;
  private final Fingerprinter fingerprinter;

  public WhatIfSandbox(
      ScreeningPipeline pipeline,
      ScoringStrategyProvider strategies,
      LlmAvailability llm,
      Clock clock,
      Fingerprinter fingerprinter) {
    this.pipeline = Objects.requireNonNull(pipeline);
    this.strategies = Objects.requireNonNull(strategies);
    this.llm = Objects.requireNonNull(llm);
    this.clock = Objects.requireNonNull(clock);
    this.fingerprinter = Objects.requireNonNull(fingerprinter);
  }

  public WhatIfComparison run(OfficialRun official, PolicySubstitution change) {
    Objects.requireNonNull(official);
    Objects.requireNonNull(change);
    official.lifecycle().requireAllowed(ApplicationAction.WHAT_IF); // 1 State (PAT-12)
    ScoringStrategy strategy = strategies.get(change.strategy()); // 2 Strategy + Singleton (H-4)
    boolean llmUp = llm.llmAvailable(); // 3 Circuit Breaker (PAT-19), UC-04 7a
    if (!llmUp && strategy.requiresLlm())
      throw refused(
          "ERR-LLM-UNAVAILABLE",
          "strategy",
          "the AI service is unavailable; only deterministic strategies can be tried");
    // guards 3b and 4 removed (DEC-LLM-MODEL): a what-if cannot change the model
    List<Violation> invalid =
        strategy
            .parameterRules() // 5 Specification (PAT-18) / H-7
            .violationsOf(new StrategyBinding(official.posting(), change.strategy().parameters()));
    if (!invalid.isEmpty()) throw new SandboxRefusedException(invalid);

    JobPosting variant =
        official.posting().withStrategyConfig(change.strategy()); // in-memory copy only
    SandboxTrail trail = SandboxTrail.forkOf(official.trail(), Stage.SCORING); // rule S1
    CandidateProfileBuilder builder =
        CandidateProfileBuilder.start(official.applicationId(), clock, fingerprinter);
    PipelineContext ctx =
        PipelineContext.forWhatIf(
            official.applicationId(),
            variant,
            builder,
            trail,
            official.privacyScope(),
            PipelineEventPublisher.silent()); // rule S2: silent

    pipeline.replayFrom(Stage.SCORING, ctx); // Memento restore + stages 5-6
    List<StageRecord> records = trail.localRecords();
    return ctx.failure()
        .map(f -> WhatIfComparison.failed(official.profile(), f, records))
        .orElseGet(() -> WhatIfComparison.of(official.profile(), builder.build(), records));
  }

  private static SandboxRefusedException refused(String code, String path, String message) {
    return new SandboxRefusedException(List.of(Violation.of(code, path, message)));
  }
}
