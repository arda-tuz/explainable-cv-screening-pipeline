package tr.edu.etu.singleton.ecsp.infrastructure.llm;

import java.net.URI;
import java.time.Duration;
import java.util.Objects;
import java.util.Set;

/**
 * Connection settings of the Anthropic transport (3.5.3). Not a pattern participant. Holds the key FILE, never the key:
 * the key is read on the first real call (DEC-GW-15), so constructing the settings never fails for a missing .apikey.
 */
public record ClaudeSettings(
    URI baseUrl,
    ApiKeyFile apiKeyFile,
    String apiVersion,
    Duration requestTimeout,
    Transport transport,
    Duration batchPollInterval,
    Duration batchMaxWait) {

  /** ecsp.llm.anthropic.transport: sync (Messages API, default) or batch (Message Batches API, evaluation runs; DEC-GW-16). */
  public enum Transport {
    SYNC,
    BATCH
  }

  public ClaudeSettings {
    Objects.requireNonNull(baseUrl);
    Objects.requireNonNull(apiKeyFile);
    Objects.requireNonNull(apiVersion);
    Objects.requireNonNull(requestTimeout);
    Objects.requireNonNull(transport);
    Objects.requireNonNull(batchPollInterval);
    Objects.requireNonNull(batchMaxWait);
    if (!baseUrl.isAbsolute() || !Set.of("http", "https").contains(baseUrl.getScheme()))
      throw new IllegalArgumentException(
          "ecsp.llm.anthropic.base-url must be an absolute http(s) URI");
    if (apiVersion.isBlank())
      throw new IllegalArgumentException("ecsp.llm.anthropic.api-version must not be blank");
    if (requestTimeout.isNegative() || requestTimeout.isZero())
      throw new IllegalArgumentException("ecsp.llm.timeout must be > 0");
    if (batchPollInterval.isNegative() || batchPollInterval.isZero())
      throw new IllegalArgumentException("ecsp.llm.anthropic.batch.poll-interval must be > 0");
    if (batchMaxWait.compareTo(batchPollInterval) < 0)
      throw new IllegalArgumentException(
          "ecsp.llm.anthropic.batch.max-wait must be >= the poll interval");
  }

  /** {base-url without trailing "/"} + "/v1/messages", e.g. https://api.anthropic.com/v1/messages or http://localhost:41234/v1/messages. */
  public URI messagesUri() {
    return URI.create(base() + "/v1/messages");
  }

  /** {base-url without trailing "/"} + "/v1/messages/batches" (+ "/" + id for one batch). */
  public URI batchesUri(String batchId /* nullable */) {
    return URI.create(base() + "/v1/messages/batches" + (batchId == null ? "" : "/" + batchId));
  }

  private String base() {
    String base = baseUrl.toString();
    while (base.endsWith("/")) base = base.substring(0, base.length() - 1);
    return base;
  }

  @Override
  public String toString() { // never the key, only the file name
    return "ClaudeSettings[baseUrl="
        + baseUrl
        + ", apiKeyFile="
        + apiKeyFile
        + ", apiVersion="
        + apiVersion
        + ", requestTimeout="
        + requestTimeout
        + ", transport="
        + transport
        + "]";
  }
}
