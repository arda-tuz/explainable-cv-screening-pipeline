package tr.edu.etu.singleton.ecsp.pipeline.filters;

import java.time.Clock;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Objects;
import tr.edu.etu.singleton.ecsp.kernel.Stage;
import tr.edu.etu.singleton.ecsp.oracle.EvidenceMatcher;
import tr.edu.etu.singleton.ecsp.oracle.LlmRequestFactory;
import tr.edu.etu.singleton.ecsp.oracle.OutputVerifier;
import tr.edu.etu.singleton.ecsp.oracle.VerifiedOracle;
import tr.edu.etu.singleton.ecsp.pipeline.AbstractLlmStageFilter;
import tr.edu.etu.singleton.ecsp.pipeline.InputValidationException;
import tr.edu.etu.singleton.ecsp.pipeline.PipelineContext;
import tr.edu.etu.singleton.ecsp.port.LlmRequest;
import tr.edu.etu.singleton.ecsp.port.llm.SkillExtractionOutput;
import tr.edu.etu.singleton.ecsp.profile.SkillSet;

/** Pattern: Template Method (ConcreteClass) - PAT-01; Factory Method (ConcreteCreator) - PAT-13; Audited Step (ConcreteStep) - PAT-09 */
public final class SkillExtractionFilter extends AbstractLlmStageFilter<SkillExtractionOutput> {

  private final LlmRequestFactory requests;

  public SkillExtractionFilter(Clock clock, VerifiedOracle oracle, LlmRequestFactory requests) {
    super(clock, oracle, SkillExtractionOutput.class);
    this.requests = Objects.requireNonNull(requests);
  }

  @Override
  public Stage stage() {
    return Stage.SKILL_EXTRACTION;
  }

  @Override
  protected void validateInput(PipelineContext ctx) {
    if (!ctx.builder().hasAnonymizedCv()) // order guard of PAT-21 (rule 7)
    throw new InputValidationException("ERR-STAGE-PRECONDITION", stage());
  }

  @Override
  protected LlmRequest createRequest(PipelineContext ctx) {
    return requests.skillExtraction(ctx.privacyScope(), ctx.builder().anonymizedCv());
  }

  /** FACTORY METHOD: the evidence index exists only for this application's anonymized text. */
  @Override
  protected OutputVerifier<SkillExtractionOutput> createVerifier(PipelineContext ctx) {
    return new SkillEvidenceVerifier(
        EvidenceMatcher.over(ctx.builder().anonymizedCv().text())); // ConcreteProduct
  }

  @Override
  protected Map<String, String> apply(PipelineContext ctx, SkillExtractionOutput verified) {
    YearMonth referenceMonth =
        YearMonth.now(clock().withZone(ZoneOffset.UTC)); // stored in the SkillSet (NFR-04, 5.5.4)
    SkillSet skills = verified.toSkillSet(referenceMonth); // conversion: section 11
    ctx.builder().withSkills(skills);
    return StageFacts.create()
        .put("skills", skills.skills().size())
        .put("experience", skills.experience().size())
        .put("education", skills.education().size())
        .put("projects", skills.projects().size())
        .put("noFacts", skills.noFacts())
        .put("referenceMonth", referenceMonth.toString())
        .build();
  }
}
