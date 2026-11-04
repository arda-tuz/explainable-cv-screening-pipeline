package tr.edu.etu.singleton.ecsp.gateway;

import tr.edu.etu.singleton.ecsp.port.LlmClient;
import tr.edu.etu.singleton.ecsp.port.ModelCatalog;
import tr.edu.etu.singleton.ecsp.port.PriceTable;

/**
 * Pattern: Abstract Factory (AbstractFactory) - PAT-14. One CONSISTENT family per provider.
 *
 * <p>Teaching points (4.18): the three provider-specific products (transport, model catalog, price
 * table) have different consumers, so they are created through one factory object per provider and
 * a model id, a price and a transport of different families can never be combined (the fake
 * transport with the Anthropic prices would report costs never paid, NFR-08). A new family is one
 * new factory plus its products (NFR-07). The interface lives in the domain ({@code gateway}), the
 * concrete factories in {@code infrastructure.llm} (DEC-PAT-02); the one {@code switch} that picks
 * the factory stays in the composition root, because a switch there is configuration while a switch
 * in the domain is a smell.
 */
public interface LlmProviderFactory {
  String providerId(); // "anthropic" | "fake"; also the first field of the cache key

  LlmClient
      createTransport(); // product A: innermost ConcreteComponent of the chain (PAT-07, PAT-08)

  ModelCatalog createModelCatalog(); // product B

  PriceTable createPriceTable(); // product C
}
