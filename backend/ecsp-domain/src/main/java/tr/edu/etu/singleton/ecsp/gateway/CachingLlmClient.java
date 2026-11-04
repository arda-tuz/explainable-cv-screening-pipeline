package tr.edu.etu.singleton.ecsp.gateway;

import java.util.Objects;
import java.util.Optional;
import tr.edu.etu.singleton.ecsp.port.LlmCacheStore;
import tr.edu.etu.singleton.ecsp.port.LlmClient;
import tr.edu.etu.singleton.ecsp.port.LlmRequest;
import tr.edu.etu.singleton.ecsp.port.LlmResponse;

/** Pattern: Decorator (ConcreteDecorator) - PAT-08. Reproducibility and cost (NFR-04, NFR-08, SC-6). Package-private: built only by the assembler. */
final class CachingLlmClient extends LlmClientDecorator {
  private final LlmCacheStore store;
  private final CacheKeys keys;

  CachingLlmClient(LlmClient inner, LlmCacheStore store, CacheKeys keys) {
    super(inner);
    this.store = Objects.requireNonNull(store);
    this.keys = Objects.requireNonNull(keys);
  }

  @Override
  public LlmResponse complete(LlmRequest request) {
    String key = keys.keyOf(request);
    Optional<LlmResponse> hit = store.find(key);
    if (hit.isPresent())
      return hit.get().asServedFromCache(); // cost 0, servedFromCache = true, attempts 0
    LlmResponse fresh =
        inner.complete(request); // throws on budget, schema, refusal, ... -> never cached
    store.put(key, fresh); // the fresh metadata (real cost) is stored
    return fresh;
  }
}
