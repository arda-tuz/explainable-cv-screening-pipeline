package tr.edu.etu.singleton.ecsp.explanation;

import tr.edu.etu.singleton.ecsp.kernel.Invariants;
import tr.edu.etu.singleton.ecsp.kernel.Stage;

/** UC-04 3a gap marker; the API renders the message from errorCode (DEC-PAT-36). */
public record ExplanationGap(Stage stage, GapSubject subject, String errorCode) {
  public ExplanationGap {
    Invariants.notNull(stage, "ExplanationGap.stage");
    Invariants.notNull(subject, "ExplanationGap.subject");
    Invariants.matches(errorCode, Invariants.ERROR_CODE, "ExplanationGap.errorCode");
  }
}
