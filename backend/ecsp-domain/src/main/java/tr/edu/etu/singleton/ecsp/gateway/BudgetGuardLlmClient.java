package tr.edu.etu.singleton.ecsp.gateway;

import java.math.BigDecimal;
import java.util.Objects;
import tr.edu.etu.singleton.ecsp.port.LlmBudgetExhaustedException;
import tr.edu.etu.singleton.ecsp.port.LlmClient;
import tr.edu.etu.singleton.ecsp.port.LlmRequest;
import tr.edu.etu.singleton.ecsp.port.LlmResponse;
import tr.edu.etu.singleton.ecsp.port.SpendLedger;

/** Pattern: Decorator (ConcreteDecorator) - PAT-08. Application-side runaway guard (DEC-OPS-13). */
final class BudgetGuardLlmClient extends LlmClientDecorator {
  private static final System.Logger LOG = System.getLogger(BudgetGuardLlmClient.class.getName());
  private final SpendLedger ledger;
  private final BudgetSettings budget;

  BudgetGuardLlmClient(LlmClient inner, SpendLedger ledger, BudgetSettings budget) {
    super(inner);
    this.ledger = Objects.requireNonNull(ledger);
    this.budget = Objects.requireNonNull(budget);
  }

  @Override
  public LlmResponse complete(LlmRequest request) {
    BigDecimal spent = ledger.totalUsd();
    if (spent.compareTo(budget.maxUsdTotal()) >= 0) {
      LOG.log(
          System.Logger.Level.WARNING,
          "event=llm.budget.exhausted spentUsd="
              + spent.toPlainString()
              + " limitUsd="
              + budget.maxUsdTotal().toPlainString());
      throw new LlmBudgetExhaustedException(
          "ERR-LLM-BUDGET-EXHAUSTED"); // no call, no log row, cost 0
    }
    return inner.complete(request);
  }
}
