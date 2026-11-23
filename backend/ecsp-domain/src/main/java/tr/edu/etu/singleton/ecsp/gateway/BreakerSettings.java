package tr.edu.etu.singleton.ecsp.gateway;

import java.time.Duration;
import java.util.Objects;

/** ecsp.llm.circuit.failure-threshold (1..20, default 3) and ecsp.llm.circuit.open-duration (1 s..30 min, default 60 s). */
public record BreakerSettings(int failureThreshold, Duration openDuration) {
  public BreakerSettings {
    if (failureThreshold < 1) throw new IllegalArgumentException("failureThreshold >= 1");
    if (Objects.requireNonNull(openDuration).isNegative() || openDuration.isZero())
      throw new IllegalArgumentException("openDuration > 0");
  }
}
