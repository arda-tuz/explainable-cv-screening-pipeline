package tr.edu.etu.singleton.ecsp.infrastructure.config.health;

import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.stereotype.Component;
import tr.edu.etu.singleton.ecsp.infrastructure.config.EcspProperties;
import tr.edu.etu.singleton.ecsp.infrastructure.ner.NerModelStatus;
import tr.edu.etu.singleton.ecsp.infrastructure.ner.NerModels;

/** Health contributor "ner" (bean name nerHealthIndicator). Never DOWN: degraded anonymization is allowed. Not pattern code. */
@Component
final class NerHealthIndicator implements HealthIndicator {
  private final EcspProperties props;
  private final NerModels
      nerModels; // bean "nerModels" of EcspConfiguration = EcspAssembly.nerModels()

  NerHealthIndicator(EcspProperties props, NerModels nerModels) {
    this.props = props;
    this.nerModels = nerModels;
  }

  @Override
  public Health health() {
    NerModelStatus status =
        nerModels.status(); // infrastructure.ner (9.22.4): startup result, no I/O here
    return Health.up()
        .withDetail("enabled", props.anonymization().ner().enabled())
        .withDetail("model", status.available() ? "AVAILABLE" : "UNAVAILABLE")
        .build();
  }
}
