package tr.edu.etu.singleton.ecsp.infrastructure.llm;

import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Objects;
import tr.edu.etu.singleton.ecsp.port.LlmBudgetExhaustedException;
import tr.edu.etu.singleton.ecsp.port.LlmClient;
import tr.edu.etu.singleton.ecsp.port.LlmException;
import tr.edu.etu.singleton.ecsp.port.LlmRequest;
import tr.edu.etu.singleton.ecsp.port.LlmResponse;
import tr.edu.etu.singleton.ecsp.port.LlmTransientException;
import tr.edu.etu.singleton.ecsp.port.LlmUnavailableException;
import tr.edu.etu.singleton.ecsp.port.PriceTable;

/**
 * Pattern: Adapter (Adapter) - PAT-07; Decorator (ConcreteComponent) - PAT-08; Abstract Factory (ConcreteProduct A) - PAT-14.
 * Target: LlmClient. Adaptee: Anthropic Messages API over java.net.http.
 */
public final class ClaudeLlmAdapter implements LlmClient {

  private final HttpClient http;
  private final ClaudeSettings settings;
  private final MessagesJson json;
  private final PriceTable prices;

  public ClaudeLlmAdapter(
      HttpClient http, ClaudeSettings settings, MessagesJson json, PriceTable prices) {
    this.http = Objects.requireNonNull(http);
    this.settings = Objects.requireNonNull(settings);
    this.json = Objects.requireNonNull(json);
    this.prices = Objects.requireNonNull(prices);
  }

  @Override
  public LlmResponse complete(LlmRequest request) {
    ApiKey key =
        settings.apiKeyFile().key(); // ERR-LLM-KEY-MISSING before anything is sent (DEC-GW-15)
    HttpRequest httpRequest =
        HttpRequest.newBuilder(settings.messagesUri())
            .timeout(settings.requestTimeout())
            .header("x-api-key", key.headerValue())
            .header("anthropic-version", settings.apiVersion())
            .header("content-type", "application/json")
            .header("accept", "application/json")
            .POST(
                HttpRequest.BodyPublishers.ofString(
                    json.toMessagesBody(request), StandardCharsets.UTF_8))
            .build();
    long started = System.nanoTime();
    HttpResponse<String> response = send(http, httpRequest);
    long latencyMs = (System.nanoTime() - started) / 1_000_000;
    String body = response.body() == null ? "" : response.body();
    if (response.statusCode() != 200) throw failure(response, body, json); // 10.6.5
    String requestId = response.headers().firstValue("request-id").orElse(null);
    return json.fromMessage(request, body, requestId, latencyMs, prices, false); // 10.6.4
  }

  /** One HTTP exchange with the transport-failure mapping of 10.6.5 (shared with ClaudeBatchLlmAdapter). */
  static HttpResponse<String> send(HttpClient http, HttpRequest httpRequest) {
    try {
      return http.send(httpRequest, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    } catch (HttpTimeoutException e) {
      throw new LlmTransientException("ERR-LLM-TIMEOUT", null);
    } catch (IOException e) {
      throw new LlmTransientException("ERR-LLM-IO", null);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new LlmUnavailableException("ERR-LLM-UNAVAILABLE");
    }
  }

  /** The exception for a non-200 status (10.6.5); shared with ClaudeBatchLlmAdapter. */
  static LlmException failure(HttpResponse<String> response, String body, MessagesJson json) {
    Duration retryAfter = retryAfter(response);
    return switch (response.statusCode()) {
      case 408, 409, 500, 502, 503, 504, 529 ->
          new LlmTransientException("ERR-LLM-HTTP-" + response.statusCode(), retryAfter);
      case 429 ->
          json.isSpendLimit(body) || (retryAfter == null && json.isQuota(body))
              ? new LlmBudgetExhaustedException("ERR-LLM-BUDGET-EXHAUSTED")
              : new LlmTransientException("ERR-LLM-HTTP-429", retryAfter);
      case 402 -> new LlmBudgetExhaustedException("ERR-LLM-BUDGET-EXHAUSTED");
      case 400 ->
          json.isUsageLimit(body)
              ? new LlmBudgetExhaustedException("ERR-LLM-BUDGET-EXHAUSTED")
              : new LlmUnavailableException("ERR-LLM-UNAVAILABLE");
      default -> new LlmUnavailableException("ERR-LLM-UNAVAILABLE"); // 401, 403, 404, 413, ...
    };
  }

  /** Whole non-negative seconds; null when absent, negative, fractional or an HTTP-date. */
  static Duration retryAfter(HttpResponse<?> r) {
    return r.headers()
        .firstValue("retry-after")
        .map(
            v -> {
              try {
                long seconds = Long.parseLong(v.trim());
                return seconds < 0 ? null : Duration.ofSeconds(seconds);
              } catch (NumberFormatException e) {
                return null;
              }
            })
        .orElse(null);
  }
}
