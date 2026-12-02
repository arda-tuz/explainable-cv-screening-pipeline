package tr.edu.etu.singleton.ecsp.application.job;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import tr.edu.etu.singleton.ecsp.history.ScreeningRun;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationStatus;
import tr.edu.etu.singleton.ecsp.kernel.Stage;
import tr.edu.etu.singleton.ecsp.lifecycle.ApplicationAction;
import tr.edu.etu.singleton.ecsp.lifecycle.ApplicationLifecycle;
import tr.edu.etu.singleton.ecsp.port.ConcurrentUpdateException;
import tr.edu.etu.singleton.ecsp.testkit.JobFakes;

/** Demonstrates PAT-11 Command (Receiver); Unit of Work. */
class ApplicationScreenerTest {

  private static final ApplicationId APP = new ApplicationId(42);

  private final JobFakes.Applications applications = new JobFakes.Applications();
  private final JobFakes.Histories histories = new JobFakes.Histories();
  private final JobFakes.Profiles profiles = new JobFakes.Profiles();
  private final JobFakes.Tx tx = new JobFakes.Tx();
  private final List<Boolean> unitOpenDuringPipeline = new ArrayList<>();
  private final ApplicationScreener screener =
      new ApplicationScreener(
          new JobFakes.Postings(),
          applications,
          histories,
          profiles,
          tx,
          JobFakes.pipeline(id -> unitOpenDuringPipeline.add(tx.inUnit())),
          JobFakes.FINGERPRINTER,
          JobFakes.CLOCK,
          List.of());

  @Test
  void unitBFailureRunsTheCompensatingUnitC() {
    applications.put(JobFakes.record(APP, ApplicationStatus.ANONYMIZED, null));
    histories.official(
        JobFakes.importedRun(APP, ApplicationStatus.ANONYMIZED), JobFakes.importTrail(APP));
    histories.failSave = new ConcurrentUpdateException(); // unit B: the trail write fails

    ItemOutcome o = screener.screen(APP, e -> {});

    assertThat(o)
        .isEqualTo(
            new ItemOutcome(
                APP,
                ItemOutcome.Kind.FAILED,
                ApplicationStatus.STAGE_FAILED,
                "ERR-CONCURRENT-UPDATE"));
    assertThat(unitOpenDuringPipeline).containsExactly(false); // the pipeline ran outside any unit
    assertThat(tx.writeUnits).isEqualTo(3); // unit A, unit B (rolled back), unit C
    assertThat(applications.savedStatuses) // A commits SCREENING, C makes it retryable
        .containsExactly(ApplicationStatus.SCREENING, ApplicationStatus.STAGE_FAILED);
    ApplicationLifecycle after = applications.lifecycleOf(APP);
    assertThat(after.acceptsScreeningJob()).isTrue();
    assertThat(after.allowedActions()).contains(ApplicationAction.RETRY);
    ScreeningRun last = histories.savedRuns.get(histories.savedRuns.size() - 1);
    assertThat(last.running()).isFalse();
    assertThat(last.outcome()).isEqualTo(ApplicationStatus.STAGE_FAILED);
    assertThat(histories.savedTrails).isEmpty(); // the attempt's trail is not persisted
    assertThat(profiles.saved).isEmpty(); // no partial score (FR-02.8)
  }

  @Test
  void throwingInheritInUnitAWritesNothingAndReportsTheExceptionCode() {
    applications.put(
        JobFakes.record(APP, ApplicationStatus.LLM_UNAVAILABLE, Stage.SKILL_EXTRACTION));
    histories.official(
        JobFakes.importedRun(APP, ApplicationStatus.LLM_UNAVAILABLE),
        JobFakes.damagedImportTrail(APP)); // Runs.retry -> inherit throws

    ItemOutcome o = screener.screen(APP, e -> {});

    assertThat(o)
        .isEqualTo(
            new ItemOutcome(
                APP,
                ItemOutcome.Kind.FAILED,
                ApplicationStatus.LLM_UNAVAILABLE,
                "ERR-TRAIL-NOT-CONTINUABLE"));
    assertThat(histories.writes()).isZero();
    assertThat(applications.savedStatuses).isEmpty();
    assertThat(unitOpenDuringPipeline).isEmpty(); // the pipeline never started
  }

  @Test
  void refusedPlanAtExecutionTimeIsSkippedWithoutWriting() {
    applications.put(JobFakes.record(APP, ApplicationStatus.SCORED, null)); // scored meanwhile

    ItemOutcome o = screener.screen(APP, e -> {});

    assertThat(o)
        .isEqualTo(
            new ItemOutcome(
                APP, ItemOutcome.Kind.SKIPPED, ApplicationStatus.SCORED, "ERR-NOT-SCREENABLE"));
    assertThat(histories.writes()).isZero();
    assertThat(applications.savedStatuses).isEmpty();
    assertThat(unitOpenDuringPipeline).isEmpty();
  }

  @Test
  void persistFailureNamesTheThrowSiteBelowTheInvariantHelpers() { // issue #209, CR #211
    IllegalArgumentException invariant =
        new IllegalArgumentException(
            "ERR-INVARIANT ScreeningRun.finishedAt: must not be before startedAt");
    invariant.setStackTrace(
        new StackTraceElement[] {
          new StackTraceElement(
              "tr.edu.etu.singleton.ecsp.kernel.Invariants", "violation", "Invariants.java", 127),
          new StackTraceElement(
              "tr.edu.etu.singleton.ecsp.kernel.Invariants", "check", "Invariants.java", 123),
          new StackTraceElement(
              "tr.edu.etu.singleton.ecsp.history.ScreeningRun", "<init>", "ScreeningRun.java", 55),
          new StackTraceElement("java.lang.Thread", "run", "Thread.java", 1583)
        });
    RuntimeException foreign = new RuntimeException();
    foreign.setStackTrace(
        new StackTraceElement[] {new StackTraceElement("org.h2.Driver", "x", "Driver.java", 1)});

    assertThat(ApplicationScreener.throwSite(invariant)).isEqualTo("ScreeningRun.<init>:55");
    assertThat(ApplicationScreener.throwSite(foreign)).isEqualTo("unknown");
  }
}
