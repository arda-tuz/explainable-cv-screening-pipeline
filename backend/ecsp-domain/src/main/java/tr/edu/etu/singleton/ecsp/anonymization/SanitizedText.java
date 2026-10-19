package tr.edu.etu.singleton.ecsp.anonymization;

import java.util.Objects;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;

/** Pattern: Sanitized Channel (ClearedValue) - PAT-21. Only PrivacyGate can mint one. Not Serializable. */
public final class SanitizedText {
  private final String value;
  private final PrivacyScope scope;

  SanitizedText(String value, PrivacyScope scope) {
    this.value = Objects.requireNonNull(value);
    this.scope = Objects.requireNonNull(scope);
  }

  public ApplicationId owner() {
    return scope.owner();
  }

  public String value() {
    return value;
  }

  PrivacyScope scope() {
    return scope;
  }

  @Override
  public boolean equals(Object o) {
    return o instanceof SanitizedText t && value.equals(t.value) && scope.equals(t.scope);
  }

  @Override
  public int hashCode() {
    return Objects.hash(value, scope);
  }

  @Override
  public String toString() {
    return "SanitizedText[" + scope.owner().value() + ", " + value.length() + " chars]";
  }
}
