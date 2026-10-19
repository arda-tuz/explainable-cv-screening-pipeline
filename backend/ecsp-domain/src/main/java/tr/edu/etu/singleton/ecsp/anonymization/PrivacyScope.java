package tr.edu.etu.singleton.ecsp.anonymization;

import java.util.Objects;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;

/** Pattern: Sanitized Channel (scope of one application) - PAT-21 */
public record PrivacyScope(ApplicationId owner, PiiFingerprints receipt, Clearance clearance) {
  public PrivacyScope {
    Objects.requireNonNull(owner);
    Objects.requireNonNull(receipt);
    Objects.requireNonNull(clearance);
  }
}
