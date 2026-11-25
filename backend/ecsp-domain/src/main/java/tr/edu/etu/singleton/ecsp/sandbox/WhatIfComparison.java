package tr.edu.etu.singleton.ecsp.sandbox;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import tr.edu.etu.singleton.ecsp.history.StageRecord;
import tr.edu.etu.singleton.ecsp.kernel.Decimals;
import tr.edu.etu.singleton.ecsp.kernel.Invariants;
import tr.edu.etu.singleton.ecsp.kernel.LlmCallMetadata;
import tr.edu.etu.singleton.ecsp.kernel.PipelineFailure;
import tr.edu.etu.singleton.ecsp.kernel.Stage;
import tr.edu.etu.singleton.ecsp.profile.CandidateProfile;
import tr.edu.etu.singleton.ecsp.profile.CriterionContribution;

/** Pattern: Audited Step (Comparison, Sandboxed variant) - PAT-09. A value: official and variant outcome plus the sandbox records. */
public record WhatIfComparison(
    CandidateProfile official,
    CandidateProfile variant /* nullable */,
    PipelineFailure failure /* nullable */,
    List<StageRecord> sandboxRecords) {
  public WhatIfComparison {
    Invariants.notNull(official, "WhatIfComparison.official");
    Invariants.check(
        (variant == null) != (failure == null),
        "WhatIfComparison",
        "exactly one of variant and failure");
    if (variant != null)
      Invariants.check(
          variant.id().equals(official.id()), "WhatIfComparison.variant", "same application");
    sandboxRecords = List.copyOf(sandboxRecords);
    Invariants.check(
        sandboxRecords.stream().allMatch(r -> r.stage().compareTo(Stage.SCORING) >= 0),
        "WhatIfComparison.sandboxRecords",
        "only the replayed stages");
  }

  public static WhatIfComparison of(
      CandidateProfile official, CandidateProfile variant, List<StageRecord> records) {
    return new WhatIfComparison(official, Objects.requireNonNull(variant), null, records);
  }

  public static WhatIfComparison failed(
      CandidateProfile official, PipelineFailure failure, List<StageRecord> records) {
    return new WhatIfComparison(official, null, Objects.requireNonNull(failure), records);
  }

  /** variant - official, one decimal; 0.0 when the what-if failed (4.25.13; the API sends null then). */
  public double scoreDelta() {
    return variant == null
        ? 0.0
        : Decimals.round1(variant.score().value() - official.score().value());
  }

  public Optional<CandidateProfile> variantProfile() {
    return Optional.ofNullable(variant);
  }

  /** Every LLM call the what-if made (all attempts), in stage order: its own cost, not the official one. */
  public List<LlmCallMetadata> llmCalls() {
    return sandboxRecords.stream().flatMap(r -> r.llmCalls().stream()).toList();
  }

  public BigDecimal costUsd() {
    return LlmCallMetadata.totalCost(llmCalls());
  }

  /**
   * Criterion rows aligned by key: the official contributions in their order, then variant-only keys in the variant's order.
   * Points are rounded to one decimal; delta = round1(variant points - official points) when both exist, else null.
   */
  public List<CriterionDelta> rows() {
    Map<String, CriterionContribution> officialByKey = byKey(official.score().contributions());
    Map<String, CriterionContribution> variantByKey =
        variant == null ? Map.of() : byKey(variant.score().contributions());
    LinkedHashSet<String> keys = new LinkedHashSet<>(officialByKey.keySet());
    keys.addAll(variantByKey.keySet());
    List<CriterionDelta> rows = new ArrayList<>(keys.size());
    for (String key : keys) {
      CriterionContribution o = officialByKey.get(key);
      CriterionContribution v = variantByKey.get(key);
      rows.add(
          new CriterionDelta(
              key,
              o != null ? o.label() : v.label(),
              o == null ? null : Decimals.round1(o.points()),
              v == null ? null : Decimals.round1(v.points()),
              (o == null || v == null) ? null : Decimals.round1(v.points() - o.points())));
    }
    return List.copyOf(rows);
  }

  private static Map<String, CriterionContribution> byKey(List<CriterionContribution> list) {
    LinkedHashMap<String, CriterionContribution> m = new LinkedHashMap<>();
    list.forEach(c -> m.put(c.key(), c));
    return m;
  }

  @Override
  public String toString() {
    return "WhatIfComparison["
        + official.id().displayId()
        + ", variant="
        + (variant != null)
        + ", records="
        + sandboxRecords.size()
        + "]";
  }
}
