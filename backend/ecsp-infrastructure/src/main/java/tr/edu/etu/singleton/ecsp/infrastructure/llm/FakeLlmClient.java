package tr.edu.etu.singleton.ecsp.infrastructure.llm;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import tr.edu.etu.singleton.ecsp.kernel.LlmCallMetadata;
import tr.edu.etu.singleton.ecsp.port.LlmClient;
import tr.edu.etu.singleton.ecsp.port.LlmRequest;
import tr.edu.etu.singleton.ecsp.port.LlmResponse;
import tr.edu.etu.singleton.ecsp.port.LlmUnavailableException;
import tr.edu.etu.singleton.ecsp.port.ModelSelection;
import tr.edu.etu.singleton.ecsp.port.PriceTable;
import tr.edu.etu.singleton.ecsp.port.PromptRenderer;
import tr.edu.etu.singleton.ecsp.port.PromptVariable;
import tr.edu.etu.singleton.ecsp.port.Sleeper;

/** Pattern: Decorator (ConcreteComponent) - PAT-08; Abstract Factory (ConcreteProduct A, fake) - PAT-14. Offline, deterministic transport. */
public final class FakeLlmClient implements LlmClient {
  private final FakeResponses canned;
  private final PriceTable prices; // PriceTable.free() (same family)
  private final Duration
      simulatedLatency; // ecsp.llm.fake.simulated-latency (dev 400 ms) - progress UI only
  private final Sleeper sleeper;

  public FakeLlmClient(
      FakeResponses canned, PriceTable prices, Duration simulatedLatency, Sleeper sleeper) {
    this.canned = Objects.requireNonNull(canned);
    this.prices = Objects.requireNonNull(prices);
    this.simulatedLatency = Objects.requireNonNull(simulatedLatency);
    this.sleeper = Objects.requireNonNull(sleeper);
  }

  @Override
  public LlmResponse complete(LlmRequest request) {
    if (!simulatedLatency.isZero()) {
      try {
        sleeper.sleep(simulatedLatency);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        throw new LlmUnavailableException("ERR-LLM-UNAVAILABLE");
      }
    }
    Map<String, String> variables =
        new LinkedHashMap<>(); // the values exactly as substituted into the prompt (11.4 RR-5)
    for (PromptVariable v : request.prompt().variables()) // "correction" is ignored by answer(..)
    variables.put(
          v.name(),
          switch (v) {
            case PromptVariable.Candidate c -> PromptRenderer.neutralize(c.text());
            case PromptVariable.Trusted t when t.origin() == PromptVariable.TrustedOrigin.POSTING ->
                PromptRenderer.neutralize(t.text());
            case PromptVariable.Trusted t -> t.text();
          });
    String json = canned.answer(request.promptId(), variables);
    ModelSelection m = request.model();
    int in = estimateTokens(request.prompt().system().length() + request.prompt().user().length());
    int out = estimateTokens(json.length());
    LlmCallMetadata meta =
        new LlmCallMetadata(
            m.provider(),
            m.model(),
            request.promptId(),
            request.promptVersion(),
            request.inputHash(),
            json,
            in,
            out,
            0,
            0,
            prices.costUsd(m.model(), in, out, 0, 0),
            false,
            1,
            simulatedLatency.toMillis(),
            "fake-" + request.inputHash().substring(0, 12));
    return new LlmResponse(json, meta);
  }

  /** About 4 characters per token; only for the token columns of the UI. */
  static int estimateTokens(int chars) {
    return (chars + 3) / 4;
  }
}
