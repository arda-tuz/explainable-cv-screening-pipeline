package tr.edu.etu.singleton.ecsp.infrastructure.config.health;

import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.stereotype.Component;
import tr.edu.etu.singleton.ecsp.infrastructure.config.EcspProperties;
import tr.edu.etu.singleton.ecsp.port.OcrEngine;

/** Health contributor "ocr" (bean name ocrHealthIndicator). Not pattern code. */
@Component
final class OcrHealthIndicator implements HealthIndicator {
  private final EcspProperties props;
  private final OcrEngine
      ocrEngine; // port.OcrEngine exposed by EcspConfiguration from EcspAssembly

  OcrHealthIndicator(EcspProperties props, OcrEngine ocrEngine) {
    this.props = props;
    this.ocrEngine = ocrEngine;
  }

  @Override
  public Health health() {
    if (!props.ocr().enabled()) {
      return Health.up()
          .withDetail("enabled", false)
          .build(); // a deliberate configuration, not a failure
    }
    return ocrEngine.isAvailable()
        ? Health.up()
            .withDetail("enabled", true)
            .withDetail("languages", props.ocr().languages())
            .build()
        : Health.down()
            .withDetail("enabled", true)
            .withDetail("reason", "tessdata files or native Tesseract/Leptonica libraries missing")
            .build();
  }
}
