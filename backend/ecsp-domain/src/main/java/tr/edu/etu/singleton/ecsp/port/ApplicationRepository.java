package tr.edu.etu.singleton.ecsp.port;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import tr.edu.etu.singleton.ecsp.anonymization.Clearance;
import tr.edu.etu.singleton.ecsp.anonymization.PiiFingerprints;
import tr.edu.etu.singleton.ecsp.anonymization.RedactionSpan;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationStatus;
import tr.edu.etu.singleton.ecsp.kernel.PipelineFailure;
import tr.edu.etu.singleton.ecsp.kernel.PostingId;
import tr.edu.etu.singleton.ecsp.lifecycle.ApplicationLifecycle;
import tr.edu.etu.singleton.ecsp.profile.AnonymizedCv;

/** Pattern: Adapter (Target) - PAT-07 */
public interface ApplicationRepository {

  /**
   * T1 (UC-01 step 3): inserts a RECEIVED row (id = NEXT VALUE FOR application_seq): no CV, no receipt, empty reasons,
   * screening_attempted false, empty clearance, no official run, source_sha256 = sourceSha256 (64 lower-case hex),
   * created_at = updated_at = ecspClock (DEC-DB-15). The posting must exist (FK). The insert is flushed at once:
   * a violation of uq_application_source throws DuplicateDocumentException inside the unit (DEC-DB-16). Returns the new id.
   */
  ApplicationId insertReceived(PostingId postingId, String sourceSha256);

  /** The application of the posting whose source_sha256 equals sourceSha256 (at most one, unique key); empty if none (DEC-APP-15). */
  Optional<ApplicationId> findBySourceHash(PostingId postingId, String sourceSha256);

  /**
   * DEC-APP-15 (b): sets source_sha256 = NULL on every SCORED application of the posting (one bulk statement, no version
   * change); called when a posting edit added a requirement, so the CV can be uploaded again (13.10). Returns the row count.
   */
  int releaseScoredSourceHashes(PostingId postingId);

  /** The full row incl. AnonymizedCv, receipt and clearance; IllegalStateException("ERR-STORE-CORRUPT") if a column cannot be decoded. */
  Optional<ApplicationRecord> find(ApplicationId id);

  /** Light rows of one posting, ascending id; statuses empty = every status (ScreeningService.listApplications, 13). */
  List<ApplicationHeader> headers(PostingId postingId, Set<ApplicationStatus> statuses);

  /**
   * ids empty = every application of the posting; otherwise exactly the listed ids of that posting (an id of another posting
   * or an unknown id is absent from the result), ascending ApplicationId.value (13.2.2, F9/F14). Built from headers (no CLOB read).
   */
  List<ApplicationLifecycle> lifecycles(PostingId postingId, List<ApplicationId> ids);

  /** Every application in the given status, across postings, ascending id (RestartRecovery: SCREENING and RECEIVED, DEC-PAT-45). */
  List<ApplicationId> idsWithStatus(ApplicationStatus status);

  /**
   * T2/T3 side effect: stores the stage-2 result, its receipt and its redaction spans (AnonymizationResult.redactions(),
   * DEC-ANON-25) and the denormalized method, OCR confidence and language.
   */
  void saveAnonymization(
      ApplicationId id, AnonymizedCv cv, PiiFingerprints receipt, List<RedactionSpan> redactions);

  /**
   * T6 side effect (DEC-PAT-32): the re-redacted CV, the extended receipt, the moved and extended redaction spans
   * (9.17.1 step 5) and the reviewer clearance, in one write.
   */
  void saveReview(
      ApplicationId id,
      AnonymizedCv cv,
      PiiFingerprints receipt,
      List<RedactionSpan> redactions,
      Clearance clearance);

  /**
   * Writes the lifecycle projection (5.8.5) and failure_code (DEC-DB-08) of lifecycle.id(); rules W1..W5 of 14.7.2
   * (W5: a failed import releases the duplicate guard source_sha256).
   * cause = the failure that caused this transition (T4, T5, T11, T12, T13), else null.
   */
  void saveLifecycle(ApplicationLifecycle lifecycle, PipelineFailure cause /* nullable */);
}
