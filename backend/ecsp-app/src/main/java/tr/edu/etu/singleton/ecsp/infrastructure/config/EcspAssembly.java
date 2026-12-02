package tr.edu.etu.singleton.ecsp.infrastructure.config;

import java.net.http.HttpClient;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.random.RandomGenerator;
import tr.edu.etu.singleton.ecsp.anonymization.Anonymizer;
import tr.edu.etu.singleton.ecsp.anonymization.GazetteerDetector;
import tr.edu.etu.singleton.ecsp.anonymization.PiiDetector;
import tr.edu.etu.singleton.ecsp.anonymization.PrivacyGate;
import tr.edu.etu.singleton.ecsp.anonymization.PropagatingPiiDetector;
import tr.edu.etu.singleton.ecsp.anonymization.RuleTreeDetector;
import tr.edu.etu.singleton.ecsp.anonymization.SeedHarvester;
import tr.edu.etu.singleton.ecsp.anonymization.rules.ClasspathDictionarySource;
import tr.edu.etu.singleton.ecsp.anonymization.rules.Leaves;
import tr.edu.etu.singleton.ecsp.anonymization.rules.RuleCatalog;
import tr.edu.etu.singleton.ecsp.application.ApplicationImporter;
import tr.edu.etu.singleton.ecsp.application.ScreeningService;
import tr.edu.etu.singleton.ecsp.application.SystemFacts;
import tr.edu.etu.singleton.ecsp.application.export.MarkdownExporter;
import tr.edu.etu.singleton.ecsp.application.intake.UploadChecks;
import tr.edu.etu.singleton.ecsp.application.job.ApplicationScreener;
import tr.edu.etu.singleton.ecsp.application.job.JobItemCommands;
import tr.edu.etu.singleton.ecsp.application.job.JobProgressBoard;
import tr.edu.etu.singleton.ecsp.application.job.JobRepository;
import tr.edu.etu.singleton.ecsp.application.job.RestartRecovery;
import tr.edu.etu.singleton.ecsp.application.job.ScreeningJobRunner;
import tr.edu.etu.singleton.ecsp.application.job.TransactionalJobRepository;
import tr.edu.etu.singleton.ecsp.explanation.ExplanationAssembler;
import tr.edu.etu.singleton.ecsp.extraction.GuardedOcrEngine;
import tr.edu.etu.singleton.ecsp.extraction.PageReader;
import tr.edu.etu.singleton.ecsp.extraction.PageReaders;
import tr.edu.etu.singleton.ecsp.extraction.TextLayerQualityGate;
import tr.edu.etu.singleton.ecsp.gateway.BreakerSettings;
import tr.edu.etu.singleton.ecsp.gateway.BudgetSettings;
import tr.edu.etu.singleton.ecsp.gateway.GatewayParts;
import tr.edu.etu.singleton.ecsp.gateway.LlmGateway;
import tr.edu.etu.singleton.ecsp.gateway.LlmGatewayAssembler;
import tr.edu.etu.singleton.ecsp.gateway.LlmProviderFactory;
import tr.edu.etu.singleton.ecsp.gateway.RetrySettings;
import tr.edu.etu.singleton.ecsp.infrastructure.config.logging.MdcPipelineListener;
import tr.edu.etu.singleton.ecsp.infrastructure.json.JacksonStructuredOutputParser;
import tr.edu.etu.singleton.ecsp.infrastructure.llm.AnthropicProviderFactory;
import tr.edu.etu.singleton.ecsp.infrastructure.llm.ApiKeyFile;
import tr.edu.etu.singleton.ecsp.infrastructure.llm.ClaudeSettings;
import tr.edu.etu.singleton.ecsp.infrastructure.llm.FakeProviderFactory;
import tr.edu.etu.singleton.ecsp.infrastructure.llm.FakeResponses;
import tr.edu.etu.singleton.ecsp.infrastructure.llm.FilePromptTemplateRepository;
import tr.edu.etu.singleton.ecsp.infrastructure.llm.MessagesJson;
import tr.edu.etu.singleton.ecsp.infrastructure.llm.NetworkntSchemaValidator;
import tr.edu.etu.singleton.ecsp.infrastructure.llm.SchemaTransformer;
import tr.edu.etu.singleton.ecsp.infrastructure.ner.NerModelStatus;
import tr.edu.etu.singleton.ecsp.infrastructure.ner.NerModels;
import tr.edu.etu.singleton.ecsp.infrastructure.text.ImagePreprocessor;
import tr.edu.etu.singleton.ecsp.infrastructure.text.PdfBoxDocumentProbe;
import tr.edu.etu.singleton.ecsp.infrastructure.text.PdfBoxTextExtractor;
import tr.edu.etu.singleton.ecsp.infrastructure.text.SectionSplitter;
import tr.edu.etu.singleton.ecsp.infrastructure.text.TessdataLocator;
import tr.edu.etu.singleton.ecsp.infrastructure.text.TesseractOcrAdapter;
import tr.edu.etu.singleton.ecsp.infrastructure.text.TextExtractorFactory;
import tr.edu.etu.singleton.ecsp.infrastructure.text.TikaOfficeTextExtractor;
import tr.edu.etu.singleton.ecsp.kernel.Fingerprinter;
import tr.edu.etu.singleton.ecsp.kernel.Stage;
import tr.edu.etu.singleton.ecsp.oracle.LlmRequestFactory;
import tr.edu.etu.singleton.ecsp.oracle.VerifiedOracle;
import tr.edu.etu.singleton.ecsp.pipeline.ScreeningPipeline;
import tr.edu.etu.singleton.ecsp.pipeline.filters.AnonymizationFilter;
import tr.edu.etu.singleton.ecsp.pipeline.filters.JustificationFilter;
import tr.edu.etu.singleton.ecsp.pipeline.filters.MatchingFilter;
import tr.edu.etu.singleton.ecsp.pipeline.filters.OcrGate;
import tr.edu.etu.singleton.ecsp.pipeline.filters.ParsingFilter;
import tr.edu.etu.singleton.ecsp.pipeline.filters.ScoringFilter;
import tr.edu.etu.singleton.ecsp.pipeline.filters.SkillExtractionFilter;
import tr.edu.etu.singleton.ecsp.port.ApplicationRepository;
import tr.edu.etu.singleton.ecsp.port.HistoryRepository;
import tr.edu.etu.singleton.ecsp.port.LlmCacheStore;
import tr.edu.etu.singleton.ecsp.port.LlmRequestLog;
import tr.edu.etu.singleton.ecsp.port.ModelCatalog;
import tr.edu.etu.singleton.ecsp.port.ModelSelection;
import tr.edu.etu.singleton.ecsp.port.OcrEngine;
import tr.edu.etu.singleton.ecsp.port.PostingRepository;
import tr.edu.etu.singleton.ecsp.port.PriceTable;
import tr.edu.etu.singleton.ecsp.port.ProfileRepository;
import tr.edu.etu.singleton.ecsp.port.PromptRenderer;
import tr.edu.etu.singleton.ecsp.port.PromptTemplateRepository;
import tr.edu.etu.singleton.ecsp.port.Sleeper;
import tr.edu.etu.singleton.ecsp.port.SpendLedger;
import tr.edu.etu.singleton.ecsp.port.TextExtractor;
import tr.edu.etu.singleton.ecsp.port.TransactionRunner;
import tr.edu.etu.singleton.ecsp.sandbox.WhatIfSandbox;
import tr.edu.etu.singleton.ecsp.scoring.RegisteredStrategyProvider;
import tr.edu.etu.singleton.ecsp.scoring.ScoringServices;
import tr.edu.etu.singleton.ecsp.scoring.StrategyRegistry;

/**
 * Composition root (house rule J-4): builds every pattern object with plain `new`, in dependency order.
 * Not a pattern participant. The only class that touches StrategyRegistry.INSTANCE, PrivacyGate.standard(..),
 * LlmGatewayAssembler and the provider switch (ArchUnit rules in section 3.6).
 */
public final class EcspAssembly implements AutoCloseable {

  private static final System.Logger LOG = System.getLogger(EcspAssembly.class.getName());
  private static final Duration SHUTDOWN_GRACE = Duration.ofSeconds(30);
  private static final String PROMPT_ROOT =
      "prompts/"; // ecsp-infrastructure/src/main/resources/prompts
  private static final String SCHEMA_ROOT =
      "schemas/"; // ecsp-infrastructure/src/main/resources/schemas
  private static final List<Stage> LLM_STAGES =
      List.of(Stage.SKILL_EXTRACTION, Stage.MATCHING, Stage.SCORING, Stage.JUSTIFICATION);

  /** Adapters that need the Spring/JPA context; supplied by EcspConfiguration (DEC-ARC-01). jobs = the raw JpaJobRepository. */
  public record Ports(
      PostingRepository postings,
      ApplicationRepository applications,
      HistoryRepository histories,
      ProfileRepository profiles,
      JobRepository jobs,
      LlmCacheStore cache,
      LlmRequestLog requestLog,
      SpendLedger spendLedger,
      TransactionRunner tx) {
    public Ports {
      Objects.requireNonNull(postings);
      Objects.requireNonNull(applications);
      Objects.requireNonNull(histories);
      Objects.requireNonNull(profiles);
      Objects.requireNonNull(jobs);
      Objects.requireNonNull(cache);
      Objects.requireNonNull(requestLog);
      Objects.requireNonNull(spendLedger);
      Objects.requireNonNull(tx);
    }
  }

  /** The single test seam (DEC-ARC-02). A null component means "production default". Never registered in main code. */
  public record Overrides(
      Clock clock /* nullable */,
      Sleeper sleeper /* nullable */,
      OcrEngine ocrEngine /* nullable */) {
    public static Overrides none() {
      return new Overrides(null, null, null);
    }
  }

  private final ExecutorService ocrWorker;
  private final ExecutorService jobWorker;
  private final HttpClient httpClient; // null when the fake provider is active
  private final GuardedOcrEngine ocrEngine;
  private final NerModels nerModels; // NER sessions of the anonymization ensemble (DEC-ARC-12)
  private final ScreeningJobRunner jobRunner;
  private final RestartRecovery recovery;
  private final ScreeningService screeningService;

  public EcspAssembly(
      EcspProperties props,
      EcspStartupGuard guard,
      Ports ports,
      Overrides overrides,
      String appVersion) {
    Objects.requireNonNull(props);
    Objects.requireNonNull(guard);
    Objects.requireNonNull(ports);
    Objects.requireNonNull(overrides);
    Objects.requireNonNull(appVersion);

    // 1. Kernel services: time, waiting, randomness, keyed fingerprints (J-6, DEC-ARC-09)
    //    Same expression over the same Overrides object as the Spring bean ecspClock (3.5.4,
    //    DEC-DB-15): both clocks wrap one base clock, so a test clock moves domain and bookkeeping
    //    timestamps together. The production base is the shared non-decreasing system clock
    //    (change request #211).
    Clock clock =
        Clock.tick(
            overrides.clock() != null ? overrides.clock() : MonotonicClock.SYSTEM_UTC,
            Duration.ofMillis(1)); // millisecond instants (R-DM-7, section 5)
    Sleeper sleeper = overrides.sleeper() != null ? overrides.sleeper() : Sleeper.SYSTEM;
    RandomGenerator random = new Random(); // thread-safe; shared by job and HTTP threads
    Fingerprinter fingerprinter =
        new Fingerprinter(props.privacy().hmacKey()); // 32..256 chars, used as UTF-8 bytes

    // 2. Text extraction: Adapter (PAT-07) behind the Proxy (PAT-17) behind the page chain (PAT-16)
    EcspProperties.Ocr ocr = props.ocr();
    this.ocrWorker =
        Executors.newCachedThreadPool(
            Thread.ofPlatform().daemon(true).name("ecsp-ocr-", 1).factory());
    Path tessdata =
        TessdataLocator.locate(ocr.tessdataPath(), ocr.languages()); // null = none found (17.5.3)
    OcrEngine realOcr =
        overrides.ocrEngine() != null
            ? overrides.ocrEngine()
            : new TesseractOcrAdapter(tessdata, ocr.languages(), ocr.dpi()); // RealSubject
    this.ocrEngine =
        new GuardedOcrEngine(realOcr, ocr.maxConcurrency(), ocr.pageTimeout(), ocrWorker);
    if (ocr.enabled() && !ocrEngine.isAvailable()) { // fail fast (G7)
      throw guard.ocrUnavailable(
          tessdata == null
              ? "no tessdata directory with " + ocr.languages() + " and osd traineddata found"
              : "Tesseract/Leptonica native libraries or traineddata files not loadable from "
                  + tessdata);
    }
    TextLayerQualityGate textLayerGate = new TextLayerQualityGate(ocr.minTextCharsPerPage());
    PageReader pdfPages =
        PageReaders.forPdf(
            textLayerGate, ocrEngine, ocr.enabled()); // without OCR handler when disabled
    ImagePreprocessor preprocessor = new ImagePreprocessor(); // rendered PDF pages only
    SectionSplitter sections = new SectionSplitter();
    TextExtractor extractor =
        new TextExtractorFactory( // PDF | DOCX, ODT (DEC-INPUT-FORMATS)
            new PdfBoxTextExtractor(pdfPages, preprocessor, sections, ocr.dpi()),
            new TikaOfficeTextExtractor(
                sections,
                ocr.pageTimeout())); // parse bounded by the extraction timeout (DEC-EXT-17)
    OcrGate ocrGate =
        new OcrGate(
            ocr.confidenceThreshold(), ocr.minWordsPerPage(), ocr.minTotalLetters(), ocr.enabled());

    // 3. Anonymization: Composite rule trees (PAT-15), detector ensemble behind the PiiDetector
    //    Strategy (Null Object for an unavailable model, propagation Decorator; DEC-ANON-ENSEMBLE)
    //    and the gate (PAT-21)
    EcspProperties.Anonymization anon = props.anonymization();
    Leaves leaves = Leaves.standard(ClasspathDictionarySource.standard());
    Set<String> disabledRules = Set.copyOf(anon.disabledRules());
    Set<String> unknownRules = new TreeSet<>(disabledRules);
    unknownRules.removeAll(RuleCatalog.ruleIds(leaves));
    if (!unknownRules.isEmpty()) {
      throw new IllegalStateException(
          "ecsp.anonymization.disabled-rules contains unknown rule ids: " + unknownRules);
    }
    this.nerModels =
        NerModels.load(
            Path.of(anon.ner().modelsDir()),
            anon.ner().enabled(),
            anon.ner().timeout()); // SHA-256 check; never throws
    PiiDetector detectors =
        new PropagatingPiiDetector( // PROPAGATION around the ensemble
            List.of(
                new RuleTreeDetector(RuleCatalog.anonymizerTree(leaves, disabledRules)), // RULES
                new SeedHarvester(leaves), // SEED
                nerModels.detector(), // NER (or UnavailableDetector)
                new GazetteerDetector(leaves)), // GAZETTEER
            leaves);
    Anonymizer anonymizer =
        new Anonymizer(detectors, leaves, fingerprinter, anon.ner().perThreshold());
    PrivacyGate privacyGate =
        PrivacyGate.standard( // sole caller (ArchUnit)
            leaves, fingerprinter, List.of(nerModels.detector()), anon.ner().gatePerThreshold());

    // 4. LLM provider family: the only switch over providers (PAT-14)
    EcspProperties.Llm llm = props.llm();
    this.httpClient =
        llm.provider() == EcspProperties.Provider.ANTHROPIC
            ? HttpClient.newBuilder()
                .connectTimeout(llm.connectTimeout())
                .followRedirects(HttpClient.Redirect.NEVER)
                .version(HttpClient.Version.HTTP_1_1) // WireMock and api.anthropic.com accept 1.1
                .build()
            : null;
    LlmProviderFactory provider =
        switch (llm.provider()) {
          case ANTHROPIC ->
              new AnthropicProviderFactory(
                  new ClaudeSettings(
                      llm.anthropic().baseUrl(),
                      // read lazily on the first real call (DEC-ARC-13)
                      new ApiKeyFile(Path.of(llm.apiKeyFile())),
                      llm.anthropic().apiVersion(),
                      llm.timeout(),
                      ClaudeSettings.Transport.valueOf(
                          llm.anthropic().transport().name()), // SYNC | BATCH (DEC-GW-16)
                      llm.anthropic().batch().pollInterval(),
                      llm.anthropic().batch().maxWait()),
                  stageModels(
                      "anthropic",
                      llm.model(),
                      llm.effort(),
                      llm.stages()), // the one model (OD-7); the factory rejects any other
                  promptVersions(llm.stages()),
                  priceTable(llm.pricing()),
                  httpClient,
                  new MessagesJson(
                      new SchemaTransformer(SCHEMA_ROOT), llm.promptCache().enabled()));
          case FAKE ->
              new FakeProviderFactory(FakeResponses.load(), llm.fake().simulatedLatency(), sleeper);
        };
    ModelCatalog models =
        provider.createModelCatalog(); // product B: request factory, system info (one model)
    PriceTable prices =
        provider.createPriceTable(); // product C: system info (the adapter got its own copy)

    // 5. Every configured prompt version must exist (fail fast, 17.1.3); find(..) throws
    //    IllegalStateException
    PromptTemplateRepository templates = new FilePromptTemplateRepository(PROMPT_ROOT);
    for (Stage stage : LLM_STAGES) {
      templates.find(LlmRequestFactory.promptIdOf(stage), models.promptVersion(stage));
    }

    // 6. LLM gateway: Decorator chain (PAT-08) with mandatory outermost guard (PAT-21) and
    //    breaker (PAT-19)
    EcspProperties.Retry retry = llm.retry();
    GatewayParts parts =
        new GatewayParts(
            privacyGate,
            new NetworkntSchemaValidator(
                SCHEMA_ROOT), // verifies and compiles every schema pinned in prompts.lock (10.7.1)
            new RetrySettings(
                retry.maxAttempts(),
                retry.initialBackoff(),
                retry.maxBackoff(),
                retry.jitter(),
                retry.maxBackoff()), // maxRetryAfter: DEC-ARC-06
            sleeper,
            random,
            clock,
            ports.spendLedger(),
            llm.cache().enabled() ? ports.cache() : null,
            llm.budgetLimitUsd() == null ? null : new BudgetSettings(llm.budgetLimitUsd()),
            llm.circuit().enabled()
                ? new BreakerSettings(
                    llm.circuit().failureThreshold(), llm.circuit().openDuration())
                : null,
            llm.requestLog().enabled() ? ports.requestLog() : null);
    LlmGateway gateway = LlmGatewayAssembler.assemble(provider, parts);

    // 7. Verified Oracle (PAT-20), request factory (PAT-21 minting), strategies (PAT-03 + PAT-06,
    //    H-4)
    VerifiedOracle oracle =
        new VerifiedOracle(gateway.client(), new JacksonStructuredOutputParser());
    LlmRequestFactory requests =
        new LlmRequestFactory(privacyGate, templates, new PromptRenderer(), models);
    RegisteredStrategyProvider strategies =
        StrategyRegistry.INSTANCE.bind(new ScoringServices(oracle, requests));

    // 8. Pipeline: six Audited Steps (PAT-01, PAT-09) in the fixed order; the constructor
    //    asserts it
    ScreeningPipeline pipeline =
        new ScreeningPipeline(
            List.of(
                new ParsingFilter(clock, extractor, ocrGate),
                new AnonymizationFilter(clock, anonymizer, privacyGate),
                new SkillExtractionFilter(clock, oracle, requests),
                new MatchingFilter(clock, oracle, requests),
                new ScoringFilter(clock, strategies),
                new JustificationFilter(clock, oracle, requests)),
            clock);

    // 9. Application layer: UC-01 receiver, Command machinery (PAT-11) with Observer board
    //    (PAT-10), sandbox, Facade
    UploadChecks uploadChecks =
        new UploadChecks(
            props.upload().maxFileBytes(),
            props.upload().maxPages(),
            new PdfBoxDocumentProbe()); // FileTypeDetector, OfficeZipGuard: its JDK-only parts
    ApplicationImporter importer =
        new ApplicationImporter(
            uploadChecks,
            ports.applications(),
            ports.histories(),
            ports.tx(),
            pipeline,
            fingerprinter,
            clock);
    ApplicationScreener screener =
        new ApplicationScreener(
            ports.postings(),
            ports.applications(),
            ports.histories(),
            ports.profiles(),
            ports.tx(),
            pipeline,
            fingerprinter,
            clock,
            List.of(new MdcPipelineListener())); // shared listeners, DEC-ARC-05
    this.jobWorker =
        Executors.newFixedThreadPool(
            props.jobs().executorThreads(), // = 1 (NFR-02); thread on demand
            Thread.ofPlatform().name("ecsp-job-", 1).factory());
    JobProgressBoard board = new JobProgressBoard();
    JobRepository jobs =
        new TransactionalJobRepository(
            ports.jobs(), ports.tx()); // one unit per bookkeeping call (DEC-APP-07)
    this.jobRunner = new ScreeningJobRunner(jobWorker, new JobItemCommands(screener), jobs, board);
    this.recovery =
        new RestartRecovery(
            jobs, ports.applications(), ports.histories(), ports.tx(), clock); // 13.8.7
    WhatIfSandbox sandbox =
        new WhatIfSandbox(pipeline, strategies, gateway.availability(), clock, fingerprinter);
    ExplanationAssembler explanations =
        new ExplanationAssembler(
            ports.postings(),
            ports.applications(),
            ports.histories(),
            ports.profiles()); // DEC-MEM-06
    MarkdownExporter markdown = new MarkdownExporter(); // time passed per call (14.10.1)
    String llmTransport =
        llm.provider() == EcspProperties.Provider.ANTHROPIC
            ? llm.anthropic().transport().name().toLowerCase(Locale.ROOT) // sync | batch
            : "offline"; // fake family
    NerModelStatus ner = nerModels.status();
    List<String> unavailableDetectors = new ArrayList<>(); // ascending (13.14)
    if (!ner.available()) unavailableDetectors.add("NER");
    SystemFacts facts =
        new SystemFacts(
            provider.providerId(),
            llmTransport,
            models,
            prices,
            llm.budgetLimitUsd(),
            props.upload().maxFileBytes(),
            props.upload().maxPages(),
            ocr.enabled(),
            ocrEngine,
            unavailableDetectors,
            appVersion);
    this.screeningService =
        new ScreeningService(
            new ScreeningService.Collaborators(
                ports.postings(),
                ports.applications(),
                ports.histories(),
                ports.profiles(),
                ports.tx(),
                importer,
                jobRunner,
                strategies,
                StrategyRegistry.INSTANCE.defaultName(),
                explanations,
                markdown,
                sandbox,
                anonymizer,
                privacyGate,
                gateway.availability(),
                ports.spendLedger(),
                facts,
                clock));

    guard.logSummary(tessdata); // the single event=config.summary line (17.1.10)
  }

  /** DEC-ARC-10: called once by EcspConfiguration after construction, before the web server accepts requests. */
  public void start() {
    RestartRecovery.Result r = recovery.run(); // own transaction (TransactionRunner)
    LOG.log(
        System.Logger.Level.INFO,
        "event=startup.recovery failedJobs="
            + r.failedJobs()
            + " skippedItems="
            + r.skippedItems()
            + " retryableApplications="
            + r.retryableApplications());
  }

  public ScreeningService screeningService() {
    return screeningService;
  }

  public OcrEngine ocrEngine() { // the proxy, for OcrHealthIndicator (17.4)
    return ocrEngine;
  }

  public NerModels nerModels() { // for NerHealthIndicator (17.4)
    return nerModels;
  }

  /** Graceful shutdown: let the running job item finish (NFR-05), then stop OCR and HTTP resources. */
  @Override
  public void close() {
    jobRunner.close(); // worker.shutdown(): no new jobs
    try {
      if (!jobWorker.awaitTermination(SHUTDOWN_GRACE.toMillis(), TimeUnit.MILLISECONDS)) {
        jobWorker.shutdownNow(); // leftovers are recovered at next start (DEC-PAT-45)
      }
    } catch (InterruptedException e) {
      jobWorker.shutdownNow();
      Thread.currentThread().interrupt();
    } finally {
      ocrWorker.shutdownNow(); // abandoned native calls run on daemon threads
      nerModels.close(); // releases the ONNX sessions
      if (httpClient != null) httpClient.close(); // Java 21: HttpClient is AutoCloseable
    }
  }

  /** No grace (AC-13-16 test helper, StandaloneApp.kill, change request #167): the running job item is interrupted, then close() stops the rest. */
  public void closeNow() {
    jobWorker.shutdownNow(); // close() then finds the worker terminated and does not wait
    close();
  }

  private static Map<Stage, ModelSelection> stageModels(
      String providerId, String model, String effort, EcspProperties.Stages s) {
    Map<Stage, ModelSelection> m = new EnumMap<>(Stage.class);
    m.put(Stage.SKILL_EXTRACTION, selection(providerId, model, effort, s.skillExtraction()));
    m.put(Stage.MATCHING, selection(providerId, model, effort, s.requirementMatching()));
    m.put(Stage.SCORING, selection(providerId, model, effort, s.rubricScoring()));
    m.put(Stage.JUSTIFICATION, selection(providerId, model, effort, s.justification()));
    return Collections.unmodifiableMap(m);
  }

  /** One model for every stage (OD-7); the stage effort, else ecsp.llm.effort (default high), always sent (DEC-LLM-EFFORT). */
  private static ModelSelection selection(
      String providerId, String model, String effort, EcspProperties.StageModel sm) {
    return new ModelSelection(providerId, model, sm.effortOr(effort), sm.maxTokens());
  }

  private static Map<Stage, Integer> promptVersions(EcspProperties.Stages s) {
    Map<Stage, Integer> m = new EnumMap<>(Stage.class);
    m.put(Stage.SKILL_EXTRACTION, s.skillExtraction().promptVersion());
    m.put(Stage.MATCHING, s.requirementMatching().promptVersion());
    m.put(Stage.SCORING, s.rubricScoring().promptVersion());
    m.put(Stage.JUSTIFICATION, s.justification().promptVersion());
    return Collections.unmodifiableMap(m);
  }

  private static PriceTable priceTable(Map<String, EcspProperties.Price> pricing) {
    Map<String, PriceTable.ModelPrice> m = new TreeMap<>();
    pricing.forEach(
        (model, p) ->
            m.put(
                model,
                new PriceTable.ModelPrice(
                    p.inputPerMtok(),
                    p.outputPerMtok(),
                    p.cacheReadPerMtok(),
                    p.cacheWritePerMtok())));
    return new PriceTable(m); // compact ctor copies (Map.copyOf)
  }
}
