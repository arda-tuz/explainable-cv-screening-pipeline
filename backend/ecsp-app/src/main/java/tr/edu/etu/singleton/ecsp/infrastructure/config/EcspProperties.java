package tr.edu.etu.singleton.ecsp.infrastructure.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.hibernate.validator.constraints.time.DurationMax;
import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** Typed, validated view of every ecsp.* key (section 17.1.3). Not pattern code. Immutable. */
@Validated
@ConfigurationProperties(prefix = "ecsp")
public record EcspProperties(
    @NotBlank String dataDir,
    @Valid @NotNull Security security,
    @Valid @NotNull Upload upload,
    @Valid @NotNull Ocr ocr,
    @Valid @NotNull Privacy privacy,
    @Valid @NotNull Anonymization anonymization,
    @Valid @NotNull Llm llm,
    @Valid @NotNull Jobs jobs) {

  public record Security(
      @NotBlank(message = "set ECSP_ACCESS_TOKEN (generate: openssl rand -hex 32)")
          @Size(min = 32, max = 256, message = "ECSP_ACCESS_TOKEN must be 32..256 characters")
          String accessToken) {
    @Override
    public String toString() {
      return "Security[accessToken=***]";
    }
  }

  public record Upload(@Min(1) @Max(10_485_760) long maxFileBytes, @Min(1) @Max(10) int maxPages) {}

  public record Ocr(
      boolean enabled,
      String tessdataPath, // blank = auto-detect (17.5.3)
      @NotBlank @Pattern(regexp = "[a-z_]{3,8}(\\+[a-z_]{3,8})*") String languages,
      @Min(150) @Max(600) int dpi,
      @DecimalMin("0") @DecimalMax("100") double confidenceThreshold,
      @Min(0) @Max(10_000) int minWordsPerPage,
      @Min(1) @Max(10_000) int minTotalLetters,
      @Min(1) @Max(10_000) int minTextCharsPerPage,
      @Min(1) @Max(4) int maxConcurrency,
      @NotNull @DurationMin(seconds = 5) @DurationMax(minutes = 10) Duration pageTimeout) {}

  public record Privacy(
      @NotBlank(message = "set ECSP_PII_HMAC_KEY (generate: openssl rand -hex 32)")
          @Size(min = 32, max = 256, message = "ECSP_PII_HMAC_KEY must be 32..256 characters")
          String hmacKey) {
    @Override
    public String toString() {
      return "Privacy[hmacKey=***]";
    }
  }

  public record Anonymization(
      @NotNull List<@NotBlank String> disabledRules, @Valid @NotNull Ner ner) {
    public Anonymization {
      disabledRules = List.copyOf(disabledRules);
    }
  }

  public record Ner(
      boolean enabled,
      @NotBlank String modelsDir, // missing files = degraded mode, never a startup error
      @DecimalMin("0.0") @DecimalMax("1.0") double perThreshold,
      @DecimalMin("0.0") @DecimalMax("1.0") double gatePerThreshold,
      @NotNull @DurationMin(seconds = 5) @DurationMax(minutes = 10) Duration timeout) {
    @AssertTrue(message = "ecsp.anonymization.ner.gate-per-threshold must be <= per-threshold")
    public boolean isGateThresholdLower() {
      return gatePerThreshold <= perThreshold;
    }
  }

  public enum Provider {
    ANTHROPIC,
    FAKE
  } // binds from "anthropic" / "fake" (lenient enum binding)

  public record Llm(
      @NotNull(
              message =
                  "ecsp.llm.provider is unset: start with spring.profiles.active=dev, demo or test")
          Provider provider,
      @NotBlank String model, // must be claude-haiku-5-5 (G10)
      @NotBlank String apiKeyFile, // a path, not a secret (DEC-SECRETS-APIKEY)
      @NotBlank @Pattern(regexp = "high|max") String effort, // DEC-LLM-EFFORT
      @Valid @NotNull Anthropic anthropic,
      @NotNull @DurationMin(seconds = 1) @DurationMax(minutes = 10) Duration timeout,
      @NotNull @DurationMin(seconds = 1) @DurationMax(seconds = 60) Duration connectTimeout,
      @Valid @NotNull Retry retry,
      @Valid @NotNull Toggle cache,
      @Valid @NotNull Toggle requestLog,
      @Valid @NotNull Toggle promptCache,
      @Valid Budget budget, // absent = no budget guard layer (owner 2026-11-29)
      @Valid @NotNull Circuit circuit,
      @Valid @NotNull Fake fake,
      @Valid @NotNull Stages stages,
      @NotEmpty @Size(max = 1, message = "ecsp.llm.pricing has exactly one entry, claude-haiku-5-5")
          Map<String, @Valid @NotNull Price> pricing) {
    public Llm {
      pricing = Map.copyOf(pricing);
    }

    /** The configured spend limit, or null: ECSP installs the budget guard only when one is set. */
    public BigDecimal budgetLimitUsd() {
      return budget == null ? null : budget.maxUsdTotal();
    }
  }

  public enum Transport {
    SYNC,
    BATCH
  } // binds from "sync" / "batch"; -> ClaudeSettings.Transport (10.6.1)

  public record Anthropic(
      @NotNull URI baseUrl,
      @NotBlank String apiVersion, // no key field: the key never enters EcspProperties
      @NotNull Transport transport, // sync (default) | batch (EvalRunner only, DEC-GW-16)
      @Valid @NotNull Batch batch) {}

  public record Batch(
      @NotNull @DurationMin(millis = 1) @DurationMax(hours = 24) Duration pollInterval,
      @NotNull @DurationMin(millis = 1) @DurationMax(hours = 24) Duration maxWait) {
    @AssertTrue(message = "ecsp.llm.anthropic.batch.max-wait must be >= poll-interval")
    public boolean isMaxWaitAtLeastPoll() {
      return pollInterval == null || maxWait == null || maxWait.compareTo(pollInterval) >= 0;
    }
  }

  public record Retry(
      @Min(1) @Max(5) int maxAttempts,
      @NotNull @DurationMin(millis = 1) @DurationMax(seconds = 10) Duration initialBackoff,
      @NotNull @DurationMin(millis = 1) @DurationMax(seconds = 60) Duration maxBackoff,
      @DecimalMin("0.0") @DecimalMax("0.5") double jitter) {
    @AssertTrue(message = "ecsp.llm.retry.max-backoff must be >= initial-backoff")
    public boolean isBackoffOrdered() {
      return initialBackoff == null
          || maxBackoff == null
          || maxBackoff.compareTo(initialBackoff) >= 0;
    }
  }

  public record Toggle(boolean enabled) {}

  public record Budget(@DecimalMin("0") BigDecimal maxUsdTotal) {} // opt-in, no default

  public record Circuit(
      boolean enabled,
      @Min(1) @Max(20) int failureThreshold,
      @NotNull @DurationMin(seconds = 1) @DurationMax(minutes = 30) Duration openDuration) {}

  public record Fake(
      @NotNull @DurationMin(millis = 0) @DurationMax(seconds = 10) Duration simulatedLatency) {}

  public record Stages(
      @Valid @NotNull StageModel skillExtraction,
      @Valid @NotNull StageModel requirementMatching,
      @Valid @NotNull StageModel rubricScoring,
      @Valid @NotNull StageModel justification) {
    public List<StageModel> all() {
      return List.of(skillExtraction, requirementMatching, rubricScoring, justification);
    }
  }

  public record StageModel(
      @Pattern(regexp = "|high|max") String effort, // "" = inherit ecsp.llm.effort
      @Min(1) @Max(128_000) int maxTokens, // the API range of claude-haiku-5-5 (10.10)
      @Min(1) int promptVersion) {
    public String effortOr(String globalEffort) {
      return effort == null || effort.isBlank() ? globalEffort : effort;
    }
  }

  public record Price(
      @NotNull @DecimalMin("0") BigDecimal inputPerMtok,
      @NotNull @DecimalMin("0") BigDecimal outputPerMtok,
      @NotNull @DecimalMin("0") BigDecimal cacheReadPerMtok,
      @NotNull @DecimalMin("0") BigDecimal cacheWritePerMtok) {}

  public record Jobs(
      @Min(value = 1) @Max(value = 1, message = "parallel jobs are a stretch goal (NFR-02)")
          int executorThreads) {}
}
