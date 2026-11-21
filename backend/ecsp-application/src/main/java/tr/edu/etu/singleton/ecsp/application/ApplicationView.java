package tr.edu.etu.singleton.ecsp.application;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import tr.edu.etu.singleton.ecsp.anonymization.PiiFinding;
import tr.edu.etu.singleton.ecsp.anonymization.RedactionSpan;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationStatus;
import tr.edu.etu.singleton.ecsp.kernel.ExtractionMethod;
import tr.edu.etu.singleton.ecsp.kernel.Invariants;
import tr.edu.etu.singleton.ecsp.kernel.PostingId;
import tr.edu.etu.singleton.ecsp.kernel.ReviewReason;
import tr.edu.etu.singleton.ecsp.kernel.TokenType;
import tr.edu.etu.singleton.ecsp.lifecycle.ApplicationAction;

/**
 * GET /api/applications/{applicationId} and the answer of the review endpoint. Only anonymized text, never raw text (FR-01.5).
 * reviewDetails: the detail codes behind reviewReasons, read from the official trail while the lifecycle allows(REVIEW)
 * (DEC-APP-09): OCR_CONFIDENCE_BELOW_THRESHOLD, OCR_PAGE_TOO_FEW_WORDS, NAME_NOT_FOUND, NAME_LOW_CONFIDENCE, ANONYMIZER_ERROR,
 * DETECTOR_UNAVAILABLE, DETECTOR_DISAGREEMENT, OCR_ORIGIN, RESIDUAL_PII_AFTER_PASS, KNOWN_VALUE_SURVIVED, ERR-PII-BLOCKED,
 * ERR-PII-PROVENANCE (vocabulary of 6.5); empty in every other state.
 * piiFindings: residual findings of the gate over the stored text, each with its detectors (PiiFinding.detectors, 9.15.5);
 * redactions: the stored RedactionSpan list with detector provenance (DEC-ANON-25, 9.22.9). Both are [] unless the
 * lifecycle allows(REVIEW).
 */
public record ApplicationView(
    ApplicationId id,
    PostingId postingId,
    String postingTitle,
    ApplicationStatus status,
    Set<ReviewReason> reviewReasons,
    List<String> reviewDetails,
    Set<ApplicationAction> allowedActions,
    ExtractionMethod extractionMethod /* nullable */,
    Double ocrConfidence /* nullable */,
    String anonymizedText /* nullable */,
    List<PiiFinding> piiFindings,
    List<RedactionSpan> redactions,
    Map<TokenType, Integer> replacementCounts,
    int imagesRemoved,
    FailureView failure /* nullable */,
    Instant createdAt,
    Instant updatedAt) {
  public ApplicationView {
    reviewReasons =
        Invariants.enumSetCopy(reviewReasons, ReviewReason.class, "ApplicationView.reviewReasons");
    reviewDetails = List.copyOf(reviewDetails);
    allowedActions =
        Invariants.enumSetCopy(
            allowedActions, ApplicationAction.class, "ApplicationView.allowedActions");
    piiFindings = List.copyOf(piiFindings);
    redactions = List.copyOf(redactions);
    replacementCounts =
        Invariants.enumMapCopy(
            replacementCounts, TokenType.class, "ApplicationView.replacementCounts");
  }

  @Override
  public String toString() {
    return "ApplicationView[" + id.displayId() + ", " + status + "]";
  } // J-12
}
