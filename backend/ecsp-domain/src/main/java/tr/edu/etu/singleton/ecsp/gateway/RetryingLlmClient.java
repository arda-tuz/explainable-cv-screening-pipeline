package tr.edu.etu.singleton.ecsp.gateway;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.random.RandomGenerator;
import tr.edu.etu.singleton.ecsp.kernel.LlmCallMetadata;
import tr.edu.etu.singleton.ecsp.port.LlmClient;
import tr.edu.etu.singleton.ecsp.port.LlmException;
import tr.edu.etu.singleton.ecsp.port.LlmRequest;
import tr.edu.etu.singleton.ecsp.port.LlmResponse;
import tr.edu.etu.singleton.ecsp.port.LlmTransientException;
import tr.edu.etu.singleton.ecsp.port.LlmUnavailableException;
import tr.edu.etu.singleton.ecsp.port.Sleeper;

/** Pattern: Decorator (ConcreteDecorator) - PAT-08. Transient failures only; parameterized by RetrySettings (not a Strategy, DEC-PAT-41). */
final class RetryingLlmClient extends LlmClientDecorator {
  private static final System.Logger LOG = System.getLogger(RetryingLlmClient.class.getName());
  private final RetrySettings settings;
  private final Sleeper sleeper; // J-6
  private final RandomGenerator random; // J-6, shared java.util.Random (DEC-ARC-09)

  RetryingLlmClient(
      LlmClient inner, RetrySettings settings, Sleeper sleeper, RandomGenerator random) {
    super(inner);
    this.settings = Objects.requireNonNull(settings);
    this.sleeper = Objects.requireNonNull(sleeper);
    this.random = Objects.requireNonNull(random);
  }

  @Override
  public LlmResponse complete(LlmRequest request) {
    List<LlmCallMetadata> paid =
        new ArrayList<>(); // metadata carried by transient failures (normally none)
    long waitedMs = 0;
    for (int attempt = 1; ; attempt++) {
      LlmTransientException failure;
      try {
        LlmResponse response = inner.complete(request);
        return attempt == 1
            ? response
            : response.withAttempts(
                attempt, response.metadata().latencyMs() + waitedMs); // DEC-GW-05
      } catch (LlmTransientException e) {
        failure = e;
      } catch (LlmException e) { // non-transient: no retry
        throw paid.isEmpty() ? e : e.withPriorAttempts(paid);
      }
      paid.addAll(failure.attempts());
      if (attempt >= settings.maxAttempts())
        throw new LlmUnavailableException("ERR-LLM-UNAVAILABLE", paid); // exhausted
      Optional<Duration> wait = waitAfter(attempt, failure.retryAfter().orElse(null));
      if (wait.isEmpty())
        throw new LlmUnavailableException(
            "ERR-LLM-UNAVAILABLE", paid); // hint above maxRetryAfter (DEC-PAT-27)
      LOG.log(
          System.Logger.Level.DEBUG,
          "event=llm.retry requestId="
              + request.requestId()
              + " attempt="
              + attempt
              + " code="
              + failure.errorCode()
              + " waitMs="
              + wait.get().toMillis());
      pause(wait.get(), paid);
      waitedMs += wait.get().toMillis();
    }
  }

  /** Empty = give up. A hint is waited exactly (no jitter, 0 = immediately); otherwise exponential back-off with jitter. */
  private Optional<Duration> waitAfter(int attempt, Duration hint /* nullable */) {
    if (hint != null)
      return hint.compareTo(settings.maxRetryAfter()) > 0 ? Optional.empty() : Optional.of(hint);
    long base =
        Math.min(
            settings.maxBackoff().toMillis(),
            settings.initialBackoff().toMillis() << (attempt - 1));
    double factor = 1.0 + settings.jitter() * (2.0 * random.nextDouble() - 1.0);
    return Optional.of(Duration.ofMillis(Math.round(base * factor)));
  }

  private void pause(Duration wait, List<LlmCallMetadata> paid) {
    try {
      sleeper.sleep(wait);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt(); // shutdown: the job item ends LLM_UNAVAILABLE
      throw new LlmUnavailableException("ERR-LLM-UNAVAILABLE", paid);
    }
  }
}
