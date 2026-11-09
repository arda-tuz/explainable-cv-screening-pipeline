package tr.edu.etu.singleton.ecsp.application.job;

import java.util.Objects;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;
import tr.edu.etu.singleton.ecsp.kernel.JobType;
import tr.edu.etu.singleton.ecsp.pipeline.PipelineListener;

/** Pattern: Command (ConcreteCommand) - PAT-11. Receiver and progress listener bound at creation. */
public final class ScreenApplicationCommand implements JobItemCommand {
  private final ApplicationId applicationId;
  private final ApplicationScreener receiver;
  private final PipelineListener progress;

  ScreenApplicationCommand(
      ApplicationId applicationId, ApplicationScreener receiver, PipelineListener progress) {
    this.applicationId = Objects.requireNonNull(applicationId);
    this.receiver = Objects.requireNonNull(receiver);
    this.progress = Objects.requireNonNull(progress);
  }

  @Override
  public ApplicationId applicationId() {
    return applicationId;
  }

  @Override
  public JobType type() {
    return JobType.SCREENING;
  }

  @Override
  public ItemOutcome execute() {
    return receiver.screen(applicationId, progress);
  }
}
