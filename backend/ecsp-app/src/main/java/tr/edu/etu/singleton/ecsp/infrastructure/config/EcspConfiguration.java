package tr.edu.etu.singleton.ecsp.infrastructure.config;

import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/**
 * The thin Spring @Configuration (owner directive 4): registers the typed properties, creates the startup guard,
 * declares the plain beans the persistence adapters are constructor-injected with (MementoStateJson, DomainJson,
 * ecspClock, ecspJobIds), hands Spring-managed adapters to the plain-Java EcspAssembly and exposes what the assembly built.
 * No pattern object is created here.
 */
// TODO: mementoStateJson, domainJson, ecspClock and the EcspAssembly beans come later, their types
// are in MU2-JSON, MU2-REPO, MU3-JOBS and BE1-PORTTEXT.
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(EcspProperties.class)
public class EcspConfiguration {

  @Bean
  EcspStartupGuard ecspStartupGuard(Environment environment, EcspProperties properties) {
    return new EcspStartupGuard(environment, properties); // G1-G6, G8, G9 (section 17.1.10)
  }

  @Bean
  Supplier<UUID> ecspJobIds() { // JobId values of JpaJobRepository.create (14.4.6, J-6)
    return UUID::randomUUID;
  }
}
