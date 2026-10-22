package tr.edu.etu.singleton.ecsp.anonymization.rules;

import java.util.Objects;
import java.util.Set;

/** Pattern: Composite (request) - PAT-15. All per-document data the leaves may read (never stored in a leaf). */
public record AnonymizationInput(String normalizedText, Set<String> nameVariants) {
  public AnonymizationInput {
    Objects.requireNonNull(normalizedText);
    nameVariants = Set.copyOf(nameVariants);
  }

  @Override
  public String toString() {
    return "AnonymizationInput[chars="
        + normalizedText.length()
        + ", variants="
        + nameVariants.size()
        + "]";
  }
}
