package tr.edu.etu.singleton.ecsp.pipeline.filters;

import java.time.Clock;
import java.util.Map;
import java.util.Objects;
import tr.edu.etu.singleton.ecsp.kernel.Stage;
import tr.edu.etu.singleton.ecsp.oracle.JustificationInput;
import tr.edu.etu.singleton.ecsp.oracle.LlmRequestFactory;
import tr.edu.etu.singleton.ecsp.oracle.OutputVerifier;
import tr.edu.etu.singleton.ecsp.oracle.VerifiedOracle;
import tr.edu.etu.singleton.ecsp.pipeline.AbstractLlmStageFilter;
import tr.edu.etu.singleton.ecsp.pipeline.InputValidationException;
import tr.edu.etu.singleton.ecsp.pipeline.PipelineContext;
import tr.edu.etu.singleton.ecsp.port.LlmRequest;
import tr.edu.etu.singleton.ecsp.port.llm.JustificationOutput;
import tr.edu.etu.singleton.ecsp.profile.Justification;

/** Pattern: Template Method (ConcreteClass) - PAT-01; Factory Method (ConcreteCreator) - PAT-13; Audited Step (ConcreteStep) - PAT-09 */
public final class JustificationFilter extends AbstractLlmStageFilter<JustificationOutput> {

  private final LlmRequestFactory requests;

  public JustificationFilter(Clock clock, VerifiedOracle oracle, LlmRequestFactory requests) {
    super(clock, oracle, JustificationOutput.class);
    this.requests = Objects.requireNonNull(requests);
  }

  @Override
  public Stage stage() {
    return Stage.JUSTIFICATION;
  }

  @Override
  protected void validateInput(PipelineContext ctx) {
    if (!ctx.builder().hasScore())
      throw new InputValidationException("ERR-STAGE-PRECONDITION", stage());
  }

  @Override
  protected LlmRequest createRequest(PipelineContext ctx) {
    return requests.justification(
        ctx.privacyScope(),
        ctx.builder().skills(),
        ctx.builder().match(),
        ctx.builder().score(),
        ctx.posting());
  }

  /** FACTORY METHOD: grounding checks against exactly the data this run's prompt was rendered from (DEC-STG-12). */
  @Override
  protected OutputVerifier<JustificationOutput> createVerifier(PipelineContext ctx) {
    return new JustificationGroundingVerifier(
        JustificationInput.of(
            ctx.builder().skills(), ctx.builder().match(), ctx.builder().score(), ctx.posting()));
  }

  @Override
  protected Map<String, String> apply(PipelineContext ctx, JustificationOutput verified) {
    Justification justification =
        verified.toJustification(); // headline -> summary, summary -> text (5.5.7)
    ctx.builder().withJustification(justification);
    return StageFacts.create()
        .put("strengths", justification.strengths().size())
        .put("gaps", justification.gaps().size())
        .put("summaryChars", justification.summary().length())
        .put("textChars", justification.text().length())
        .build();
  }
}
