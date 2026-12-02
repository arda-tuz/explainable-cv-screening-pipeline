package tr.edu.etu.singleton.ecsp.infrastructure.config;

import java.time.Clock;
import java.time.Duration;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.info.BuildProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import tr.edu.etu.singleton.ecsp.application.ScreeningService;
import tr.edu.etu.singleton.ecsp.application.job.JobRepository;
import tr.edu.etu.singleton.ecsp.infrastructure.json.DomainJson;
import tr.edu.etu.singleton.ecsp.infrastructure.json.MementoStateJson;
import tr.edu.etu.singleton.ecsp.infrastructure.ner.NerModels;
import tr.edu.etu.singleton.ecsp.port.ApplicationRepository;
import tr.edu.etu.singleton.ecsp.port.HistoryRepository;
import tr.edu.etu.singleton.ecsp.port.LlmCacheStore;
import tr.edu.etu.singleton.ecsp.port.LlmRequestLog;
import tr.edu.etu.singleton.ecsp.port.OcrEngine;
import tr.edu.etu.singleton.ecsp.port.PostingRepository;
import tr.edu.etu.singleton.ecsp.port.ProfileRepository;
import tr.edu.etu.singleton.ecsp.port.SpendLedger;
import tr.edu.etu.singleton.ecsp.port.TransactionRunner;

/**
 * The thin Spring @Configuration (owner directive 4): registers the typed properties, creates the startup guard,
 * declares the plain beans the persistence adapters are constructor-injected with (MementoStateJson, DomainJson,
 * ecspClock, ecspJobIds), hands Spring-managed adapters to the plain-Java EcspAssembly and exposes what the assembly built.
 * No pattern object is created here.
 */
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

  /** Bookkeeping timestamps of the adapters (DEC-DB-15); the same expression as EcspAssembly step 1 over the same Overrides. */
  @Bean
  Clock ecspClock(ObjectProvider<EcspAssembly.Overrides> overrides) {
    EcspAssembly.Overrides o = overrides.getIfAvailable(EcspAssembly.Overrides::none);
    return Clock.tick(
        o.clock() != null ? o.clock() : MonotonicClock.SYSTEM_UTC, Duration.ofMillis(1));
  }

  @Bean
  Supplier<UUID> ecspJobIds() { // JobId values of JpaJobRepository.create (14.4.6, J-6)
    return UUID::randomUUID;
  }

  @Bean(destroyMethod = "close")
  EcspAssembly ecspAssembly(
      EcspProperties properties,
      EcspStartupGuard guard,
      PostingRepository postings,
      ApplicationRepository applications,
      HistoryRepository histories,
      ProfileRepository profiles,
      JobRepository jobs,
      LlmCacheStore cache,
      LlmRequestLog requestLog,
      SpendLedger spendLedger,
      TransactionRunner tx,
      ObjectProvider<EcspAssembly.Overrides> overrides,
      ObjectProvider<BuildProperties> build) {
    EcspAssembly assembly =
        new EcspAssembly(
            properties,
            guard,
            new EcspAssembly.Ports(
                postings,
                applications,
                histories,
                profiles,
                jobs,
                cache,
                requestLog,
                spendLedger,
                tx),
            overrides.getIfAvailable(EcspAssembly.Overrides::none),
            build.stream().map(BuildProperties::getVersion).findFirst().orElse("dev"));
    try {
      assembly.start(); // DEC-ARC-10: recovery before serving
    } catch (RuntimeException e) {
      assembly.close(); // the bean is not registered yet: close here
      throw e;
    }
    return assembly;
  }

  @Bean
  ScreeningService screeningService(
      EcspAssembly assembly) { // the only bean controllers inject (PAT-05)
    return assembly.screeningService();
  }

  @Bean
  OcrEngine ocrEngine(EcspAssembly assembly) { // GuardedOcrEngine, for OcrHealthIndicator
    return assembly.ocrEngine();
  }

  // destroyMethod "": EcspAssembly.close() closes the sessions after the job grace period; the
  // inferred close() would shut them down first, under the running job item.
  @Bean(destroyMethod = "")
  NerModels nerModels(EcspAssembly assembly) { // NER status, for NerHealthIndicator (DEC-ARC-12)
    return assembly.nerModels();
  }
}
