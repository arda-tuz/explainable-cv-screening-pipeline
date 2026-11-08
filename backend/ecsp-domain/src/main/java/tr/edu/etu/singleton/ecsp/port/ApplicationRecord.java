package tr.edu.etu.singleton.ecsp.port;

import static tr.edu.etu.singleton.ecsp.kernel.Invariants.*;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import tr.edu.etu.singleton.ecsp.anonymization.Clearance;
import tr.edu.etu.singleton.ecsp.anonymization.PiiFingerprints;
import tr.edu.etu.singleton.ecsp.anonymization.PrivacyScope;
import tr.edu.etu.singleton.ecsp.anonymization.RedactionSpan;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationStatus;
import tr.edu.etu.singleton.ecsp.kernel.PostingId;
import tr.edu.etu.singleton.ecsp.kernel.ReviewReason;
import tr.edu.etu.singleton.ecsp.kernel.RunId;
import tr.edu.etu.singleton.ecsp.kernel.Stage;
import tr.edu.etu.singleton.ecsp.lifecycle.ApplicationLifecycle;
import tr.edu.etu.singleton.ecsp.lifecycle.ApplicationStates;
import tr.edu.etu.singleton.ecsp.profile.AnonymizedCv;

/**
 * Read model of one application row. Components 1-7 are those of 7.8 in the same order; 8-14 are appended (R-DM-8).
 * Loaded only by ApplicationRepository.find (the one query that reads the CLOB columns, DEC-DB-13).
 * redactions: the RedactionSpan list stored with the CV (application.redactions_json, DEC-ANON-25); [] while no CV exists.
 */
public record ApplicationRecord(
    ApplicationId id,
    PostingId postingId,
    ApplicationStatus status,
    Stage failedStage /* nullable */,
    Set<ReviewReason> reviewReasons,
    boolean screeningAttempted,
    AnonymizedCv anonymizedCv /* nullable */,
    PiiFingerprints receipt /* nullable: present iff anonymizedCv is */,
    Clearance clearance,
    String failureCode /* nullable */,
    RunId officialRunId /* nullable */,
    Instant createdAt,
    Instant updatedAt,
    List<RedactionSpan> redactions) {
  public ApplicationRecord {
    notNull(id, "ApplicationRecord.id");
    notNull(postingId, "ApplicationRecord.postingId");
    notNull(status, "ApplicationRecord.status");
    reviewReasons =
        enumSetCopy(reviewReasons, ReviewReason.class, "ApplicationRecord.reviewReasons");
    check(
        (anonymizedCv == null) == (receipt == null),
        "ApplicationRecord.receipt",
        "present iff anonymizedCv is present");
    notNull(clearance, "ApplicationRecord.clearance");
    if (failureCode != null) matches(failureCode, ERROR_CODE, "ApplicationRecord.failureCode");
    notNull(createdAt, "ApplicationRecord.createdAt");
    notNull(updatedAt, "ApplicationRecord.updatedAt");
    // No cap: Invariants has no unbounded listCopy and a review may extend the stored list.
    redactions = listCopy(redactions, Integer.MAX_VALUE, "ApplicationRecord.redactions");
    check(
        anonymizedCv != null || redactions.isEmpty(),
        "ApplicationRecord.redactions",
        "no redaction spans without a stored CV");
  }

  /** A fresh State Context rebuilt from the projection (5.8.4/5.8.5). */
  public ApplicationLifecycle lifecycle() {
    return new ApplicationLifecycle(
        id, ApplicationStates.restore(status, failedStage, reviewReasons, screeningAttempted));
  }

  /** The PAT-21 scope of this application (owner + receipt + clearance); only after stage 2 issued the receipt. */
  public PrivacyScope privacyScope() {
    check(
        receipt != null, "ApplicationRecord.receipt", "no receipt before ANONYMIZATION completed");
    return new PrivacyScope(id, receipt, clearance);
  }

  /** The light view of the same row. */
  public ApplicationHeader header() {
    return new ApplicationHeader(
        id,
        postingId,
        status,
        failedStage,
        failureCode,
        reviewReasons,
        screeningAttempted,
        anonymizedCv == null ? null : anonymizedCv.method(),
        anonymizedCv == null ? null : anonymizedCv.ocrConfidence(),
        officialRunId,
        createdAt,
        updatedAt);
  }

  @Override
  public String toString() {
    return "ApplicationRecord[" + id.displayId() + ", " + status + "]";
  }
}
