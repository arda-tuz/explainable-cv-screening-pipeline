package tr.edu.etu.singleton.ecsp.pipeline;

import static org.assertj.core.api.Assertions.assertThat;
import static tr.edu.etu.singleton.ecsp.pipeline.PipelineFixtures.APP;
import static tr.edu.etu.singleton.ecsp.pipeline.PipelineFixtures.CLOCK;
import static tr.edu.etu.singleton.ecsp.pipeline.PipelineFixtures.T0;
import static tr.edu.etu.singleton.ecsp.pipeline.PipelineFixtures.filters;
import static tr.edu.etu.singleton.ecsp.pipeline.PipelineFixtures.filtersFailingAt;
import static tr.edu.etu.singleton.ecsp.pipeline.PipelineFixtures.importContext;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationStatus;
import tr.edu.etu.singleton.ecsp.kernel.PipelineFailure;
import tr.edu.etu.singleton.ecsp.kernel.Stage;
import tr.edu.etu.singleton.ecsp.kernel.StageStatus;
import tr.edu.etu.singleton.ecsp.pipeline.PipelineEvent.RunFinished;
import tr.edu.etu.singleton.ecsp.pipeline.PipelineEvent.StageFinished;
import tr.edu.etu.singleton.ecsp.pipeline.PipelineEvent.StageStarted;

/** Demonstrates PAT-10 Observer; H-6. */
class PipelineEventPublisherTest {

  /** A listener that breaks on every event: the publisher must isolate it (rule 4 of 4.14). */
  private static final class BrokenListener implements PipelineListener {
    @Override
    public void on(PipelineEvent event) {
      throw new IllegalStateException("listener bug");
    }
  }

  // ---------------------------------------------------------------- (a) rule-1 order

  @Test
  void eachStageIsAnnouncedStartedThenFinishedWithItsTrailRecordAndRunFinishedComesLast() {
    List<PipelineEvent> events = new ArrayList<>();
    PipelineContext ctx = importContext(new PipelineEventPublisher(List.of(events::add)));

    new ScreeningPipeline(filters(new ArrayList<>()), CLOCK)
        .run(ctx, Stage.PARSING, Stage.ANONYMIZATION);

    assertThat(events)
        .containsExactly(
            new StageStarted(APP, Stage.PARSING, T0),
            new StageFinished(APP, ctx.history().recordOf(Stage.PARSING)),
            new StageStarted(APP, Stage.ANONYMIZATION, T0),
            new StageFinished(APP, ctx.history().recordOf(Stage.ANONYMIZATION)),
            new RunFinished(APP, null));
    assertThat(((RunFinished) events.get(4)).succeeded()).isTrue();
  }

  // ---------------------------------------------------------------- (b) isolation (AC-6-07)

  @Test
  void aThrowingListenerStopsNeitherTheNextListenerNorTheRun() {
    List<PipelineEvent> events = new ArrayList<>();
    PipelineContext ctx =
        importContext(
            new PipelineEventPublisher(
                List.<PipelineListener>of(new BrokenListener(), events::add)));

    new ScreeningPipeline(filters(new ArrayList<>()), CLOCK)
        .run(ctx, Stage.PARSING, Stage.ANONYMIZATION);

    assertThat(events).hasSize(5);
    assertThat(ctx.history().records()).hasSize(2);
    assertThat(ctx.history().snapshots()).hasSize(2);
    assertThat(ctx.isFailed()).isFalse();
  }

  // ---------------------------------------------------------------- (c) failing stage (AC-6-06)

  @Test
  void aFailingStageIsFinishedWithItsFailedRecordAndTheRunFinishesWithTheFailure() {
    List<PipelineEvent> events = new ArrayList<>();
    PipelineContext ctx = importContext(new PipelineEventPublisher(List.of(events::add)));

    new ScreeningPipeline(
            filtersFailingAt(
                Stage.PARSING, new UnparseableDocumentException("ERR-NO-TEXT"), new ArrayList<>()),
            CLOCK)
        .run(ctx, Stage.PARSING, Stage.ANONYMIZATION);

    PipelineFailure failure =
        PipelineFailure.of(Stage.PARSING, ApplicationStatus.REJECTED_UNPARSEABLE, "ERR-NO-TEXT");
    assertThat(events)
        .containsExactly(
            new StageStarted(APP, Stage.PARSING, T0),
            new StageFinished(APP, ctx.history().recordOf(Stage.PARSING)),
            new RunFinished(APP, failure));
    assertThat(((StageFinished) events.get(1)).record().status()).isEqualTo(StageStatus.FAILED);
  }

  // ---------------------------------------------------------------- (d) silence (H-6 rule 4)

  @Test
  void theSilentPublisherIsOneSharedPublisherWithoutListeners() {
    PipelineContext ctx = importContext(PipelineEventPublisher.silent());

    new ScreeningPipeline(filters(new ArrayList<>()), CLOCK)
        .run(ctx, Stage.PARSING, Stage.ANONYMIZATION);

    assertThat(PipelineEventPublisher.silent()).isSameAs(ctx.events());
    assertThat(PipelineEventPublisher.silent()).hasToString("PipelineEventPublisher[0 listeners]");
    assertThat(ctx.history().records()).hasSize(2);
  }
}
