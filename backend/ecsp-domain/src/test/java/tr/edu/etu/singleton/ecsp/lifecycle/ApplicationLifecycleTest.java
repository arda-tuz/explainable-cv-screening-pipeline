package tr.edu.etu.singleton.ecsp.lifecycle;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationStatus;
import tr.edu.etu.singleton.ecsp.kernel.PipelineFailure;
import tr.edu.etu.singleton.ecsp.kernel.ReviewReason;
import tr.edu.etu.singleton.ecsp.kernel.RunKind;
import tr.edu.etu.singleton.ecsp.kernel.Stage;

/** Demonstrates PAT-12 State. */
class ApplicationLifecycleTest {

  private static final ApplicationId ID = new ApplicationId(42);
  private static final Set<ReviewReason> OCR = Set.of(ReviewReason.OCR_LOW_CONFIDENCE);

  // ---- every state of 5.8.3 the transitions T1..T16 can reach ----
  private static final ApplicationState RECEIVED = new ReceivedState();
  private static final ApplicationState ANONYMIZED = new AnonymizedState(false);
  private static final ApplicationState ANONYMIZED_AFTER_ATTEMPT = new AnonymizedState(true);
  private static final ApplicationState NEEDS_REVIEW = new NeedsReviewState(OCR, false);
  private static final ApplicationState NEEDS_REVIEW_AFTER_GUARD =
      new NeedsReviewState(Set.of(ReviewReason.PII_BLOCKED_BY_GUARD), true);
  private static final ApplicationState SCREENING_INITIAL = new ScreeningState(RunKind.INITIAL);
  private static final ApplicationState SCREENING_RETRY = new ScreeningState(RunKind.RETRY);
  private static final ApplicationState SCORED = new ScoredState();
  private static final ApplicationState LLM_UNAVAILABLE =
      new RetryableFailureState(ApplicationStatus.LLM_UNAVAILABLE, Stage.MATCHING);
  private static final ApplicationState STAGE_FAILED_RETRYABLE =
      new RetryableFailureState(ApplicationStatus.STAGE_FAILED, Stage.SKILL_EXTRACTION);
  private static final ApplicationState UNPARSEABLE =
      new TerminalState(ApplicationStatus.REJECTED_UNPARSEABLE);
  private static final ApplicationState REJECTED =
      new TerminalState(ApplicationStatus.REJECTED_BY_REVIEWER);
  private static final ApplicationState STAGE_FAILED_TERMINAL =
      new TerminalState(ApplicationStatus.STAGE_FAILED);

  private static final List<ApplicationState> STATES =
      List.of(
          RECEIVED,
          ANONYMIZED,
          ANONYMIZED_AFTER_ATTEMPT,
          NEEDS_REVIEW,
          NEEDS_REVIEW_AFTER_GUARD,
          SCREENING_INITIAL,
          SCREENING_RETRY,
          SCORED,
          LLM_UNAVAILABLE,
          STAGE_FAILED_RETRYABLE,
          UNPARSEABLE,
          REJECTED,
          STAGE_FAILED_TERMINAL);

  /** One Context operation of 5.8.4, applied to a freshly restored Context. */
  enum Op {
    IMPORT_FINISHED_CLEAN(c -> c.importFinished(Set.of())),
    IMPORT_FINISHED_FLAGGED(c -> c.importFinished(OCR)),
    IMPORT_FAILED_UNPARSEABLE(
        c ->
            c.importFailed(
                PipelineFailure.of(
                    Stage.PARSING, ApplicationStatus.REJECTED_UNPARSEABLE, "ERR-NO-TEXT"))),
    IMPORT_FAILED_STAGE(
        c ->
            c.importFailed(
                PipelineFailure.of(
                    Stage.ANONYMIZATION, ApplicationStatus.STAGE_FAILED, "ERR-STAGE-FAILED"))),
    REVIEW_CONFIRMED(ApplicationLifecycle::reviewConfirmed),
    REVIEW_REJECTED(ApplicationLifecycle::reviewRejected),
    SCREENING_STARTED_INITIAL(c -> c.screeningStarted(RunKind.INITIAL)),
    SCREENING_STARTED_RETRY(c -> c.screeningStarted(RunKind.RETRY)),
    SCREENING_SUCCEEDED(ApplicationLifecycle::screeningSucceeded),
    SCREENING_FAILED_LLM(
        c ->
            c.screeningFailed(
                PipelineFailure.of(
                    Stage.MATCHING, ApplicationStatus.LLM_UNAVAILABLE, "ERR-LLM-UNAVAILABLE"))),
    SCREENING_FAILED_GUARD(
        c ->
            c.screeningFailed(
                PipelineFailure.of(
                    Stage.MATCHING, ApplicationStatus.NEEDS_REVIEW, "ERR-PII-BLOCKED")));

    private final java.util.function.Consumer<ApplicationLifecycle> apply;

    Op(java.util.function.Consumer<ApplicationLifecycle> apply) {
      this.apply = apply;
    }
  }

  private record Cell(ApplicationState from, Op op) {}

  /** The permitted cells of the behaviour matrix (4.16) and transition table T2..T13 (5.8.7). */
  private static final Map<Cell, ApplicationState> PERMITTED =
      Map.ofEntries(
          Map.entry(new Cell(RECEIVED, Op.IMPORT_FINISHED_CLEAN), ANONYMIZED), // T2
          Map.entry(new Cell(RECEIVED, Op.IMPORT_FINISHED_FLAGGED), NEEDS_REVIEW), // T3
          Map.entry(new Cell(RECEIVED, Op.IMPORT_FAILED_UNPARSEABLE), UNPARSEABLE), // T4
          Map.entry(new Cell(RECEIVED, Op.IMPORT_FAILED_STAGE), STAGE_FAILED_TERMINAL), // T4, T5
          Map.entry(new Cell(NEEDS_REVIEW, Op.REVIEW_CONFIRMED), ANONYMIZED), // T6
          Map.entry(
              new Cell(NEEDS_REVIEW_AFTER_GUARD, Op.REVIEW_CONFIRMED),
              ANONYMIZED_AFTER_ATTEMPT), // T6 after 2c
          Map.entry(new Cell(NEEDS_REVIEW, Op.REVIEW_REJECTED), REJECTED), // T7
          Map.entry(new Cell(NEEDS_REVIEW_AFTER_GUARD, Op.REVIEW_REJECTED), REJECTED), // T7
          Map.entry(new Cell(ANONYMIZED, Op.SCREENING_STARTED_INITIAL), SCREENING_INITIAL), // T8
          Map.entry(
              new Cell(ANONYMIZED_AFTER_ATTEMPT, Op.SCREENING_STARTED_RETRY),
              SCREENING_RETRY), // T8
          Map.entry(new Cell(LLM_UNAVAILABLE, Op.SCREENING_STARTED_RETRY), SCREENING_RETRY), // T9
          Map.entry(
              new Cell(STAGE_FAILED_RETRYABLE, Op.SCREENING_STARTED_RETRY),
              SCREENING_RETRY), // T9
          Map.entry(new Cell(SCREENING_INITIAL, Op.SCREENING_SUCCEEDED), SCORED), // T10
          Map.entry(new Cell(SCREENING_RETRY, Op.SCREENING_SUCCEEDED), SCORED), // T10
          Map.entry(
              new Cell(SCREENING_INITIAL, Op.SCREENING_FAILED_GUARD),
              NEEDS_REVIEW_AFTER_GUARD), // T11
          Map.entry(
              new Cell(SCREENING_RETRY, Op.SCREENING_FAILED_GUARD),
              NEEDS_REVIEW_AFTER_GUARD), // T11
          Map.entry(new Cell(SCREENING_INITIAL, Op.SCREENING_FAILED_LLM), LLM_UNAVAILABLE), // T12
          Map.entry(new Cell(SCREENING_RETRY, Op.SCREENING_FAILED_LLM), LLM_UNAVAILABLE)); // T12

  /** One (state, operation) cell and its expected next state; null = LifecycleViolationException. */
  record Row(ApplicationState from, Op op, ApplicationState expected) {
    @Override
    public String toString() {
      return from + " x " + op + " -> " + (expected == null ? "ERR-INVALID-STATE" : expected);
    }
  }

  static Stream<Row> everyCell() {
    List<Row> rows = new ArrayList<>();
    for (ApplicationState from : STATES) {
      for (Op op : Op.values()) {
        rows.add(new Row(from, op, PERMITTED.get(new Cell(from, op))));
      }
    }
    return rows.stream();
  }

  @ParameterizedTest
  @MethodSource("everyCell")
  void everyCellOfTheTransitionTableYieldsTheListedStateOrAConflict(Row row) {
    ApplicationLifecycle lifecycle = new ApplicationLifecycle(ID, row.from());
    if (row.expected() == null) {
      assertThatThrownBy(() -> row.op().apply.accept(lifecycle))
          .isInstanceOfSatisfying(
              LifecycleViolationException.class,
              e -> {
                assertThat(e.errorCode()).isEqualTo("ERR-INVALID-STATE");
                assertThat(e.getMessage()).isEqualTo("ERR-INVALID-STATE");
                assertThat(e.status()).isEqualTo(row.from().status());
              });
      assertThat(lifecycle.state()).isEqualTo(row.from());
    } else {
      row.op().apply.accept(lifecycle);
      assertThat(lifecycle.state()).isEqualTo(row.expected());
      assertThat(lifecycle.status()).isEqualTo(row.expected().status());
    }
  }

  /** planScreening() and allowedActions() per state (5.8.7 refusal table, 4.16 behaviour matrix). */
  record PlanRow(ApplicationState state, ScreeningPlan plan, Set<ApplicationAction> actions) {
    @Override
    public String toString() {
      return String.valueOf(state);
    }
  }

  static Stream<PlanRow> plans() {
    ScreeningPlan notScreenable = new ScreeningPlan.Refused("ERR-NOT-SCREENABLE");
    ScreeningPlan reupload = new ScreeningPlan.Refused("ERR-REUPLOAD-REQUIRED");
    ScreeningPlan retry = new ScreeningPlan.StartRetryRun(Stage.SKILL_EXTRACTION);
    Set<ApplicationAction> explainOnly = ApplicationAction.setOf(ApplicationAction.EXPLAIN);
    Set<ApplicationAction> screen =
        ApplicationAction.setOf(ApplicationAction.SCREEN, ApplicationAction.EXPLAIN);
    Set<ApplicationAction> review =
        ApplicationAction.setOf(ApplicationAction.REVIEW, ApplicationAction.EXPLAIN);
    Set<ApplicationAction> retryActions =
        ApplicationAction.setOf(ApplicationAction.RETRY, ApplicationAction.EXPLAIN);
    return Stream.of(
        new PlanRow(RECEIVED, notScreenable, explainOnly),
        new PlanRow(ANONYMIZED, new ScreeningPlan.ResumeInitialRun(), screen),
        new PlanRow(ANONYMIZED_AFTER_ATTEMPT, retry, screen),
        new PlanRow(NEEDS_REVIEW, notScreenable, review),
        new PlanRow(NEEDS_REVIEW_AFTER_GUARD, notScreenable, review),
        new PlanRow(SCREENING_INITIAL, notScreenable, ApplicationAction.setOf()),
        new PlanRow(SCREENING_RETRY, notScreenable, ApplicationAction.setOf()),
        new PlanRow(
            SCORED,
            notScreenable,
            ApplicationAction.setOf(
                ApplicationAction.RESCORE, ApplicationAction.EXPLAIN, ApplicationAction.WHAT_IF)),
        new PlanRow(LLM_UNAVAILABLE, retry, retryActions),
        new PlanRow(STAGE_FAILED_RETRYABLE, retry, retryActions),
        new PlanRow(UNPARSEABLE, reupload, explainOnly),
        new PlanRow(REJECTED, notScreenable, explainOnly),
        new PlanRow(STAGE_FAILED_TERMINAL, reupload, explainOnly));
  }

  @ParameterizedTest
  @MethodSource("plans")
  void eachStateAnswersScreenWithItsOwnPlanAndOffersOnlyItsActionsInDeclarationOrder(PlanRow row) {
    ApplicationLifecycle lifecycle = new ApplicationLifecycle(ID, row.state());
    assertThat(lifecycle.planScreening()).isEqualTo(row.plan());
    assertThat(lifecycle.allowedActions()).containsExactlyElementsOf(row.actions());
    for (ApplicationAction action : ApplicationAction.values()) {
      assertThat(lifecycle.allows(action)).isEqualTo(row.actions().contains(action));
      if (!row.actions().contains(action)) {
        assertThatThrownBy(() -> lifecycle.requireAllowed(action))
            .isInstanceOf(LifecycleViolationException.class)
            .hasMessage("ERR-INVALID-STATE");
      }
    }
  }

  @ParameterizedTest
  @MethodSource("plans")
  void screeningJobIsAcceptedExactlyForScreenAndRetryPlans(PlanRow row) {
    ApplicationLifecycle lifecycle = new ApplicationLifecycle(ID, row.state());
    boolean screenOrRetry =
        lifecycle.allows(ApplicationAction.SCREEN) || lifecycle.allows(ApplicationAction.RETRY);
    assertThat(lifecycle.acceptsScreeningJob()).isEqualTo(screenOrRetry);
    assertThat(lifecycle.planScreening().runKind().isPresent()).isEqualTo(screenOrRetry);
  }

  @ParameterizedTest
  @MethodSource("states")
  void restoreRoundTripsEveryStateThroughItsRowProjection(ApplicationState state) {
    ApplicationState restored =
        ApplicationStates.restore(
            state.status(),
            state.failedStage().orElse(null),
            state.reviewReasons(),
            state.screeningAttempted());
    assertThat(restored).isEqualTo(state);
  }

  static Stream<ApplicationState> states() {
    return STATES.stream();
  }

  @Test
  void storedStageOneOrTwoFailureRestoresAsTerminal() {
    for (Stage stage : List.of(Stage.PARSING, Stage.ANONYMIZATION)) {
      assertThat(ApplicationStates.restore(ApplicationStatus.STAGE_FAILED, stage, Set.of(), false))
          .isEqualTo(STAGE_FAILED_TERMINAL);
    }
  }

  @Test
  void llmFailureRowWithoutFailedStageIsCorrupt() {
    assertThatThrownBy(
            () ->
                ApplicationStates.restore(
                    ApplicationStatus.LLM_UNAVAILABLE, null, Set.of(), true))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("ERR-LIFECYCLE-CORRUPT");
  }

  @Test
  void onlyTheContextAssignsTheNextStateAndRescoreNeverEntersScreening() {
    ApplicationLifecycle lifecycle = new ApplicationLifecycle(ID, RECEIVED);
    UnaryOperator<ApplicationLifecycle> importAndScreen =
        c -> {
          c.importFinished(Set.of());
          c.screeningStarted(RunKind.INITIAL);
          c.screeningSucceeded();
          return c;
        };
    assertThat(importAndScreen.apply(lifecycle).state()).isEqualTo(SCORED);
    assertThat(lifecycle.id()).isEqualTo(ID);
    assertThatThrownBy(() -> new ScreeningState(RunKind.RESCORE))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> lifecycle.screeningStarted(RunKind.RESCORE))
        .isInstanceOf(LifecycleViolationException.class);
  }
}
