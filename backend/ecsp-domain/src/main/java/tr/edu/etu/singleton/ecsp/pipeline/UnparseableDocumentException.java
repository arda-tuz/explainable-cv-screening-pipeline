package tr.edu.etu.singleton.ecsp.pipeline;

import tr.edu.etu.singleton.ecsp.kernel.ApplicationStatus;

/** UC-01 5b: no usable text (ERR-NO-TEXT, ERR-OCR-UNAVAILABLE). Status REJECTED_UNPARSEABLE (terminal, re-upload). */
public final class UnparseableDocumentException extends PipelineException {
  public UnparseableDocumentException(String errorCode) {
    super(ApplicationStatus.REJECTED_UNPARSEABLE, errorCode);
  }
}
