package tr.edu.etu.singleton.ecsp.gateway;

import java.time.Clock;
import java.util.Objects;
import java.util.random.RandomGenerator;
import tr.edu.etu.singleton.ecsp.anonymization.PrivacyGate;
import tr.edu.etu.singleton.ecsp.port.LlmCacheStore;
import tr.edu.etu.singleton.ecsp.port.LlmRequestLog;
import tr.edu.etu.singleton.ecsp.port.ResponseSchemaValidator;
import tr.edu.etu.singleton.ecsp.port.Sleeper;
import tr.edu.etu.singleton.ecsp.port.SpendLedger;

/** Collaborators of the chain. Mandatory parts non-null; a null optional part means "layer disabled by configuration" (J-13). */
public record GatewayParts(
    PrivacyGate privacyGate,
    ResponseSchemaValidator schemaValidator,
    RetrySettings retry,
    Sleeper sleeper,
    RandomGenerator random,
    Clock clock,
    SpendLedger spendLedger,
    LlmCacheStore cache /* nullable */,
    BudgetSettings budget /* nullable */,
    BreakerSettings breaker /* nullable */,
    LlmRequestLog requestLog /* nullable */) {
  public GatewayParts {
    Objects.requireNonNull(privacyGate);
    Objects.requireNonNull(schemaValidator);
    Objects.requireNonNull(retry);
    Objects.requireNonNull(sleeper);
    Objects.requireNonNull(random);
    Objects.requireNonNull(clock);
    Objects.requireNonNull(spendLedger);
    if (budget != null && requestLog == null) // DEC-GW-04: the ledger sums the log
    throw new IllegalArgumentException(
          "the budget guard needs the request log as its spend source: "
              + "set ecsp.llm.request-log.enabled=true");
  }
}
