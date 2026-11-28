package tr.edu.etu.singleton.ecsp.application;

import java.util.Objects;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationStatus;
import tr.edu.etu.singleton.ecsp.kernel.Invariants;
import tr.edu.etu.singleton.ecsp.kernel.Stage;

/** Why the application is in a failure-like status (NFR-01: the API renders "cause and next step" from errorCode). */
public record FailureView(Stage stage, ApplicationStatus status, String errorCode) {
  public FailureView {
    Objects.requireNonNull(stage);
    Objects.requireNonNull(status);
    Invariants.matches(errorCode, Invariants.ERROR_CODE, "FailureView.errorCode");
  }
}
