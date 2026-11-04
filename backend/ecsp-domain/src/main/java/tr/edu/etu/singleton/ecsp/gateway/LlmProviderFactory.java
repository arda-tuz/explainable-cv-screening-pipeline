package tr.edu.etu.singleton.ecsp.gateway;

import tr.edu.etu.singleton.ecsp.port.LlmClient;
import tr.edu.etu.singleton.ecsp.port.ModelCatalog;
import tr.edu.etu.singleton.ecsp.port.PriceTable;

/** Pattern: Abstract Factory (AbstractFactory) - PAT-14. One CONSISTENT family per provider. */
public interface LlmProviderFactory {
  String providerId(); // "anthropic" | "fake"; also the first field of the cache key

  LlmClient
      createTransport(); // product A: innermost ConcreteComponent of the chain (PAT-07, PAT-08)

  ModelCatalog createModelCatalog(); // product B

  PriceTable createPriceTable(); // product C
}
