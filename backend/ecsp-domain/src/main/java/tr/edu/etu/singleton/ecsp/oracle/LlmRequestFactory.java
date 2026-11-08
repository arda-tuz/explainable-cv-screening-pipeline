package tr.edu.etu.singleton.ecsp.oracle;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import tr.edu.etu.singleton.ecsp.anonymization.PrivacyGate;
import tr.edu.etu.singleton.ecsp.anonymization.PrivacyScope;
import tr.edu.etu.singleton.ecsp.kernel.Stage;
import tr.edu.etu.singleton.ecsp.port.LlmRequest;
import tr.edu.etu.singleton.ecsp.port.ModelCatalog;
import tr.edu.etu.singleton.ecsp.port.ModelSelection;
import tr.edu.etu.singleton.ecsp.port.PromptRenderer;
import tr.edu.etu.singleton.ecsp.port.PromptTemplate;
import tr.edu.etu.singleton.ecsp.port.PromptTemplateRepository;
import tr.edu.etu.singleton.ecsp.port.PromptVariable;
import tr.edu.etu.singleton.ecsp.port.PromptVariable.TrustedOrigin;
import tr.edu.etu.singleton.ecsp.port.RenderedPrompt;
import tr.edu.etu.singleton.ecsp.posting.JobPosting;
import tr.edu.etu.singleton.ecsp.posting.RubricParameters;
import tr.edu.etu.singleton.ecsp.profile.AnonymizedCv;
import tr.edu.etu.singleton.ecsp.profile.MatchResult;
import tr.edu.etu.singleton.ecsp.profile.Score;
import tr.edu.etu.singleton.ecsp.profile.SkillSet;

/**
 * Pattern: Verified Oracle (Question builder) - PAT-20; Sanitized Channel (sole minter, origin tagging) - PAT-21.
 * Stateless and thread-safe. Context minimization per stage: table 11.5.4.
 */
public final class LlmRequestFactory {

  /** DEC-STG-17: the one output language of the justification in core scope (NFR-01). */
  public static final String OUTPUT_LANGUAGE = "English";

  private final PrivacyGate gate;
  private final PromptTemplateRepository templates;
  private final PromptRenderer renderer;
  private final ModelCatalog catalog;

  public LlmRequestFactory(
      PrivacyGate gate,
      PromptTemplateRepository templates,
      PromptRenderer renderer,
      ModelCatalog catalog) {
    this.gate = Objects.requireNonNull(gate);
    this.templates = Objects.requireNonNull(templates);
    this.renderer = Objects.requireNonNull(renderer);
    this.catalog = Objects.requireNonNull(catalog);
  }

  /** Stage -> prompt id (also the config key segment of {@code ecsp.llm.stages.<stage>}, 17.1). */
  public static String promptIdOf(Stage stage) {
    return switch (stage) {
      case SKILL_EXTRACTION -> "skill-extraction";
      case MATCHING -> "requirement-matching";
      case SCORING -> "rubric-scoring";
      case JUSTIFICATION -> "justification";
      default ->
          throw new IllegalArgumentException("ERR-PROMPT-RENDER no prompt for stage " + stage);
    };
  }

  /** Stage 3 (FR-02.4): the anonymized CV only; posting-independent. */
  public LlmRequest skillExtraction(PrivacyScope scope, AnonymizedCv cv) {
    String sent = PromptRenderer.neutralize(cv.text()); // DEC-STG-05: what the renderer will emit
    return build(
        scope,
        Stage.SKILL_EXTRACTION,
        List.of(
            trusted("cv_tag", cvTag(sent), TrustedOrigin.JAVA_DERIVED),
            new PromptVariable.Candidate(
                "cv_text", gate.mint(scope, cv)))); // provenance only; scanned at egress
  }

  /** Stage 4 (FR-02.5): posting requirements + Java-built candidate facts; no CV prose, no quotes, no dates. */
  public LlmRequest requirementMatching(PrivacyScope scope, SkillSet skills, JobPosting posting) {
    return build(
        scope,
        Stage.MATCHING,
        List.of(
            trusted("posting_title", posting.title(), TrustedOrigin.POSTING),
            trusted(
                "min_years",
                PromptJson.decimal(posting.minYearsExperience()),
                TrustedOrigin.POSTING),
            trusted(
                "requirements_block", PromptBlocks.requirements(posting), TrustedOrigin.POSTING),
            new PromptVariable.Candidate(
                "facts_json", gate.mintDerived(scope, PromptBlocks.facts(skills)))));
  }

  /** Stage 5, LLM_RUBRIC only (FR-02.6): match results + rubric without weights. Called by LlmRubricScoringStrategy (12). */
  public LlmRequest rubricScoring(
      PrivacyScope scope, MatchResult match, JobPosting posting, RubricParameters rubric) {
    return build(
        scope,
        Stage.SCORING,
        List.of(
            trusted("posting_title", posting.title(), TrustedOrigin.POSTING),
            trusted(
                "min_years",
                PromptJson.decimal(posting.minYearsExperience()),
                TrustedOrigin.POSTING),
            trusted(
                "requirements_block", PromptBlocks.requirements(posting), TrustedOrigin.POSTING),
            trusted(
                "relevant_years",
                PromptJson.decimal(match.relevantYears()),
                TrustedOrigin.JAVA_DERIVED),
            new PromptVariable.Candidate(
                "match_json", gate.mintDerived(scope, PromptBlocks.matchResults(match, posting))),
            trusted("rubric_json", PromptBlocks.rubric(rubric), TrustedOrigin.POSTING)));
  }

  /** Stage 6 (UC-02 step 5): recorded data only, the same JustificationInput the verifier checks against (DEC-STG-12). */
  public LlmRequest justification(
      PrivacyScope scope, SkillSet skills, MatchResult match, Score score, JobPosting posting) {
    JustificationInput in = JustificationInput.of(skills, match, score, posting);
    return build(
        scope,
        Stage.JUSTIFICATION,
        List.of(
            trusted("output_language", OUTPUT_LANGUAGE, TrustedOrigin.JAVA_DERIVED),
            trusted("requirements_block", in.requirementsBlock(), TrustedOrigin.POSTING),
            trusted(
                "score_json",
                in.scoreJson(),
                TrustedOrigin.POSTING), // embeds rubric labels (DEC-STG-04)
            new PromptVariable.Candidate(
                "evidence_json", gate.mintDerived(scope, in.evidenceJson()))));
  }

  private LlmRequest build(PrivacyScope scope, Stage stage, List<PromptVariable> variables) {
    PromptTemplate template = templates.find(promptIdOf(stage), catalog.promptVersion(stage));
    if (template.stage() != stage)
      throw new IllegalStateException(
          "ERR-PROMPT-INVALID " + template.displayName() + ": stage mismatch");
    RenderedPrompt prompt = renderer.render(template, variables);
    ModelSelection model =
        catalog.select(stage); // the one model, effort and budget (DEC-LLM-MODEL)
    return LlmRequest.of(scope.owner(), stage, template, prompt, model);
  }

  private static PromptVariable trusted(String name, String text, TrustedOrigin origin) {
    return new PromptVariable.Trusted(name, text, origin);
  }

  /** "cv_" + first 8 hex digits of SHA-256 of the exact CV text sent. */
  static String cvTag(String sentText) {
    try {
      byte[] digest =
          MessageDigest.getInstance("SHA-256").digest(sentText.getBytes(StandardCharsets.UTF_8));
      return "cv_" + HexFormat.of().formatHex(digest, 0, 4);
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("SHA-256 unavailable", e);
    }
  }
}
