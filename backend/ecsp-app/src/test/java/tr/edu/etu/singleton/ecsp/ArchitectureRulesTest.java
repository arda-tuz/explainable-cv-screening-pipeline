package tr.edu.etu.singleton.ecsp;

import static com.tngtech.archunit.base.DescribedPredicate.not;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.assignableTo;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.equivalentTo;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAnyPackage;
import static com.tngtech.archunit.core.domain.properties.CanBeAnnotated.Predicates.annotatedWith;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.fields;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noCodeUnits;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noFields;
import static com.tngtech.archunit.library.Architectures.layeredArchitecture;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaCodeUnit;
import com.tngtech.archunit.core.domain.JavaConstructorCall;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.domain.JavaMethodCall;
import com.tngtech.archunit.core.domain.JavaModifier;
import com.tngtech.archunit.core.domain.TryCatchBlock;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import com.tngtech.archunit.library.GeneralCodingRules;
import com.tngtech.archunit.library.dependencies.SliceAssignment;
import com.tngtech.archunit.library.dependencies.SliceIdentifier;
import io.swagger.v3.oas.annotations.Operation;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tr.edu.etu.singleton.ecsp.anonymization.Clearance;
import tr.edu.etu.singleton.ecsp.anonymization.PrivacyGate;
import tr.edu.etu.singleton.ecsp.anonymization.SanitizedText;
import tr.edu.etu.singleton.ecsp.application.ScreeningService;
import tr.edu.etu.singleton.ecsp.gateway.LlmClientDecorator;
import tr.edu.etu.singleton.ecsp.gateway.LlmProviderFactory;
import tr.edu.etu.singleton.ecsp.history.AuditTrail;
import tr.edu.etu.singleton.ecsp.history.ReadableTrail;
import tr.edu.etu.singleton.ecsp.history.SandboxTrail;
import tr.edu.etu.singleton.ecsp.history.ScreeningHistory;
import tr.edu.etu.singleton.ecsp.history.StageChange;
import tr.edu.etu.singleton.ecsp.infrastructure.llm.ApiKey;
import tr.edu.etu.singleton.ecsp.infrastructure.llm.ApiKeyFile;
import tr.edu.etu.singleton.ecsp.infrastructure.llm.ClaudeBatchLlmAdapter;
import tr.edu.etu.singleton.ecsp.infrastructure.llm.ClaudeLlmAdapter;
import tr.edu.etu.singleton.ecsp.infrastructure.llm.FakeLlmClient;
import tr.edu.etu.singleton.ecsp.lifecycle.ApplicationLifecycle;
import tr.edu.etu.singleton.ecsp.pipeline.AbstractLlmStageFilter;
import tr.edu.etu.singleton.ecsp.pipeline.AbstractPipelineFilter;
import tr.edu.etu.singleton.ecsp.pipeline.PipelineListener;
import tr.edu.etu.singleton.ecsp.pipeline.ScreeningPipeline;
import tr.edu.etu.singleton.ecsp.port.LlmCacheStore;
import tr.edu.etu.singleton.ecsp.port.LlmClient;
import tr.edu.etu.singleton.ecsp.port.LlmRequestLog;
import tr.edu.etu.singleton.ecsp.port.PromptVariable;
import tr.edu.etu.singleton.ecsp.port.SpendLedger;
import tr.edu.etu.singleton.ecsp.port.TransactionRunner;
import tr.edu.etu.singleton.ecsp.posting.StrategyParameters;
import tr.edu.etu.singleton.ecsp.profile.CandidateFact;
import tr.edu.etu.singleton.ecsp.profile.CandidateProfile;
import tr.edu.etu.singleton.ecsp.profile.CandidateProfileBuilder;
import tr.edu.etu.singleton.ecsp.profile.MementoState;
import tr.edu.etu.singleton.ecsp.scoring.ScoringStrategy;
import tr.edu.etu.singleton.ecsp.scoring.StrategyRegistry;
import tr.edu.etu.singleton.ecsp.spec.Violation;

/**
 * ArchUnit suite of section 3.6 (L5, 18.8). Demonstrates Layered architecture; Ports and adapters;
 * Composition Root; PAT-01; PAT-06 and, through the rules added by later work packages, every
 * pattern of the rule catalogue 3.6.1 (each rule names the pattern it demonstrates).
 *
 * <p>BE1-ARCH writes the harness and the global rules A1, A2, A3, A10, A39, A40, A42, A43. Every
 * other rule is added by the work package of responsibilities part 7.4, one field per rule, in its
 * section below (GR-5: append only, never edit a rule of another work package).
 */
@AnalyzeClasses(
    packages = "tr.edu.etu.singleton.ecsp",
    importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureRulesTest {

  static final String ROOT = "tr.edu.etu.singleton.ecsp";
  static final String[] DOMAIN = {
    ROOT + ".kernel..",
    ROOT + ".spec..",
    ROOT + ".posting..",
    ROOT + ".history..",
    ROOT + ".profile..",
    ROOT + ".lifecycle..",
    ROOT + ".anonymization..",
    ROOT + ".port..",
    ROOT + ".gateway..",
    ROOT + ".oracle..",
    ROOT + ".scoring..",
    ROOT + ".pipeline..",
    ROOT + ".extraction..",
    ROOT + ".explanation..",
    ROOT + ".sandbox.."
  };
  static final String APPLICATION = ROOT + ".application..";
  static final String[] PURE = concat(DOMAIN, APPLICATION);
  static final String API = ROOT + ".api..";
  static final String COMPOSITION = ROOT + ".infrastructure.config..";
  static final String INFRA = ROOT + ".infrastructure..";
  static final String ASSEMBLY = "tr.edu.etu.singleton.ecsp.infrastructure.config.EcspAssembly";
  static final String REQUEST_FACTORY = ROOT + ".oracle.LlmRequestFactory";
  static final String SCREENING_SERVICE = ROOT + ".application.ScreeningService";
  static final String STRATEGY_REGISTRY = ROOT + ".scoring.StrategyRegistry";
  // by name: HistoryRepository is delivered by MU2-REPO (A37)
  static final String HISTORY_REPOSITORY = ROOT + ".port.HistoryRepository";
  // by name: built in S3 (A28)
  static final String GATEWAY_ASSEMBLER = "tr.edu.etu.singleton.ecsp.gateway.LlmGatewayAssembler";
  // by name: the application.job types of A11 come with MU3-JOBS (S3)
  static final String[] JOB_PORT_TYPES = {
    ROOT + ".application.job.JobRepository",
    ROOT + ".application.job.JobItemRow",
    ROOT + ".application.job.ItemOutcome",
    ROOT + ".application.JobView" // MU3-JOBS: JobView lives in application (3.4.2, DEC-BUILD-16)
  };

  // Declared before the rules: a static initializer may not forward-reference a later static field
  // (javac "illegal forward reference"), and no_cycles below uses ECSP_SLICES.
  /** Slices = rows of the dependency table 3.3.1 (DEC-ARC-11). Longest prefix first. */
  static final List<String> SLICE_ROOTS =
      List.of(
          "anonymization.rules",
          "anonymization",
          "pipeline",
          "port",
          "application",
          "infrastructure.config",
          "infrastructure.persistence",
          "infrastructure.json",
          "infrastructure.llm",
          "infrastructure.text",
          "infrastructure.ner",
          "infrastructure.tx",
          "kernel",
          "spec",
          "posting",
          "history",
          "profile",
          "lifecycle",
          "gateway",
          "oracle",
          "scoring",
          "extraction",
          "explanation",
          "sandbox",
          "api");

  static final SliceAssignment ECSP_SLICES =
      new SliceAssignment() {
        @Override
        public SliceIdentifier getIdentifierOf(JavaClass c) {
          String p = c.getPackageName();
          if (p.equals(ROOT)) return SliceIdentifier.of("root");
          if (!p.startsWith(ROOT + ".")) return SliceIdentifier.ignore();
          String rel = p.substring(ROOT.length() + 1);
          for (String s : SLICE_ROOTS) {
            if (rel.equals(s) || rel.startsWith(s + ".")) return SliceIdentifier.of(s);
          }
          return SliceIdentifier.of(rel); // an unlisted package is its own slice
        }

        @Override
        public String getDescription() {
          return "ECSP slices of section 3.3.1";
        }
      };

  // ---------------------------------------------------------------- A. layers, modules, libraries
  // A1 layers - Layered architecture (BE1-ARCH). Application and Infrastructure hold classes, so
  // both are full layers again (3.6.2 scaffold check 4, change request #95, part 7.4).
  @ArchTest
  static final ArchRule layers =
      layeredArchitecture()
          .consideringOnlyDependenciesInLayers()
          .layer("Composition")
          .definedBy(resideInAPackage(COMPOSITION).or(resideInAPackage(ROOT)))
          .layer("Api")
          .definedBy(API)
          .layer("Application")
          .definedBy(APPLICATION)
          .layer("Domain")
          .definedBy(DOMAIN)
          .layer("Infrastructure")
          .definedBy(resideInAPackage(INFRA).and(not(resideInAPackage(COMPOSITION))))
          .whereLayer("Composition")
          .mayNotBeAccessedByAnyLayer()
          .whereLayer("Api")
          .mayOnlyBeAccessedByLayers("Composition")
          .whereLayer("Application")
          .mayOnlyBeAccessedByLayers("Api", "Composition", "Infrastructure")
          .whereLayer("Infrastructure")
          .mayOnlyBeAccessedByLayers("Composition")
          .whereLayer("Domain")
          .mayOnlyBeAccessedByLayers("Application", "Api", "Infrastructure", "Composition");

  // A2 domain_imports_only_jdk - Ports and adapters (pure core, OD-4) (BE1-ARCH)
  @ArchTest
  static final ArchRule domain_imports_only_jdk =
      classes()
          .that()
          .resideInAnyPackage(PURE)
          .should()
          .onlyDependOnClassesThat()
          .resideInAnyPackage(concat(PURE, "java..", "javax.crypto.."));

  // A3 restricted_jdk_apis_stay_out_of_pure_code - Ports and adapters (BE1-ARCH)
  @ArchTest
  static final ArchRule restricted_jdk_apis_stay_out_of_pure_code =
      noClasses()
          .that()
          .resideInAnyPackage(PURE)
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage(
              "java.net.http..", "java.sql..", "java.util.logging..", "java.beans..", "java.rmi..");

  // A4 awt_only_in_port_and_extraction - Ports and adapters (AR3-UC01)
  @ArchTest
  static final ArchRule awt_only_in_port_and_extraction =
      noClasses()
          .that()
          .resideInAnyPackage(PURE)
          .and()
          .resideOutsideOfPackages(ROOT + ".port..", ROOT + ".extraction..")
          .should()
          .dependOnClassesThat()
          .resideInAPackage("java.awt..")
          .orShould()
          .dependOnClassesThat()
          .resideInAPackage("javax.imageio..");

  // A4 only_awt_image_in_port_and_extraction - Ports and adapters (AR3-UC01)
  @ArchTest
  static final ArchRule only_awt_image_in_port_and_extraction =
      noClasses()
          .that()
          .resideInAnyPackage(ROOT + ".port..", ROOT + ".extraction..")
          .should()
          .dependOnClassesThat(
              resideInAPackage("java.awt..").and(not(resideInAPackage("java.awt.image.."))));

  // A5 pdf_and_ocr_libraries_only_in_text_adapters - PAT-07; Ports and adapters (AR3-UC01)
  @ArchTest
  static final ArchRule pdf_and_ocr_libraries_only_in_text_adapters =
      noClasses()
          .that()
          .resideOutsideOfPackage(ROOT + ".infrastructure.text..")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage(
              "org.apache.pdfbox..",
              "org.apache.tika..",
              "net.sourceforge.tess4j..",
              "net.sourceforge.lept4j..",
              "com.sun.jna..");

  // A8 jackson_only_at_the_json_edges - PAT-07 (MU2-JSON)
  @ArchTest
  static final ArchRule jackson_only_at_the_json_edges =
      noClasses()
          .that()
          .resideOutsideOfPackages(
              ROOT + ".infrastructure.json..",
              ROOT + ".infrastructure.llm..",
              ROOT + ".infrastructure.persistence..",
              API,
              COMPOSITION)
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage("tools.jackson..", "com.fasterxml.jackson..");

  // A7 jpa_only_in_persistence_adapters - PAT-07; Repository (MU2-PERSIST)
  @ArchTest
  static final ArchRule jpa_only_in_persistence_adapters =
      noClasses()
          .that()
          .resideOutsideOfPackage(ROOT + ".infrastructure.persistence..")
          .should()
          .dependOnClassesThat(
              resideInAnyPackage("jakarta.persistence..", "org.springframework.data..")
                  .or(
                      resideInAPackage("org.hibernate..")
                          .and(not(resideInAPackage("org.hibernate.validator..")))));

  // A51 ner_libraries_only_in_ner_adapter - PAT-07; Ports and adapters (AR2-NER)
  @ArchTest
  static final ArchRule ner_libraries_only_in_ner_adapter =
      noClasses()
          .that()
          .resideOutsideOfPackage(ROOT + ".infrastructure.ner..")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage("opennlp..", "ai.onnxruntime..");

  // A9 web_stack_only_in_api_and_config - Layered architecture; Client-server (MU2-FACADE)
  @ArchTest
  static final ArchRule web_stack_only_in_api_and_config =
      noClasses()
          .that()
          .resideOutsideOfPackages(API, COMPOSITION)
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage("org.springframework.web..", "jakarta.servlet..");

  // A10 ports_do_not_know_application - Ports and adapters (BE1-ARCH)
  @ArchTest
  static final ArchRule ports_do_not_know_application =
      noClasses()
          .that()
          .resideInAPackage(ROOT + ".port..")
          .should()
          .dependOnClassesThat()
          .resideInAPackage(APPLICATION);

  // A6 http_and_schema_libraries_only_in_llm_adapters - PAT-07 (BE2-ILLM)
  @ArchTest
  static final ArchRule http_and_schema_libraries_only_in_llm_adapters =
      noClasses()
          .that()
          .resideOutsideOfPackages(
              ROOT + ".infrastructure.llm..", COMPOSITION) // EcspAssembly owns the HttpClient
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage("java.net.http..", "com.networknt..", "com.anthropic..", "okhttp3..");

  // A11 infrastructure_sees_only_application_ports - Ports and adapters; Layered architecture
  // (MU2-PERSIST). The allowed types are named by their full names like A28: they come with
  // MU3-JOBS, a class literal would not compile yet. belongToAnyOfNamed matches nested classes like
  // belongToAnyOf (JobView.JobCurrentItem, JobView.JobItemFailure).
  @ArchTest
  static final ArchRule infrastructure_sees_only_application_ports =
      noClasses()
          .that()
          .resideInAPackage(INFRA)
          .and()
          .resideOutsideOfPackage(COMPOSITION)
          .should()
          .dependOnClassesThat(
              resideInAPackage(APPLICATION).and(not(belongToAnyOfNamed(JOB_PORT_TYPES))));

  // A12 pipeline_does_not_know_application - Layered architecture; PAT-10 (AL2-PIPELINE)
  @ArchTest
  static final ArchRule pipeline_does_not_know_application =
      noClasses()
          .that()
          .resideInAnyPackage(DOMAIN)
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage(APPLICATION, API, INFRA);

  // A13 facade_is_the_only_entry - PAT-05; H-5; Value Object (MU2-FACADE)
  @ArchTest
  static final ArchRule facade_is_the_only_entry =
      noClasses()
          .that()
          .resideInAPackage(API)
          .should()
          .dependOnClassesThat(
              resideInAnyPackage(PURE)
                  .and(not(valueType()))
                  .and(not(equivalentTo(ScreeningService.class))));

  // ---------------------------------------------------------------- B. Template Method, Audited
  // Step, Memento, Builder (rules of part 7.4 added by their work packages)

  // A14 filters_extend_the_template - PAT-01; PAT-09; Pipes and filters (AL2-PIPELINE)
  // allowEmptyShould until AL3-PARSING adds the first filter, ArchUnit fails on an empty rule.
  @ArchTest
  static final ArchRule filters_extend_the_template =
      classes()
          .that()
          .resideInAPackage(ROOT + ".pipeline.filters")
          .and()
          .areTopLevelClasses()
          .and()
          .haveSimpleNameEndingWith("Filter")
          .should()
          .beAssignableTo(AbstractPipelineFilter.class)
          .allowEmptyShould(true);

  // A15 process_is_final - PAT-01 (AL2-PIPELINE)
  @ArchTest
  static final ArchRule process_is_final =
      methods()
          .that()
          .haveName("process")
          .and()
          .areDeclaredIn(AbstractPipelineFilter.class)
          .should()
          .haveModifier(JavaModifier.FINAL);

  // A16 llm_stage_do_process_is_final - PAT-01; PAT-13 (AL2-ORACLE)
  @ArchTest
  static final ArchRule llm_stage_do_process_is_final =
      methods()
          .that()
          .haveName("doProcess")
          .and()
          .areDeclaredIn(AbstractLlmStageFilter.class)
          .should()
          .haveModifier(JavaModifier.FINAL);

  // A17 no_catch_of_runtime_exception_in_filters - PAT-01; PAT-09 (AL2-PIPELINE)
  @ArchTest
  static final ArchRule no_catch_of_runtime_exception_in_filters =
      noCodeUnits()
          .that()
          .areDeclaredInClassesThat()
          .resideInAPackage(ROOT + ".pipeline.filters..")
          .should(catchBroadExceptions());

  // A18 only_the_template_writes_history - PAT-09; H-1 (AL2-PIPELINE)
  @ArchTest
  static final ArchRule only_the_template_writes_history =
      noClasses()
          .that()
          .resideOutsideOfPackages(ROOT + ".pipeline", ROOT + ".history")
          .should()
          .callMethodWhere(invokes(AuditTrail.class, "saveBefore", "record"));

  // A19 wide_mementos_are_private - PAT-04 (BE1-BUILDER)
  @ArchTest
  static final ArchRule wide_mementos_are_private =
      classes()
          .that()
          .resideInAPackage(ROOT + ".profile")
          .and()
          .areNestedClasses()
          .and()
          .haveSimpleNameEndingWith("Snapshot")
          .should()
          .bePrivate();

  // A20 only_persistence_opens_mementos - PAT-04 (BE1-BUILDER)
  @ArchTest
  static final ArchRule only_persistence_opens_mementos =
      noClasses()
          .that()
          .resideOutsideOfPackages(
              ROOT + ".profile",
              ROOT + ".infrastructure.persistence..",
              ROOT + ".infrastructure.json..")
          .should()
          .dependOnClassesThat()
          .belongToAnyOf(CandidateProfileBuilder.MementoCodec.class, MementoState.class);

  // A21 profiles_only_from_builder - PAT-02 (BE1-BUILDER)
  @ArchTest
  static final ArchRule profiles_only_from_builder =
      noClasses()
          .that()
          .doNotHaveFullyQualifiedName(CandidateProfileBuilder.class.getName())
          .and()
          .resideOutsideOfPackage(ROOT + ".infrastructure.json..")
          .should()
          .callConstructorWhere(constructs(CandidateProfile.class));

  // ---------------------------------------------------------------- C. Strategy, Singleton
  // (rules of part 7.4 added by their work packages)

  // A22 pipeline_does_not_know_concrete_strategies - PAT-03 (AR3-PATTESTS)
  // allowEmptyShould until AL2-PIPELINE adds the pipeline package, ArchUnit fails on an empty rule.
  @ArchTest
  static final ArchRule pipeline_does_not_know_concrete_strategies =
      noClasses()
          .that()
          .resideInAPackage(ROOT + ".pipeline..")
          .should()
          .dependOnClassesThat(
              JavaClass.Predicates.assignableTo(ScoringStrategy.class)
                  .and(not(JavaClass.Predicates.equivalentTo(ScoringStrategy.class))))
          .allowEmptyShould(true);

  // A23 strategies_do_not_reference_registry - PAT-06 (AR3-PATTESTS)
  // The registry is named by its full name like A28: StrategyRegistry comes with AR3-SCORING.
  @ArchTest
  static final ArchRule strategies_do_not_reference_registry =
      noClasses()
          .that()
          .implement(ScoringStrategy.class)
          .should()
          .dependOnClassesThat()
          .haveFullyQualifiedName(STRATEGY_REGISTRY);

  // A24 only_assembly_uses_registry_instance - PAT-06; H-4; Composition Root (AR3-SCORING)
  @ArchTest
  static final ArchRule only_assembly_uses_registry_instance =
      noClasses()
          .that()
          .doNotHaveFullyQualifiedName(ASSEMBLY)
          .and()
          .doNotBelongToAnyOf(StrategyRegistry.class)
          .should()
          .accessField(StrategyRegistry.class, "INSTANCE");

  // A25 strategy_registry_is_an_enum_singleton - PAT-06 (AR3-SCORING)
  @ArchTest
  static final ArchRule strategy_registry_is_an_enum_singleton =
      classes().that().haveSimpleName("StrategyRegistry").should().beEnums();

  // ---------------------------------------------------------------- D. Decorator, Abstract
  // Factory, Verified Oracle, Sanitized Channel (rules of part 7.4 added by their work packages)

  // A26 llm_clients_live_in_gateway_or_adapter - PAT-08 (BE2-GATEWAY)
  @ArchTest
  static final ArchRule llm_clients_live_in_gateway_or_adapter =
      classes()
          .that()
          .implement(LlmClient.class)
          .should()
          .resideInAnyPackage(ROOT + ".gateway", ROOT + ".infrastructure.llm..");

  // A27 decorator_subclasses_live_in_gateway - PAT-08; PAT-21 (BE2-GATEWAY)
  @ArchTest
  static final ArchRule decorator_subclasses_live_in_gateway =
      classes()
          .that()
          .areAssignableTo(LlmClientDecorator.class)
          .should()
          .resideInAPackage(ROOT + ".gateway");

  // A28 decorators_built_only_by_the_assembler - PAT-08; H-3; Composition Root (BE2-GATEWAY)
  // The assembler is named by its fully qualified name (change request #107): LlmGatewayAssembler
  // is delivered by BE3-GWASM, so a class literal would not compile before it exists.
  @ArchTest
  static final ArchRule decorators_built_only_by_the_assembler =
      noClasses()
          .that()
          .doNotHaveFullyQualifiedName(GATEWAY_ASSEMBLER)
          .should()
          .callConstructorWhere(constructsStrictSubtypeOf(LlmClientDecorator.class));

  // A29 transports_built_only_by_provider_factories - PAT-14; H-3; Composition Root (BE2-ILLM)
  @ArchTest
  static final ArchRule transports_built_only_by_provider_factories =
      noClasses()
          .that()
          .doNotImplement(LlmProviderFactory.class)
          .should()
          .callConstructorWhere(
              constructs(ClaudeLlmAdapter.class, ClaudeBatchLlmAdapter.class, FakeLlmClient.class));

  // A30 no_unverified_llm_calls - PAT-20 (AL2-ORACLE)
  @ArchTest
  static final ArchRule no_unverified_llm_calls =
      noClasses()
          .that()
          .resideOutsideOfPackages(ROOT + ".oracle..", ROOT + ".gateway..")
          .should()
          .callMethodWhere(invokes(LlmClient.class, "complete"));

  // A31 known_ids_only_from_verifiers - PAT-20 (AL2-ORACLE)
  @ArchTest
  static final ArchRule known_ids_only_from_verifiers =
      noClasses()
          .that()
          .resideOutsideOfPackages(
              ROOT + ".pipeline.filters..", ROOT + ".scoring..", ROOT + ".spec..")
          .should()
          .callConstructor(Violation.class, String.class, String.class, String.class, String.class);

  // A32 trusted_variables_only_from_request_factory - PAT-21 (AR2-GATE)
  // The factory and the facade are named by their full names, like A28: LlmRequestFactory comes
  // with AR2-REQF and ScreeningService with MU2-FACADE, a class literal would not compile yet.
  @ArchTest
  static final ArchRule trusted_variables_only_from_request_factory =
      noClasses()
          .that()
          .resideOutsideOfPackage(ROOT + ".port")
          .and()
          .doNotHaveFullyQualifiedName(REQUEST_FACTORY)
          .should()
          .callConstructor(
              PromptVariable.Trusted.class,
              String.class,
              String.class,
              PromptVariable.TrustedOrigin.class);

  // A33 minting_only_in_request_factory - PAT-21 (AR2-GATE)
  @ArchTest
  static final ArchRule minting_only_in_request_factory =
      noClasses()
          .that()
          .doNotHaveFullyQualifiedName(REQUEST_FACTORY)
          .should()
          .callMethodWhere(invokes(PrivacyGate.class, "mint", "mintDerived"));

  // A34 standard_gate_only_from_assembly - PAT-21; Composition Root (AR2-GATE)
  @ArchTest
  static final ArchRule standard_gate_only_from_assembly =
      noClasses()
          .that()
          .doNotHaveFullyQualifiedName(ASSEMBLY)
          .should()
          .callMethodWhere(invokes(PrivacyGate.class, "standard"));

  // A35 clearance_only_from_review_or_persistence - PAT-21 (AR2-GATE)
  @ArchTest
  static final ArchRule clearance_only_from_review_or_persistence =
      noClasses()
          .that()
          .doNotHaveFullyQualifiedName(SCREENING_SERVICE)
          .and()
          .resideOutsideOfPackage(ROOT + ".infrastructure.persistence..")
          .should()
          .callMethodWhere(invokes(Clearance.class, "confirmedByReviewer"));

  // A36 sanitized_text_not_in_api_or_persistence - PAT-21 (AR2-GATE)
  @ArchTest
  static final ArchRule sanitized_text_not_in_api_or_persistence =
      noClasses()
          .that()
          .resideInAnyPackage(
              API, ROOT + ".infrastructure.persistence..", ROOT + ".infrastructure.json..")
          .should()
          .dependOnClassesThat()
          .belongToAnyOf(SanitizedText.class);

  // A46 anonymization_never_logs - PAT-21 (AR2-GATE)
  @ArchTest
  static final ArchRule anonymization_never_logs =
      noClasses()
          .that()
          .resideInAPackage(ROOT + ".anonymization..")
          .should()
          .dependOnClassesThat()
          .belongToAnyOf(System.Logger.class); // also matches System.Logger.Level

  // A50 api_key_only_from_key_file (part 1) - PAT-07; DEC-GW-15 (BE2-ILLM)
  @ArchTest
  static final ArchRule api_key_only_from_key_file =
      noClasses()
          .that()
          .doNotBelongToAnyOf(ApiKeyFile.class)
          .should()
          .callConstructorWhere(constructs(ApiKey.class));

  // A50 api_key_types_stay_in_llm_adapters (part 2) - PAT-07; DEC-GW-15 (BE2-ILLM)
  @ArchTest
  static final ArchRule api_key_types_stay_in_llm_adapters =
      noClasses()
          .that()
          .resideOutsideOfPackages(ROOT + ".infrastructure.llm..", COMPOSITION)
          .should()
          .dependOnClassesThat()
          .belongToAnyOf(ApiKeyFile.class, ApiKey.class);

  // ---------------------------------------------------------------- E. Observer, Sandboxed
  // variant, general

  // A37 listeners_do_not_touch_history - PAT-10; H-6 (AL2-PIPELINE)
  // HistoryRepository is named by its full name like A28: it comes with MU2-REPO.
  @ArchTest
  static final ArchRule listeners_do_not_touch_history =
      noClasses()
          .that()
          .implement(PipelineListener.class)
          .should()
          .dependOnClassesThat()
          .belongToAnyOf(
              AuditTrail.class,
              ReadableTrail.class,
              ScreeningHistory.class,
              SandboxTrail.class,
              ScreeningPipeline.class,
              AbstractPipelineFilter.class)
          .orShould()
          .dependOnClassesThat()
          .haveFullyQualifiedName(HISTORY_REPOSITORY)
          .allowEmptyShould(true);

  // A38 sandbox_has_no_repository - PAT-09 Sandboxed variant; Repository (BE3-UC04)
  @ArchTest
  static final ArchRule sandbox_has_no_repository =
      noClasses()
          .that()
          .resideInAPackage(ROOT + ".sandbox..")
          .should()
          .dependOnClassesThat()
          .haveSimpleNameEndingWith("Repository")
          .orShould()
          .dependOnClassesThat()
          .belongToAnyOf(
              TransactionRunner.class, LlmCacheStore.class, LlmRequestLog.class, SpendLedger.class);

  // A39 no_static_mutable_fields - PAT-06 (the enum instance is the only static state, J-5)
  // (BE1-ARCH)
  @ArchTest
  static final ArchRule no_static_mutable_fields =
      noFields()
          .that()
          .areDeclaredInClassesThat()
          .resideInAnyPackage(PURE)
          .and()
          .areStatic()
          .should()
          .notBeFinal();

  // A40 no_cycles - Layered architecture (BE1-ARCH)
  @ArchTest
  static final ArchRule no_cycles = slices().assignedFrom(ECSP_SLICES).should().beFreeOfCycles();

  // A41 no_system_streams and A44 no_jul are retired (DEC-TEST-16): logging hygiene, not a
  // pattern; review rule 17.3 L4.
  // A42 no_field_injection - Composition Root (BE1-ARCH)
  @ArchTest
  static final ArchRule no_field_injection =
      GeneralCodingRules.NO_CLASSES_SHOULD_USE_FIELD_INJECTION;

  // A43 no_generic_exceptions - PAT-01 (typed, coded failures feed the template's exhaustive
  // mapping, 6.6) (BE1-ARCH)
  @ArchTest
  static final ArchRule no_generic_exceptions =
      GeneralCodingRules.NO_CLASSES_SHOULD_THROW_GENERIC_EXCEPTIONS;

  // ---------------------------------------------------------------- F. rules requested by
  // sections 6, 9, 14, 15 (rules of part 7.4 added by their work packages)

  // A45 pipeline_fields_are_final - PAT-01; PAT-09; Pipes and filters (AL2-PIPELINE)
  @ArchTest
  static final ArchRule pipeline_fields_are_final =
      fields()
          .that()
          .areDeclaredInClassesThat(
              resideInAPackage(ROOT + ".pipeline.filters..")
                  .and(JavaClass.Predicates.TOP_LEVEL_CLASSES)
                  .or(JavaClass.Predicates.equivalentTo(ScreeningPipeline.class)))
          .should()
          .beFinal();

  // A47 lifecycle_state_read_only_by_persistence - PAT-12 (MU2-FACADE)
  @ArchTest
  static final ArchRule lifecycle_state_read_only_by_persistence =
      noClasses()
          .that()
          .resideOutsideOfPackages(ROOT + ".lifecycle", ROOT + ".infrastructure.persistence..")
          .should()
          .callMethodWhere(invokes(ApplicationLifecycle.class, "state"));

  // A48 api_has_no_transactions - PAT-05; Unit of Work (MU2-FACADE)
  @ArchTest
  static final ArchRule api_has_no_transactions =
      noClasses()
          .that()
          .resideInAPackage(API)
          .should()
          .beAnnotatedWith("org.springframework.transaction.annotation.Transactional")
          .orShould()
          .beAnnotatedWith("jakarta.transaction.Transactional")
          .orShould()
          .dependOnClassesThat()
          .resideInAnyPackage("org.springframework.transaction..", "jakarta.transaction..");

  // A49 api_operation_ids_unique - Client-server (generated client contract, 16.4) (MU2-FACADE)
  @ArchTest
  static final ArchRule api_operation_ids_unique =
      methods()
          .that()
          .areDeclaredInClassesThat(resideInAPackage(API).and(annotatedWith(RestController.class)))
          .and()
          .arePublic()
          .and()
          .areMetaAnnotatedWith(RequestMapping.class) // @GetMapping, @PostMapping, ...
          .should(haveUniqueNonBlankOperationId());

  // ---------------------------------------------------------------- helpers
  // valueType: used by A13 (MU2-FACADE)
  /** Records, enums, exceptions and the three sealed value interfaces the Facade returns (DEC-ARC-08). */
  static DescribedPredicate<JavaClass> valueType() {
    return assignableTo(Record.class)
        .or(assignableTo(Enum.class))
        .or(assignableTo(RuntimeException.class))
        .or(assignableTo(StrategyParameters.class))
        .or(assignableTo(StageChange.class))
        .or(assignableTo(CandidateFact.class))
        .as("a value type");
  }

  // haveUniqueNonBlankOperationId: used by A49 (MU2-FACADE)
  /** A49: one @Operation per handler, non-blank operationId, no duplicates across all checked methods. */
  static ArchCondition<JavaMethod> haveUniqueNonBlankOperationId() {
    return new ArchCondition<>("have an @Operation with a non-blank, unique operationId") {
      private final Map<String, String> seen = new HashMap<>();

      @Override
      public void init(Collection<JavaMethod> allMethods) {
        seen.clear();
      }

      @Override
      public void check(JavaMethod method, ConditionEvents events) {
        String id =
            method.tryGetAnnotationOfType(Operation.class).map(Operation::operationId).orElse("");
        if (id.isBlank()) {
          events.add(
              SimpleConditionEvent.violated(method, method.getFullName() + " has no operationId"));
          return;
        }
        String previous = seen.putIfAbsent(id, method.getFullName());
        if (previous != null) {
          events.add(
              SimpleConditionEvent.violated(
                  method,
                  "operationId "
                      + id
                      + " is used by "
                      + previous
                      + " and "
                      + method.getFullName()));
        }
      }
    };
  }

  // invokes: used by A33-A35 (AR2-GATE) and later rules
  static DescribedPredicate<JavaMethodCall> invokes(Class<?> owner, String... methods) {
    Set<String> names = Set.of(methods);
    return DescribedPredicate.describe(
        "calls " + owner.getSimpleName() + "." + names,
        call -> call.getTargetOwner().isEquivalentTo(owner) && names.contains(call.getName()));
  }

  // belongToAnyOfNamed: used by A11 (MU2-PERSIST); belongToAnyOf by fully qualified name
  static DescribedPredicate<JavaClass> belongToAnyOfNamed(String... names) {
    Set<String> tops = Set.of(names);
    return DescribedPredicate.describe(
        "belong to any of " + tops,
        c -> {
          String n = c.getName();
          int nested = n.indexOf('$');
          return tops.contains(nested < 0 ? n : n.substring(0, nested));
        });
  }

  // constructs: used by A21 (BE1-BUILDER) and later rules
  static DescribedPredicate<JavaConstructorCall> constructs(Class<?>... types) {
    Set<String> names =
        Arrays.stream(types).map(Class::getName).collect(Collectors.toUnmodifiableSet());
    return DescribedPredicate.describe(
        "constructs one of " + names, call -> names.contains(call.getTargetOwner().getName()));
  }

  // constructsStrictSubtypeOf: used by A28 (BE2-GATEWAY)
  static DescribedPredicate<JavaConstructorCall> constructsStrictSubtypeOf(Class<?> base) {
    return DescribedPredicate.describe(
        "constructs a strict subtype of " + base.getSimpleName(),
        call ->
            call.getTargetOwner().isAssignableTo(base)
                && !call.getTargetOwner().isEquivalentTo(base));
  }

  // catchBroadExceptions: used by A17 (AL2-PIPELINE)
  static ArchCondition<JavaCodeUnit> catchBroadExceptions() {
    Set<String> broad =
        Set.of("java.lang.RuntimeException", "java.lang.Exception", "java.lang.Throwable");
    return new ArchCondition<>("catch RuntimeException, Exception or Throwable") {
      @Override
      public void check(JavaCodeUnit unit, ConditionEvents events) {
        for (TryCatchBlock block : unit.getTryCatchBlocks()) {
          for (JavaClass caught : block.getCaughtThrowables()) {
            if (broad.contains(caught.getName())) {
              events.add(
                  SimpleConditionEvent.satisfied(
                      unit, unit.getFullName() + " catches " + caught.getName()));
            }
          }
        }
      }
    };
  }

  static String[] concat(String[] first, String... more) {
    String[] all = Arrays.copyOf(first, first.length + more.length);
    System.arraycopy(more, 0, all, first.length, more.length);
    return all;
  }
}
