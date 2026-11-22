package tr.edu.etu.singleton.ecsp.scoring;

import java.util.Objects;
import tr.edu.etu.singleton.ecsp.oracle.LlmRequestFactory;
import tr.edu.etu.singleton.ecsp.oracle.VerifiedAnswer;
import tr.edu.etu.singleton.ecsp.oracle.VerifiedOracle;
import tr.edu.etu.singleton.ecsp.port.llm.RubricScoringOutput;
import tr.edu.etu.singleton.ecsp.posting.PostingRules;
import tr.edu.etu.singleton.ecsp.posting.RubricParameters;
import tr.edu.etu.singleton.ecsp.posting.StrategyBinding;
import tr.edu.etu.singleton.ecsp.posting.StrategyParameters;
import tr.edu.etu.singleton.ecsp.profile.Score;
import tr.edu.etu.singleton.ecsp.spec.Specification;

/** Pattern: Strategy (ConcreteStrategy) - PAT-03; Verified Oracle (Client) - PAT-20. The LLM judges, Java computes. */
public final class LlmRubricScoringStrategy implements ScoringStrategy {

  public static final String NAME = "LLM_RUBRIC";
  private final VerifiedOracle oracle;
  private final LlmRequestFactory requests;

  public LlmRubricScoringStrategy(
      ScoringServices services) { // constructor reference in the catalog (PAT-06)
    this.oracle = Objects.requireNonNull(services.oracle());
    this.requests = Objects.requireNonNull(services.requests());
  }

  @Override
  public String name() {
    return NAME;
  }

  @Override
  public String label() {
    return "LLM Rubric Scoring";
  }

  @Override
  public String description() {
    return "The LLM scores each rubric criterion from 0 to 10 using the match results; Java"
        + " computes the weighted total.";
  }

  @Override
  public boolean requiresLlm() {
    return true;
  }

  @Override
  public StrategyParameters defaultParameters() {
    return RubricParameters.DEFAULT;
  } // 40 / 25 / 20 / 15

  @Override
  public Specification<StrategyBinding> parameterRules() {
    return PostingRules.RUBRIC;
  }

  @Override
  public Score score(ScoringInput in) {
    if (!(in.posting().strategyConfig().parameters() instanceof RubricParameters rubric))
      throw new IllegalArgumentException(
          "ERR-STRATEGY-PARAMS"); // unreachable after PostingRules.RUBRIC
    VerifiedAnswer<RubricScoringOutput> answer =
        oracle.ask( // LlmException propagates (12.5.5)
            requests.rubricScoring(in.privacy(), in.match(), in.posting(), rubric),
            RubricScoringOutput.class,
            new RubricScoreVerifier(rubric)); // plain new: no template here (PAT-13 contrast)
    return Scores.rubric(
        NAME, rubric, answer.value(), answer.calls()); // every attempt in Score.llmCalls
  }
}
