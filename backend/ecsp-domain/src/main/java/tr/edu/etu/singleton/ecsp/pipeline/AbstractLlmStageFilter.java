package tr.edu.etu.singleton.ecsp.pipeline;

import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import tr.edu.etu.singleton.ecsp.oracle.OutputVerifier;
import tr.edu.etu.singleton.ecsp.oracle.VerifiedAnswer;
import tr.edu.etu.singleton.ecsp.oracle.VerifiedOracle;
import tr.edu.etu.singleton.ecsp.port.LlmRequest;

/**
 * Pattern: Template Method (AbstractClass, level 2) - PAT-01; Factory Method (Creator) - PAT-13; Verified Oracle (Client) - PAT-20
 *
 * <p>Teaching points (4.5, 4.17): Template Method composes vertically, this level closes {@code
 * doProcess} with {@code protected final} and opens three new primitives. {@code createVerifier} is
 * a Factory Method, an overridable creation step whose product type varies with the creator
 * subclass and which the creator's own algorithm calls once per run, never from the constructor;
 * the concrete verifiers stay package-private next to their filters.
 */
public abstract class AbstractLlmStageFilter<O> extends AbstractPipelineFilter {

  private final VerifiedOracle oracle;
  private final Class<O> outputType;

  protected AbstractLlmStageFilter(Clock clock, VerifiedOracle oracle, Class<O> outputType) {
    super(clock);
    this.oracle = Objects.requireNonNull(oracle);
    this.outputType = Objects.requireNonNull(outputType);
  }

  /** Closed one level down: every LLM stage asks, verifies and applies in exactly the same way. */
  @Override
  protected final StageOutput doProcess(PipelineContext ctx) {
    VerifiedAnswer<O> answer = oracle.ask(createRequest(ctx), outputType, createVerifier(ctx));
    Map<String, String> facts = new LinkedHashMap<>(answer.repairFacts());
    facts.putAll(apply(ctx, answer.value())); // writes ONLY through the builder
    facts.put("corrections", Integer.toString(answer.corrections()));
    return new StageOutput(answer.calls(), facts); // every attempt reaches the StageRecord
  }

  protected abstract LlmRequest createRequest(PipelineContext ctx); // primitive operation

  protected abstract OutputVerifier<O> createVerifier(
      PipelineContext ctx); // FACTORY METHOD (PAT-13)

  protected abstract Map<String, String> apply(
      PipelineContext ctx, O verified); // primitive operation

  // No onError override: every request uses the one configured model claude-haiku-5-5
  // (DEC-LLM-MODEL, checked at startup),
  // so no request can name an unknown model; the former what-if model override is removed (7.6).
}
