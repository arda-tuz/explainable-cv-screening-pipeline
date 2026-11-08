package tr.edu.etu.singleton.ecsp.gateway;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import tr.edu.etu.singleton.ecsp.port.LlmClient;
import tr.edu.etu.singleton.ecsp.port.LlmException;
import tr.edu.etu.singleton.ecsp.port.LlmRequest;
import tr.edu.etu.singleton.ecsp.port.LlmRequestLog;
import tr.edu.etu.singleton.ecsp.port.LlmResponse;

/** Pattern: Decorator (ConcreteDecorator) - PAT-08. One llm_request_log row per physical attempt (AT-03); the spend source (DEC-GW-04). */
final class RequestLoggingLlmClient extends LlmClientDecorator {
  private final LlmRequestLog log;
  private final Clock clock;

  RequestLoggingLlmClient(LlmClient inner, LlmRequestLog log, Clock clock) {
    super(inner);
    this.log = Objects.requireNonNull(log);
    this.clock = Objects.requireNonNull(clock);
  }

  @Override
  public LlmResponse complete(LlmRequest request) {
    Instant started = clock.instant();
    LlmResponse response;
    try {
      response = inner.complete(request);
    } catch (LlmException e) {
      long elapsedMs = Math.max(0, Duration.between(started, clock.instant()).toMillis());
      log.append(
          LlmRequestLog.Entry.failed(request, started, elapsedMs, e.errorCode(), e.attempts()));
      throw e; // rethrown unchanged
    }
    log.append(LlmRequestLog.Entry.succeeded(request, started, response.metadata()));
    return response;
  }
}
