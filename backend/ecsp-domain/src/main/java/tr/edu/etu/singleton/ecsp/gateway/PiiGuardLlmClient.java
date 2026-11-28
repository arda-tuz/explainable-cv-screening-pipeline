package tr.edu.etu.singleton.ecsp.gateway;

import java.util.List;
import java.util.Objects;
import tr.edu.etu.singleton.ecsp.anonymization.PiiFinding;
import tr.edu.etu.singleton.ecsp.anonymization.PrivacyGate;
import tr.edu.etu.singleton.ecsp.port.LlmClient;
import tr.edu.etu.singleton.ecsp.port.LlmRequest;
import tr.edu.etu.singleton.ecsp.port.LlmResponse;
import tr.edu.etu.singleton.ecsp.port.PiiLeakBlockedException;
import tr.edu.etu.singleton.ecsp.port.PromptVariable;

/** Pattern: Decorator (ConcreteDecorator) - PAT-08; Sanitized Channel (BoundaryGuard) - PAT-21. Outermost, mandatory, package-private. */
final class PiiGuardLlmClient extends LlmClientDecorator {
  private final PrivacyGate gate;

  PiiGuardLlmClient(LlmClient inner, PrivacyGate gate) {
    super(inner);
    this.gate = Objects.requireNonNull(gate);
  }

  @Override
  public LlmResponse complete(LlmRequest request) {
    for (PromptVariable.Candidate v : request.prompt().candidateVariables()) {
      if (!v.value().owner().equals(request.applicationId()))
        throw new PiiLeakBlockedException("ERR-PII-PROVENANCE", v.name(), List.of());
      List<PiiFinding> open = gate.scan(v.value()); // the one egress scan (DEC-PAT-46)
      if (!open.isEmpty()) // rule ids only, never matched text
      throw new PiiLeakBlockedException(
            "ERR-PII-BLOCKED",
            v.name(),
            open.stream().map(PiiFinding::ruleId).distinct().sorted().toList());
    }
    return inner.complete(request);
  }
}
