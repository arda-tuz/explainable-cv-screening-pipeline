package tr.edu.etu.singleton.ecsp.application;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;
import tr.edu.etu.singleton.ecsp.kernel.Invariants;
import tr.edu.etu.singleton.ecsp.kernel.Stage;

/**
 * GET /api/system/info (16.5 SystemInfoView). model: the one model of the active family (claude-haiku-5-5, or fake-model
 * offline; DEC-LLM-MODEL). llmTransport: sync | batch (Anthropic, 10.12) or offline (fake). ocrPagesTotal / ocrTimeouts: the
 * counters of the OCR Proxy (GuardedOcrEngine.stats(), PAT-17 rule 7: field names fixed by 4.21). nerAvailable /
 * unavailableDetectors: the local name detectors of the anonymizer (DEC-ANON-ENSEMBLE); a detector that could not be loaded
 * runs as UnavailableDetector and forces every new import to NEEDS_REVIEW (banner in 16).
 */
public record SystemInfoView(
    String provider,
    String model,
    String llmTransport,
    List<StageModelInfo> stages,
    boolean llmAvailable,
    boolean ocrAvailable,
    long ocrPagesTotal,
    long ocrTimeouts,
    boolean nerAvailable,
    List<String> unavailableDetectors,
    BigDecimal totalCostUsd,
    BigDecimal budgetLimitUsd,
    long uploadMaxFileBytes,
    int uploadMaxPages,
    String appVersion) {
  /** One LLM stage: prompt id and version, effort (always set, DEC-LLM-EFFORT) and output budget including thinking headroom. */
  public record StageModelInfo(
      Stage stage, String promptId, int promptVersion, String effort, int maxTokens) {}

  public SystemInfoView {
    Objects.requireNonNull(model);
    Objects.requireNonNull(llmTransport);
    stages = List.copyOf(stages);
    unavailableDetectors = List.copyOf(unavailableDetectors);
    Invariants.check(
        nerAvailable == unavailableDetectors.isEmpty(),
        "SystemInfoView.nerAvailable",
        "true iff no detector is unavailable");
  }
}
