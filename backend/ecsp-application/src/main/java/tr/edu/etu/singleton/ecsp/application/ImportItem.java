package tr.edu.etu.singleton.ecsp.application;

import java.util.Objects;
import java.util.Set;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationStatus;
import tr.edu.etu.singleton.ecsp.kernel.ExtractionMethod;
import tr.edu.etu.singleton.ecsp.kernel.Invariants;
import tr.edu.etu.singleton.ecsp.kernel.ReviewReason;
import tr.edu.etu.singleton.ecsp.lifecycle.ApplicationAction;
import tr.edu.etu.singleton.ecsp.lifecycle.ApplicationLifecycle;
import tr.edu.etu.singleton.ecsp.port.DocumentKind;
import tr.edu.etu.singleton.ecsp.profile.AnonymizedCv;

/**
 * Result for one part (FR-01.6). created=false: UC-01 2a, no application exists for this part.
 * documentKind: the type detected by content (PDF, DOCX or ODT, 8.2.3) for every file that passed intake (created items,
 * duplicates, ERR-IMPORT-FAILED); null for every intake rejection (an ERR-UPLOAD-* code of 8.2.5: empty, too large,
 * unsupported type, encrypted, corrupt, too many pages), whose type is not reported.
 * duplicateOf: only with ERR-UPLOAD-DUPLICATE (DEC-APP-15): the application that already holds this file; null when a
 * concurrent upload of the same file won the race (the id is then not known to this request).
 */
public record ImportItem(
    int index,
    boolean created,
    ApplicationId applicationId /* nullable */,
    ApplicationStatus status /* nullable */,
    DocumentKind documentKind /* nullable */,
    ExtractionMethod extractionMethod /* nullable */,
    Double ocrConfidence /* nullable, 0-100 */,
    Set<ReviewReason> reviewReasons,
    Set<ApplicationAction> allowedActions,
    String errorCode /* nullable */,
    ApplicationId duplicateOf /* nullable */) {
  public static final String DUPLICATE = "ERR-UPLOAD-DUPLICATE";

  public ImportItem {
    Invariants.atLeast(index, 0, "ImportItem.index");
    reviewReasons =
        Invariants.enumSetCopy(reviewReasons, ReviewReason.class, "ImportItem.reviewReasons");
    allowedActions =
        Invariants.enumSetCopy(
            allowedActions, ApplicationAction.class, "ImportItem.allowedActions");
    Invariants.check(
        created == (applicationId != null) && created == (status != null),
        "ImportItem",
        "created <=> id and status present");
    Invariants.check(
        created || errorCode != null,
        "ImportItem.errorCode",
        "a rejected part carries its ERR-UPLOAD-* code");
    Invariants.check(
        duplicateOf == null || (!created && DUPLICATE.equals(errorCode)),
        "ImportItem.duplicateOf",
        "only on a part refused as a duplicate");
    Invariants.check(
        !created || documentKind != null,
        "ImportItem.documentKind",
        "a created application has a detected type");
  }

  /** No application created: UC-01 2a (an ERR-UPLOAD-* code of 8.2.5, kind null). */
  public static ImportItem rejected(int index, String errorCode) {
    return rejected(index, null, errorCode);
  }

  /** No application created: an intake code (kind null) or ERR-IMPORT-FAILED after intake (row insert failed, 13.6; kind known). */
  public static ImportItem rejected(int index, DocumentKind kind /* nullable */, String errorCode) {
    return new ImportItem(
        index,
        false,
        null,
        null,
        kind,
        null,
        null,
        Set.of(),
        Set.of(),
        Objects.requireNonNull(errorCode),
        null);
  }

  /** No application created: the same file is already imported for this posting (DEC-APP-15). */
  public static ImportItem duplicate(
      int index, DocumentKind kind, ApplicationId existing /* nullable */) {
    return new ImportItem(
        index,
        false,
        null,
        null,
        Objects.requireNonNull(kind),
        null,
        null,
        Set.of(),
        Set.of(),
        DUPLICATE,
        existing);
  }

  /** An application row exists; errorCode = the failure code when the import failed (5b, stage error), else null. */
  public static ImportItem created(
      int index,
      DocumentKind kind,
      ApplicationLifecycle lifecycle,
      Set<ReviewReason> reasons,
      AnonymizedCv cv /* nullable */,
      String errorCode /* nullable */) {
    return new ImportItem(
        index,
        true,
        lifecycle.id(),
        lifecycle.status(),
        kind,
        cv == null ? null : cv.method(),
        cv == null ? null : cv.ocrConfidence(),
        reasons,
        lifecycle.allowedActions(),
        errorCode,
        null);
  }
}
