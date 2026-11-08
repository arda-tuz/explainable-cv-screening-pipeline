package tr.edu.etu.singleton.ecsp.pipeline;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static tr.edu.etu.singleton.ecsp.pipeline.PipelineFixtures.APP;
import static tr.edu.etu.singleton.ecsp.pipeline.PipelineFixtures.CLOCK;
import static tr.edu.etu.singleton.ecsp.pipeline.PipelineFixtures.FINGERPRINTER;
import static tr.edu.etu.singleton.ecsp.pipeline.PipelineFixtures.POSTING;
import static tr.edu.etu.singleton.ecsp.pipeline.PipelineFixtures.RUN_2;
import static tr.edu.etu.singleton.ecsp.pipeline.PipelineFixtures.SCOPE;
import static tr.edu.etu.singleton.ecsp.pipeline.PipelineFixtures.completedRun;
import static tr.edu.etu.singleton.ecsp.pipeline.PipelineFixtures.filters;
import static tr.edu.etu.singleton.ecsp.pipeline.PipelineFixtures.filtersFailingAt;
import static tr.edu.etu.singleton.ecsp.pipeline.PipelineFixtures.importContext;
import static tr.edu.etu.singleton.ecsp.pipeline.PipelineFixtures.runContext;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import tr.edu.etu.singleton.ecsp.history.MissingSnapshotException;
import tr.edu.etu.singleton.ecsp.history.ProfileMemento;
import tr.edu.etu.singleton.ecsp.history.SandboxTrail;
import tr.edu.etu.singleton.ecsp.history.ScreeningHistory;
import tr.edu.etu.singleton.ecsp.history.StageRecord;
import tr.edu.etu.singleton.ecsp.kernel.Stage;
import tr.edu.etu.singleton.ecsp.profile.CandidateProfileBuilder;

/** Demonstrates PAT-09 Audited Step (StepSequence); Pipes and filters. */
class ScreeningPipelineTest {

  // ---------------------------------------------------------------- (a) P1 order (AC-6-04)

  @Test
  void theSequenceAcceptsExactlyOneFilterPerStageInPipelineOrder() {
    List<PipelineFilter> swapped = new ArrayList<>(filters(new ArrayList<>()));
    Collections.swap(swapped, 2, 3);
    List<PipelineFilter> missing = filters(new ArrayList<>()).subList(0, 5);

    assertThatThrownBy(() -> new ScreeningPipeline(swapped, CLOCK))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("ERR-PIPELINE-ORDER");
    assertThatThrownBy(() -> new ScreeningPipeline(missing, CLOCK))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("ERR-PIPELINE-ORDER");
  }

  // ---------------------------------------------------------------- (b) P2, P3 (AC-6-08)

  @Test
  void aRangeTheContextKindDoesNotAdmitIsRefusedBeforeAnyWriteAndTheContextStaysUsable() {
    ScreeningPipeline pipeline = new ScreeningPipeline(filters(new ArrayList<>()), CLOCK);
    PipelineContext importCtx = importContext(PipelineEventPublisher.silent());
    PipelineContext whatIfCtx = whatIfContext();

    assertThatThrownBy(() -> pipeline.run(importCtx, Stage.PARSING, Stage.JUSTIFICATION))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("ERR-PIPELINE-RANGE");
    assertThatThrownBy(() -> pipeline.replayFrom(Stage.MATCHING, whatIfCtx))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("ERR-PIPELINE-RANGE");
    assertThat(importCtx.history().records()).isEmpty();
    assertThat(importCtx.history().snapshots()).isEmpty();

    pipeline.run(importCtx, Stage.PARSING, Stage.ANONYMIZATION); // refused call did not spend it
    assertThat(importCtx.history().records()).hasSize(2);
  }

  @Test
  void aContextRunsOnlyOnce() {
    List<Stage> calls = new ArrayList<>();
    ScreeningPipeline pipeline = new ScreeningPipeline(filters(calls), CLOCK);
    PipelineContext ctx = importContext(PipelineEventPublisher.silent());
    pipeline.run(ctx, Stage.PARSING, Stage.PARSING);

    assertThatThrownBy(() -> pipeline.run(ctx, Stage.PARSING, Stage.ANONYMIZATION))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("ERR-CONTEXT-STATE");
    assertThat(calls).containsExactly(Stage.PARSING);
    assertThat(ctx.history().records()).hasSize(1);
  }

  // ---------------------------------------------------------------- (c) P8 replay refusals
  // (AC-6-09)

  @Test
  void replayWithoutASnapshotBeforeTheStageThrowsBeforeAnyEventAndLeavesTheTrailUnchanged() {
    List<PipelineEvent> events = new ArrayList<>();
    ScreeningHistory empty = new ScreeningHistory(RUN_2, APP);
    PipelineContext ctx =
        PipelineContext.forRun(
            APP,
            POSTING,
            CandidateProfileBuilder.start(APP, CLOCK, FINGERPRINTER),
            empty,
            SCOPE,
            new PipelineEventPublisher(List.of(events::add)));
    List<Stage> calls = new ArrayList<>();

    assertThatThrownBy(
            () -> new ScreeningPipeline(filters(calls), CLOCK).replayFrom(Stage.SCORING, ctx))
        .isInstanceOf(MissingSnapshotException.class)
        .hasMessage("ERR-SNAPSHOT-MISSING");
    assertThat(events).isEmpty();
    assertThat(calls).isEmpty();
    assertThat(empty.snapshots()).isEmpty();
    assertThat(empty.records()).isEmpty();
  }

  @Test
  void replayFromARedactedStageIsRefusedBeforeAnyEvent() {
    // The redacted mementos sit before PARSING and ANONYMIZATION; DEC-PIPE-02 refuses that range
    // for a RUN context before the ERR-REPLAY-REDACTED second line of defence is reached.
    List<PipelineEvent> events = new ArrayList<>();
    PipelineContext ctx = rescoreContext(new PipelineEventPublisher(List.of(events::add)));

    assertThatThrownBy(
            () ->
                new ScreeningPipeline(filters(new ArrayList<>()), CLOCK)
                    .replayFrom(Stage.ANONYMIZATION, ctx))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("ERR-PIPELINE-RANGE");
    assertThat(events).isEmpty();
    assertThat(ctx.history().snapshotBefore(Stage.ANONYMIZATION).isRedacted()).isTrue();
  }

  @Test
  void replayRestoresTheSnapshotBeforeTheStageAndRunsToTheEnd() {
    List<Stage> calls = new ArrayList<>();
    PipelineContext ctx = rescoreContext(PipelineEventPublisher.silent());

    new ScreeningPipeline(filters(calls), CLOCK).replayFrom(Stage.SCORING, ctx);

    assertThat(calls).containsExactly(Stage.SCORING, Stage.JUSTIFICATION);
    assertThat(ctx.builder().hasMatch()).as("restored from the memento before SCORING").isTrue();
    assertThat(ctx.history().recordOf(Stage.JUSTIFICATION).succeeded()).isTrue();
    assertThat(ctx.isFailed()).isFalse();
  }

  // ---------------------------------------------------------------- (d) P6 final memento

  @Test
  void theCompletedMementoIsSavedOnlyWhenARunReachesJustificationWithoutFailure() {
    PipelineContext full = runContext(PipelineEventPublisher.silent());
    new ScreeningPipeline(filters(new ArrayList<>()), CLOCK)
        .run(full, Stage.SKILL_EXTRACTION, Stage.JUSTIFICATION);
    PipelineContext imported = importContext(PipelineEventPublisher.silent());
    new ScreeningPipeline(filters(new ArrayList<>()), CLOCK)
        .run(imported, Stage.PARSING, Stage.ANONYMIZATION);
    PipelineContext failed = runContext(PipelineEventPublisher.silent());
    new ScreeningPipeline(
            filtersFailingAt(
                Stage.JUSTIFICATION, new IllegalStateException("x"), new ArrayList<>()),
            CLOCK)
        .run(failed, Stage.SKILL_EXTRACTION, Stage.JUSTIFICATION);

    assertThat(stagesOf(full.history().snapshots()))
        .containsExactly(
            Stage.SKILL_EXTRACTION,
            Stage.MATCHING,
            Stage.SCORING,
            Stage.JUSTIFICATION,
            Stage.COMPLETED);
    assertThat(full.history().records()).hasSize(4);
    assertThat(stagesOf(imported.history().snapshots()))
        .containsExactly(Stage.PARSING, Stage.ANONYMIZATION);
    assertThat(stagesOf(failed.history().snapshots())).doesNotContain(Stage.COMPLETED);
  }

  // ---------------------------------------------------------------- (e) P5 fail-stop

  @Test
  void afterAFailedStageNoLaterStageRuns() {
    List<Stage> calls = new ArrayList<>();
    PipelineContext ctx = runContext(PipelineEventPublisher.silent());

    new ScreeningPipeline(
            filtersFailingAt(Stage.MATCHING, new IllegalStateException("x"), calls), CLOCK)
        .run(ctx, Stage.SKILL_EXTRACTION, Stage.JUSTIFICATION);

    assertThat(calls).containsExactly(Stage.SKILL_EXTRACTION, Stage.MATCHING);
    assertThat(ctx.history().records().stream().map(StageRecord::stage))
        .containsExactly(Stage.SKILL_EXTRACTION, Stage.MATCHING);
    assertThat(ctx.failure().orElseThrow().stage()).isEqualTo(Stage.MATCHING);
  }

  // ---------------------------------------------------------------- fixtures

  /** UC-03 RESCORE: run 2 inherits stages 1-4 of the completed run 1 (Runs.rescore, 7.4.2). */
  private static PipelineContext rescoreContext(PipelineEventPublisher events) {
    ScreeningHistory run2 = new ScreeningHistory(RUN_2, APP);
    run2.inherit(completedRun(), Stage.SCORING);
    return PipelineContext.forRun(
        APP,
        POSTING,
        CandidateProfileBuilder.start(APP, CLOCK, FINGERPRINTER),
        run2,
        SCOPE,
        events);
  }

  private static PipelineContext whatIfContext() {
    return PipelineContext.forWhatIf(
        APP,
        POSTING,
        CandidateProfileBuilder.start(APP, CLOCK, FINGERPRINTER),
        SandboxTrail.forkOf(completedRun(), Stage.SCORING),
        SCOPE,
        PipelineEventPublisher.silent());
  }

  private static List<Stage> stagesOf(List<ProfileMemento> snapshots) {
    return snapshots.stream().map(ProfileMemento::before).toList();
  }
}
