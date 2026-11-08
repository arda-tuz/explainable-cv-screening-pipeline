package tr.edu.etu.singleton.ecsp.profile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.lang.reflect.Modifier;
import java.time.Clock;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import tr.edu.etu.singleton.ecsp.history.ProfileMemento;
import tr.edu.etu.singleton.ecsp.history.RedactedSummary;
import tr.edu.etu.singleton.ecsp.history.StageChange;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;
import tr.edu.etu.singleton.ecsp.kernel.ExtractionMethod;
import tr.edu.etu.singleton.ecsp.kernel.Fingerprinter;
import tr.edu.etu.singleton.ecsp.kernel.SectionType;
import tr.edu.etu.singleton.ecsp.kernel.SkillLevel;
import tr.edu.etu.singleton.ecsp.kernel.Stage;
import tr.edu.etu.singleton.ecsp.kernel.TokenType;
import tr.edu.etu.singleton.ecsp.kernel.Verdict;
import tr.edu.etu.singleton.ecsp.posting.WeightedParameters;
import tr.edu.etu.singleton.ecsp.profile.CandidateProfileBuilder.MementoCodec;

/** Demonstrates PAT-04 Memento; H-2 Builder + Memento; Value Object. */
class ProfileMementoTest {

  private static final ApplicationId APP = new ApplicationId(42);
  private static final ApplicationId OTHER_APP = new ApplicationId(43);
  private static final Instant T0 = Instant.parse("2026-10-22T09:00:00Z");
  private static final Clock CLOCK = Clock.fixed(T0, ZoneOffset.UTC);
  private static final Fingerprinter FINGERPRINTER =
      new Fingerprinter("test-only-hmac-key-0123456789abcdef");
  private static final String RAW_NAME = "Jane Placeholder";

  private static final ExtractedText RAW = raw();
  private static final AnonymizedCv CV = cv();
  private static final SkillSet SKILLS =
      new SkillSet(
          List.of(
              new Skill(
                  "Java",
                  SkillLevel.INTERMEDIATE,
                  null,
                  "Java developer",
                  SkillCategory.PROGRAMMING_LANGUAGE,
                  SkillSupport.LISTED)),
          List.of(),
          2,
          List.of(),
          List.of(),
          YearMonth.of(2026, 10));
  private static final MatchResult MATCH =
      new MatchResult(
          List.of(
              new RequirementVerdict(
                  "R1", Verdict.MET, 1.0, "Java is listed", "Java developer", List.of("S1"), false),
              new RequirementVerdict(
                  "R2",
                  Verdict.NOT_MET,
                  0.0,
                  "Kubernetes is not mentioned",
                  null,
                  List.of(),
                  false)),
          0.0,
          List.of(),
          "No relevant experience found",
          List.of());
  private static final Score SCORE =
      Score.knockOut("MUST_HAVE_FIRST", WeightedParameters.DEFAULT, "Missing required: R1");
  private static final Justification JUSTIFICATION =
      new Justification(
          "No required skill is evidenced",
          "The CV evidences none of the required skills.",
          List.of(),
          List.of());

  /** The seven mementos of one correct run, taken before each stage and after the last one. */
  private static List<ProfileMemento> correctRun(ApplicationId app) {
    CandidateProfileBuilder b = CandidateProfileBuilder.start(app, CLOCK, FINGERPRINTER);
    List<ProfileMemento> run = new ArrayList<>();
    run.add(b.createMemento(Stage.PARSING));
    b.withExtractedText(RAW);
    run.add(b.createMemento(Stage.ANONYMIZATION));
    b.withAnonymizedCv(CV);
    run.add(b.createMemento(Stage.SKILL_EXTRACTION));
    b.withSkills(SKILLS);
    run.add(b.createMemento(Stage.MATCHING));
    b.withMatch(MATCH);
    run.add(b.createMemento(Stage.SCORING));
    b.withScore(SCORE);
    run.add(b.createMemento(Stage.JUSTIFICATION));
    b.withJustification(JUSTIFICATION);
    run.add(b.createMemento(Stage.COMPLETED));
    return run;
  }

  /** One row of the redaction table of 7.2.3. */
  record Row(Stage before, boolean redacted, List<String> partsPresent) {
    @Override
    public String toString() {
      return before.name();
    }
  }

  static Stream<Row> redactionTable() {
    return Stream.of(
        new Row(Stage.PARSING, true, List.of()),
        new Row(Stage.ANONYMIZATION, true, List.of()),
        new Row(Stage.SKILL_EXTRACTION, false, List.of("cv")),
        new Row(Stage.MATCHING, false, List.of("cv", "skills")),
        new Row(Stage.SCORING, false, List.of("cv", "skills", "match")),
        new Row(Stage.JUSTIFICATION, false, List.of("cv", "skills", "match", "score")),
        new Row(
            Stage.COMPLETED, false, List.of("cv", "skills", "match", "score", "justification")));
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("redactionTable")
  void eachSnapshotOfACorrectRunHasTheVariantAndContentOfItsLabel(Row row) {
    ProfileMemento m = correctRun(APP).get(row.before().ordinal());

    assertThat(m.before()).isEqualTo(row.before());
    assertThat(m.applicationId()).isEqualTo(APP);
    assertThat(m.createdAt()).isEqualTo(T0);
    assertThat(m.isRedacted()).isEqualTo(row.redacted());
    assertThat(m.redactedSummary().isPresent()).isEqualTo(row.redacted());
    assertThat(m.toString()).doesNotContain(RAW_NAME).doesNotContain("Java developer");
    if (row.redacted()) return;
    MementoState.Full full = (MementoState.Full) MementoCodec.encode(m);
    assertThat(present(full)).isEqualTo(row.partsPresent());
    assertThat(full.cv()).isSameAs(CV); // structural sharing of the immutable part (7.2.3)
  }

  @Test
  void theSnapshotBeforeParsingSaysNothingWasExtracted() {
    assertThat(correctRun(APP).get(0).redactedSummary())
        .contains(RedactedSummary.nothingExtracted());
  }

  @Test
  void theSnapshotBeforeAnonymizationHoldsOnlyFactsAboutTheRawText() {
    RedactedSummary summary = correctRun(APP).get(1).redactedSummary().orElseThrow();

    assertThat(summary)
        .isEqualTo(
            new RedactedSummary(
                List.of(SectionType.CONTACT, SectionType.SKILLS), // the blank EDUCATION is left out
                ExtractionMethod.PDF_TEXT_LAYER,
                null,
                FINGERPRINTER.hmacHex(RAW.text()),
                1,
                0));
    assertThat(summary.toString()).doesNotContain(RAW_NAME);
  }

  @Test
  void aSnapshotCannotClaimALabelItsPartsDoNotMatch() {
    CandidateProfileBuilder b =
        CandidateProfileBuilder.start(APP, CLOCK, FINGERPRINTER)
            .withAnonymizedCv(CV)
            .withSkills(SKILLS);

    assertThatThrownBy(() -> b.createMemento(Stage.SKILL_EXTRACTION))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageStartingWith("ERR-INVARIANT");
  }

  @Test
  void restoreRejectsRedactedForeignAndOtherApplicationMementos() {
    CandidateProfileBuilder fresh = CandidateProfileBuilder.start(APP, CLOCK, FINGERPRINTER);
    ProfileMemento foreignClass = new ForeignMemento();

    assertThatThrownBy(() -> fresh.restore(correctRun(APP).get(1)))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("ERR-REPLAY-REDACTED");
    assertThatThrownBy(() -> fresh.restore(correctRun(OTHER_APP).get(4)))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("ERR-MEMENTO-FOREIGN");
    assertThatThrownBy(() -> fresh.restore(foreignClass))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("ERR-MEMENTO-FOREIGN");
    assertThatThrownBy(() -> MementoCodec.encode(foreignClass))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("ERR-MEMENTO-FOREIGN");
  }

  @Test
  void theSnapshotBeforeScoringRestoresAFreshBuilderToTheScoringStep() {
    CandidateProfileBuilder fresh = CandidateProfileBuilder.start(APP, CLOCK, FINGERPRINTER);

    fresh.restore(correctRun(APP).get(Stage.SCORING.ordinal()));

    assertThat(fresh.hasMatch()).isTrue();
    assertThat(fresh.hasScore()).isFalse();
    assertThat(fresh.hasExtractedText()).isFalse();
    assertThat(fresh.match()).isSameAs(MATCH);
  }

  @Test
  void decodeOfEncodeGivesTheSameMementoForFullAndRedactedSnapshots() {
    for (ProfileMemento m : correctRun(APP)) {
      ProfileMemento back = MementoCodec.decode(MementoCodec.encode(m));

      assertThat(back.before()).as("before of %s", m).isEqualTo(m.before());
      assertThat(back.applicationId()).isEqualTo(m.applicationId());
      assertThat(back.createdAt()).isEqualTo(m.createdAt());
      assertThat(back.isRedacted()).isEqualTo(m.isRedacted());
      assertThat(back.redactedSummary()).isEqualTo(m.redactedSummary());
      assertThat(back).as("value equality of %s", m).isEqualTo(m);
    }
  }

  @Test
  void encodeOfDecodeGivesTheSameState() {
    for (ProfileMemento m : correctRun(APP)) {
      MementoState state = MementoCodec.encode(m);

      assertThat(MementoCodec.encode(MementoCodec.decode(state))).isEqualTo(state);
    }
  }

  @Test
  void changeBetweenAdjacentMementosYieldsTheSixKindsOfChange() {
    List<ProfileMemento> run = correctRun(APP);

    assertThat(CandidateProfileBuilder.changeBetween(run.get(0), run.get(1)))
        .isEqualTo(
            new StageChange.Parsing(
                ExtractionMethod.PDF_TEXT_LAYER,
                null,
                List.of(SectionType.CONTACT, SectionType.SKILLS)));
    assertThat(CandidateProfileBuilder.changeBetween(run.get(1), run.get(2)))
        .isEqualTo(new StageChange.Anonymization(1, 0));
    assertThat(CandidateProfileBuilder.changeBetween(run.get(2), run.get(3)))
        .isEqualTo(new StageChange.SkillExtraction(List.of("Java"), 2));
    assertThat(CandidateProfileBuilder.changeBetween(run.get(3), run.get(4)))
        .isEqualTo(new StageChange.Matching(List.of("R1"), List.of("R2")));
    assertThat(CandidateProfileBuilder.changeBetween(run.get(4), run.get(5)))
        .isEqualTo(new StageChange.Scoring(0.0, "MUST_HAVE_FIRST"));
    assertThat(CandidateProfileBuilder.changeBetween(run.get(5), run.get(6)))
        .isEqualTo(new StageChange.Justification("No required skill is evidenced"));
  }

  @Test
  void changeBetweenRejectsNonAdjacentFinalAndOtherApplicationPairs() {
    List<ProfileMemento> run = correctRun(APP);

    assertThatThrownBy(() -> CandidateProfileBuilder.changeBetween(run.get(2), run.get(4)))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("ERR-MEMENTO-FOREIGN");
    assertThatThrownBy(() -> CandidateProfileBuilder.changeBetween(run.get(6), run.get(6)))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("ERR-MEMENTO-FOREIGN");
    assertThatThrownBy(
            () -> CandidateProfileBuilder.changeBetween(run.get(2), correctRun(OTHER_APP).get(3)))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("ERR-MEMENTO-FOREIGN");
  }

  @Test
  void theConcreteMementosArePrivateNestedTypesOfTheOriginator() {
    List<Class<?>> mementos =
        Arrays.stream(CandidateProfileBuilder.class.getDeclaredClasses())
            .filter(ProfileMemento.class::isAssignableFrom)
            .toList();

    assertThat(mementos)
        .extracting(Class::getSimpleName)
        .containsExactlyInAnyOrder("Snapshot", "RedactedSnapshot");
    assertThat(mementos).allSatisfy(c -> assertThat(Modifier.isPrivate(c.getModifiers())).isTrue());
    assertThat(correctRun(APP).get(4).getClass().getEnclosingClass())
        .isEqualTo(CandidateProfileBuilder.class);
  }

  private static List<String> present(MementoState.Full f) {
    List<String> parts = new ArrayList<>();
    if (f.cv() != null) parts.add("cv");
    if (f.skills() != null) parts.add("skills");
    if (f.match() != null) parts.add("match");
    if (f.score() != null) parts.add("score");
    if (f.justification() != null) parts.add("justification");
    return parts;
  }

  private static ExtractedText raw() {
    String text = RAW_NAME + "\nJava developer";
    return ExtractedText.of(
        List.of(new PageText(1, text, ExtractionMethod.PDF_TEXT_LAYER, null)),
        Map.of(
            SectionType.CONTACT,
            RAW_NAME,
            SectionType.SKILLS,
            "Java developer",
            SectionType.EDUCATION,
            " "),
        0);
  }

  private static AnonymizedCv cv() {
    return new AnonymizedCv(
        "[CANDIDATE]\nJava developer",
        Map.of(SectionType.CONTACT, "[CANDIDATE]", SectionType.SKILLS, "Java developer"),
        ExtractionMethod.PDF_TEXT_LAYER,
        null,
        Map.of(TokenType.CANDIDATE, 1),
        0);
  }

  /** A memento implementation the Originator did not create (ProfileMemento is not sealed, 5.6.1). */
  private static final class ForeignMemento implements ProfileMemento {
    @Override
    public Stage before() {
      return Stage.SCORING;
    }

    @Override
    public ApplicationId applicationId() {
      return APP;
    }

    @Override
    public boolean isRedacted() {
      return false;
    }

    @Override
    public Instant createdAt() {
      return T0;
    }

    @Override
    public Optional<RedactedSummary> redactedSummary() {
      return Optional.empty();
    }
  }
}
