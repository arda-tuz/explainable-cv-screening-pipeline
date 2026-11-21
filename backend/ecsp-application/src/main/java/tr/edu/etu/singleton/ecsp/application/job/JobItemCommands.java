package tr.edu.etu.singleton.ecsp.application.job;

import java.util.Objects;
import tr.edu.etu.singleton.ecsp.pipeline.PipelineListener;

/** Creates ConcreteCommands and binds their Receiver (the GoF Client's creation half). Not a counted pattern role. */
public final class JobItemCommands {
  private final ApplicationScreener receiver;

  public JobItemCommands(ApplicationScreener receiver) {
    this.receiver = Objects.requireNonNull(receiver);
  }

  public JobItemCommand create(JobItemRow row, PipelineListener progress) {
    return switch (row.type()) { // the only switch over job types
      case SCREENING -> new ScreenApplicationCommand(row.applicationId(), receiver, progress);
      case RESCORING -> new RescoreApplicationCommand(row.applicationId(), receiver, progress);
    };
  }
}
