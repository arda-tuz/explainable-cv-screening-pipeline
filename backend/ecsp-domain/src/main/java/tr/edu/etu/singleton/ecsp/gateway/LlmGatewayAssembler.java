package tr.edu.etu.singleton.ecsp.gateway;

import tr.edu.etu.singleton.ecsp.port.LlmAvailability;
import tr.edu.etu.singleton.ecsp.port.LlmClient;

/**
 * Pattern: Decorator (assembler / Client) - PAT-08; Sanitized Channel (BoundaryAssembler) - PAT-21.
 * Assembles the PAT-08 chain in plain Java; the only constructor of decorators (they are
 * package-private). Reading top to bottom = innermost to outermost. Not itself a counted pattern.
 */
public final class LlmGatewayAssembler {
  private LlmGatewayAssembler() {}

  public static LlmGateway assemble(LlmProviderFactory provider, GatewayParts p) {
    LlmClient c = provider.createTransport(); // Abstract Factory product (PAT-14)
    if (p.requestLog() != null)
      c = new RequestLoggingLlmClient(c, p.requestLog(), p.clock()); // null = layer disabled
    c = new RetryingLlmClient(c, p.retry(), p.sleeper(), p.random()); // RetrySettings (DEC-PAT-41)
    LlmAvailability availability = LlmAvailability.ALWAYS; // fallback when the breaker is disabled
    if (p.breaker() != null) {
      CircuitBreakerLlmClient cb = new CircuitBreakerLlmClient(c, p.breaker(), p.clock());
      availability = cb;
      c = cb; // PAT-19
    }
    c = new SchemaValidatingLlmClient(c, p.schemaValidator()); // mandatory (PAT-20)
    if (p.budget() != null) c = new BudgetGuardLlmClient(c, p.spendLedger(), p.budget());
    if (p.cache() != null) c = new CachingLlmClient(c, p.cache(), CacheKeys.standard());
    return new LlmGateway(
        new PiiGuardLlmClient(c, p.privacyGate()), availability); // mandatory, outermost (PAT-21)
  }
}
