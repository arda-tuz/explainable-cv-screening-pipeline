package tr.edu.etu.singleton.ecsp.infrastructure.persistence;

import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;
import org.springframework.stereotype.Component;
import tr.edu.etu.singleton.ecsp.kernel.LlmCallMetadata;
import tr.edu.etu.singleton.ecsp.port.SpendLedger;

/** Pattern: Adapter (Adapter) - PAT-07. Target: port.SpendLedger (budget guard, DEC-GW-04); Adaptee: Jakarta Persistence. */
@Component
public final class JpaSpendLedger implements SpendLedger {
  private final EntityManager em;

  public JpaSpendLedger(EntityManager em) {
    this.em = Objects.requireNonNull(em);
  }

  /** Sum of cost_usd over every llm_request_log row of this database, scale 6; read-only, no lock (10.3.8). */
  @Override
  public BigDecimal totalUsd() {
    BigDecimal sum =
        em.createQuery("select sum(l.costUsd) from LlmRequestLogEntity l", BigDecimal.class)
            .getSingleResult(); // null for an empty log
    return (sum == null ? BigDecimal.ZERO : sum)
        .setScale(LlmCallMetadata.COST_SCALE, RoundingMode.HALF_UP);
  }
}
