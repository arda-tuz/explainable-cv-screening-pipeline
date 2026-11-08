package tr.edu.etu.singleton.ecsp.pipeline;

import tr.edu.etu.singleton.ecsp.kernel.ApplicationStatus;
import tr.edu.etu.singleton.ecsp.kernel.Invariants;

/**
 * Failures a filter raises on purpose; mapped by AbstractPipelineFilter.classify (6.2). Message = error code only (J-9, J-14).
 * Sealed: the three subclasses are the whole vocabulary; a new kind is added to permits and to the mapping table 6.6.3.
 */
public abstract sealed class PipelineException extends RuntimeException
    permits InputValidationException, UnparseableDocumentException, ReviewRequiredException {

  private final ApplicationStatus status;
  private final String errorCode;

  PipelineException(
      ApplicationStatus status,
      String errorCode) { // package-private: only the permitted subclasses
    super(Invariants.matches(errorCode, Invariants.ERROR_CODE, "PipelineException.errorCode"));
    this.status = Invariants.notNull(status, "PipelineException.status");
    Invariants.check(
        status.isStageFailure(), "PipelineException.status", "must be a stage failure status");
    this.errorCode = errorCode;
  }

  public final ApplicationStatus status() {
    return status;
  }

  public final String errorCode() {
    return errorCode;
  }
}
