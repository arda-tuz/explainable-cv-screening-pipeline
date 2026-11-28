package tr.edu.etu.singleton.ecsp.application.job;

import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;
import tr.edu.etu.singleton.ecsp.kernel.JobType;

/** Pattern: Command (Command) - PAT-11. The Invoker calls execute() and nothing else. */
public sealed interface JobItemCommand permits ScreenApplicationCommand, RescoreApplicationCommand {
  ApplicationId applicationId();

  JobType type();

  ItemOutcome execute();
}
