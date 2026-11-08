package tr.edu.etu.singleton.ecsp.profile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;
import tr.edu.etu.singleton.ecsp.kernel.ExtractionMethod;
import tr.edu.etu.singleton.ecsp.kernel.Fingerprinter;
import tr.edu.etu.singleton.ecsp.kernel.SectionType;
import tr.edu.etu.singleton.ecsp.kernel.SkillLevel;
import tr.edu.etu.singleton.ecsp.kernel.TokenType;
import tr.edu.etu.singleton.ecsp.kernel.Verdict;
import tr.edu.etu.singleton.ecsp.posting.WeightedParameters;

/** Demonstrates PAT-02 Builder; H-2 Builder + Memento. */
class CandidateProfileBuilderTest {

  private static final ApplicationId APP = new ApplicationId(42);
  private static final Clock CLOCK =
      Clock.fixed(Instant.parse("2026-10-22T09:00:00Z"), ZoneOffset.UTC);
  private static final Fingerprinter FINGERPRINTER =
      new Fingerprinter("test-only-hmac-key-0123456789abcdef");
  private static final String RAW_NAME = "Jane Placeholder";

  /** One rejected step of the protocol table of 7.2.1. */
  record Row(
      String step,
      Consumer<CandidateProfileBuilder> setUp,
      Consumer<CandidateProfileBuilder> call,
      String part,
      String rule) {
    @Override
    public String toString() {
      return step;
    }
  }

  static Stream<Row> stepProtocol() {
    String missing = "missing, the previous stage has not run";
    String built = "already built, use restore(memento) to replay";
    return Stream.of(
        new Row(
            "withExtractedText after anonymizedCv",
            b -> b.withAnonymizedCv(cv()),
            b -> b.withExtractedText(raw()),
            "extractedText",
            "raw text cannot re-enter an anonymized profile"),
        new Row(
            "withExtractedText twice",
            b -> b.withExtractedText(raw()),
            b -> b.withExtractedText(raw()),
            "extractedText",
            built),
        new Row(
            "withAnonymizedCv twice",
            b -> b.withAnonymizedCv(cv()),
            b -> b.withAnonymizedCv(cv()),
            "anonymizedCv",
            built),
        new Row(
            "withSkills without anonymizedCv",
            b -> {},
            b -> b.withSkills(skills()),
            "anonymizedCv",
            missing),
        new Row(
            "withSkills twice",
            b -> b.withAnonymizedCv(cv()).withSkills(skills()),
            b -> b.withSkills(skills()),
            "skills",
            built),
        new Row(
            "withMatch without skills",
            b -> b.withAnonymizedCv(cv()),
            b -> b.withMatch(match()),
            "skills",
            missing),
        new Row(
            "withMatch twice",
            b -> b.withAnonymizedCv(cv()).withSkills(skills()).withMatch(match()),
            b -> b.withMatch(match()),
            "match",
            built),
        new Row(
            "withScore without match",
            b -> b.withAnonymizedCv(cv()).withSkills(skills()),
            b -> b.withScore(score()),
            "match",
            missing),
        new Row("withScore twice", b -> upToScore(b), b -> b.withScore(score()), "score", built),
        new Row(
            "withJustification without score",
            b -> b.withAnonymizedCv(cv()).withSkills(skills()).withMatch(match()),
            b -> b.withJustification(justification()),
            "score",
            missing),
        new Row(
            "withJustification twice",
            b -> upToScore(b).withJustification(justification()),
            b -> b.withJustification(justification()),
            "justification",
            built),
        new Row(
            "build without justification",
            b -> upToScore(b),
            b -> b.build(),
            "justification",
            missing));
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("stepProtocol")
  void eachStepOutOfOrderIsRejectedWithItsPartAndRule(Row row) {
    CandidateProfileBuilder builder = CandidateProfileBuilder.start(APP, CLOCK, FINGERPRINTER);
    row.setUp().accept(builder);

    assertThatThrownBy(() -> row.call().accept(builder))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage(
            "ERR-INVARIANT CandidateProfileBuilder."
                + row.part()
                + ": "
                + row.rule()
                + " (APP-000042)");
  }

  @Test
  void aNullPartIsRejectedWithTheInvariantCode() {
    CandidateProfileBuilder builder = CandidateProfileBuilder.start(APP, CLOCK, FINGERPRINTER);

    assertThatThrownBy(() -> builder.withExtractedText(null))
        .isInstanceOf(NullPointerException.class)
        .hasMessage("ERR-INVARIANT CandidateProfileBuilder.extractedText: must not be null");
  }

  @Test
  void withAnonymizedCvDropsTheRawText() {
    CandidateProfileBuilder builder =
        CandidateProfileBuilder.start(APP, CLOCK, FINGERPRINTER).withExtractedText(raw());
    assertThat(builder.hasExtractedText()).isTrue();

    builder.withAnonymizedCv(cv());

    assertThat(builder.hasExtractedText()).isFalse();
    assertThat(builder.hasAnonymizedCv()).isTrue();
  }

  @Test
  void buildReturnsTheProductOnlyWhenEveryPartIsPresent() {
    AnonymizedCv cv = cv();
    SkillSet skills = skills();
    MatchResult match = match();
    Score score = score();
    Justification justification = justification();
    CandidateProfileBuilder builder =
        CandidateProfileBuilder.start(APP, CLOCK, FINGERPRINTER)
            .withExtractedText(raw())
            .withAnonymizedCv(cv)
            .withSkills(skills)
            .withMatch(match)
            .withScore(score);
    assertThatThrownBy(builder::build).isInstanceOf(IllegalStateException.class);

    CandidateProfile profile = builder.withJustification(justification).build();

    assertThat(profile)
        .isEqualTo(new CandidateProfile(APP, cv, skills, match, score, justification));
  }

  @Test
  void resumeContinuesFromThePersistedAnonymizedCv() {
    CandidateProfileBuilder builder =
        CandidateProfileBuilder.resume(APP, cv(), CLOCK, FINGERPRINTER);

    assertThat(builder.hasAnonymizedCv()).isTrue();
    assertThat(builder.hasExtractedText()).isFalse();
    assertThat(builder.hasSkills()).isFalse();
    assertThat(builder.applicationId()).isEqualTo(APP);
  }

  @Test
  void toStringNamesThePartsButNeverPrintsThem() {
    CandidateProfileBuilder builder =
        CandidateProfileBuilder.start(APP, CLOCK, FINGERPRINTER).withExtractedText(raw());

    assertThat(builder.toString())
        .isEqualTo("CandidateProfileBuilder[APP-000042, parts=[extractedText]]")
        .doesNotContain(RAW_NAME);
  }

  @Test
  void toStringOfTheProductAndOfEveryPartContainsNoCvText() {
    String marker = "MARKER-CV-7F3";
    ExtractedText raw =
        ExtractedText.of(
            List.of(new PageText(1, marker + " Java", ExtractionMethod.PDF_TEXT_LAYER, null)),
            Map.of(SectionType.SKILLS, marker + " Java"),
            0);
    AnonymizedCv cv =
        new AnonymizedCv(
            marker + " Java",
            Map.of(SectionType.SKILLS, marker + " Java"),
            ExtractionMethod.PDF_TEXT_LAYER,
            null,
            Map.of(),
            0);
    SkillSet skills =
        new SkillSet(
            List.of(
                new Skill(
                    "Java",
                    SkillLevel.INTERMEDIATE,
                    null,
                    marker + " Java",
                    SkillCategory.PROGRAMMING_LANGUAGE,
                    SkillSupport.LISTED)),
            List.of(),
            0,
            List.of(),
            List.of(),
            YearMonth.of(2026, 10));
    MatchResult match =
        new MatchResult(
            List.of(
                new RequirementVerdict(
                    "R1",
                    Verdict.MET,
                    1.0,
                    marker + " shows Java",
                    marker + " Java",
                    List.of("S1"),
                    false)),
            0.0,
            List.of(),
            "No relevant experience found",
            List.of());
    Score score = score();
    Justification justification =
        new Justification(
            "Java is evidenced", marker + " evidences Java.", List.of(marker), List.of());
    CandidateProfile profile =
        CandidateProfileBuilder.start(APP, CLOCK, FINGERPRINTER)
            .withExtractedText(raw)
            .withAnonymizedCv(cv)
            .withSkills(skills)
            .withMatch(match)
            .withScore(score)
            .withJustification(justification)
            .build();

    assertThat(List.<Object>of(profile, raw, cv, skills, match, score, justification))
        .allSatisfy(
            o ->
                assertThat(o.toString())
                    .as("%s", o.getClass().getSimpleName())
                    .doesNotContain(marker));
  }

  private static CandidateProfileBuilder upToScore(CandidateProfileBuilder b) {
    return b.withAnonymizedCv(cv()).withSkills(skills()).withMatch(match()).withScore(score());
  }

  private static ExtractedText raw() {
    String text = RAW_NAME + "\nJava developer";
    return ExtractedText.of(
        List.of(new PageText(1, text, ExtractionMethod.PDF_TEXT_LAYER, null)),
        Map.of(SectionType.CONTACT, RAW_NAME, SectionType.SKILLS, "Java developer"),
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

  private static SkillSet skills() {
    return SkillSet.empty(0, YearMonth.of(2026, 10));
  }

  private static MatchResult match() {
    return new MatchResult(List.of(), 0.0, List.of(), "No relevant experience found", List.of());
  }

  private static Score score() {
    return Score.knockOut("MUST_HAVE_FIRST", WeightedParameters.DEFAULT, "Missing required: R1");
  }

  private static Justification justification() {
    return new Justification(
        "No required skill is evidenced",
        "The CV evidences none of the required skills.",
        List.of(),
        List.of());
  }
}
