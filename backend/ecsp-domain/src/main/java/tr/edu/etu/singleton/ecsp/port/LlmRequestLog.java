package tr.edu.etu.singleton.ecsp.port;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;
import tr.edu.etu.singleton.ecsp.kernel.Invariants;
import tr.edu.etu.singleton.ecsp.kernel.LlmCallMetadata;
import tr.edu.etu.singleton.ecsp.kernel.Stage;

/** Pattern: Adapter (Target) - PAT-07. Append-only audit of every physical outbound attempt (AT-03); the spend source (DEC-GW-04). */
public interface LlmRequestLog {

  /** Appends one row. Durable on return, independent of any surrounding transaction (DEC-GW-14). */
  void append(Entry entry);

  /**
   * One physical attempt. systemText/userText are the anonymized rendered prompt (PAT-21: candidate values passed the guard).
   * outcome = "OK" or the error code of the exception the transport threw.
   */
  record Entry(
      String requestId,
      ApplicationId applicationId,
      Stage stage,
      String promptId,
      int promptVersion,
      String provider,
      String model,
      String inputHash,
      String systemText,
      String userText,
      Instant startedAt,
      long latencyMs,
      String outcome,
      String responseJson /* nullable */,
      int inputTokens,
      int outputTokens,
      int cacheReadTokens,
      int cacheWriteTokens,
      BigDecimal costUsd,
      String providerRequestId /* nullable */) {

    public static final String OK = "OK";

    public Entry {
      Invariants.notNull(requestId, "Entry.requestId");
      Invariants.notNull(applicationId, "Entry.applicationId");
      Invariants.notNull(stage, "Entry.stage");
      Invariants.notNull(startedAt, "Entry.startedAt");
      Invariants.check(
          OK.equals(outcome)
              || Invariants.ERROR_CODE
                  .matcher(Invariants.notNull(outcome, "Entry.outcome"))
                  .matches(),
          "Entry.outcome",
          "OK or an ERR- code");
      Invariants.check(costUsd != null && costUsd.signum() >= 0, "Entry.costUsd", "must be >= 0");
      costUsd = costUsd.setScale(LlmCallMetadata.COST_SCALE, RoundingMode.HALF_UP);
    }

    /** A successful attempt: tokens, cost and response from the transport's metadata. */
    public static Entry succeeded(LlmRequest r, Instant startedAt, LlmCallMetadata m) {
      return new Entry(
          r.requestId(),
          r.applicationId(),
          r.stage(),
          r.promptId(),
          r.promptVersion(),
          r.model().provider(),
          r.model().model(),
          r.inputHash(),
          r.prompt().system(),
          r.prompt().user(),
          startedAt,
          m.latencyMs(),
          OK,
          m.responseJson(),
          m.inputTokens(),
          m.outputTokens(),
          m.cacheReadTokens(),
          m.cacheWriteTokens(),
          m.costUsd(),
          m.providerRequestId());
    }

    /** A failed attempt; a refusal or truncation carries its paid attempt (tokens, cost), a transport failure carries none. */
    public static Entry failed(
        LlmRequest r,
        Instant startedAt,
        long latencyMs,
        String errorCode,
        List<LlmCallMetadata> paid) {
      LlmCallMetadata m = paid.isEmpty() ? null : paid.get(paid.size() - 1);
      return new Entry(
          r.requestId(),
          r.applicationId(),
          r.stage(),
          r.promptId(),
          r.promptVersion(),
          r.model().provider(),
          r.model().model(),
          r.inputHash(),
          r.prompt().system(),
          r.prompt().user(),
          startedAt,
          m == null ? latencyMs : m.latencyMs(),
          errorCode,
          m == null ? null : m.responseJson(),
          m == null ? 0 : m.inputTokens(),
          m == null ? 0 : m.outputTokens(),
          m == null ? 0 : m.cacheReadTokens(),
          m == null ? 0 : m.cacheWriteTokens(),
          m == null ? BigDecimal.ZERO : m.costUsd(),
          m == null ? null : m.providerRequestId());
    }

    /** J-12: never prints the prompt or the answer. */
    @Override
    public String toString() {
      return "LlmRequestLog.Entry[" + requestId + ", " + outcome + "]";
    }
  }
}
