package tr.edu.etu.singleton.ecsp.infrastructure.persistence;

import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import tr.edu.etu.singleton.ecsp.infrastructure.json.DomainJson;
import tr.edu.etu.singleton.ecsp.kernel.LlmCallMetadata;
import tr.edu.etu.singleton.ecsp.port.LlmCacheStore;
import tr.edu.etu.singleton.ecsp.port.LlmResponse;

/** Pattern: Adapter (Adapter) - PAT-07. Target: port.LlmCacheStore (NFR-04, SC-6); Adaptee: Jakarta Persistence. */
@Component
public final class JpaLlmCacheStore implements LlmCacheStore {
  private static final Pattern KEY = Pattern.compile("[0-9a-f]{64}");
  private final EntityManager em;
  private final DomainJson json;
  private final Clock clock;
  private final TransactionTemplate requiresNew;

  public JpaLlmCacheStore(
      EntityManager em,
      DomainJson json,
      @Qualifier("ecspClock") Clock clock,
      PlatformTransactionManager tm) {
    this.em = Objects.requireNonNull(em);
    this.json = Objects.requireNonNull(json);
    this.clock = Objects.requireNonNull(clock);
    this.requiresNew = new TransactionTemplate(tm);
    this.requiresNew.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
  }

  /** The stored response exactly as put; a row that cannot be decoded is logged and treated as a miss (never fatal). */
  @Override
  public Optional<LlmResponse> find(String key) {
    requireKey(key);
    LlmResponseCacheEntity e = em.find(LlmResponseCacheEntity.class, key);
    if (e == null) return Optional.empty();
    try {
      return Optional.of(new LlmResponse(e.responseJson, json.readLlmCall(e.metadataJson)));
    } catch (RuntimeException ex) {
      PersistenceLog.decodeFailed(
          "llm_response_cache",
          key,
          DomainJson.STORE_CORRUPT); // logged; the miss re-asks the provider
      return Optional.empty();
    }
  }

  /** First writer wins (10.3.8); durable on return, independent of any surrounding transaction (DEC-GW-14, DEC-DB-11). */
  @Override
  public void put(String key, LlmResponse response) {
    requireKey(key);
    if (!key.equals(response.metadata().inputHash()))
      throw new IllegalArgumentException(
          "ERR-INVARIANT LlmCacheStore.put: key must be the request's inputHash (DEC-GW-01)");
    try {
      requiresNew.executeWithoutResult(
          status -> {
            if (em.find(LlmResponseCacheEntity.class, key) != null) return; // an earlier writer won
            LlmResponseCacheEntity e = new LlmResponseCacheEntity();
            LlmCallMetadata m = response.metadata();
            e.cacheKey = key;
            e.provider = m.provider();
            e.model = m.model();
            e.promptId = m.promptId();
            e.promptVersion = m.promptVersion();
            e.responseJson = response.json();
            e.metadataJson = json.writeLlmCall(m);
            e.createdAt = clock.instant();
            em.persist(e); // assigned id: inserted at commit
          });
    } catch (DataIntegrityViolationException raced) {
      // a concurrent writer committed the same key between find and commit: first writer wins,
      // nothing to do
    }
  }

  private static void requireKey(String key) {
    if (key == null || !KEY.matcher(key).matches())
      throw new IllegalArgumentException("ERR-INVARIANT LlmCacheStore: key must be 64 hex");
  }
}
