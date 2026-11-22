package tr.edu.etu.singleton.ecsp.application;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;
import tr.edu.etu.singleton.ecsp.extraction.GuardedOcrEngine;
import tr.edu.etu.singleton.ecsp.kernel.Invariants;
import tr.edu.etu.singleton.ecsp.port.ModelCatalog;
import tr.edu.etu.singleton.ecsp.port.PriceTable;

/**
 * Static facts for systemInfo(), built once by EcspAssembly (3.5.2). Not a pattern participant.
 * ocr is the Proxy (PAT-17), asked for availability on each call (cheap: cached after the first native load, section 8).
 */
public record SystemFacts(
    String providerId,
    String llmTransport,
    ModelCatalog models,
    PriceTable prices,
    BigDecimal budgetLimitUsd,
    long uploadMaxFileBytes,
    int uploadMaxPages,
    boolean ocrEnabled,
    GuardedOcrEngine ocr,
    List<String> unavailableDetectors,
    String appVersion) {
  public SystemFacts {
    Objects.requireNonNull(providerId);
    Objects.requireNonNull(llmTransport);
    Objects.requireNonNull(models);
    Objects.requireNonNull(prices);
    Objects.requireNonNull(budgetLimitUsd);
    Objects.requireNonNull(ocr);
    unavailableDetectors = List.copyOf(unavailableDetectors);
    Objects.requireNonNull(appVersion);
    Invariants.check(
        models.models().size() == 1, "SystemFacts.models", "exactly one model (DEC-LLM-MODEL)");
  }
}
