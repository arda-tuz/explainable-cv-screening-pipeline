package tr.edu.etu.singleton.ecsp.e2e.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.slf4j.LoggerFactory;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.context.event.ApplicationPreparedEvent;
import org.springframework.context.ConfigurableApplicationContext;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;
import tr.edu.etu.singleton.ecsp.EcspApplication;
import tr.edu.etu.singleton.ecsp.e2e.support.StandaloneApp;

/**
 * Fail-fast configuration (17.11 OPS-AC-02..06, AC-GW-11, AC-8-21, QA-AC-02): every case starts the real application
 * with {@code SpringApplicationBuilder} outside the TestContext framework (so it registers {@link
 * StandaloneApp.NoTestConfigurations}, 18.2.4) and reads the failure from the exception chain. The three schema cases run
 * the application in a class loader whose first entry is a directory with a broken copy of the pinned files (18.5). No
 * test starts a web server on a fixed port, calls a real LLM or asserts a secret value.
 */
@Tag("e2e")
@Timeout(300)
class ConfigurationFailFastTest {

  private static final AtomicInteger SEQUENCE = new AtomicInteger();
  private static final JsonMapper JSON = JsonMapper.builder().build();

  /** A secret-looking value that must never reach a failure message (17.1.10). */
  private static final String DEV_TOKEN = "ecsp-dev-token-marker-5f0c1d9e7a2b4c6d8e0f";

  private static final String DEV_HMAC = "ecsp-dev-hmac-marker-3a9b7c5d1e8f2a4b6c0d";

  @TempDir Path tmp;

  // ---- OPS-AC-02 ----------------------------------------------------------------------------

  @Test
  void demoProfileWithoutRealSecretsFailsAtStartup() {
    // (a) neither variable set: binding validation names both variables
    String missing = startupFailure(List.of("demo"), Map.of("ecsp.security.access-token", ""));
    assertThat(missing).contains("ECSP_ACCESS_TOKEN").contains("ECSP_PII_HMAC_KEY");

    // (b) the dev constants (they pass the length check): G3, and the message holds no secret value
    String devConstants =
        startupFailure(
            List.of("demo"),
            Map.of(
                "ecsp.security.access-token", DEV_TOKEN,
                "ecsp.privacy.hmac-key", DEV_HMAC));
    assertThat(devConstants)
        .contains(
            "profile demo requires https and real secrets from ECSP_ACCESS_TOKEN /"
                + " ECSP_PII_HMAC_KEY")
        .doesNotContain(DEV_TOKEN)
        .doesNotContain(DEV_HMAC);
  }

  // ---- OPS-AC-03, QA-AC-02 ------------------------------------------------------------------

  @Test
  void testProfileRefusesTheRealAnthropicBaseUrl() {
    String message =
        startupFailure(
            List.of("test"), Map.of("ecsp.llm.anthropic.base-url", "https://api.anthropic.com"));
    assertThat(message)
        .contains(
            "profile test must point ecsp.llm.anthropic.base-url at WireMock, not"
                + " api.anthropic.com");
  }

  // ---- OPS-AC-04 ----------------------------------------------------------------------------

  @Test
  void anUnrelatedProfileLeavesTheProviderUnset() {
    String message =
        startupFailure(
            List.of("foo"),
            Map.of(
                "ecsp.security.access-token", "test-token-0123456789abcdef0123456789abcdef",
                "ecsp.privacy.hmac-key", "test-hmac-key-0123456789abcdef0123456789abcdef"));
    assertThat(message).contains("ecsp.llm.provider is unset");
  }

  // ---- OPS-AC-05, AC-8-21 -------------------------------------------------------------------

  @Test
  void ocrWithoutUsableTessdataFailsWithG7() throws IOException {
    String stated = "OCR unavailable: ";
    String hint = "set ecsp.ocr.enabled=false";
    Path empty = Files.createDirectory(tmp.resolve("empty-tessdata"));
    for (String tessdata : List.of("/nonexistent", empty.toString())) {
      String message =
          startupFailure(
              List.of("test"),
              Map.of("ecsp.ocr.enabled", "true", "ecsp.ocr.tessdata-path", tessdata));
      assertThat(message).as("tessdata-path=%s", tessdata).contains(stated).contains(hint);
    }
  }

  // ---- OPS-AC-06, AC-GW-11 ------------------------------------------------------------------

  /** One startup rule per row: profile, the changed settings and the fragments of the stated message. */
  static Stream<Arguments> invalidSettings() {
    return Stream.of(
        row(
            "model other than claude-haiku-5-5 (G10, G5)",
            "test",
            Map.of("ecsp.llm.model", "claude-haiku-4-5"),
            "ecsp.llm.model must be claude-haiku-5-5 (the only model the project keys can call),"
                + " got claude-haiku-4-5",
            "ecsp.llm.pricing has no entry for model claude-haiku-4-5"),
        row(
            "effort other than high or max",
            "test",
            Map.of("ecsp.llm.effort", "extreme"),
            "ecsp.llm.effort"),
        row(
            "effort xhigh (DEC-LLM-EFFORT)",
            "test",
            Map.of("ecsp.llm.effort", "xhigh"),
            "ecsp.llm.effort",
            "\"high|max\""),
        row(
            "effort medium (DEC-LLM-EFFORT)",
            "test",
            Map.of("ecsp.llm.effort", "medium"),
            "ecsp.llm.effort",
            "\"high|max\""),
        row(
            "effort low (DEC-LLM-EFFORT)",
            "test",
            Map.of("ecsp.llm.effort", "low"),
            "ecsp.llm.effort",
            "\"high|max\""),
        row(
            "stage effort xhigh (DEC-LLM-EFFORT)",
            "test",
            Map.of("ecsp.llm.stages.skill-extraction.effort", "xhigh"),
            "llm.stages.skillExtraction.effort",
            "\"|high|max\""),
        row(
            "stage max-tokens below 1",
            "test",
            Map.of("ecsp.llm.stages.justification.max-tokens", "0"),
            "llm.stages.justification.maxTokens",
            "must be greater than or equal to 1"),
        row(
            "stage max-tokens above the model maximum 128000",
            "test",
            Map.of("ecsp.llm.stages.justification.max-tokens", "128001"),
            "llm.stages.justification.maxTokens",
            "must be less than or equal to 128000"),
        row(
            "unknown transport",
            "test",
            Map.of("ecsp.llm.anthropic.transport", "async"),
            "ecsp.llm.anthropic.transport"),
        row(
            "batch max-wait below poll-interval",
            "test",
            Map.of(
                "ecsp.llm.anthropic.batch.poll-interval", "30s",
                "ecsp.llm.anthropic.batch.max-wait", "10s"),
            "ecsp.llm.anthropic.batch.max-wait must be >= poll-interval"),
        row(
            "gate-per-threshold above per-threshold",
            "test",
            Map.of(
                "ecsp.anonymization.ner.per-threshold", "0.5",
                "ecsp.anonymization.ner.gate-per-threshold", "0.6"),
            "ecsp.anonymization.ner.gate-per-threshold must be <= per-threshold"),
        row(
            "request log off in profile test (G4)",
            "test",
            Map.of("ecsp.llm.request-log.enabled", "false"),
            "ecsp.llm.request-log.enabled must be true in demo and test (AT-03 audit)"),
        row(
            "request log off with the budget layer (GatewayParts)",
            "dev",
            Map.of(
                "ecsp.llm.request-log.enabled", "false",
                "ecsp.llm.budget.max-usd-total", "50"),
            "the budget guard needs the request log as its spend source: "
                + "set ecsp.llm.request-log.enabled=true"),
        row(
            "unknown id in disabled-rules",
            "test",
            Map.of("ecsp.anonymization.disabled-rules", "no-such-rule"),
            "ecsp.anonymization.disabled-rules contains unknown rule ids: [no-such-rule]"),
        row(
            "prompt-version without a prompt file",
            "test",
            Map.of("ecsp.llm.stages.justification.prompt-version", "99"),
            "prompt justification v99 not found"),
        row(
            "two executor threads",
            "test",
            Map.of("ecsp.jobs.executor-threads", "2"),
            "parallel jobs are a stretch goal (NFR-02)"),
        row(
            "retry max-backoff below initial-backoff",
            "test",
            Map.of("ecsp.llm.retry.initial-backoff", "5s", "ecsp.llm.retry.max-backoff", "1s"),
            "ecsp.llm.retry.max-backoff must be >= initial-backoff"));
  }

  private static Arguments row(
      String name, String profile, Map<String, String> props, String... fragments) {
    return Arguments.of(name, profile, props, List.of(fragments));
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("invalidSettings")
  void invalidSettingsStopTheStartup(
      String name, String profile, Map<String, String> props, List<String> fragments) {
    String message = startupFailure(List.of(profile), props);
    assertThat(message).contains(fragments);
  }

  // ---- AC-GW-11 (schema pins), 10.7 ---------------------------------------------------------

  @Test
  void aPinnedSchemaThatIsMissingDifferingOrUsesOneOfStopsTheStartup() throws IOException {
    String lock = classpathText("prompts/prompts.lock");
    String schema = classpathText("schemas/justification.v1.schema.json");
    String ghostPin = "0".repeat(64) + "  schemas/ghost.v1.schema.json\n";

    // (a) pinned in the lock, no file on the classpath
    Path missing = Files.createDirectories(tmp.resolve("missing/prompts"));
    Files.writeString(missing.resolve("prompts.lock"), lock + ghostPin, StandardCharsets.UTF_8);
    assertThat(startupFailureIn(tmp.resolve("missing"), List.of("test"), Map.of()))
        .contains("ERR-PROMPT-LOCK")
        .contains("schemas/ghost.v1.schema.json");

    // (b) the file differs from its pin
    Path differing = Files.createDirectories(tmp.resolve("differing/schemas"));
    Files.writeString(
        differing.resolve("justification.v1.schema.json"), schema + "\n ", StandardCharsets.UTF_8);
    assertThat(startupFailureIn(tmp.resolve("differing"), List.of("test"), Map.of()))
        .contains("ERR-PROMPT-LOCK")
        .contains("schemas/justification.v1.schema.json is not pinned or differs from its pin");

    // (c) a schema with oneOf, honestly re-pinned: the transformer rejects it
    ObjectNode broken = (ObjectNode) JSON.readTree(schema);
    broken.putArray("oneOf").addObject().put("type", "string");
    String brokenText = JSON.writeValueAsString(broken);
    String pin = sha256(brokenText);
    StringBuilder relocked = new StringBuilder();
    for (String line : lock.split("\n"))
      relocked
          .append(
              line.endsWith("  schemas/justification.v1.schema.json")
                  ? pin + "  schemas/justification.v1.schema.json"
                  : line)
          .append('\n');
    Path oneOf = Files.createDirectories(tmp.resolve("oneof"));
    Files.createDirectories(oneOf.resolve("prompts"));
    Files.createDirectories(oneOf.resolve("schemas"));
    Files.writeString(oneOf.resolve("prompts/prompts.lock"), relocked, StandardCharsets.UTF_8);
    Files.writeString(
        oneOf.resolve("schemas/justification.v1.schema.json"), brokenText, StandardCharsets.UTF_8);
    assertThat(startupFailureIn(oneOf, List.of("test"), Map.of())).contains("oneOf");
  }

  // ---- DEC-LLM-EFFORT -----------------------------------------------------------------------

  /**
   * max (evaluation runs) starts next to a stage kept at high; the startup summary names the effort of every stage and
   * reports no budget guard, because none is configured by default.
   */
  @Test
  void effortMaxStartsAndEveryStageEffortIsReported() {
    List<String> lines = new ArrayList<>();
    ListAppender<ILoggingEvent> appender = new ListAppender<>();
    try (ConfigurableApplicationContext context =
        builder(List.of("test"))
            .listeners(
                (ApplicationPreparedEvent e) -> {
                  Logger root = (Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
                  appender.setContext(root.getLoggerContext());
                  appender.start();
                  root.addAppender(appender);
                })
            .run(
                arguments(
                    Map.of(
                        "ecsp.llm.effort", "max",
                        "ecsp.llm.stages.justification.effort", "high")))) {
      assertThat(context.isActive()).isTrue();
    } finally {
      appender.list.forEach(e -> lines.add(e.getFormattedMessage()));
      appender.stop();
    }
    assertThat(lines)
        .anyMatch(
            l ->
                l.contains("event=config.summary")
                    && l.contains("skill-extraction:max")
                    && l.contains("requirement-matching:max")
                    && l.contains("rubric-scoring:max")
                    && l.contains("justification:high")
                    && l.contains("budgetUsd=none")); // no budget guard unless one is set
  }

  // ---- G1, DEC-SECRETS-APIKEY ---------------------------------------------------------------

  @Test
  void aMissingApiKeyFileOnlyWarns() {
    Path absent = tmp.resolve("no-such.apikey");
    List<String> lines = new ArrayList<>();
    ListAppender<ILoggingEvent> appender = new ListAppender<>();
    try (ConfigurableApplicationContext context =
        builder(List.of("test"))
            .listeners(
                (ApplicationPreparedEvent e) -> {
                  Logger root = (Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
                  appender.setContext(root.getLoggerContext());
                  appender.start();
                  root.addAppender(appender);
                })
            .run(arguments(Map.of("ecsp.llm.api-key-file", absent.toString())))) {
      assertThat(context.isActive()).isTrue();
    } finally {
      appender.list.forEach(e -> lines.add(e.getFormattedMessage()));
      appender.stop();
    }
    assertThat(lines)
        .anyMatch(
            l ->
                l.contains("event=config.apikey.missing")
                    && l.contains("the API key file .apikey is missing or empty")
                    && l.contains("no-such.apikey"));
    assertThat(lines)
        .anyMatch(l -> l.contains("event=config.summary") && l.contains("apiKeyFile=missing"));
  }

  // ---- helpers ------------------------------------------------------------------------------

  /** Starts the application with the profiles and the extra properties; the start must fail. Returns every cause message. */
  private static String startupFailure(List<String> profiles, Map<String, String> props) {
    try {
      builder(profiles).run(arguments(props)).close();
    } catch (RuntimeException e) {
      return chain(e);
    }
    return fail("the application started with %s %s, expected a startup failure", profiles, props);
  }

  /** As {@link #startupFailure} in a class loader that serves {@code overrides} before the classpath. */
  private static String startupFailureIn(
      Path overrides, List<String> profiles, Map<String, String> props) {
    List<URL> urls = new ArrayList<>();
    try {
      urls.add(overrides.toUri().toURL());
      for (String entry : System.getProperty("java.class.path").split(File.pathSeparator))
        urls.add(Path.of(entry).toUri().toURL());
    } catch (IOException e) {
      throw new IllegalStateException(e);
    }
    Thread thread = Thread.currentThread();
    ClassLoader previous = thread.getContextClassLoader();
    try (URLClassLoader loader =
        new URLClassLoader(urls.toArray(URL[]::new), ClassLoader.getPlatformClassLoader())) {
      thread.setContextClassLoader(loader);
      @SuppressWarnings("unchecked")
      Consumer<String[]> starter =
          (Consumer<String[]>)
              loader
                  .loadClass(IsolatedStarter.class.getName())
                  .getDeclaredConstructor()
                  .newInstance();
      try {
        starter.accept(arguments(props, profiles).toArray(String[]::new));
        return fail("the application started with the broken copy in %s", overrides);
      } catch (RuntimeException e) {
        return chain(e);
      }
    } catch (ReflectiveOperationException | IOException e) {
      throw new IllegalStateException(e);
    } finally {
      thread.setContextClassLoader(previous);
    }
  }

  /** The application of the failing cases: its own H2 name, OCR and NER off (the rule under test is another one). */
  private static SpringApplicationBuilder builder(List<String> profiles) {
    return new SpringApplicationBuilder(EcspApplication.class)
        .profiles(profiles.toArray(String[]::new))
        .initializers(
            c ->
                c.getBeanFactory()
                    .registerSingleton(
                        "ecspNoTestConfigurations", new StandaloneApp.NoTestConfigurations()));
  }

  private static String[] arguments(Map<String, String> props) {
    return arguments(props, List.of()).toArray(String[]::new);
  }

  private static List<String> arguments(Map<String, String> props, List<String> profiles) {
    Map<String, String> all = new LinkedHashMap<>();
    all.put("server.port", "0");
    all.put(
        "spring.datasource.url",
        "jdbc:h2:mem:ecsp-config-" + SEQUENCE.incrementAndGet() + ";DB_CLOSE_DELAY=-1");
    all.put("ecsp.ocr.enabled", "false");
    all.put("ecsp.anonymization.ner.enabled", "false");
    all.putAll(props);
    List<String> args = new ArrayList<>();
    all.forEach((k, v) -> args.add("--" + k + "=" + v));
    if (!profiles.isEmpty()) args.add("--spring.profiles.active=" + String.join(",", profiles));
    return args;
  }

  private static String chain(Throwable t) {
    StringBuilder b = new StringBuilder();
    for (Throwable c = t; c != null && b.length() < 200_000; c = c.getCause())
      b.append(c.getClass().getName()).append(": ").append(c.getMessage()).append('\n');
    return b.toString();
  }

  private static String classpathText(String resource) throws IOException {
    try (InputStream in =
        ConfigurationFailFastTest.class.getClassLoader().getResourceAsStream(resource)) {
      assertThat(in).as(resource).isNotNull();
      return new String(in.readAllBytes(), StandardCharsets.UTF_8);
    }
  }

  private static String sha256(String text) {
    try {
      return HexFormat.of()
          .formatHex(
              MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
    } catch (java.security.NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }

  /**
   * Loaded by the isolated class loader (public no-argument constructor, JDK interface), so that {@code
   * SchemaFiles.class.getClassLoader()} is the loader with the broken copy in front.
   */
  public static final class IsolatedStarter implements Consumer<String[]> {
    @Override
    public void accept(String[] args) {
      builder(List.of())
          .web(WebApplicationType.NONE)
          .run(args)
          .close(); // a second Tomcat in one JVM fails on its URL handler factory
    }
  }
}
