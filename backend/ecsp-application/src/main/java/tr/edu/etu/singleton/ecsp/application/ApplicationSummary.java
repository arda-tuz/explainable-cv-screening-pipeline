package tr.edu.etu.singleton.ecsp.application;

import java.time.Instant;
import java.util.Set;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationStatus;
import tr.edu.etu.singleton.ecsp.kernel.ExtractionMethod;
import tr.edu.etu.singleton.ecsp.kernel.Invariants;
import tr.edu.etu.singleton.ecsp.kernel.PostingId;
import tr.edu.etu.singleton.ecsp.kernel.ReviewReason;
import tr.edu.etu.singleton.ecsp.lifecycle.ApplicationAction;
import tr.edu.etu.singleton.ecsp.port.ApplicationHeader;

/** One row of GET /api/postings/{postingId}/applications. */
public record ApplicationSummary(
    ApplicationId id,
    PostingId postingId,
    ApplicationStatus status,
    Set<ReviewReason> reviewReasons,
    ExtractionMethod extractionMethod /* nullable */,
    Double ocrConfidence /* nullable */,
    Set<ApplicationAction> allowedActions,
    Instant createdAt) {
  public ApplicationSummary {
    reviewReasons =
        Invariants.enumSetCopy(
            reviewReasons, ReviewReason.class, "ApplicationSummary.reviewReasons");
    allowedActions =
        Invariants.enumSetCopy(
            allowedActions, ApplicationAction.class, "ApplicationSummary.allowedActions");
  }

  /** From the light row (no CLOB read, DEC-DB-13). */
  static ApplicationSummary of(ApplicationHeader h) {
    return new ApplicationSummary(
        h.id(),
        h.postingId(),
        h.status(),
        h.reviewReasons(),
        h.extractionMethod(),
        h.ocrConfidence(),
        h.lifecycle().allowedActions(),
        h.createdAt());
  }
}
