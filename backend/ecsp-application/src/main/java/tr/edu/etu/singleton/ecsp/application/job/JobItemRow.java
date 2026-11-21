package tr.edu.etu.singleton.ecsp.application.job;

import java.util.Objects;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;
import tr.edu.etu.singleton.ecsp.kernel.JobType;

/** Pattern: Command (persisted form) - PAT-11. Persisted form of one queued item (screening_job_item row). Pure data. */
public record JobItemRow(JobType type, ApplicationId applicationId) {
  public JobItemRow {
    Objects.requireNonNull(type);
    Objects.requireNonNull(applicationId);
  }
}
