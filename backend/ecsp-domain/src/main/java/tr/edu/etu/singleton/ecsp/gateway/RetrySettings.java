package tr.edu.etu.singleton.ecsp.gateway;

import java.time.Duration;
import java.util.Objects;

/** Retry parameters; parameterization, not a Strategy (DEC-PAT-41). */
public record RetrySettings(
    int maxAttempts,
    Duration initialBackoff,
    Duration maxBackoff,
    double jitter,
    Duration maxRetryAfter) {
  public RetrySettings {
    if (maxAttempts < 1) throw new IllegalArgumentException("maxAttempts >= 1");
    if (jitter < 0 || jitter >= 1) throw new IllegalArgumentException("0 <= jitter < 1");
    Objects.requireNonNull(initialBackoff);
    Objects.requireNonNull(maxBackoff);
    Objects.requireNonNull(maxRetryAfter);
  }

  public static RetrySettings defaults() { // 3 attempts, 1 s then 2 s, +/-20 %, retry-after <= 30 s
    return new RetrySettings(
        3, Duration.ofSeconds(1), Duration.ofSeconds(30), 0.2, Duration.ofSeconds(30));
  }
}
