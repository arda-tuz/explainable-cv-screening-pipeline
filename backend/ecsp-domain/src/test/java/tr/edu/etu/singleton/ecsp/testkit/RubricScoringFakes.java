package tr.edu.etu.singleton.ecsp.testkit;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import tr.edu.etu.singleton.ecsp.anonymization.PrivacyGate;
import tr.edu.etu.singleton.ecsp.anonymization.rules.DictionarySource;
import tr.edu.etu.singleton.ecsp.anonymization.rules.Leaves;
import tr.edu.etu.singleton.ecsp.kernel.Fingerprinter;
import tr.edu.etu.singleton.ecsp.kernel.Stage;
import tr.edu.etu.singleton.ecsp.oracle.LlmRequestFactory;
import tr.edu.etu.singleton.ecsp.oracle.VerifiedOracle;
import tr.edu.etu.singleton.ecsp.port.LlmClient;
import tr.edu.etu.singleton.ecsp.port.ModelCatalog;
import tr.edu.etu.singleton.ecsp.port.ModelSelection;
import tr.edu.etu.singleton.ecsp.port.PromptRenderer;
import tr.edu.etu.singleton.ecsp.port.PromptTemplate;
import tr.edu.etu.singleton.ecsp.port.PromptTemplateRepository;
import tr.edu.etu.singleton.ecsp.port.StructuredOutputParser;
import tr.edu.etu.singleton.ecsp.port.llm.RubricScoringOutput;
import tr.edu.etu.singleton.ecsp.scoring.ScoringServices;

/**
 * Hand-written fakes (PD-1) for the strategies that need the oracle: a real LlmRequestFactory over
 * a one-template repository and a fixed model catalog, and a VerifiedOracle over a scripted
 * gateway. The scripted answer text "required_skills=8;experience_depth=7" stands for the JSON the
 * real parser would decode into a RubricScoringOutput.
 */
public final class RubricScoringFakes {

  /** Parser fake: "key=score;key=score" -> RubricScoringOutput. */
  public static final StructuredOutputParser RUBRIC_PARSER =
      new StructuredOutputParser() {
        @Override
        public <T> T parse(String json, Class<T> type) {
          List<RubricScoringOutput.CriterionScore> scores = new ArrayList<>();
          for (String part : json.split(";")) {
            String[] kv = part.split("=", 2);
            scores.add(
                new RubricScoringOutput.CriterionScore(
                    kv[0], Integer.parseInt(kv[1]), "scored from the match", List.of()));
          }
          return type.cast(new RubricScoringOutput(scores));
        }
      };

  private RubricScoringFakes() {}

  /** Services over the given scripted gateway. */
  public static ScoringServices services(LlmClient gateway) {
    return new ScoringServices(new VerifiedOracle(gateway, RUBRIC_PARSER), requests());
  }

  /** A real request factory that knows only the stage-5 template (rubric-scoring.v1). */
  public static LlmRequestFactory requests() {
    Leaves leaves =
        Leaves.standard(
            new DictionarySource() {
              @Override
              public List<String> lines(String resourceName) {
                return List.of();
              }
            });
    PrivacyGate gate =
        PrivacyGate.standard(
            leaves, new Fingerprinter("test-only-key-test-only-key-test-only"), List.of(), 0.3);
    PromptTemplate rubric =
        new PromptTemplate(
            "rubric-scoring",
            1,
            Stage.SCORING,
            "rubric-scoring.v1",
            "test template",
            "Score each rubric criterion from 0 to 10.",
            "Posting: {{posting_title}} ({{min_years}} years)\n"
                + "{{requirements_block}}\n"
                + "Relevant years: {{relevant_years}}\n"
                + "Match: {{match_json}}\n"
                + "Rubric: {{rubric_json}}",
            Set.of(
                "posting_title",
                "min_years",
                "requirements_block",
                "relevant_years",
                "match_json",
                "rubric_json"),
            Set.of("match_json"));
    PromptTemplateRepository templates =
        (promptId, version) -> {
          if (!promptId.equals(rubric.promptId()) || version != rubric.version())
            throw new IllegalStateException("ERR-PROMPT-MISSING " + promptId + ".v" + version);
          return rubric;
        };
    ModelCatalog catalog =
        new ModelCatalog() {
          @Override
          public String providerId() {
            return "fake";
          }

          @Override
          public ModelSelection select(Stage stage) {
            return new ModelSelection("fake", "claude-haiku-5-5", "high", 8_000);
          }

          @Override
          public int promptVersion(Stage stage) {
            return 1;
          }

          @Override
          public List<String> models() {
            return List.of("claude-haiku-5-5");
          }
        };
    return new LlmRequestFactory(gate, templates, new PromptRenderer(), catalog);
  }
}
