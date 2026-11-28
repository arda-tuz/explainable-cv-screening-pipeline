package tr.edu.etu.singleton.ecsp.application;

import java.util.List;
import java.util.Objects;

/** POST /api/applications/{applicationId}/review body (DEC-PAT-32, DEC-APP-08). */
public record ReviewDecision(
    Kind kind, List<String> extraTermsToRedact, List<String> acknowledgedFindingKeys) {
  public enum Kind {
    CONFIRM,
    REJECT
  }

  public ReviewDecision {
    Objects.requireNonNull(kind);
    // an absent JSON list is an empty list; null elements are rejected by the request validation of
    // section 15 first
    extraTermsToRedact = extraTermsToRedact == null ? List.of() : List.copyOf(extraTermsToRedact);
    acknowledgedFindingKeys =
        acknowledgedFindingKeys == null ? List.of() : List.copyOf(acknowledgedFindingKeys);
  }

  /** J-12: the extra terms are names typed by the reviewer (PII). */
  @Override
  public String toString() {
    return "ReviewDecision["
        + kind
        + ", terms="
        + extraTermsToRedact.size()
        + ", keys="
        + acknowledgedFindingKeys.size()
        + "]";
  }
}
