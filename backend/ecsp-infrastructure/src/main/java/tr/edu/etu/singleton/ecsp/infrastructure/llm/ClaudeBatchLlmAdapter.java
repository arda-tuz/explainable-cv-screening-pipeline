package tr.edu.etu.singleton.ecsp.infrastructure.llm;

import java.net.URI;
import java.net.URISyntaxException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import tr.edu.etu.singleton.ecsp.port.LlmClient;
import tr.edu.etu.singleton.ecsp.port.LlmException;
import tr.edu.etu.singleton.ecsp.port.LlmRequest;
import tr.edu.etu.singleton.ecsp.port.LlmResponse;
import tr.edu.etu.singleton.ecsp.port.LlmUnavailableException;
import tr.edu.etu.singleton.ecsp.port.PriceTable;
import tr.edu.etu.singleton.ecsp.port.Sleeper;

/**
 * Pattern: Adapter (Adapter) - PAT-07; Decorator (ConcreteComponent) - PAT-08; Abstract Factory (ConcreteProduct A) - PAT-14.
 * Target: LlmClient. Adaptee: Anthropic Message Batches API over java.net.http.
 * One request per batch; polls until the batch has ended; maps the single result like a Messages API answer (DEC-GW-16).
 */
public final class ClaudeBatchLlmAdapter implements LlmClient {
  private static final String CUSTOM_ID = "r1";
  private final HttpClient http;
  private final ClaudeSettings settings;
  private final MessagesJson json;
  private final PriceTable prices;
  private final Sleeper sleeper; // J-6: injected waiting

  public ClaudeBatchLlmAdapter(
      HttpClient http,
      ClaudeSettings settings,
      MessagesJson json,
      PriceTable prices,
      Sleeper sleeper) {
    this.http = Objects.requireNonNull(http);
    this.settings = Objects.requireNonNull(settings);
    this.json = Objects.requireNonNull(json);
    this.prices = Objects.requireNonNull(prices);
    this.sleeper = Objects.requireNonNull(sleeper);
  }

  @Override
  public LlmResponse complete(LlmRequest request) {
    ApiKey key = settings.apiKeyFile().key(); // ERR-LLM-KEY-MISSING before anything is sent
    long started = System.nanoTime();
    String batchId =
        json.batchId(exchange(key, settings.batchesUri(null), json.batchBody(CUSTOM_ID, request)));
    long polls =
        Math.max(1, settings.batchMaxWait().toMillis() / settings.batchPollInterval().toMillis());
    String resultsUrl = null;
    for (long i = 0; resultsUrl == null; i++) {
      if (i >= polls) {
        cancelQuietly(key, batchId);
        throw new LlmUnavailableException("ERR-LLM-UNAVAILABLE"); // not ended within max-wait
      }
      pause();
      resultsUrl = json.resultsUrlIfEnded(exchange(key, settings.batchesUri(batchId), null));
    }
    URI results = onConfiguredHost(resultsUrl); // the key goes to the configured host only
    String lines = exchange(key, results, null);
    long latencyMs = (System.nanoTime() - started) / 1_000_000;
    return json.fromBatchResult(
        request, lines, CUSTOM_ID, batchId, latencyMs, prices); // 10.6.4 rules, cost x 0.5
  }

  /** GET (body null) or POST of JSON; returns the 200 body or throws per 10.6.5. */
  private String exchange(ApiKey key, URI uri, String body /* nullable */) {
    HttpRequest.Builder b =
        HttpRequest.newBuilder(uri)
            .timeout(settings.requestTimeout())
            .header("x-api-key", key.headerValue())
            .header("anthropic-version", settings.apiVersion())
            .header("accept", "application/json");
    HttpRequest rq =
        body == null
            ? b.GET().build()
            : b.header("content-type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .build();
    HttpResponse<String> response = ClaudeLlmAdapter.send(http, rq);
    String text = response.body() == null ? "" : response.body();
    if (response.statusCode() != 200) throw ClaudeLlmAdapter.failure(response, text, json);
    return text;
  }

  /** results_url with the base URL's scheme, host and effective port and no user-info (change request #163). */
  private URI onConfiguredHost(String resultsUrl) {
    URI base = settings.baseUrl();
    URI u;
    try {
      u = new URI(resultsUrl);
    } catch (URISyntaxException e) {
      throw new LlmUnavailableException("ERR-LLM-UNAVAILABLE");
    }
    boolean same =
        u.getRawUserInfo() == null
            && u.getScheme() != null
            && u.getHost() != null
            && u.getScheme().equalsIgnoreCase(base.getScheme())
            && u.getHost().equalsIgnoreCase(base.getHost())
            && port(u) == port(base);
    if (!same) throw new LlmUnavailableException("ERR-LLM-UNAVAILABLE");
    return u;
  }

  private static int port(URI u) {
    if (u.getPort() != -1) return u.getPort();
    return "https".equalsIgnoreCase(u.getScheme()) ? 443 : 80;
  }

  private void pause() {
    try {
      sleeper.sleep(settings.batchPollInterval());
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new LlmUnavailableException("ERR-LLM-UNAVAILABLE");
    }
  }

  private void cancelQuietly(ApiKey key, String batchId) {
    try {
      exchange(key, URI.create(settings.batchesUri(batchId) + "/cancel"), "{}");
    } catch (LlmException ignored) {
    } // best effort; the provider expires it anyway
  }
}
