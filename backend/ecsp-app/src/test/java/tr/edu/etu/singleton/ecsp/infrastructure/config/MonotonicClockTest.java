package tr.edu.etu.singleton.ecsp.infrastructure.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

/** The shared production base clock never goes back (change request #211, issue #209). Not pattern code. */
class MonotonicClockTest {
  private static final Instant T0 = Instant.parse("2026-12-01T07:00:00.500Z");

  /** A base clock that a test moves back and forth. */
  private static final class SteppingClock extends Clock {
    Instant now = T0;

    @Override
    public ZoneId getZone() {
      return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
      return this; // one instant for every zone is all the tests need
    }

    @Override
    public Instant instant() {
      return now;
    }
  }

  @Test
  void aWallClockStepBackDoesNotMoveTheClockBack() {
    SteppingClock base = new SteppingClock();
    Clock clock = Clock.tick(new MonotonicClock(base), Duration.ofMillis(1)); // as in EcspAssembly

    Instant started = clock.instant();
    base.now = T0.minusSeconds(2); // time synchronisation steps the wall clock back
    Instant finished = clock.instant();
    base.now = T0.plusMillis(7);
    Instant later = clock.instant();

    assertThat(started).isEqualTo(T0);
    assertThat(finished).isEqualTo(T0); // held, not before the start
    assertThat(later).isEqualTo(T0.plusMillis(7)); // follows the wall clock again once it passes
  }

  @Test
  void theZoneViewSharesTheHighWaterMark() {
    SteppingClock base = new SteppingClock();
    MonotonicClock clock = new MonotonicClock(base);
    Clock utcView = clock.withZone(ZoneOffset.UTC);
    Clock otherView = clock.withZone(ZoneId.of("Europe/Istanbul"));

    clock.instant();
    base.now = T0.minusMillis(50);

    assertThat(utcView).isSameAs(clock);
    assertThat(otherView.instant()).isEqualTo(T0);
  }

  @Test
  void theProductionInstanceIsUtcAndShared() {
    assertThat(MonotonicClock.SYSTEM_UTC.getZone()).isEqualTo(ZoneOffset.UTC);
    assertThat(MonotonicClock.SYSTEM_UTC.withZone(ZoneOffset.UTC))
        .isSameAs(MonotonicClock.SYSTEM_UTC);
  }
}
