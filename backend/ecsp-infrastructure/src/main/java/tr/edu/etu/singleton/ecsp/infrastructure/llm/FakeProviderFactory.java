package tr.edu.etu.singleton.ecsp.infrastructure.llm;

import java.time.Duration;
import java.util.Objects;
import tr.edu.etu.singleton.ecsp.gateway.LlmProviderFactory;
import tr.edu.etu.singleton.ecsp.port.LlmClient;
import tr.edu.etu.singleton.ecsp.port.ModelCatalog;
import tr.edu.etu.singleton.ecsp.port.PriceTable;
import tr.edu.etu.singleton.ecsp.port.Sleeper;

/** Pattern: Abstract Factory (ConcreteFactory) - PAT-14. The offline, deterministic family used by dev and tests. */
public final class FakeProviderFactory implements LlmProviderFactory {
  private final FakeResponses canned; // deterministic JSON per promptId computed from the input
  private final Duration simulatedLatency; // ecsp.llm.fake.simulated-latency (0ms..10s; dev 400ms)
  private final Sleeper sleeper;

  public FakeProviderFactory(FakeResponses canned) {
    this(canned, Duration.ZERO, Sleeper.SYSTEM);
  }

  public FakeProviderFactory(FakeResponses canned, Duration simulatedLatency, Sleeper sleeper) {
    this.canned = Objects.requireNonNull(canned);
    this.simulatedLatency = Objects.requireNonNull(simulatedLatency);
    this.sleeper = Objects.requireNonNull(sleeper);
  }

  @Override
  public String providerId() {
    return "fake";
  }

  @Override
  public LlmClient createTransport() { // same family; latency only for the progress UI
    return new FakeLlmClient(canned, createPriceTable(), simulatedLatency, sleeper);
  }

  @Override
  public ModelCatalog createModelCatalog() {
    return new FakeModelCatalog();
  }

  @Override
  public PriceTable createPriceTable() {
    return PriceTable.free();
  }
}
