package tr.edu.etu.singleton.ecsp.infrastructure.config;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import tr.edu.etu.singleton.ecsp.infrastructure.json.DomainJson;
import tr.edu.etu.singleton.ecsp.infrastructure.json.MementoStateJson;
import tr.edu.etu.singleton.ecsp.infrastructure.ner.NerModels;

/**
 * The thin Spring @Configuration (owner directive 4): registers the typed properties, creates the startup guard,
 * declares the plain beans the persistence adapters are constructor-injected with (MementoStateJson, DomainJson,
 * ecspClock, ecspJobIds), hands Spring-managed adapters to the plain-Java EcspAssembly and exposes what the assembly built.
 * No pattern object is created here.
 */
// TODO(MU4-INTEG): the EcspAssembly bean (with EcspAssembly.Ports over the Jpa* adapters and
// SpringTransactionRunner, CFG:ports) and the final ecspClock come with MU4-INTEG (6.3), their
// types are in MU3-JOBS and the assembly skeleton.
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(EcspProperties.class)
public class EcspConfiguration {

  @Bean
  EcspStartupGuard ecspStartupGuard(Environment environment, EcspProperties properties) {
    return new EcspStartupGuard(environment, properties); // G1-G6, G8, G9 (section 17.1.10)
  }

  @Bean
  MementoStateJson mementoStateJson() { // needed by JpaHistoryRepository (section 14)
    return new MementoStateJson();
  }

  @Bean
  DomainJson domainJson() { // every other JSON column (14.5.4)
    return new DomainJson();
  }

  // TODO(MU4-INTEG): replace with the 3.5.4 body over EcspAssembly.Overrides when the assembly
  // lands. Until then the base clock is always Clock.systemUTC(), so the persistence adapters
  // (@Qualifier("ecspClock")) can be wired and the app starts.
  /** Bookkeeping timestamps of the adapters (DEC-DB-15). */
  @Bean
  Clock ecspClock() {
    return Clock.tick(Clock.systemUTC(), Duration.ofMillis(1));
  }

  // TODO(MU4-INTEG): replace with assembly.nerModels() when EcspAssembly lands (3.5.4). Until then
  // this keeps NerHealthIndicator working and the app starting.
  @Bean(destroyMethod = "close")
  NerModels nerModels(EcspProperties properties) {
    EcspProperties.Ner ner = properties.anonymization().ner();
    return NerModels.load(Path.of(ner.modelsDir()), ner.enabled(), ner.timeout());
  }

  @Bean
  Supplier<UUID> ecspJobIds() { // JobId values of JpaJobRepository.create (14.4.6, J-6)
    return UUID::randomUUID;
  }
}
