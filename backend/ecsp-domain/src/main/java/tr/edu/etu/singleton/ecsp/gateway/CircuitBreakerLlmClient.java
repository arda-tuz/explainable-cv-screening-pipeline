package tr.edu.etu.singleton.ecsp.gateway;

import java.time.Clock;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;
import tr.edu.etu.singleton.ecsp.port.LlmAvailability;
import tr.edu.etu.singleton.ecsp.port.LlmBudgetExhaustedException;
import tr.edu.etu.singleton.ecsp.port.LlmClient;
import tr.edu.etu.singleton.ecsp.port.LlmException;
import tr.edu.etu.singleton.ecsp.port.LlmRequest;
import tr.edu.etu.singleton.ecsp.port.LlmResponse;
import tr.edu.etu.singleton.ecsp.port.LlmUnavailableException;

/**
 * Pattern: Decorator (ConcreteDecorator) - PAT-08; State (Context) - PAT-19. Together: Circuit Breaker - PAT-19
 *
 * <p>Teaching points (4.23): the circuit breaker is the State pattern with immutable records and
 * {@code AtomicReference.updateAndGet}, which gives a lock-free, thread-safe state machine; nobody
 * chooses the breaker state (that would be a Strategy), it transitions itself. Compare the two State
 * placements: PAT-12 rebuilds the application state from a row per request, PAT-19 keeps one
 * in-memory reference for the process lifetime. The decorator position is semantics: above the
 * retry layer the breaker would count single 429s, above schema validation it would see invalid
 * answers, which are a model problem and not provider health; below {@code
 * SchemaValidatingLlmClient} (DEC-PAT-16) it sees only transport outcomes. Neither a budget refusal
 * nor an invalid answer counts as a failure, and the availability signal lags reality by {@code
 * failure-threshold} exhausted calls.
 */
final class CircuitBreakerLlmClient extends LlmClientDecorator implements LlmAvailability {
  private final AtomicReference<BreakerState> state =
      new AtomicReference<>(new BreakerState.Closed(0));
  private final BreakerSettings settings;
  private final Clock clock;

  CircuitBreakerLlmClient(LlmClient inner, BreakerSettings settings, Clock clock) {
    super(inner);
    this.settings = Objects.requireNonNull(settings);
    this.clock = Objects.requireNonNull(clock);
  }

  @Override
  public LlmResponse complete(LlmRequest request) {
    BreakerState now = state.updateAndGet(s -> s.beforeCall(clock.instant()));
    if (now instanceof BreakerState.Open)
      throw new LlmUnavailableException(
          "ERR-LLM-CIRCUIT-OPEN"); // fail fast; status LLM_UNAVAILABLE
    try {
      LlmResponse r = inner.complete(request);
      state.updateAndGet(BreakerState::onSuccess);
      return r;
    } catch (LlmBudgetExhaustedException e) {
      throw e; // not a health signal: unchanged
    } catch (LlmUnavailableException e) { // retries already exhausted below
      state.updateAndGet(s -> s.onFailure(clock.instant(), settings));
      throw e;
    } catch (LlmException e) { // refusal, truncation: provider answered
      state.updateAndGet(BreakerState::onSuccess); // a half-open trial always resolves
      throw e;
    }
  }

  @Override
  public boolean llmAvailable() {
    return !(state.get().beforeCall(clock.instant()) instanceof BreakerState.Open);
  }
}
