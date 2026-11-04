package tr.edu.etu.singleton.ecsp.gateway;

import java.util.Objects;
import tr.edu.etu.singleton.ecsp.port.LlmClient;
import tr.edu.etu.singleton.ecsp.port.LlmRequest;
import tr.edu.etu.singleton.ecsp.port.LlmResponse;

/** Pattern: Decorator (Decorator) - PAT-08. Forwards by default; concrete decorators add behaviour. Open for new capabilities (NFR-07). */
public abstract class LlmClientDecorator implements LlmClient {
  protected final LlmClient inner;

  protected LlmClientDecorator(LlmClient inner) {
    this.inner = Objects.requireNonNull(inner);
  }

  @Override
  public LlmResponse complete(LlmRequest request) {
    return inner.complete(request);
  }
}
