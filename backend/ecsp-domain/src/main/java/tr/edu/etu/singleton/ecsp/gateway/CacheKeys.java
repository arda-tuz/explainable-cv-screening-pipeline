package tr.edu.etu.singleton.ecsp.gateway;

import tr.edu.etu.singleton.ecsp.port.LlmRequest;

/** The response-cache key policy (DEC-GW-01). Stateless; not a pattern participant. */
public final class CacheKeys {
  private static final CacheKeys STANDARD = new CacheKeys();

  private CacheKeys() {}

  public static CacheKeys standard() {
    return STANDARD;
  }

  /** = request.inputHash(): the same digest the transport writes into LlmCallMetadata.inputHash and the request log. */
  public String keyOf(LlmRequest request) {
    return request.inputHash();
  }
}
