package tr.edu.etu.singleton.ecsp.explanation;

import java.math.BigDecimal;
import java.util.LinkedHashSet;
import java.util.List;
import tr.edu.etu.singleton.ecsp.history.StageRecord;
import tr.edu.etu.singleton.ecsp.kernel.Invariants;
import tr.edu.etu.singleton.ecsp.kernel.LlmCallMetadata;

/** Totals over every record of the official trail (own and inherited): the cost of producing the official result. */
public record LlmTotals(
    int calls,
    int cachedCalls,
    long inputTokens,
    long outputTokens,
    BigDecimal costUsd,
    List<String> models) {
  public LlmTotals {
    models = List.copyOf(models);
    Invariants.notNull(costUsd, "LlmTotals.costUsd");
  }

  public static LlmTotals of(List<StageRecord> records) {
    List<LlmCallMetadata> calls = records.stream().flatMap(r -> r.llmCalls().stream()).toList();
    LinkedHashSet<String> models = new LinkedHashSet<>();
    calls.forEach(c -> models.add(c.model()));
    return new LlmTotals(
        calls.size(),
        (int) calls.stream().filter(LlmCallMetadata::servedFromCache).count(),
        calls.stream().mapToLong(LlmCallMetadata::inputTokens).sum(),
        calls.stream().mapToLong(LlmCallMetadata::outputTokens).sum(),
        LlmCallMetadata.totalCost(calls),
        List.copyOf(models));
  }
}
