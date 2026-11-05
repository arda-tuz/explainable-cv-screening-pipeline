package tr.edu.etu.singleton.ecsp.fixture;

import tr.edu.etu.singleton.ecsp.gateway.CacheKeys;
import tr.edu.etu.singleton.ecsp.gateway.CachingLlmClient;
import tr.edu.etu.singleton.ecsp.port.LlmCacheStore;
import tr.edu.etu.singleton.ecsp.port.LlmClient;

/** NC-05: must NOT compile, a decorator cannot be built outside gateway (2.7.4, PAT-08, DEC-PAT-40). */
final class ForgedDecorator {
  LlmClient attempt(LlmClient transport, LlmCacheStore store) {
    return new CachingLlmClient(transport, store, CacheKeys.standard());
  }
}
