package tr.edu.etu.singleton.ecsp.infrastructure.config;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicLong;

/**
 * The production base clock of {@link EcspAssembly} and the bean {@code ecspClock} (DEC-ARC-02, DEC-DB-15): the system
 * UTC clock made non-decreasing. A wall clock may step back (time synchronisation of a loaded VM or dev container);
 * then a run would finish before it started (ScreeningRun invariant) or an application would be updated before it was
 * created (ck_application_dates). Every instance returned by {@link #withZone} shares one high-water mark, so both
 * clocks of the application never go back relative to each other. Not pattern code.
 */
final class MonotonicClock extends Clock {
  /** The one shared instance; both clock expressions use it. */
  static final Clock SYSTEM_UTC = new MonotonicClock(Clock.systemUTC());

  private final Clock base;
  private final AtomicLong lastMillis;

  /** A non-decreasing view of {@code base} with its own high-water mark (the tests use a movable base). */
  MonotonicClock(Clock base) {
    this(base, new AtomicLong(Long.MIN_VALUE));
  }

  private MonotonicClock(Clock base, AtomicLong lastMillis) {
    this.base = Objects.requireNonNull(base);
    this.lastMillis = Objects.requireNonNull(lastMillis);
  }

  @Override
  public long millis() {
    return lastMillis.accumulateAndGet(base.millis(), Math::max);
  }

  @Override
  public Instant instant() {
    return Instant.ofEpochMilli(millis());
  }

  @Override
  public ZoneId getZone() {
    return base.getZone();
  }

  @Override
  public Clock withZone(ZoneId zone) {
    return zone.equals(base.getZone()) ? this : new MonotonicClock(base.withZone(zone), lastMillis);
  }

  @Override
  public String toString() {
    return "MonotonicClock[" + base.getZone() + "]";
  }
}
