package tr.edu.etu.singleton.ecsp.infrastructure.persistence;

import jakarta.persistence.EntityManager;
import java.util.Objects;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import tr.edu.etu.singleton.ecsp.port.LlmRequestLog;

/** Pattern: Adapter (Adapter) - PAT-07. Target: port.LlmRequestLog (AT-03 audit, spend source DEC-GW-04); Adaptee: Jakarta Persistence. */
@Component
public final class JpaLlmRequestLog implements LlmRequestLog {
  private final EntityManager em;
  private final TransactionTemplate requiresNew;

  public JpaLlmRequestLog(EntityManager em, PlatformTransactionManager tm) {
    this.em = Objects.requireNonNull(em);
    this.requiresNew = new TransactionTemplate(tm);
    this.requiresNew.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
  }

  @Override
  public void append(Entry x) {
    requiresNew.executeWithoutResult(
        status -> {
          LlmRequestLogEntity e = new LlmRequestLogEntity();
          e.requestId = x.requestId();
          e.applicationId = x.applicationId().value();
          e.stage = x.stage().name();
          e.promptId = x.promptId();
          e.promptVersion = x.promptVersion();
          e.provider = x.provider();
          e.model = x.model();
          e.inputHash = x.inputHash();
          e.systemText = x.systemText();
          e.userText = x.userText();
          e.startedAt = x.startedAt();
          e.latencyMs = x.latencyMs();
          e.outcome = x.outcome();
          e.responseJson = x.responseJson();
          e.inputTokens = x.inputTokens();
          e.outputTokens = x.outputTokens();
          e.cacheReadTokens = x.cacheReadTokens();
          e.cacheWriteTokens = x.cacheWriteTokens();
          e.costUsd = x.costUsd();
          e.providerRequestId = x.providerRequestId();
          em.persist(e);
        });
  }
}
