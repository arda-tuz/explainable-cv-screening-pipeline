package tr.edu.etu.singleton.ecsp.history;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationStatus;
import tr.edu.etu.singleton.ecsp.kernel.ExtractionMethod;
import tr.edu.etu.singleton.ecsp.kernel.Fingerprinter;
import tr.edu.etu.singleton.ecsp.kernel.RunId;
import tr.edu.etu.singleton.ecsp.kernel.RunKind;
import tr.edu.etu.singleton.ecsp.kernel.SectionType;
import tr.edu.etu.singleton.ecsp.kernel.Stage;
import tr.edu.etu.singleton.ecsp.kernel.TokenType;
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

/** Demonstrates PAT-04 Memento (Caretaker); PAT-09 Audited Step (AuditTrail, Sandboxed variant). */
class ScreeningHistoryTest {

  private static final ApplicationId APP = new ApplicationId(42);
  private static final ApplicationId OTHER_APP = new ApplicationId(43);
  private static final RunId RUN_1 = new RunId(1);
  private static final RunId RUN_2 = new RunId(2);
  private static final Instant T0 = Instant.parse("2026-10-28T09:00:00Z");
  private static final Clock CLOCK = Clock.fixed(T0, ZoneOffset.UTC);
  private static final Fingerprinter FINGERPRINTER =
      new Fingerprinter("test-only-hmac-key-0123456789abcdef");
  private static final StrategyConfig RUBRIC =
      new StrategyConfig("LLM_RUBRIC", RubricParameters.DEFAULT);

  /** The seven mementos of one correct run of APP, created by the real Originator. */
  private static final Map<Stage, ProfileMemento> MEMENTOS = mementos(APP);

  // ---------------------------------------------------------------- TR-1, TR-2, missing entries

  @Test
  void aSecondWriteForTheSameStageIsRejectedAndTheFirstEntryStays() {
    ScreeningHistory trail = new ScreeningHistory(RUN_1, APP);
    trail.saveBefore(Stage.PARSING, MEMENTOS.get(Stage.PARSING));
    StageRecord first = completed(Stage.PARSING);
    trail.record(first);

    assertThatThrownBy(() -> trail.saveBefore(Stage.PARSING, MEMENTOS.get(Stage.PARSING)))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("ERR-HISTORY-APPEND-ONLY");
    assertThatThrownBy(() -> trail.record(completed(Stage.PARSING)))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("ERR-HISTORY-APPEND-ONLY");
    assertThat(trail.recordOf(Stage.PARSING)).isSameAs(first);
    assertThat(trail.snapshots()).containsExactly(MEMENTOS.get(Stage.PARSING));
  }

  @Test
  void aSnapshotMustMatchItsSlotAndTheTrailsApplication() {
    ScreeningHistory trail = new ScreeningHistory(RUN_1, APP);

    assertThatThrownBy(() -> trail.saveBefore(Stage.MATCHING, MEMENTOS.get(Stage.SCORING)))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("ERR-MEMENTO-FOREIGN");
    assertThatThrownBy(
            () -> trail.saveBefore(Stage.PARSING, mementos(OTHER_APP).get(Stage.PARSING)))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("ERR-MEMENTO-FOREIGN");
    assertThat(trail.snapshots()).isEmpty();
  }

  @Test
  void aMissingEntryIsATypedExceptionWhoseMessageIsTheCode() {
    ScreeningHistory trail = new ScreeningHistory(RUN_1, APP);

    assertThatThrownBy(() -> trail.recordOf(Stage.MATCHING))
        .isInstanceOfSatisfying(
            MissingRecordException.class,
            e -> {
              assertThat(e.errorCode()).isEqualTo("ERR-RECORD-MISSING");
              assertThat(e.stage()).isEqualTo(Stage.MATCHING);
              assertThat(e.isCorrupt()).isFalse();
            })
        .hasMessage("ERR-RECORD-MISSING");
    assertThatThrownBy(() -> trail.snapshotBefore(Stage.MATCHING))
        .isInstanceOf(MissingSnapshotException.class)
        .hasMessage("ERR-SNAPSHOT-MISSING");
  }

  // ---------------------------------------------------------------- TR-5 inheritance, resume

  @Test
  void inheritIsAllowedOnlyIntoAnEmptyTrailAndOnlyOnce() {
    ScreeningHistory parent = fullTrail(RUN_1);
    ScreeningHistory written = new ScreeningHistory(RUN_2, APP);
    written.saveBefore(Stage.PARSING, MEMENTOS.get(Stage.PARSING));
    ScreeningHistory inheritedOnce = new ScreeningHistory(RUN_2, APP);
    inheritedOnce.inherit(parent, Stage.SKILL_EXTRACTION);

    assertThatThrownBy(() -> written.inherit(parent, Stage.SKILL_EXTRACTION))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("ERR-HISTORY-APPEND-ONLY");
    assertThatThrownBy(() -> inheritedOnce.inherit(parent, Stage.SKILL_EXTRACTION))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("ERR-HISTORY-APPEND-ONLY");
  }

  @Test
  void inheritRefusesAFailedParentRecordAndWritesNothing() {
    ScreeningHistory parent = new ScreeningHistory(RUN_1, APP);
    parent.saveBefore(Stage.PARSING, MEMENTOS.get(Stage.PARSING));
    parent.record(completed(Stage.PARSING));
    parent.saveBefore(Stage.ANONYMIZATION, MEMENTOS.get(Stage.ANONYMIZATION));
    parent.record(failed(Stage.ANONYMIZATION));
    ScreeningHistory child = new ScreeningHistory(RUN_2, APP);

    assertThatThrownBy(() -> child.inherit(parent, Stage.SKILL_EXTRACTION))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("ERR-TRAIL-NOT-CONTINUABLE");
    assertThat(child.records()).isEmpty();
    assertThat(child.snapshots()).isEmpty();
    assertThat(child.forkPoint()).isEmpty();
  }

  @Test
  void resumeLoadsTheImportAsOwnEntriesAndRejectsLaterEntries() {
    ScreeningHistory imported = trailUpTo(RUN_1, Stage.SKILL_EXTRACTION);

    ScreeningHistory resumed =
        ScreeningHistory.resume(RUN_1, APP, imported, Stage.SKILL_EXTRACTION);

    assertThat(resumed.records())
        .extracting(StageRecord::stage)
        .containsExactly(Stage.PARSING, Stage.ANONYMIZATION);
    assertThat(resumed.isInherited(Stage.PARSING)).isFalse();
    assertThat(resumed.forkPoint()).isEmpty();
    assertThatThrownBy(
            () ->
                ScreeningHistory.resume(
                    RUN_1, APP, trailUpTo(RUN_1, Stage.MATCHING), Stage.SKILL_EXTRACTION))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("ERR-TRAIL-NOT-CONTINUABLE");
  }

  @Test
  void retryInheritsExactlyStagesOneAndTwoOfTheOfficialParent() {
    ScreeningRun failedRun1 =
        Runs.initial(RUN_1, APP, RUBRIC, T0).run().finished(ApplicationStatus.STAGE_FAILED, T0);

    OpenedRun retry =
        Runs.retry(RUN_2, 2, failedRun1, trailUpTo(RUN_1, Stage.SKILL_EXTRACTION), RUBRIC, T0);

    assertThat(retry.run().kind()).isEqualTo(RunKind.RETRY);
    assertThat(retry.run().official()).isTrue();
    assertThat(retry.run().parentRunId()).isEqualTo(RUN_1);
    assertThat(retry.trail().records())
        .extracting(StageRecord::stage)
        .containsExactly(Stage.PARSING, Stage.ANONYMIZATION);
    assertThat(retry.trail().isInherited(Stage.PARSING)).isTrue();
    assertThat(retry.trail().isInherited(Stage.ANONYMIZATION)).isTrue();
    assertThat(retry.trail().isInherited(Stage.SKILL_EXTRACTION)).isFalse();
    assertThat(retry.trail().forkPoint()).contains(Stage.SKILL_EXTRACTION);
  }

  @Test
  void rescoreInheritsStagesOneToFourAndReadsTheForkPointSnapshotFromTheParent() {
    ScreeningHistory parentTrail = fullTrail(RUN_1);
    ScreeningRun scoredRun1 =
        Runs.initial(RUN_1, APP, RUBRIC, T0).run().finished(ApplicationStatus.SCORED, T0);
    StrategyConfig weighted =
        new StrategyConfig("WEIGHTED_SKILL_MATCH", WeightedParameters.DEFAULT);

    OpenedRun rescore = Runs.rescore(RUN_2, 2, scoredRun1, parentTrail, weighted, T0);
    ScreeningHistory trail = rescore.trail();

    assertThat(rescore.run().kind()).isEqualTo(RunKind.RESCORE);
    assertThat(rescore.run().official()).isFalse();
    assertThat(trail.records())
        .extracting(StageRecord::stage)
        .containsExactly(
            Stage.PARSING, Stage.ANONYMIZATION, Stage.SKILL_EXTRACTION, Stage.MATCHING);
    assertThat(Stage.pipeline().stream().filter(trail::isInherited))
        .containsExactly(
            Stage.PARSING, Stage.ANONYMIZATION, Stage.SKILL_EXTRACTION, Stage.MATCHING);
    assertThat(trail.snapshotBefore(Stage.SCORING)).isSameAs(MEMENTOS.get(Stage.SCORING));
    assertThatThrownBy(() -> trail.snapshotBefore(Stage.JUSTIFICATION))
        .isInstanceOf(MissingSnapshotException.class);
    assertThatThrownBy(() -> trail.recordOf(Stage.SCORING))
        .isInstanceOf(MissingRecordException.class);

    ProfileMemento ownBeforeScoring = mementos(APP).get(Stage.SCORING);
    trail.saveBefore(
        Stage.SCORING, ownBeforeScoring); // the replayed stage writes its own snapshot (7.4.1)
    assertThat(trail.snapshotBefore(Stage.SCORING)).isSameAs(ownBeforeScoring);
  }

  // ---------------------------------------------------------------- TR-6 Sandboxed variant

  @Test
  void aSandboxTrailReadsThroughTheOfficialTrailButNeverWritesBeforeItsForkPoint() {
    ScreeningHistory official = fullTrail(RUN_1);
    List<StageRecord> officialBefore = official.records();
    SandboxTrail sandbox = SandboxTrail.forkOf(official, Stage.SCORING);

    assertThatThrownBy(() -> sandbox.saveBefore(Stage.MATCHING, MEMENTOS.get(Stage.MATCHING)))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("ERR-HISTORY-APPEND-ONLY");
    assertThatThrownBy(() -> sandbox.record(completed(Stage.MATCHING)))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("ERR-HISTORY-APPEND-ONLY");
    assertThat(sandbox.recordOf(Stage.MATCHING)).isSameAs(official.recordOf(Stage.MATCHING));
    assertThat(sandbox.snapshotBefore(Stage.SCORING))
        .isSameAs(official.snapshotBefore(Stage.SCORING));
    assertThatThrownBy(() -> sandbox.recordOf(Stage.SCORING))
        .isInstanceOf(MissingRecordException.class);

    StageRecord whatIfScoring = completed(Stage.SCORING);
    sandbox.saveBefore(Stage.SCORING, mementos(APP).get(Stage.SCORING));
    sandbox.record(whatIfScoring);

    assertThat(sandbox.localRecords()).containsExactly(whatIfScoring);
    assertThat(sandbox.records())
        .extracting(StageRecord::stage)
        .containsExactly(
            Stage.PARSING,
            Stage.ANONYMIZATION,
            Stage.SKILL_EXTRACTION,
            Stage.MATCHING,
            Stage.SCORING);
    assertThat(official.records()).isEqualTo(officialBefore); // the official history is untouched
    assertThat(official.recordOf(Stage.SCORING)).isNotSameAs(whatIfScoring);
  }

  @Test
  void onlyTheOfficialAndTheScratchTrailMayImplementAuditTrail() {
    assertThat(AuditTrail.class.isSealed()).isTrue();
    assertThat(AuditTrail.class.getPermittedSubclasses())
        .containsExactlyInAnyOrder(ScreeningHistory.class, SandboxTrail.class);
  }

  // ---------------------------------------------------------------- fixtures

  /** Snapshots and records of every stage before `upToExclusive`, as run 1 wrote them. */
  private static ScreeningHistory trailUpTo(RunId runId, Stage upToExclusive) {
    ScreeningHistory trail = new ScreeningHistory(runId, APP);
    for (Stage s : Stage.pipeline()) {
      if (s.compareTo(upToExclusive) >= 0) break;
      trail.saveBefore(s, MEMENTOS.get(s));
      trail.record(completed(s));
    }
    return trail;
  }

  private static ScreeningHistory fullTrail(RunId runId) {
    ScreeningHistory trail = trailUpTo(runId, Stage.COMPLETED);
    trail.saveBefore(Stage.COMPLETED, MEMENTOS.get(Stage.COMPLETED));
    return trail;
  }

  private static StageRecord completed(Stage stage) {
    return StageRecord.completed(stage, List.of(), Map.of(), Duration.ofMillis(5), T0);
  }

  private static StageRecord failed(Stage stage) {
    return StageRecord.failed(
        stage,
        ApplicationStatus.STAGE_FAILED,
        "ERR-STAGE-FAILED",
        Duration.ofMillis(5),
        T0,
        List.of());
  }

  private static Map<Stage, ProfileMemento> mementos(ApplicationId app) {
    CandidateProfileBuilder b = CandidateProfileBuilder.start(app, CLOCK, FINGERPRINTER);
    Map<Stage, ProfileMemento> m = new EnumMap<>(Stage.class);
    m.put(Stage.PARSING, b.createMemento(Stage.PARSING));
    b.withExtractedText(
        ExtractedText.of(
            List.of(
                new PageText(
                    1, "Jane Placeholder\nJava developer", ExtractionMethod.PDF_TEXT_LAYER, null)),
            Map.of(SectionType.CONTACT, "Jane Placeholder", SectionType.SKILLS, "Java developer"),
            0));
    m.put(Stage.ANONYMIZATION, b.createMemento(Stage.ANONYMIZATION));
    b.withAnonymizedCv(
        new AnonymizedCv(
            "[CANDIDATE]\nJava developer",
            Map.of(SectionType.CONTACT, "[CANDIDATE]", SectionType.SKILLS, "Java developer"),
            ExtractionMethod.PDF_TEXT_LAYER,
            null,
            Map.of(TokenType.CANDIDATE, 1),
            0));
    m.put(Stage.SKILL_EXTRACTION, b.createMemento(Stage.SKILL_EXTRACTION));
    b.withSkills(SkillSet.empty(0, YearMonth.of(2026, 10)));
    m.put(Stage.MATCHING, b.createMemento(Stage.MATCHING));
    b.withMatch(
        new MatchResult(List.of(), 0.0, List.of(), "No relevant experience found", List.of()));
    m.put(Stage.SCORING, b.createMemento(Stage.SCORING));
    b.withScore(
        Score.knockOut("MUST_HAVE_FIRST", WeightedParameters.DEFAULT, "Missing required: R1"));
    m.put(Stage.JUSTIFICATION, b.createMemento(Stage.JUSTIFICATION));
    b.withJustification(
        new Justification(
            "No required skill is evidenced",
            "The CV evidences none of the required skills.",
            List.of(),
            List.of()));
    m.put(Stage.COMPLETED, b.createMemento(Stage.COMPLETED));
    return m;
  }
}
