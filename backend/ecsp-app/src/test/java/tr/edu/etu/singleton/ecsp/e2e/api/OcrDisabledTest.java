package tr.edu.etu.singleton.ecsp.e2e.api;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;
import tools.jackson.databind.JsonNode;
import tr.edu.etu.singleton.ecsp.e2e.E2ETestBase;
import tr.edu.etu.singleton.ecsp.e2e.support.ImportResponse;
import tr.edu.etu.singleton.ecsp.e2e.support.Samples;

/**
 * OCR switched off in its own context (18.2.2 "OCR off"; 18.5.8 E2E-61; AC-8-16, AC-6-11): an image-only PDF cannot be
 * read and is rejected with {@code ERR-OCR-UNAVAILABLE}, while a text PDF of the same batch is still anonymized.
 */
@TestPropertySource(
    properties = {
      "ecsp.ocr.enabled=false",
      "spring.datasource.url=jdbc:h2:mem:ecsp-OcrDisabledTest;DB_CLOSE_DELAY=-1"
    })
class OcrDisabledTest extends E2ETestBase {

  // ---- E2E-61 -------------------------------------------------------------------------------

  @Test
  void imageOnlyPdfRejectedWhenOcrDisabled() {
    long postingId = newPosting("P01");

    ImportResponse response = api.upload(postingId, Samples.cv("CV07"), Samples.cv("CV01"));

    assertThat(response.status()).as(response.body().toString()).isEqualTo(200);
    JsonNode items = response.body().path("items");
    assertThat(items).hasSize(2);

    // the image-only PDF: an application exists, rejected as unreadable without OCR
    JsonNode imageOnly = items.get(0);
    assertThat(imageOnly.path("index").asInt()).isEqualTo(0);
    assertThat(imageOnly.path("created").asBoolean()).isTrue();
    assertThat(imageOnly.path("status").asString()).isEqualTo("REJECTED_UNPARSEABLE");
    assertThat(imageOnly.path("errorCode").asString()).isEqualTo("ERR-OCR-UNAVAILABLE");
    JsonNode rejected = api.application(imageOnly.path("applicationId").asLong());
    assertThat(rejected.path("status").asString()).isEqualTo("REJECTED_UNPARSEABLE");
    assertThat(rejected.path("failure").path("errorCode").asString())
        .isEqualTo("ERR-OCR-UNAVAILABLE");

    // the text PDF of the same batch is still anonymized
    JsonNode text = items.get(1);
    assertThat(text.path("index").asInt()).isEqualTo(1);
    assertThat(text.path("created").asBoolean()).isTrue();
    assertThat(text.path("status").asString()).isEqualTo("ANONYMIZED");
    assertThat(text.path("errorCode").isNull()).isTrue();
    assertThat(api.application(text.path("applicationId").asLong()).path("status").asString())
        .isEqualTo("ANONYMIZED");

    // the system info reports OCR as unavailable
    assertThat(api.systemInfo().path("ocrAvailable").asBoolean(true)).isFalse();
  }
}
