package tr.edu.etu.singleton.ecsp.gateway;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import tr.edu.etu.singleton.ecsp.anonymization.Clearance;
import tr.edu.etu.singleton.ecsp.anonymization.PiiFingerprints;
import tr.edu.etu.singleton.ecsp.anonymization.PrivacyGate;
import tr.edu.etu.singleton.ecsp.anonymization.PrivacyScope;
import tr.edu.etu.singleton.ecsp.anonymization.SanitizedText;
import tr.edu.etu.singleton.ecsp.anonymization.rules.DictionarySource;
import tr.edu.etu.singleton.ecsp.anonymization.rules.Leaves;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;
import tr.edu.etu.singleton.ecsp.kernel.Fingerprinter;
import tr.edu.etu.singleton.ecsp.kernel.Stage;
import tr.edu.etu.singleton.ecsp.port.LlmAvailability;
import tr.edu.etu.singleton.ecsp.port.LlmBudgetExhaustedException;
import tr.edu.etu.singleton.ecsp.port.LlmCacheStore;
import tr.edu.etu.singleton.ecsp.port.LlmClient;
import tr.edu.etu.singleton.ecsp.port.LlmRequest;
import tr.edu.etu.singleton.ecsp.port.LlmRequestLog;
import tr.edu.etu.singleton.ecsp.port.LlmResponse;
import tr.edu.etu.singleton.ecsp.port.LlmSchemaViolationException;
import tr.edu.etu.singleton.ecsp.port.LlmTransientException;
import tr.edu.etu.singleton.ecsp.port.ModelCatalog;
import tr.edu.etu.singleton.ecsp.port.ModelSelection;
import tr.edu.etu.singleton.ecsp.port.PiiLeakBlockedException;
import tr.edu.etu.singleton.ecsp.port.PriceTable;
import tr.edu.etu.singleton.ecsp.port.PromptRenderer;
import tr.edu.etu.singleton.ecsp.port.PromptTemplate;
import tr.edu.etu.singleton.ecsp.port.PromptVariable;
import tr.edu.etu.singleton.ecsp.port.ResponseSchemaValidator;
import tr.edu.etu.singleton.ecsp.port.Sleeper;
import tr.edu.etu.singleton.ecsp.port.SpendLedger;
import tr.edu.etu.singleton.ecsp.spec.Violation;
import tr.edu.etu.singleton.ecsp.testkit.ScriptedLlmClient;

/** Demonstrates PAT-08 Decorator; PAT-21 Sanitized Channel; PAT-14 Abstract Factory (consumer side); H-3; Composition Root. */
class LlmGatewayAssemblerTest {

  private static final List<Class<?>> FULL_CHAIN =
      List.of(
          PiiGuardLlmClient.class,
          CachingLlmClient.class,
          BudgetGuardLlmClient.class,
          SchemaValidatingLlmClient.class,
          CircuitBreakerLlmClient.class,
          RetryingLlmClient.class,
          RequestLoggingLlmClient.class,
          ScriptedLlmClient.class);

  private static final Fingerprinter FINGERPRINTER =
      new Fingerprinter("test-only-key-test-only-key-test-only");
  private static final PrivacyGate GATE =
      PrivacyGate.standard(
          Leaves.standard(new EmptyDictionaries()), // only the receipt can match a name
          FINGERPRINTER,
          List.of(),
          0.3);
  private static final ApplicationId APP_A = new ApplicationId(1);
  private static final ApplicationId APP_B = new ApplicationId(2);
  private static final String INVALID_JSON = "{\"invalid\":true}";

  private final ScriptedLlmClient transport = new ScriptedLlmClient();
  private final InMemoryCache cache = new InMemoryCache();
  private final InMemoryLog log = new InMemoryLog();
  private final MutableLedger ledger = new MutableLedger();
  private final RecordingSleeper sleeper = new RecordingSleeper();

  // (a) the assembled chain's class order equals 10.4.1

  @Test
  void assembledChainOrderEqualsTheTable() {
    LlmGateway gateway = LlmGatewayAssembler.assemble(new RecordingFactory(transport), parts());

    assertThat(chainOf(gateway.client())).isEqualTo(FULL_CHAIN);
    assertThat(gateway.availability()).isInstanceOf(CircuitBreakerLlmClient.class);
  }

  // (b) disabling an optional part removes exactly that link and never reorders the rest

  record Row(String name, UnaryOperator<GatewayParts> disable, Class<?> removed) {
    @Override
    public String toString() {
      return name;
    }
  }

  static Stream<Row> optionalLinks() {
    return Stream.of(
        new Row(
            "cache",
            p -> with(p, null, p.budget(), p.breaker(), p.requestLog()),
            CachingLlmClient.class),
        new Row(
            "budget",
            p -> with(p, p.cache(), null, p.breaker(), p.requestLog()),
            BudgetGuardLlmClient.class),
        new Row(
            "breaker",
            p -> with(p, p.cache(), p.budget(), null, p.requestLog()),
            CircuitBreakerLlmClient.class));
  }

  @ParameterizedTest
  @MethodSource("optionalLinks")
  void disablingAPartRemovesExactlyThatLink(Row row) {
    LlmGateway gateway =
        LlmGatewayAssembler.assemble(new RecordingFactory(transport), row.disable().apply(parts()));

    List<Class<?>> expected = new ArrayList<>(FULL_CHAIN);
    expected.remove(row.removed());
    assertThat(chainOf(gateway.client())).isEqualTo(expected);
  }

  @Test
  void withoutBreakerTheAvailabilityIsAlways() {
    GatewayParts p = parts();
    LlmGateway gateway =
        LlmGatewayAssembler.assemble(
            new RecordingFactory(transport), with(p, p.cache(), p.budget(), null, p.requestLog()));

    assertThat(gateway.availability()).isSameAs(LlmAvailability.ALWAYS);
  }

  @Test
  void requestLogIsRemovableOnlyTogetherWithTheBudget() {
    GatewayParts p = parts();

    assertThatThrownBy(() -> with(p, p.cache(), p.budget(), p.breaker(), null))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("ecsp.llm.request-log.enabled=true"); // DEC-GW-04

    LlmGateway gateway =
        LlmGatewayAssembler.assemble(
            new RecordingFactory(transport), with(p, p.cache(), null, p.breaker(), null));
    List<Class<?>> expected = new ArrayList<>(FULL_CHAIN);
    expected.remove(BudgetGuardLlmClient.class);
    expected.remove(RequestLoggingLlmClient.class);
    assertThat(chainOf(gateway.client())).isEqualTo(expected);
  }

  // (c) cache above budget: a cache hit is free and served while the budget is exhausted

  @Test
  void cacheHitServedWhileBudgetExhausted() {
    LlmClient client =
        LlmGatewayAssembler.assemble(new RecordingFactory(transport), parts()).client();
    LlmRequest cached = request(APP_A, "list the skills");
    transport.answers("{\"skills\":[]}");
    client.complete(cached);

    ledger.total = new BigDecimal("1.00"); // = the limit: exhausted
    LlmResponse hit = client.complete(cached);

    assertThat(hit.metadata().servedFromCache()).isTrue();
    assertThat(hit.metadata().costUsd()).isEqualByComparingTo(BigDecimal.ZERO);
    assertThatThrownBy(() -> client.complete(request(APP_A, "list the tools")))
        .isInstanceOfSatisfying(
            LlmBudgetExhaustedException.class,
            e -> assertThat(e.errorCode()).isEqualTo("ERR-LLM-BUDGET-EXHAUSTED"));
    assertThat(transport.requests())
        .hasSize(1); // neither the hit nor the refusal reached the transport
  }

  // cache above schema validation: a schema-invalid answer is never stored

  @Test
  void schemaInvalidAnswerIsNotCached() {
    LlmClient client =
        LlmGatewayAssembler.assemble(new RecordingFactory(transport), parts()).client();
    LlmRequest q = request(APP_A, "list the skills");
    transport.answers(INVALID_JSON).answers("{\"skills\":[]}");

    assertThatThrownBy(() -> client.complete(q)).isInstanceOf(LlmSchemaViolationException.class);
    assertThat(cache.entries).isEmpty();
    assertThat(client.complete(q).metadata().servedFromCache()).isFalse();
    assertThat(transport.requests()).hasSize(2);
  }

  // (d) retry below the breaker and above the request log: waits 10 ms, 20 ms

  @Test
  void transientFailureIsRetriedWithRecordedWaits() {
    LlmClient client =
        LlmGatewayAssembler.assemble(new RecordingFactory(transport), parts()).client();
    transport
        .fails(new LlmTransientException("ERR-LLM-HTTP-529", null))
        .fails(new LlmTransientException("ERR-LLM-HTTP-529", null))
        .answers("{\"skills\":[]}");

    LlmResponse response = client.complete(request(APP_A, "list the skills"));

    assertThat(sleeper.waits).containsExactly(Duration.ofMillis(10), Duration.ofMillis(20));
    assertThat(response.metadata().attempts()).isEqualTo(3);
    assertThat(transport.requests()).hasSize(3);
    assertThat(log.entries).hasSize(3); // one row per physical attempt
  }

  // (e) provenance: a value minted for application B in a request of application A

  @Test
  void foreignCandidateValueIsBlockedBeforeTheCache() {
    LlmClient client =
        LlmGatewayAssembler.assemble(new RecordingFactory(transport), parts()).client();
    LlmRequest forged =
        request(APP_A, GATE.mintDerived(scope(APP_B), "Java, SQL"), postingText("Java"));

    assertThatThrownBy(() -> client.complete(forged))
        .isInstanceOfSatisfying(
            PiiLeakBlockedException.class,
            e -> {
              assertThat(e.errorCode()).isEqualTo("ERR-PII-PROVENANCE");
              assertThat(e.variable()).isEqualTo("cv_text");
              assertThat(e.ruleIds()).isEmpty();
            });
    assertThat(cache.lookups).isZero();
    assertThat(ledger.reads).isZero();
    assertThat(transport.requests()).isEmpty();
    assertThat(log.entries).isEmpty(); // 10.4.3 rule 3: no lookup, no budget read, no log row
  }

  // (f) the egress scan covers Candidate variables only

  @Test
  void removedNameInCandidateVariableIsBlocked() {
    LlmClient client =
        LlmGatewayAssembler.assemble(new RecordingFactory(transport), parts()).client();
    LlmRequest leaking =
        request(
            APP_A,
            GATE.mintDerived(scope(APP_A), "Worked with Mary Carter on the billing service."),
            postingText("Java"));

    assertThatThrownBy(() -> client.complete(leaking))
        .isInstanceOfSatisfying(
            PiiLeakBlockedException.class,
            e -> {
              assertThat(e.errorCode()).isEqualTo("ERR-PII-BLOCKED");
              assertThat(e.variable()).isEqualTo("cv_text");
              assertThat(e.ruleIds()).containsExactly("receipt-name"); // the removed-name receipt
              assertThat(e.getMessage()).doesNotContainIgnoringCase("mary");
            });
    assertThat(cache.lookups).isZero();
    assertThat(ledger.reads).isZero();
    assertThat(transport.requests()).isEmpty();
    assertThat(log.entries).isEmpty(); // 10.4.3 rule 3: no lookup, no budget read, no log row
  }

  @Test
  void trustedPostingVariableIsNotScanned() {
    LlmClient client =
        LlmGatewayAssembler.assemble(new RecordingFactory(transport), parts()).client();
    LlmRequest posting =
        request(
            APP_A,
            GATE.mintDerived(scope(APP_A), "Built the billing service."),
            postingText("Send questions to hr@company.com."));
    transport.answers("{\"skills\":[]}");

    assertThat(client.complete(posting).json()).isEqualTo("{\"skills\":[]}");
    assertThat(transport.requests()).hasSize(1);
  }

  // ---- helpers ----

  private GatewayParts parts() {
    return new GatewayParts(
        GATE,
        new FixedValidator(),
        new RetrySettings(
            3, Duration.ofMillis(10), Duration.ofMillis(50), 0.0, Duration.ofSeconds(1)),
        sleeper,
        new Random(0),
        Clock.fixed(Instant.parse("2026-11-02T09:00:00Z"), ZoneOffset.UTC),
        ledger,
        cache,
        new BudgetSettings(new BigDecimal("1.00")),
        new BreakerSettings(3, Duration.ofSeconds(60)),
        log);
  }

  private static GatewayParts with(
      GatewayParts p,
      LlmCacheStore cache,
      BudgetSettings budget,
      BreakerSettings breaker,
      LlmRequestLog requestLog) {
    return new GatewayParts(
        p.privacyGate(),
        p.schemaValidator(),
        p.retry(),
        p.sleeper(),
        p.random(),
        p.clock(),
        p.spendLedger(),
        cache,
        budget,
        breaker,
        requestLog);
  }

  /** Walks `inner` from the outermost link to the transport (protected field, same package). */
  private static List<Class<?>> chainOf(LlmClient client) {
    List<Class<?>> chain = new ArrayList<>();
    LlmClient c = client;
    while (c instanceof LlmClientDecorator d) {
      chain.add(d.getClass());
      c = d.inner;
    }
    chain.add(c.getClass());
    return chain;
  }

  private static PrivacyScope scope(ApplicationId owner) {
    return new PrivacyScope(
        owner, new PiiFingerprints(Set.of(FINGERPRINTER.hmacHex("mary carter"))), Clearance.none());
  }

  private static PromptVariable.Trusted postingText(String text) {
    return new PromptVariable.Trusted("posting", text, PromptVariable.TrustedOrigin.POSTING);
  }

  /** A request with only a Java-derived variable (no candidate data). */
  private static LlmRequest request(ApplicationId app, String task) {
    PromptTemplate template =
        new PromptTemplate(
            "skill-extraction",
            1,
            Stage.SKILL_EXTRACTION,
            "skill-extraction.v1",
            "test question",
            "Extract the skills.",
            "Task: {{task}}",
            Set.of("task"),
            Set.of());
    return LlmRequest.of(
        app,
        Stage.SKILL_EXTRACTION,
        template,
        new PromptRenderer()
            .render(
                template,
                List.of(
                    new PromptVariable.Trusted(
                        "task", task, PromptVariable.TrustedOrigin.JAVA_DERIVED))),
        new ModelSelection("fake", "claude-haiku-5-5", "high", 4096));
  }

  /** A request with one Candidate variable `cv_text` and one Trusted(POSTING) variable `posting`. */
  private static LlmRequest request(
      ApplicationId app, SanitizedText cv, PromptVariable.Trusted posting) {
    PromptTemplate template =
        new PromptTemplate(
            "requirement-matching",
            1,
            Stage.MATCHING,
            "requirement-matching.v1",
            "test question",
            "Match the requirements.",
            "Posting: {{posting}}\nCV: {{cv_text}}",
            Set.of("posting", "cv_text"),
            Set.of("cv_text"));
    return LlmRequest.of(
        app,
        Stage.MATCHING,
        template,
        new PromptRenderer()
            .render(template, List.of(posting, new PromptVariable.Candidate("cv_text", cv))),
        new ModelSelection("fake", "claude-haiku-5-5", "high", 4096));
  }

  /** The provider family seen from the consumer side (PAT-14): only the transport is used here. */
  private static final class RecordingFactory implements LlmProviderFactory {
    private final LlmClient transport;

    RecordingFactory(LlmClient transport) {
      this.transport = transport;
    }

    @Override
    public String providerId() {
      return "fake";
    }

    @Override
    public LlmClient createTransport() {
      return transport;
    }

    @Override
    public ModelCatalog createModelCatalog() {
      throw new UnsupportedOperationException("not used by the assembler");
    }

    @Override
    public PriceTable createPriceTable() {
      throw new UnsupportedOperationException("not used by the assembler");
    }
  }

  private static final class InMemoryCache implements LlmCacheStore {
    final Map<String, LlmResponse> entries = new HashMap<>();
    int lookups;

    @Override
    public Optional<LlmResponse> find(String key) {
      lookups++;
      return Optional.ofNullable(entries.get(key));
    }

    @Override
    public void put(String key, LlmResponse response) {
      entries.putIfAbsent(key, response);
    }
  }

  private static final class InMemoryLog implements LlmRequestLog {
    final List<Entry> entries = new ArrayList<>();

    @Override
    public void append(Entry entry) {
      entries.add(entry);
    }
  }

  private static final class MutableLedger implements SpendLedger {
    BigDecimal total = BigDecimal.ZERO;
    int reads;

    @Override
    public BigDecimal totalUsd() {
      reads++;
      return total;
    }
  }

  private static final class RecordingSleeper implements Sleeper {
    final List<Duration> waits = new ArrayList<>();

    @Override
    public void sleep(Duration duration) {
      waits.add(duration);
    }
  }

  private static final class EmptyDictionaries implements DictionarySource {
    @Override
    public List<String> lines(String resourceName) {
      return List.of();
    }
  }

  /** Accepts every answer except INVALID_JSON. */
  private static final class FixedValidator implements ResponseSchemaValidator {
    @Override
    public List<Violation> validate(String schemaId, String json) {
      return INVALID_JSON.equals(json)
          ? List.of(new Violation("SCHEMA_TYPE", "$.invalid", "unexpected property", null))
          : List.of();
    }
  }
}
