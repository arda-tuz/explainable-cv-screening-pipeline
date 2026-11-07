package tr.edu.etu.singleton.ecsp.pipeline.filters;

import java.time.Clock;
import java.util.Objects;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationStatus;
import tr.edu.etu.singleton.ecsp.kernel.Stage;
import tr.edu.etu.singleton.ecsp.pipeline.AbstractPipelineFilter;
import tr.edu.etu.singleton.ecsp.pipeline.InputValidationException;
import tr.edu.etu.singleton.ecsp.pipeline.PipelineContext;
import tr.edu.etu.singleton.ecsp.pipeline.StageFailure;
import tr.edu.etu.singleton.ecsp.pipeline.StageOutput;
import tr.edu.etu.singleton.ecsp.profile.Score;
import tr.edu.etu.singleton.ecsp.scoring.ScoringInput;
import tr.edu.etu.singleton.ecsp.scoring.ScoringStrategyProvider;
import tr.edu.etu.singleton.ecsp.scoring.UnknownStrategyException;

/** Pattern: Template Method (ConcreteClass) - PAT-01; Strategy (Context) - PAT-03; Audited Step (ConcreteStep) - PAT-09 */
public final class ScoringFilter extends AbstractPipelineFilter {

  private final ScoringStrategyProvider
      strategies; // RegisteredStrategyProvider bound to the Singleton catalog (H-4)

  public ScoringFilter(Clock clock, ScoringStrategyProvider strategies) {
    super(clock);
    this.strategies = Objects.requireNonNull(strategies);
  }

  @Override
  public Stage stage() {
    return Stage.SCORING;
  }

  @Override
  protected void validateInput(PipelineContext ctx) {
    if (!ctx.builder().hasMatch())
      throw new InputValidationException("ERR-STAGE-PRECONDITION", stage());
  }

  @Override
  protected StageOutput doProcess(PipelineContext ctx) {
    Score s =
        strategies
            .get(ctx.posting().strategyConfig()) // no switch over policies (FR-03.3)
            .score(new ScoringInput(ctx.builder().match(), ctx.posting(), ctx.privacyScope()));
    ctx.builder().withScore(s);
    return new StageOutput(
        s.llmCalls(),
        StageFacts.create() // empty calls for deterministic strategies
            .put("strategy", s.strategyName())
            .putDecimal("value", s.value())
            .put("knockedOut", s.knockedOut())
            .put("contributions", s.contributions().size())
            .build());
  }

  @Override
  protected StageFailure onError(RuntimeException e) {
    if (e instanceof UnknownStrategyException)
      return new StageFailure(ApplicationStatus.STAGE_FAILED, "ERR-UNKNOWN-STRATEGY");
    return super.onError(e);
  }
}
