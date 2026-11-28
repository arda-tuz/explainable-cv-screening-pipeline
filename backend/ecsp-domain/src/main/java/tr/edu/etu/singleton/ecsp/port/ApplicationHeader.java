package tr.edu.etu.singleton.ecsp.port;

import static tr.edu.etu.singleton.ecsp.kernel.Invariants.*;

import java.time.Instant;
import java.util.Set;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationStatus;
import tr.edu.etu.singleton.ecsp.kernel.ExtractionMethod;
import tr.edu.etu.singleton.ecsp.kernel.PostingId;
import tr.edu.etu.singleton.ecsp.kernel.ReviewReason;
import tr.edu.etu.singleton.ecsp.kernel.RunId;
import tr.edu.etu.singleton.ecsp.kernel.Stage;
import tr.edu.etu.singleton.ecsp.lifecycle.ApplicationLifecycle;
import tr.edu.etu.singleton.ecsp.lifecycle.ApplicationStates;

/** Light read model of one application row: no CLOB column is loaded (DEC-DB-13). Lists, ranking, lifecycles, counts. */
public record ApplicationHeader(
    ApplicationId id,
    PostingId postingId,
    ApplicationStatus status,
    Stage failedStage /* nullable */,
    String failureCode /* nullable */,
    Set<ReviewReason> reviewReasons,
    boolean screeningAttempted,
    ExtractionMethod extractionMethod /* nullable */,
    Double ocrConfidence /* nullable */,
    RunId officialRunId /* nullable */,
    Instant createdAt,
    Instant updatedAt) {
  public ApplicationHeader {
    notNull(id, "ApplicationHeader.id");
    notNull(postingId, "ApplicationHeader.postingId");
    notNull(status, "ApplicationHeader.status");
    reviewReasons =
        enumSetCopy(reviewReasons, ReviewReason.class, "ApplicationHeader.reviewReasons");
    if (failureCode != null) matches(failureCode, ERROR_CODE, "ApplicationHeader.failureCode");
    notNull(createdAt, "ApplicationHeader.createdAt");
    notNull(updatedAt, "ApplicationHeader.updatedAt");
  }

  public ApplicationLifecycle lifecycle() {
    return new ApplicationLifecycle(
        id, ApplicationStates.restore(status, failedStage, reviewReasons, screeningAttempted));
  }
}
