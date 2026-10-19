package tr.edu.etu.singleton.ecsp.kernel;

public enum JobStatus {
  QUEUED,
  RUNNING,
  COMPLETED,
  COMPLETED_WITH_FAILURES,
  FAILED;

  public boolean finished() {
    return this == COMPLETED || this == COMPLETED_WITH_FAILURES || this == FAILED;
  }
}
