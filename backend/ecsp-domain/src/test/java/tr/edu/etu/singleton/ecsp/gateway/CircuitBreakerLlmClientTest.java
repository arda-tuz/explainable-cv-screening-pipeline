package tr.edu.etu.singleton.ecsp.gateway;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;
import tr.edu.etu.singleton.ecsp.port.LlmBudgetExhaustedException;
import tr.edu.etu.singleton.ecsp.port.LlmClient;
import tr.edu.etu.singleton.ecsp.port.LlmException;
import tr.edu.etu.singleton.ecsp.port.LlmInvalidOutputException;
import tr.edu.etu.singleton.ecsp.port.LlmRequest;
import tr.edu.etu.singleton.ecsp.port.LlmResponse;
import tr.edu.etu.singleton.ecsp.port.LlmTruncatedException;
import tr.edu.etu.singleton.ecsp.port.LlmUnavailableException;
import tr.edu.etu.singleton.ecsp.testkit.MutableTestClock;
import tr.edu.etu.singleton.ecsp.testkit.ScriptedLlmClient;

/** Demonstrates PAT-19 Circuit Breaker. */
class CircuitBreakerLlmClientTest {

  private static final Instant START = Instant.parse("2026-11-02T09:00:00Z");
  private static final BreakerSettings SETTINGS = new BreakerSettings(3, Duration.ofSeconds(60));
  private static final LlmRequest REQUEST = ScriptedLlmClient.question(new ApplicationId(1), 4096);

  private final MutableTestClock clock = new MutableTestClock(START);
  private final ScriptedLlmClient inner = new ScriptedLlmClient();
  private final CircuitBreakerLlmClient breaker =
      new CircuitBreakerLlmClient(inner, SETTINGS, clock);

  @Test
  void opensAfterThresholdAndFailsFastWithoutCallingInner() {
    for (int i = 0; i < 3; i++) inner.fails(unavailable());

    for (int i = 0; i < 3; i++) assertErrorCode(call(), "ERR-LLM-UNAVAILABLE");

    assertThat(breaker.llmAvailable()).isFalse();
    assertCircuitOpen(call());
    assertThat(inner.requests()).hasSize(3); // the 4th call never reached inner
  }

  @Test
  void trialAfterOpenDurationClosesOnSuccess() {
    open();
    clock.advance(SETTINGS.openDuration());
    inner.answers("{}").fails(unavailable()).fails(unavailable());

    assertThat(breaker.complete(REQUEST).json()).isEqualTo("{}"); // the trial is passed
    assertThat(inner.requests()).hasSize(4);
    // Closed(0): two new failures stay below the threshold of three
    assertErrorCode(call(), "ERR-LLM-UNAVAILABLE");
    assertErrorCode(call(), "ERR-LLM-UNAVAILABLE");
    assertThat(breaker.llmAvailable()).isTrue();
  }

  @Test
  void failedTrialOpensAgain() {
    open();
    clock.advance(SETTINGS.openDuration());
    inner.fails(unavailable());

    assertErrorCode(call(), "ERR-LLM-UNAVAILABLE"); // the trial reached inner and failed
    assertThat(inner.requests()).hasSize(4);
    assertThat(breaker.llmAvailable()).isFalse();
    assertCircuitOpen(call());
    assertThat(inner.requests()).hasSize(4);
  }

  record Row(String name, LlmException failure) {
    @Override
    public String toString() {
      return name;
    }
  }

  static Stream<Row> notHealthFailures() {
    return Stream.of(
        new Row("budget exhausted", new LlmBudgetExhaustedException("ERR-LLM-BUDGET-EXHAUSTED")),
        new Row("refusal", new LlmInvalidOutputException("ERR-LLM-REFUSED", "REFUSED", List.of())),
        new Row("truncation", new LlmTruncatedException(List.of())));
  }

  @ParameterizedTest
  @MethodSource("notHealthFailures")
  void budgetAndInvalidOutputNeverCountAsFailures(Row row) {
    for (int i = 0; i < 5; i++) inner.fails(row.failure());

    for (int i = 0; i < 5; i++) assertErrorCode(call(), row.failure().errorCode());

    assertThat(breaker.llmAvailable()).isTrue();
    assertThat(inner.requests()).hasSize(5); // every call reached inner
  }

  @Test
  void budgetRefusalLeavesTheFailureCountUnchanged() {
    inner
        .fails(unavailable())
        .fails(unavailable())
        .fails(new LlmBudgetExhaustedException("ERR-LLM-BUDGET-EXHAUSTED"))
        .fails(unavailable());

    for (int i = 0; i < 4; i++) call();

    assertThat(breaker.llmAvailable()).isFalse(); // 2 + 1 failures: the budget did not reset them
  }

  @Test
  void availabilityFollowsTheState() {
    assertThat(breaker.llmAvailable()).as("Closed(0)").isTrue();
    open();
    assertThat(breaker.llmAvailable()).as("Open, now < until").isFalse();
    clock.advance(SETTINGS.openDuration().minusMillis(1));
    assertThat(breaker.llmAvailable()).as("Open, 1 ms before until").isFalse();
    clock.advance(Duration.ofMillis(1));
    assertThat(breaker.llmAvailable()).as("Open, now >= until: HalfOpen").isTrue();
    inner.answers("{}");
    breaker.complete(REQUEST);
    assertThat(breaker.llmAvailable()).as("Closed(0) after the trial").isTrue();
  }

  @Test
  void availabilityIsTrueWhileTheTrialRunsInHalfOpen() {
    ProbingClient probe = new ProbingClient();
    CircuitBreakerLlmClient probed = new CircuitBreakerLlmClient(probe, SETTINGS, clock);
    probe.breaker = probed;
    for (int i = 0; i < 3; i++)
      catchThrowableOfType(LlmException.class, () -> probed.complete(REQUEST)); // Open
    assertThat(probed.llmAvailable()).isFalse();
    clock.advance(SETTINGS.openDuration());

    probed.complete(REQUEST); // the trial: the state is HalfOpen while inner runs

    assertThat(probe.availableDuringCall).containsExactly(true);
  }

  /** Fails three times, then answers and records what the breaker reports during that call. */
  private static final class ProbingClient implements LlmClient {
    CircuitBreakerLlmClient breaker;
    final List<Boolean> availableDuringCall = new ArrayList<>();
    int calls;

    @Override
    public LlmResponse complete(LlmRequest request) {
      if (++calls <= 3) throw unavailable();
      availableDuringCall.add(breaker.llmAvailable());
      return new LlmResponse("{}", ScriptedLlmClient.paid(request, "{}"));
    }
  }

  private void open() {
    for (int i = 0; i < 3; i++) inner.fails(unavailable());
    for (int i = 0; i < 3; i++) call();
    assertThat(breaker.llmAvailable()).isFalse();
  }

  private LlmException call() {
    return catchThrowableOfType(LlmException.class, () -> breaker.complete(REQUEST));
  }

  private static void assertErrorCode(LlmException e, String code) {
    assertThat(e).isNotNull();
    assertThat(e.errorCode()).isEqualTo(code);
  }

  /** Rule 4 of 4.23: the fail-fast reaches the pipeline as an LlmUnavailableException. */
  private static void assertCircuitOpen(LlmException e) {
    assertThat(e).isInstanceOf(LlmUnavailableException.class);
    assertThat(e.errorCode()).isEqualTo("ERR-LLM-CIRCUIT-OPEN");
    assertThat(e.attempts()).isEmpty(); // no attempt recorded, cost 0
  }

  private static LlmUnavailableException unavailable() {
    return new LlmUnavailableException("ERR-LLM-UNAVAILABLE");
  }
}
