package tr.edu.etu.singleton.ecsp.gateway;

import java.time.Instant;

/** Pattern: State (State) - PAT-19. Pure transition functions over immutable records. */
sealed interface BreakerState {
  BreakerState beforeCall(Instant now);

  BreakerState onSuccess();

  BreakerState onFailure(Instant now, BreakerSettings s);

  /** Pattern: State (ConcreteState) - PAT-19 */
  record Closed(int consecutiveFailures) implements BreakerState {
    @Override
    public BreakerState beforeCall(Instant now) {
      return this;
    }

    @Override
    public BreakerState onSuccess() {
      return new Closed(0);
    }

    @Override
    public BreakerState onFailure(Instant now, BreakerSettings s) {
      int n = consecutiveFailures + 1;
      return n >= s.failureThreshold() ? new Open(now.plus(s.openDuration())) : new Closed(n);
    }
  }

  /** Pattern: State (ConcreteState) - PAT-19 */
  record Open(Instant until) implements BreakerState {
    @Override
    public BreakerState beforeCall(Instant now) {
      return now.isBefore(until) ? this : new HalfOpen();
    }

    @Override
    public BreakerState onSuccess() {
      return this;
    }

    @Override
    public BreakerState onFailure(Instant now, BreakerSettings s) {
      return this;
    }
  }

  /** Pattern: State (ConcreteState) - PAT-19 */
  record HalfOpen() implements BreakerState {
    @Override
    public BreakerState beforeCall(Instant now) {
      return this; // trial call allowed
    }

    @Override
    public BreakerState onSuccess() {
      return new Closed(0);
    }

    @Override
    public BreakerState onFailure(Instant now, BreakerSettings s) {
      return new Open(now.plus(s.openDuration()));
    }
  }
}
