package tr.edu.etu.singleton.ecsp.pipeline;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import tr.edu.etu.singleton.ecsp.anonymization.Clearance;
import tr.edu.etu.singleton.ecsp.anonymization.PiiFingerprints;
import tr.edu.etu.singleton.ecsp.anonymization.PrivacyScope;
import tr.edu.etu.singleton.ecsp.history.ScreeningHistory;
import tr.edu.etu.singleton.ecsp.history.StageRecord;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;
import tr.edu.etu.singleton.ecsp.kernel.ExtractionMethod;
import tr.edu.etu.singleton.ecsp.kernel.Fingerprinter;
import tr.edu.etu.singleton.ecsp.kernel.LlmCallMetadata;
import tr.edu.etu.singleton.ecsp.kernel.PostingId;
import tr.edu.etu.singleton.ecsp.kernel.RunId;
import tr.edu.etu.singleton.ecsp.kernel.SectionType;
import tr.edu.etu.singleton.ecsp.kernel.Stage;
import tr.edu.etu.singleton.ecsp.kernel.TokenType;
import tr.edu.etu.singleton.ecsp.port.DocumentKind;
import tr.edu.etu.singleton.ecsp.port.SourceDocument;
import tr.edu.etu.singleton.ecsp.posting.JobPosting;
import tr.edu.etu.singleton.ecsp.posting.RubricParameters;
import tr.edu.etu.singleton.ecsp.posting.StrategyConfig;
import tr.edu.etu.singleton.ecsp.posting.WeightedParameters;
import tr.edu.etu.singleton.ecsp.profile.AnonymizedCv;
import tr.edu.etu.singleton.ecsp.profile.CandidateProfileBuilder;
import tr.edu.etu.singleton.ecsp.profile.ExtractedText;
import tr.edu.etu.singleton.ecsp.profile.Justification;
import tr.edu.etu.singleton.ecsp.profile.MatchResult;
import tr.edu.etu.singleton.ecsp.profile.PageText;
import tr.edu.etu.singleton.ecsp.profile.Score;
import tr.edu.etu.singleton.ecsp.profile.SkillSet;

/** Shared fixtures of the pipeline demonstration tests: contexts, a scripted filter, one paid call. */
final class PipelineFixtures {

  static final ApplicationId APP = new ApplicationId(42);
  static final RunId RUN_1 = new RunId(1);
  static final RunId RUN_2 = new RunId(2);
  static final Instant T0 = Instant.parse("2026-10-29T09:00:00Z");
  static final Clock CLOCK = Clock.fixed(T0, ZoneOffset.UTC);
  static final Fingerprinter FINGERPRINTER =
      new Fingerprinter("test-only-hmac-key-0123456789abcdef");
  static final JobPosting POSTING =
      JobPosting.create(
          new PostingId(1),
          "Java developer",
          "Builds services",
          2.0,
          List.of(),
          new StrategyConfig("LLM_RUBRIC", RubricParameters.DEFAULT),
          T0);
  static final PrivacyScope SCOPE =
      new PrivacyScope(APP, PiiFingerprints.empty(), Clearance.none());
  static final LlmCallMetadata CALL = call("skill-extraction");

  private PipelineFixtures() {}

  /** A paid transport call of the fake provider (cost and tokens are illustrative). */
  static LlmCallMetadata call(String promptId) {
    return new LlmCallMetadata(
        "fake",
        "claude-haiku-5-5",
        promptId,
        1,
        "0".repeat(64),
        null,
        10,
        5,
        0,
        0,
        new BigDecimal("0.0013"),
        false,
        1,
        20L,
        null);
  }

  /** Writes the one builder part that `stage` produces (6.9 "Produces" column). */
  static void writePart(CandidateProfileBuilder b, Stage stage) {
    switch (stage) {
      case PARSING ->
          b.withExtractedText(
              ExtractedText.of(
                  List.of(
                      new PageText(
                          1,
                          "Jane Placeholder\nJava developer",
                          ExtractionMethod.PDF_TEXT_LAYER,
                          null)),
                  Map.of(
                      SectionType.CONTACT,
                      "Jane Placeholder",
                      SectionType.SKILLS,
                      "Java developer"),
                  0));
      case ANONYMIZATION ->
          b.withAnonymizedCv(
              new AnonymizedCv(
                  "[CANDIDATE]\nJava developer",
                  Map.of(SectionType.CONTACT, "[CANDIDATE]", SectionType.SKILLS, "Java developer"),
                  ExtractionMethod.PDF_TEXT_LAYER,
                  null,
                  Map.of(TokenType.CANDIDATE, 1),
                  0));
      case SKILL_EXTRACTION -> b.withSkills(SkillSet.empty(0, YearMonth.of(2026, 10)));
      case MATCHING ->
          b.withMatch(
              new MatchResult(
                  List.of(), 0.0, List.of(), "No relevant experience found", List.of()));
      case SCORING ->
          b.withScore(
              Score.knockOut(
                  "MUST_HAVE_FIRST", WeightedParameters.DEFAULT, "Missing required: R1"));
      case JUSTIFICATION ->
          b.withJustification(
              new Justification(
                  "No required skill is evidenced",
                  "The CV evidences none of the required skills.",
                  List.of(),
                  List.of()));
      case COMPLETED -> throw new IllegalArgumentException("COMPLETED is not a pipeline stage");
    }
  }

  /** A fresh builder holding the parts of every stage before `stage`. */
  static CandidateProfileBuilder builderBefore(Stage stage) {
    CandidateProfileBuilder b = CandidateProfileBuilder.start(APP, CLOCK, FINGERPRINTER);
    for (Stage s : Stage.pipeline()) {
      if (s.compareTo(stage) >= 0) break;
      writePart(b, s);
    }
    return b;
  }

  static PipelineContext importContext(PipelineEventPublisher events) {
    return PipelineContext.forImport(
        APP,
        POSTING,
        builderBefore(Stage.PARSING),
        new ScreeningHistory(RUN_1, APP),
        new SourceDocument(DocumentKind.PDF, new byte[] {1}, null),
        events);
  }

  /** INITIAL continuation: stages 1-2 already in the builder, a fresh trail for stages 3-6. */
  static PipelineContext runContext(PipelineEventPublisher events) {
    return PipelineContext.forRun(
        APP,
        POSTING,
        builderBefore(Stage.SKILL_EXTRACTION),
        new ScreeningHistory(RUN_1, APP),
        SCOPE,
        events);
  }

  /** The complete trail of run 1 (6 snapshots, 6 records, final memento) as a parent run. */
  static ScreeningHistory completedRun() {
    ScreeningHistory trail = new ScreeningHistory(RUN_1, APP);
    CandidateProfileBuilder b = CandidateProfileBuilder.start(APP, CLOCK, FINGERPRINTER);
    for (Stage s : Stage.pipeline()) {
      trail.saveBefore(s, b.createMemento(s));
      writePart(b, s);
      trail.record(StageRecord.completed(s, List.of(), Map.of(), Duration.ZERO, T0));
    }
    trail.saveBefore(Stage.COMPLETED, b.createMemento(Stage.COMPLETED));
    return trail;
  }

  /** One scripted filter per pipeline stage, in Stage.pipeline() order, all recording into calls. */
  static List<PipelineFilter> filters(List<Stage> calls) {
    List<PipelineFilter> all = new ArrayList<>();
    for (Stage s : Stage.pipeline()) all.add(ScriptedFilter.writing(s, calls));
    return all;
  }

  /** Same as filters(calls), with the filter of `failing` throwing `failure` from doProcess. */
  static List<PipelineFilter> filtersFailingAt(
      Stage failing, RuntimeException failure, List<Stage> calls) {
    List<PipelineFilter> all = new ArrayList<>();
    for (Stage s : Stage.pipeline())
      all.add(
          s == failing
              ? ScriptedFilter.throwing(s, failure, calls)
              : ScriptedFilter.writing(s, calls));
    return all;
  }

  /**
   * ConcreteClass of PAT-01 for the tests: validateInput and doProcess run scripted actions; a
   * successful doProcess writes its stage's builder part and returns one fact.
   */
  static final class ScriptedFilter extends AbstractPipelineFilter {
    private final Stage stage;
    private final Runnable validate;
    private final Runnable action;
    private final List<Stage> calls;

    private ScriptedFilter(Stage stage, Runnable validate, Runnable action, List<Stage> calls) {
      super(CLOCK);
      this.stage = stage;
      this.validate = validate;
      this.action = action;
      this.calls = calls;
    }

    static ScriptedFilter writing(Stage stage, List<Stage> calls) {
      return new ScriptedFilter(stage, () -> {}, () -> {}, calls);
    }

    static ScriptedFilter throwing(Stage stage, RuntimeException failure, List<Stage> calls) {
      return new ScriptedFilter(
          stage,
          () -> {},
          () -> {
            throw failure;
          },
          calls);
    }

    static ScriptedFilter raising(Stage stage, Error error) {
      return new ScriptedFilter(
          stage,
          () -> {},
          () -> {
            throw error;
          },
          new ArrayList<>());
    }

    static ScriptedFilter invalid(Stage stage, List<Stage> calls) {
      return new ScriptedFilter(
          stage,
          () -> {
            throw new InputValidationException("ERR-STAGE-PRECONDITION", stage);
          },
          () -> {},
          calls);
    }

    @Override
    public Stage stage() {
      return stage;
    }

    @Override
    protected void validateInput(PipelineContext ctx) {
      validate.run();
    }

    @Override
    protected StageOutput doProcess(PipelineContext ctx) {
      calls.add(stage);
      action.run();
      writePart(ctx.builder(), stage);
      return StageOutput.facts(Map.of("stage", stage.name()));
    }
  }
}
