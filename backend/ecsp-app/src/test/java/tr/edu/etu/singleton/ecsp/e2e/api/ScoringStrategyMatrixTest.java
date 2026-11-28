package tr.edu.etu.singleton.ecsp.e2e.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.github.tomakehurst.wiremock.stubbing.Scenario;
import com.microsoft.playwright.APIResponse;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import tr.edu.etu.singleton.ecsp.e2e.E2ETestBase;
import tr.edu.etu.singleton.ecsp.e2e.support.ClaudeStubs;
import tr.edu.etu.singleton.ecsp.e2e.support.ImportResponse;
import tr.edu.etu.singleton.ecsp.e2e.support.JobAwaiter;
import tr.edu.etu.singleton.ecsp.e2e.support.JobRef;
import tr.edu.etu.singleton.ecsp.e2e.support.Journal;
import tr.edu.etu.singleton.ecsp.e2e.support.PostingRequest;
import tr.edu.etu.singleton.ecsp.e2e.support.Samples;
import tr.edu.etu.singleton.ecsp.e2e.support.TestNames;

/**
 * E2E-50 (18.5.6): the worked scoring examples EX-1..EX-5 of 12.9 replayed through the REST API against the WireMock
 * fake (AC-SC-3, AC-SC-9). Every application gets a scripted stage-4 answer ({@code ex-<n>-matching}, 18.3.6) so that
 * its {@code MatchResult} equals the 12.9 input; the deterministic strategies are applied with {@code PUT /strategy}
 * and a RESCORE. Every expected number is copied from 12.9, never recomputed here.
 */
class ScoringStrategyMatrixTest extends E2ETestBase {

  private static final String SKILLS = "skill-extraction";
  private static final String MATCHING = "requirement-matching";
  private static final String RUBRIC = "rubric-scoring";
  private static final String CONFIRM_EMPTY =
      "{\"kind\":\"CONFIRM\",\"extraTermsToRedact\":[],\"acknowledgedFindingKeys\":[]}";

  /** Posting {@code P-EX1} of 12.9 (R1..R5 in this order, minimum 4.0 years). */
  private static final PostingRequest P_EX1 =
      new PostingRequest(
          "Backend Java Developer",
          "Worked example posting P-EX1 (section 12.9).",
          4.0,
          List.of(
              new PostingRequest.Requirement(null, "Java 17 or later", "REQUIRED"),
              new PostingRequest.Requirement(null, "Spring Boot", "REQUIRED"),
              new PostingRequest.Requirement(null, "SQL databases", "REQUIRED"),
              new PostingRequest.Requirement(null, "Docker", "PREFERRED"),
              new PostingRequest.Requirement(null, "Kubernetes", "PREFERRED")));

  /** Posting {@code P-EX2} of 12.9 (R1..R4, no PREFERRED requirement, minimum 2.0 years). */
  private static final PostingRequest P_EX2 =
      new PostingRequest(
          "Data Analyst",
          "Worked example posting P-EX2 (section 12.9).",
          2.0,
          List.of(
              new PostingRequest.Requirement(null, "SQL", "REQUIRED"),
              new PostingRequest.Requirement(null, "Python", "REQUIRED"),
              new PostingRequest.Requirement(null, "Power BI", "REQUIRED"),
              new PostingRequest.Requirement(null, "Statistics", "REQUIRED")));

  /*
   * CV texts (scenario-answers/README.md). The fake's stage-3 answer (F-SE-1..3) lists the lexicon skills in lexicon
   * order and one experience entry per date-range line, so the fact ids cited by the scripted stage-4 answers exist:
   * APP-000042 S1 Java, S2 Spring Boot, S3 PostgreSQL, S4 Docker, E1 2020-01..2022-08 (32 months -> 2.7 years);
   * APP-000045 S1 Java, S2 SQL, S3 Spring, S4 Docker, E1 2021-03..2023-10 (32 months -> 2.7 years);
   * APP-000044 S1 Java, S2 Docker, S3 Kubernetes, E1 2015-01..2020-12 (72 months -> 6.0 years);
   * APP-000043 S1 SQL, S2 Excel, S3 pandas, E1 2023-01..2024-05 (17 months -> 1.4 years).
   * Every line has a digit or a colon, so none is taken for a name (the reviewer confirms NAME_NOT_FOUND).
   */
  private static final String CV_042 =
      """
      Summary: backend developer who designs, tests and operates internal services for a freight company.
      Skills: Spring Boot, PostgreSQL, Docker and the Java 17 language.
      Backend Developer, 01/2020 - 08/2022, built Java services with Spring Boot.
      Interests: reading about distributed systems, long distance running and woodworking.\
      """;

  private static final String CV_043 =
      """
      Summary: data analyst who turns sales records into weekly reports for regional managers.
      Skills: SQL, pandas, Excel.
      Data Analyst, 01/2023 - 05/2024, built SQL reports and applied statistics to sales data.
      Interests: board games, gardening and learning to play the piano.\
      """;

  private static final String CV_044 =
      """
      Summary: platform engineer who runs container workloads for several product teams in a travel company.
      Skills: Docker, Kubernetes and the Java language.
      Platform Engineer, 01/2015 - 12/2020, ran Java services on Kubernetes with Docker.
      Interests: mountain walks, photography and baking bread.\
      """;

  private static final String CV_045 =
      """
      Summary: software developer who maintains order and billing services for an online retailer.
      Skills: SQL, Spring MVC, Docker and the Java language.
      Software Developer, 03/2021 - 10/2023, maintained Java services with Spring MVC.
      Interests: chess, cycling on weekends and restoring old radios.\
      """;

  /** EX-5 APP-000047: screened while stage 3 answers 401, so it ends LLM_UNAVAILABLE. */
  private static final String CV_047 =
      """
      Summary: integration developer who connects warehouse systems to partner services of a shipping firm.
      Skills: Docker and the Java language.
      Integration Developer, 02/2019 - 06/2021, connected Java services to partner systems.
      Interests: swimming, sketching and repairing bicycles.\
      """;

  private static final String WEIGHTED = "WEIGHTED_SKILL_MATCH";
  private static final String MUST_HAVE_FIRST = "MUST_HAVE_FIRST";
  private static final String LLM_RUBRIC = "LLM_RUBRIC";

  /** One expected {@code CriterionContribution} of 12.9; {@code label} null where 12.9 gives none. */
  private record Part(String key, String label, double rawValue, double weight, double points) {}

  /** The contributions of EX-1 (and EX-3a, "the same three contributions"). */
  private static final List<Part> EX1_PARTS =
      List.of(
          new Part("required", "Required requirements", 0.8333333333333334, 0.6, 50.0),
          new Part("preferred", "Preferred requirements", 0.5, 0.25, 12.5),
          new Part("experience", "Relevant experience", 0.675, 0.15, 10.125));

  @TempDir Path tmp;

  // ---- E2E-50 -------------------------------------------------------------------------------

  @ParameterizedTest(name = "{0}")
  @ValueSource(strings = {"EX-1", "EX-2a", "EX-2b", "EX-2c", "EX-3a", "EX-3b", "EX-4", "EX-5"})
  void workedExampleIsReproduced(String example) {
    switch (example) {
      case "EX-1" -> {
        long id = rescored(P_EX1, CV_042, "ex-1-matching", strategy(WEIGHTED, 60, 25, 15));
        JsonNode score = score(id);
        assertScore(example, score, WEIGHTED, 72.6, EX1_PARTS, null, 0);
        assertWeightedParameters(example, score, 60, 25, 15);
      }
      case "EX-2a" -> {
        long id = rescored(P_EX2, CV_043, "ex-2-matching", strategy(WEIGHTED, 60, 25, 15));
        JsonNode score = score(id);
        assertScore(
            example,
            score,
            WEIGHTED,
            64.0,
            List.of(
                new Part("required", null, 0.625, 0.8, 50.0),
                new Part("preferred", null, 0.0, 0.0, 0.0),
                new Part("experience", null, 0.7, 0.2, 13.999999999999998)),
            null,
            0);
        assertWeightedParameters(example, score, 60, 25, 15); // S-5: configured, not effective
      }
      case "EX-2b" -> {
        long id = rescored(P_EX2, CV_043, "ex-2-matching", strategy(WEIGHTED, 50, 30, 20));
        JsonNode score = score(id);
        assertScore(
            example,
            score,
            WEIGHTED,
            64.6,
            List.of(
                new Part("required", null, 0.625, 0.7142857142857143, 44.642857142857146),
                new Part("preferred", null, 0.0, 0.0, 0.0),
                new Part("experience", null, 0.7, 0.2857142857142857, 20.0)),
            null,
            0);
        assertWeightedParameters(example, score, 50, 30, 20);
      }
      case "EX-2c" -> {
        long postingId = postingOf(P_EX2);
        long id = screened(postingId, CV_043, "ex-2-matching");
        // 12.9 EX-2c: 0/100/0 is rejected before any scoring (ERR-WEIGHT-REDISTRIBUTION, W-3)
        APIResponse rejected = api.putStrategy(postingId, strategy(WEIGHTED, 0, 100, 0));
        assertThat(rejected.status()).as("%s 0/100/0: %s", example, rejected.text()).isEqualTo(422);
        assertThat(rejected.text()).contains("ERR-WEIGHT-REDISTRIBUTION");
        rescore(postingId, strategy(WEIGHTED, 70, 30, 0));
        JsonNode score = score(id);
        assertScore(
            example,
            score,
            WEIGHTED,
            62.5,
            List.of(
                new Part("required", null, 0.625, 1.0, 62.5),
                new Part("preferred", null, 0.0, 0.0, 0.0),
                new Part("experience", null, 0.7, 0.0, 0.0)),
            null,
            0);
        assertWeightedParameters(example, score, 70, 30, 0);
      }
      case "EX-3a" -> {
        long id = rescored(P_EX1, CV_042, "ex-1-matching", strategy(MUST_HAVE_FIRST, 60, 25, 15));
        JsonNode score = score(id);
        assertScore(example, score, MUST_HAVE_FIRST, 72.6, EX1_PARTS, null, 0);
        assertWeightedParameters(example, score, 60, 25, 15);
      }
      case "EX-3b" -> {
        long id = rescored(P_EX1, CV_044, "ex-3b-matching", strategy(MUST_HAVE_FIRST, 60, 25, 15));
        JsonNode score = score(id);
        assertScore(example, score, MUST_HAVE_FIRST, 0.0, List.of(), "Missing required: R2, R3", 0);
        assertWeightedParameters(example, score, 60, 25, 15);
      }
      case "EX-4" -> ex4(example);
      case "EX-5" -> ex5(example);
      default -> throw new IllegalArgumentException(example);
    }
  }

  /**
   * EX-4: P-EX1 with its default strategy (LLM_RUBRIC, RubricParameters.DEFAULT, 12.3.4); request 1 omits
   * preferred_skills (RB-1), the corrective request 2 answers 8, 5, 6, 4.
   */
  private void ex4(String example) {
    long postingId = postingOf(P_EX1);
    long id = importScreenable(postingId, Samples.textDocx(tmp, "ex-042.docx", CV_042));
    ClaudeStubs.on(claude).onStage(MATCHING).answerFromFile("ex-1-matching");
    ClaudeStubs.on(claude).onStage(RUBRIC).answerFromFile("ex-4-rubric-attempt2"); // request 2
    ClaudeStubs.on(claude)
        .onStage(RUBRIC)
        .flaky(1)
        .answerFromFile("ex-4-rubric-attempt1"); // request 1 (added last, wins while unspent)
    dropFlakyFallThrough(); // request 2 must reach attempt 2, not the fake
    JsonNode job = awaitJob(api.screen(postingId, id));
    assertThat(Journal.count(claude, RUBRIC)).as("%s rubric requests", example).isEqualTo(2);
    removeScenarioStubs();
    assertScored(id, job);

    assertScore(
        example,
        score(id),
        LLM_RUBRIC,
        62.5,
        List.of(
            new Part("required_skills", "Required skills", 0.8, 0.4, 32.00000000000001),
            new Part("experience_depth", "Depth of relevant experience", 0.5, 0.25, 12.5),
            new Part("relevant_projects", "Relevant projects", 0.6, 0.2, 12.0),
            new Part("preferred_skills", "Preferred skills", 0.4, 0.15, 6.0)),
        null,
        2);
  }

  /**
   * EX-5: P-EX1 after a switch to MUST_HAVE_FIRST and a RESCORE. Imported in id order APP-000042, -044, -045 (scored),
   * -046 (image-only CV08: NEEDS_REVIEW, OCR_ORIGIN) and -047 (LLM_UNAVAILABLE).
   */
  private void ex5(String example) {
    long postingId = postingOf(P_EX1);
    long app42 = importScreenable(postingId, Samples.textDocx(tmp, "ex-042.docx", CV_042));
    long app44 = importScreenable(postingId, Samples.textDocx(tmp, "ex-044.docx", CV_044));
    long app45 = importScreenable(postingId, Samples.textDocx(tmp, "ex-045.docx", CV_045));
    long app46 = importOne(postingId, Samples.cv("CV08"));
    assertThat(api.application(app46).path("status").asString()).isEqualTo("NEEDS_REVIEW");
    long app47 = importScreenable(postingId, Samples.textDocx(tmp, "ex-047.docx", CV_047));
    assertThat(List.of(app42, app44, app45, app46, app47)).as("ids in import order").isSorted();

    screenWith(postingId, app42, "ex-1-matching");
    screenWith(postingId, app44, "ex-3b-matching");
    screenWith(postingId, app45, "ex-5-matching");
    rescore(postingId, strategy(MUST_HAVE_FIRST, 60, 25, 15));

    ClaudeStubs.on(claude).onStage(SKILLS).unauthorized();
    awaitJob(api.screen(postingId, app47));
    removeScenarioStubs();
    assertThat(api.application(app47).path("status").asString()).isEqualTo("LLM_UNAVAILABLE");

    assertScore(example + " APP-000042", score(app42), MUST_HAVE_FIRST, 72.6, EX1_PARTS, null, 0);
    // 12.9 gives only the totals of APP-000045 ("the same totals as APP-000042"), not its breakdown
    JsonNode s45 = score(app45);
    assertThat(s45.path("strategyName").asString()).isEqualTo(MUST_HAVE_FIRST);
    assertThat(s45.path("value").asDouble()).as("%s APP-000045 value", example).isEqualTo(72.6);
    assertThat(s45.path("reason").isString()).as("%s APP-000045 reason null", example).isFalse();
    assertThat(s45.path("llmCalls")).as("%s APP-000045 llmCalls", example).isEmpty();
    assertScore(
        example + " APP-000044",
        score(app44),
        MUST_HAVE_FIRST,
        0.0,
        List.of(),
        "Missing required: R2, R3",
        0);

    JsonNode rows = api.ranking(postingId).path("rows");
    List<Long> order = new ArrayList<>();
    List<String> statuses = new ArrayList<>();
    List<Integer> ranks = new ArrayList<>();
    List<Double> scores = new ArrayList<>();
    for (JsonNode row : rows) {
      order.add(row.path("applicationId").asLong());
      statuses.add(row.path("status").asString());
      ranks.add(row.path("rank").isNumber() ? row.path("rank").asInt() : null);
      scores.add(row.path("score").isNumber() ? row.path("score").asDouble() : null);
    }
    assertThat(order).as("%s order", example).containsExactly(app42, app45, app44, app46, app47);
    assertThat(statuses)
        .as("%s statuses", example)
        .containsExactly("SCORED", "SCORED", "SCORED", "NEEDS_REVIEW", "LLM_UNAVAILABLE");
    assertThat(ranks).as("%s ranks", example).containsExactly(1, 2, 3, null, null);
    assertThat(scores).as("%s scores", example).containsExactly(72.6, 72.6, 0.0, null, null);
  }

  // ---- flow helpers -------------------------------------------------------------------------

  /** New posting, one CV screened with the scripted stage-4 answer, then {@code PUT /strategy} and a RESCORE. */
  private long rescored(
      PostingRequest posting, String cvText, String matchingAnswer, String strategyJson) {
    long postingId = postingOf(posting);
    long id = screened(postingId, cvText, matchingAnswer);
    rescore(postingId, strategyJson);
    return id;
  }

  private long postingOf(PostingRequest posting) {
    return api.createPosting(posting.withUniqueTitle(TestNames.unique()));
  }

  private long screened(long postingId, String cvText, String matchingAnswer) {
    long id = importScreenable(postingId, Samples.textDocx(tmp, matchingAnswer + ".docx", cvText));
    screenWith(postingId, id, matchingAnswer);
    return id;
  }

  /** Screens one application while stage 4 answers {@code matchingAnswer}; the other stages get the fake. */
  private void screenWith(long postingId, long id, String matchingAnswer) {
    ClaudeStubs.on(claude).onStage(MATCHING).answerFromFile(matchingAnswer);
    JsonNode job = awaitJob(api.screen(postingId, id));
    removeScenarioStubs();
    assertScored(id, job);
  }

  private void rescore(long postingId, String strategyJson) {
    APIResponse set = api.putStrategy(postingId, strategyJson);
    assertThat(set.status()).as(set.text()).isEqualTo(200);
    JsonNode job = awaitJob(api.rescore(postingId));
    assertThat(job.path("status").asString()).as(job.toString()).isEqualTo("COMPLETED");
  }

  private void assertScored(long id, JsonNode job) {
    JsonNode application = api.application(id);
    assertThat(application.path("status").asString())
        .as("application %d: %s, job %s", id, application.path("failure"), job)
        .isEqualTo("SCORED");
  }

  /**
   * Imports a text DOCX without a candidate name; the anonymizer sends it to review with the single detail
   * NAME_NOT_FOUND and the reviewer confirms it (as in UC02_ScreenApplicationTest).
   */
  private long importScreenable(long postingId, Path file) {
    long id = importOne(postingId, file);
    JsonNode application = api.application(id);
    if (application.path("status").asString().equals("NEEDS_REVIEW")) {
      assertThat(strings(application.path("reviewDetails")))
          .as("application %d: %s", id, application.path("reviewReasons"))
          .containsExactly("NAME_NOT_FOUND");
      assertThat(api.review(id, CONFIRM_EMPTY).status()).isEqualTo(200);
    }
    application = api.application(id);
    assertThat(application.path("status").asString())
        .as(
            "application %d: %s %s",
            id, application.path("reviewReasons"), application.path("reviewDetails"))
        .isEqualTo("ANONYMIZED");
    return id;
  }

  private long importOne(long postingId, Path file) {
    ImportResponse response = api.upload(postingId, file);
    assertThat(response.status()).as(response.body().toString()).isEqualTo(200);
    JsonNode item = response.body().path("items").get(0);
    assertThat(item.path("created").asBoolean()).as(item.toString()).isTrue();
    return item.path("applicationId").asLong();
  }

  private JsonNode awaitJob(JobRef ref) {
    assertThat(ref.status()).as(ref.body().toString()).isEqualTo(202);
    return JobAwaiter.awaitTerminal(api, ref.jobId());
  }

  private JsonNode score(long id) {
    JsonNode score = api.explanation(id).path("score");
    assertThat(score.isObject()).as("application %d has a score", id).isTrue();
    return score;
  }

  /** Removes the scenario stubs (the journal stays); the default fake answers from now on. */
  private void removeScenarioStubs() {
    claude.resetMappings();
    ClaudeStubs.installDefaultFake(claude);
  }

  /** Removes the fall-through of every flaky scenario, so that the next request reaches an older stub. */
  private void dropFlakyFallThrough() {
    claude.getStubMappings().stream()
        .filter(m -> m.getScenarioName() != null && m.getScenarioName().startsWith("flaky-"))
        .filter(m -> m.getRequiredScenarioState() != null && m.getNewScenarioState() == null)
        .filter(m -> !Scenario.STARTED.equals(m.getRequiredScenarioState()))
        .toList()
        .forEach(claude::removeStub);
  }

  // ---- assertions ---------------------------------------------------------------------------

  /** value, strategy, every contribution, reason and the LLM call count of 12.9 (doubles as 12.9 prints them). */
  private static void assertScore(
      String example,
      JsonNode score,
      String strategyName,
      double value,
      List<Part> parts,
      String reason,
      int llmCalls) {
    assertThat(score.path("strategyName").asString())
        .as("%s strategyName", example)
        .isEqualTo(strategyName);
    assertThat(score.path("value").asDouble()).as("%s value", example).isEqualTo(value);
    JsonNode contributions = score.path("contributions");
    assertThat(contributions).as("%s contributions", example).hasSize(parts.size());
    for (int i = 0; i < parts.size(); i++) {
      Part expected = parts.get(i);
      JsonNode c = contributions.get(i);
      String at = example + " contribution " + expected.key();
      assertThat(c.path("key").asString()).as("%s key", at).isEqualTo(expected.key());
      if (expected.label() != null) {
        assertThat(c.path("label").asString()).as("%s label", at).isEqualTo(expected.label());
      }
      assertThat(c.path("rawValue").asDouble())
          .as("%s rawValue", at)
          .isEqualTo(expected.rawValue());
      assertThat(c.path("weight").asDouble()).as("%s weight", at).isEqualTo(expected.weight());
      assertThat(c.path("points").asDouble())
          .as("%s points", at)
          .isCloseTo(expected.points(), within(1e-9));
    }
    if (reason == null) {
      assertThat(score.path("reason").isString()).as("%s reason null", example).isFalse();
    } else {
      assertThat(score.path("reason").asString()).as("%s reason", example).isEqualTo(reason);
    }
    assertThat(score.path("llmCalls")).as("%s llmCalls", example).hasSize(llmCalls);
  }

  /** S-5: {@code Score.parameters} is the configured {@code WeightedParameters}. */
  private static void assertWeightedParameters(
      String example, JsonNode score, int r, int p, int e) {
    JsonNode parameters = score.path("parameters");
    assertThat(parameters.path("type").asString())
        .as("%s parameters", example)
        .isEqualTo("WEIGHTED");
    assertThat(
            List.of(
                parameters.path("requiredWeightPct").asInt(),
                parameters.path("preferredWeightPct").asInt(),
                parameters.path("experienceWeightPct").asInt()))
        .as("%s parameters", example)
        .containsExactly(r, p, e);
  }

  private static String strategy(String name, int r, int p, int e) {
    return "{\"strategyName\":\""
        + name
        + "\",\"parameters\":{\"type\":\"WEIGHTED\",\"requiredWeightPct\":"
        + r
        + ",\"preferredWeightPct\":"
        + p
        + ",\"experienceWeightPct\":"
        + e
        + "}}";
  }

  private static List<String> strings(JsonNode array) {
    List<String> out = new ArrayList<>();
    array.forEach(n -> out.add(n.asString()));
    return out;
  }
}
