package tr.edu.etu.singleton.ecsp.gateway;

import java.util.Objects;
import tr.edu.etu.singleton.ecsp.port.LlmClient;
import tr.edu.etu.singleton.ecsp.port.LlmRequest;
import tr.edu.etu.singleton.ecsp.port.LlmResponse;

/**
 * Pattern: Decorator (Decorator) - PAT-08. Forwards by default; concrete decorators add behaviour. Open for new capabilities (NFR-07).
 *
 * <p>Teaching points (4.12, 10.4): every capability an LLM call needs (PII guard, cache, budget,
 * schema validation, circuit breaker, retry, request log) is a wrapper with the same {@code
 * LlmClient} interface, so the caller cannot tell a wrapped client from the bare transport, and the
 * same chain wraps the offline fake provider, which lets the E2E tests exercise the real
 * capabilities. The order of the wrappers is part of the design (outermost first, 10.4.1): the
 * budget guard sits below the cache, so a cache hit is free and still served when the budget is
 * exhausted. A new capability is one new subclass plus one line in the assembler, with no edit of
 * an existing class (NFR-07); unlike Chain of Responsibility, every link forwards on the normal path
 * and adds a responsibility rather than choosing a handler. This class is {@code public abstract},
 * the concrete decorators are package-private {@code final} and built only by {@code
 * LlmGatewayAssembler} (DEC-PAT-40, NC-05, A27, A28), so no code outside {@code gateway} can build,
 * reorder or skip a link.
 */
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
