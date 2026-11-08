package tr.edu.etu.singleton.ecsp.gateway;

import java.util.List;
import java.util.Objects;
import tr.edu.etu.singleton.ecsp.port.LlmClient;
import tr.edu.etu.singleton.ecsp.port.LlmRequest;
import tr.edu.etu.singleton.ecsp.port.LlmResponse;
import tr.edu.etu.singleton.ecsp.port.LlmSchemaViolationException;
import tr.edu.etu.singleton.ecsp.port.ResponseSchemaValidator;
import tr.edu.etu.singleton.ecsp.spec.Violation;

/** Pattern: Decorator (ConcreteDecorator) - PAT-08; Verified Oracle (Structural checker) - PAT-20. Mandatory, package-private. */
final class SchemaValidatingLlmClient extends LlmClientDecorator {
  private final ResponseSchemaValidator validator;

  SchemaValidatingLlmClient(LlmClient inner, ResponseSchemaValidator validator) {
    super(inner);
    this.validator = Objects.requireNonNull(validator);
  }

  @Override
  public LlmResponse complete(LlmRequest request) {
    LlmResponse response = inner.complete(request);
    List<Violation> violations = validator.validate(request.schemaId(), response.json());
    if (!violations.isEmpty())
      throw new LlmSchemaViolationException(
          violations, List.of(response.metadata())); // the paid attempt travels with it
    return response;
  }
}
