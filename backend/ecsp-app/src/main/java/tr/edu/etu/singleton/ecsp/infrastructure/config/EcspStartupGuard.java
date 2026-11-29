package tr.edu.etu.singleton.ecsp.infrastructure.config;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.core.env.Environment;

/** Cross-field and profile rules G1-G10 of section 17.1.10 (G1 warns only). Not pattern code. */
public final class EcspStartupGuard {
  private static final System.Logger LOG = System.getLogger(EcspStartupGuard.class.getName());
  private static final Set<String> LOOPBACK = Set.of("localhost", "127.0.0.1", "::1", "[::1]");
  private static final List<String> NON_SECRET_PREFIXES =
      List.of("ecsp-dev-", "test-", "live-smoke-");
  private static final String ONLY_MODEL = "claude-haiku-5-5"; // DEC-LLM-MODEL

  private final EcspProperties props;
  private final Set<String> profiles;

  public EcspStartupGuard(Environment env, EcspProperties props) {
    this.props = props;
    this.profiles = Set.copyOf(Arrays.asList(env.getActiveProfiles()));
    List<String> v = new ArrayList<>();
    EcspProperties.Llm llm = props.llm();
    URI base = llm.anthropic().baseUrl();
    String host = base.getHost() == null ? "<none>" : base.getHost();
    if (llm.provider() == EcspProperties.Provider.ANTHROPIC
        && !keyFilePresent(Path.of(llm.apiKeyFile()))) // G1
    LOG.log(
          System.Logger.Level.WARNING,
          "event=config.apikey.missing file="
              + Path.of(llm.apiKeyFile()).toAbsolutePath()
              + " the API key file .apikey is missing or empty; real Claude calls will fail with"
              + " ERR-LLM-KEY-MISSING");
    if (profiles.contains("test") && !LOOPBACK.contains(host)) // G2
    v.add("profile test must point ecsp.llm.anthropic.base-url at WireMock, not " + host);
    if (profiles.contains("demo")
        && (!"https".equals(base.getScheme()) // G3
            || nonSecret(props.security().accessToken())
            || nonSecret(props.privacy().hmacKey())))
      v.add(
          "profile demo requires https and real secrets from ECSP_ACCESS_TOKEN /"
              + " ECSP_PII_HMAC_KEY");
    if ((profiles.contains("demo") || profiles.contains("test"))
        && !llm.requestLog().enabled()) // G4
    v.add("ecsp.llm.request-log.enabled must be true in demo and test (AT-03 audit)");
    if (!llm.pricing().containsKey(llm.model())) // G5
    v.add("ecsp.llm.pricing has no entry for model " + llm.model());
    String url = env.getProperty("spring.datasource.url", "");
    if (url.startsWith("jdbc:h2:file:") && !writable(Path.of(props.dataDir()))) // G6
    v.add("ECSP_DATA_DIR " + Path.of(props.dataDir()).toAbsolutePath() + " is not writable");
    if (profiles.contains("demo")
        && (System.getProperty("jdk.httpclient.HttpClient.log") != null // G8
            || System.getProperty("javax.net.debug") != null))
      v.add(
          "JDK HTTP/TLS debug logging would print the API key and payloads; "
              + "remove -Djdk.httpclient.HttpClient.log / -Djavax.net.debug");
    if (profiles.contains("dev") && profiles.contains("demo")) // G9
    v.add("profiles dev and demo are mutually exclusive");
    if (!ONLY_MODEL.equals(llm.model())) // G10
    v.add(
          "ecsp.llm.model must be claude-haiku-5-5 (the only model the project keys can call), got "
              + llm.model());
    if (!v.isEmpty())
      throw new IllegalStateException("ECSP configuration invalid:\n - " + String.join("\n - ", v));
  }

  /** G7 message; EcspAssembly throws the returned exception. */
  public IllegalStateException ocrUnavailable(String reason) {
    return new IllegalStateException(
        "OCR unavailable: "
            + reason
            + ". Install Tesseract 5 + eng/osd (section 17.5)"
            + " or set ECSP_OCR_TESSDATA_PATH, or set ecsp.ocr.enabled=false");
  }

  /** The single event=config.summary line (no secrets). */
  public void logSummary(Path tessdata /* nullable */) {
    EcspProperties.Llm llm = props.llm();
    String efforts =
        stages(llm.stages()).entrySet().stream()
            .map(e -> e.getKey() + ":" + e.getValue().effortOr(llm.effort()))
            .collect(Collectors.joining(","));
    String maxTokens =
        stages(llm.stages()).values().stream()
            .map(m -> Integer.toString(m.maxTokens()))
            .collect(Collectors.joining(","));
    LOG.log(
        System.Logger.Level.INFO,
        "event=config.summary profiles="
            + String.join(",", profiles.stream().sorted().toList())
            + " provider="
            + llm.provider()
            + " baseUrlHost="
            + llm.anthropic().baseUrl().getHost()
            + " model="
            + llm.model()
            + " effort="
            + efforts
            + " maxTokens="
            + maxTokens
            + " transport="
            + llm.anthropic().transport().name().toLowerCase(java.util.Locale.ROOT)
            + " apiKeyFile="
            + (keyFilePresent(Path.of(llm.apiKeyFile())) ? "present" : "missing") // never the value
            + " timeoutMs="
            + llm.timeout().toMillis()
            + " ocr="
            + (props.ocr().enabled() ? "enabled" : "disabled")
            + " tessdata="
            + (tessdata == null ? "none" : tessdata)
            + " ner="
            + (props.anonymization().ner().enabled() ? "enabled" : "disabled")
            + " dataDir="
            + props.dataDir()
            + " budgetUsd="
            + (llm.budgetLimitUsd() == null ? "none" : llm.budgetLimitUsd().toPlainString())
            + " cache="
            + llm.cache().enabled()
            + " breaker="
            + llm.circuit().enabled()
            + " requestLog="
            + llm.requestLog().enabled());
  }

  private static Map<String, EcspProperties.StageModel> stages(EcspProperties.Stages s) {
    Map<String, EcspProperties.StageModel> m = new LinkedHashMap<>();
    m.put("skill-extraction", s.skillExtraction());
    m.put("requirement-matching", s.requirementMatching());
    m.put("rubric-scoring", s.rubricScoring());
    m.put("justification", s.justification());
    return m;
  }

  /** Existence and size only: the key is read lazily by ApiKeyFile on the first real call (DEC-GW-15), never here. */
  private static boolean keyFilePresent(Path file) {
    try {
      return Files.isRegularFile(file) && Files.size(file) > 0;
    } catch (IOException | SecurityException e) {
      return false;
    }
  }

  private static boolean nonSecret(String v) {
    return v != null && NON_SECRET_PREFIXES.stream().anyMatch(v::startsWith);
  }

  private static boolean writable(Path dir) {
    try {
      Files.createDirectories(dir);
      Path probe = Files.createTempFile(dir, ".ecsp-write-probe", ".tmp");
      Files.delete(probe);
      return true;
    } catch (IOException | SecurityException e) {
      return false;
    }
  }
}
