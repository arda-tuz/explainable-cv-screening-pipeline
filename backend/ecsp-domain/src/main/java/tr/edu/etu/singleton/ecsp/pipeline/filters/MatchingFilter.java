package tr.edu.etu.singleton.ecsp.pipeline.filters;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import tr.edu.etu.singleton.ecsp.kernel.Stage;
import tr.edu.etu.singleton.ecsp.kernel.Verdict;
import tr.edu.etu.singleton.ecsp.oracle.ExperienceMonths;
import tr.edu.etu.singleton.ecsp.oracle.LlmRequestFactory;
import tr.edu.etu.singleton.ecsp.oracle.OutputVerifier;
import tr.edu.etu.singleton.ecsp.oracle.VerifiedOracle;
import tr.edu.etu.singleton.ecsp.pipeline.AbstractLlmStageFilter;
import tr.edu.etu.singleton.ecsp.pipeline.InputValidationException;
import tr.edu.etu.singleton.ecsp.pipeline.PipelineContext;
import tr.edu.etu.singleton.ecsp.port.LlmRequest;
import tr.edu.etu.singleton.ecsp.port.llm.RequirementMatchingOutput;
import tr.edu.etu.singleton.ecsp.posting.Requirement;
import tr.edu.etu.singleton.ecsp.profile.MatchResult;
import tr.edu.etu.singleton.ecsp.profile.SkillSet;

/** Pattern: Template Method (ConcreteClass) - PAT-01; Factory Method (ConcreteCreator) - PAT-13; Audited Step (ConcreteStep) - PAT-09 */
public final class MatchingFilter extends AbstractLlmStageFilter<RequirementMatchingOutput> {

  private final LlmRequestFactory requests;

  public MatchingFilter(Clock clock, VerifiedOracle oracle, LlmRequestFactory requests) {
    super(clock, oracle, RequirementMatchingOutput.class);
    this.requests = Objects.requireNonNull(requests);
  }

  @Override
  public Stage stage() {
    return Stage.MATCHING;
  }

  @Override
  protected void validateInput(PipelineContext ctx) {
    if (!ctx.builder().hasSkills())
      throw new InputValidationException("ERR-STAGE-PRECONDITION", stage()); // the part it consumes
  }

  @Override
  protected LlmRequest createRequest(PipelineContext ctx) {
    return requests.requirementMatching(ctx.privacyScope(), ctx.builder().skills(), ctx.posting());
  }

  /** FACTORY METHOD: the product needs evidence that exists only for this run. */
  @Override
  protected OutputVerifier<RequirementMatchingOutput> createVerifier(PipelineContext ctx) {
    return new RequirementCoverageVerifier(
        ctx.posting().requirementIds(), ctx.builder().skills().factIds());
  }

  @Override
  protected Map<String, String> apply(PipelineContext ctx, RequirementMatchingOutput verified) {
    SkillSet skills = ctx.builder().skills();
    double relevantYears =
        ExperienceMonths.unionOf(
            skills,
            verified.relevantExperienceIds()); // Java computes years (Arbiter, PAT-20 rule 1;
    // DEC-STG-11)
    MatchResult match =
        verified.toMatchResult(skills, relevantYears); // Java resolves evidence quotes (11.9.5)
    ctx.builder().withMatch(match);
    List<Requirement> required = ctx.posting().required(), preferred = ctx.posting().preferred();
    return StageFacts.create()
        .put("requiredTotal", required.size())
        .put("requiredMet", count(match, required, Verdict.MET))
        .put("requiredPartial", count(match, required, Verdict.PARTIAL))
        .put("requiredNotMet", count(match, required, Verdict.NOT_MET))
        .put("preferredTotal", preferred.size())
        .put("preferredMet", count(match, preferred, Verdict.MET))
        .putDecimal("relevantYears", match.relevantYears())
        .put("relevantProjects", match.relevantProjects().size())
        .build();
  }

  private static long count(MatchResult match, List<Requirement> requirements, Verdict verdict) {
    return requirements.stream()
        .filter(r -> match.verdictFor(r.id()).map(v -> v.verdict() == verdict).orElse(false))
        .count();
  }
}
