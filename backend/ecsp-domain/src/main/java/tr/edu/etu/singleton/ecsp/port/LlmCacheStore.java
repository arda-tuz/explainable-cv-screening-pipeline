package tr.edu.etu.singleton.ecsp.port;

import java.util.Optional;

/** Pattern: Adapter (Target) - PAT-07. The application-level response cache (NFR-04, SC-6); not the provider's prompt cache. */
public interface LlmCacheStore {
  /** The stored response for key (a 64-hex inputHash), exactly as stored by put. */
  Optional<LlmResponse> find(String key);

  /**
   * Stores the response under key if no entry exists (first writer wins; a second put for the same key is ignored).
   * Durable on return, independent of any surrounding transaction (DEC-GW-14).
   */
  void put(String key, LlmResponse response);
}
