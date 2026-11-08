package tr.edu.etu.singleton.ecsp.pipeline.filters;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import tr.edu.etu.singleton.ecsp.kernel.Decimals;

/** Builds a fact map with the value formats of 6.4. Keys are checked later by StageRecord. */
final class StageFacts {
  private final Map<String, String> facts = new LinkedHashMap<>();

  private StageFacts() {}

  static StageFacts create() {
    return new StageFacts();
  }

  StageFacts put(String key, String value) {
    facts.put(key, value);
    return this;
  }

  StageFacts put(String key, long value) {
    return put(key, Long.toString(value));
  }

  StageFacts put(String key, boolean value) {
    return put(key, Boolean.toString(value));
  }

  StageFacts put(String key, Enum<?> value) {
    return put(key, value.name());
  }

  /** One decimal, HALF_UP (kernel.Decimals): 88.94 -> "88.9", 80 -> "80.0". */
  StageFacts putDecimal(String key, double value) {
    return put(key, Double.toString(Decimals.round1(value)));
  }

  /** Comma-joined codes or enum names in the given order; omitted when empty. */
  StageFacts putList(String key, Collection<String> codes) {
    if (!codes.isEmpty()) put(key, String.join(",", codes));
    return this;
  }

  Map<String, String> build() {
    return Collections.unmodifiableMap(new LinkedHashMap<>(facts));
  }
}
