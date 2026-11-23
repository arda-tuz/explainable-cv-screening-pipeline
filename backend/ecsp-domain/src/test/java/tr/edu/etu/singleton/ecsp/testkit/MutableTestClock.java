package tr.edu.etu.singleton.ecsp.testkit;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;

/** Copy of the E2E support clock for pattern-demonstration tests (PD-6): a {@link Clock} that tests advance explicitly; thread-safe, always UTC. Not pattern code. */
public final class MutableTestClock extends Clock {
  private final AtomicReference<Instant> now;

  public MutableTestClock(Instant start) {
    this.now = new AtomicReference<>(Objects.requireNonNull(start));
  }

  /** Moves the clock forward (or back for a negative duration). */
  public void advance(Duration d) {
    Objects.requireNonNull(d);
    now.updateAndGet(i -> i.plus(d));
  }

  @Override
  public ZoneId getZone() {
    return ZoneOffset.UTC;
  }

  @Override
  public Clock withZone(ZoneId zone) {
    throw new UnsupportedOperationException("MutableTestClock is always UTC");
  }

  @Override
  public Instant instant() {
    return now.get();
  }
}
