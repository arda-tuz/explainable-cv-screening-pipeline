package tr.edu.etu.singleton.ecsp.anonymization.rules;

import java.util.List;

/** Pattern: Composite (Component) - PAT-15. Detect only, never rewrite (offsets stay valid). Implementations are stateless. */
public interface AnonymizationRule {
  String id();

  List<Span> detect(AnonymizationInput input);
}
