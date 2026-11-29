package tr.edu.etu.singleton.ecsp.gateway;

import java.math.BigDecimal;
import java.util.Objects;

/** ecsp.llm.budget.max-usd-total (>= 0); exists only when that key is set, no default. */
public record BudgetSettings(BigDecimal maxUsdTotal) {
  public BudgetSettings {
    Objects.requireNonNull(maxUsdTotal);
    if (maxUsdTotal.signum() < 0) throw new IllegalArgumentException("maxUsdTotal >= 0");
  }
}
