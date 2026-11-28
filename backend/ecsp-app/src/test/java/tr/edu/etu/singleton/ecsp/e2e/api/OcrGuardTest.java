package tr.edu.etu.singleton.ecsp.e2e.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.TestPropertySource;
import tools.jackson.databind.JsonNode;
import tr.edu.etu.singleton.ecsp.e2e.E2ETestBase;
import tr.edu.etu.singleton.ecsp.e2e.support.ImportResponse;
import tr.edu.etu.singleton.ecsp.e2e.support.Samples;
import tr.edu.etu.singleton.ecsp.e2e.support.SleepingOcrEngine;
import tr.edu.etu.singleton.ecsp.infrastructure.config.EcspAssembly;

/**
 * The OCR Proxy's page timeout in its own context (18.2.2 "slow OCR"; 18.5.8 E2E-62; PAT-17, AC-8-17, AC-6-11): the
 * test RealSubject {@link SleepingOcrEngine} sleeps 8 s per page against a 5 s page timeout, so {@code
 * GuardedOcrEngine} gives up, the image-only PDF is rejected with {@code ERR-OCR-TIMEOUT} and the timeout counter
 * moves by one; the text PDF of the same batch is not affected.
 */
@TestPropertySource(
    properties = {
      "ecsp.ocr.page-timeout=5s",
      "spring.datasource.url=jdbc:h2:mem:ecsp-OcrGuardTest;DB_CLOSE_DELAY=-1"
    })
class OcrGuardTest extends E2ETestBase {

  /** AC-8-17 bound: the 5 s page timeout plus generous headroom for rendering and the text PDF (ST-4). */
  private static final Duration UPLOAD_BOUND = Duration.ofSeconds(15);

  /** 18.2.2 slow OCR context: the sleeping engine is the only Overrides component. */
  @TestConfiguration(proxyBeanMethods = false)
  static class SlowOcr {
    @Bean
    EcspAssembly.Overrides overrides() {
      return new EcspAssembly.Overrides(null, null, new SleepingOcrEngine(Duration.ofSeconds(8)));
    }
  }

  // ---- E2E-62 -------------------------------------------------------------------------------

  @Test
  void slowEngineTimesOut() {
    long postingId = newPosting("P01");
    long timeoutsBefore = api.systemInfo().path("ocrTimeouts").asLong(); // ST-2: a difference

    long start = System.nanoTime();
    ImportResponse response = api.upload(postingId, Samples.cv("CV07"), Samples.cv("CV01"));
    Duration elapsed = Duration.ofNanos(System.nanoTime() - start);

    // the batch returns within 15 s
    assertThat(response.status()).as(response.body().toString()).isEqualTo(200);
    assertThat(elapsed).as("one batch CV07 + CV01").isLessThan(UPLOAD_BOUND);
    JsonNode items = response.body().path("items");
    assertThat(items).hasSize(2);

    // the image-only PDF: rejected with ERR-OCR-TIMEOUT
    JsonNode imageOnly = items.get(0);
    assertThat(imageOnly.path("index").asInt()).isEqualTo(0);
    assertThat(imageOnly.path("created").asBoolean()).isTrue();
    assertThat(imageOnly.path("status").asString()).isEqualTo("REJECTED_UNPARSEABLE");
    assertThat(imageOnly.path("errorCode").asString()).isEqualTo("ERR-OCR-TIMEOUT");
    long rejectedId = imageOnly.path("applicationId").asLong();
    JsonNode rejected = api.application(rejectedId);
    assertThat(rejected.path("status").asString()).isEqualTo("REJECTED_UNPARSEABLE");
    assertThat(rejected.path("failure").path("errorCode").asString()).isEqualTo("ERR-OCR-TIMEOUT");

    // its PARSING stage record is FAILED with the same code
    JsonNode parsing = stage(api.explanation(rejectedId), "PARSING").path("record");
    assertThat(parsing.path("status").asString()).isEqualTo("FAILED");
    assertThat(parsing.path("errorCode").asString()).isEqualTo("ERR-OCR-TIMEOUT");

    // the OCR Proxy counted exactly one timeout (SystemInfoView.ocrTimeouts, 13.3)
    assertThat(api.systemInfo().path("ocrTimeouts").asLong()).isEqualTo(timeoutsBefore + 1);

    // the text PDF of the same batch is anonymized
    JsonNode text = items.get(1);
    assertThat(text.path("index").asInt()).isEqualTo(1);
    assertThat(text.path("created").asBoolean()).isTrue();
    assertThat(text.path("status").asString()).isEqualTo("ANONYMIZED");
    assertThat(api.application(text.path("applicationId").asLong()).path("status").asString())
        .isEqualTo("ANONYMIZED");
  }

  // ---- helpers ------------------------------------------------------------------------------

  private static JsonNode stage(JsonNode explanation, String stage) {
    for (JsonNode s : explanation.path("stages"))
      if (stage.equals(s.path("stage").asString())) return s;
    throw new AssertionError("no stage " + stage + " in the explanation");
  }
}
