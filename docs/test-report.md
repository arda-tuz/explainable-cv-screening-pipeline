# ECSP Test Report - unreleased (in progress)

Template: specification 18.13. Sections 1-5 and 7-9 are filled in by the release runs; section 6 records the AR-1 drill (18.8), which runs at scaffold and once per release.

## 1. Build under test
Pending: filled in by the release run.

## 2. Acceptance tests (SC-1)
Pending: filled in by the release run.

## 3. Additional E2E scenarios
Pending: filled in by the release run.

## 4. Success criteria
Pending: filled in by the release run.

## 5. Non-functional checks (18.11.10)
Pending: filled in by the release run.

## 6. Architecture and compile-time guarantees

### Scaffold run (BE1-ARCH, #16), 2026-10-21

State: ArchUnit rules A1, A2, A3, A10, A39, A40, A42, A43 enabled and passing (the other rules follow with their work packages, responsibilities part 7.4); `NegativeCompileTest` NC-00-control compiles (NC-01..NC-08 follow with their work packages, part 7.3). Merge gate of the S1 bootstrap (17.7.3): `./mvnw -B -ntp -Pbackend-only clean verify`, BUILD SUCCESS.

AR-1 expected-violation drill (18.8), run inside the dev container on the working tree and reverted with `git restore`:

(a) `spring-context` added to `backend/ecsp-domain/pom.xml`: the build fails in `enforce-jdk-only`.

```text
[ERROR] Failed to execute goal org.apache.maven.plugins:maven-enforcer-plugin:3.6.3:enforce (enforce-jdk-only) on project ecsp-domain:
[ERROR] ecsp-domain is pure Java 21 (owner directive 4, DEC-PAT-35, DEC-BUILD-02): no compile, runtime, provided or system dependency is allowed, and test scope allows only JUnit 6 and AssertJ.
[ERROR]    org.springframework:spring-context:jar:7.0.9 <--- banned via the exclude/include list
```

(b) Same dependency, `-Denforcer.skip=true`, `@org.springframework.stereotype.Component` on `kernel.RunId`: the module compiles and A2 `domain_imports_only_jdk` fails.

```text
[ERROR] tr.edu.etu.singleton.ecsp.ArchitectureRulesTest.domain_imports_only_jdk -- Time elapsed: 0.020 s <<< FAILURE!
Class <tr.edu.etu.singleton.ecsp.kernel.RunId> is annotated with <org.springframework.stereotype.Component> in (RunId.java:0)
```

(c) `new CachingLlmClient(..)` in package `gateway` outside `LlmGatewayAssembler`: run in the BE2-GATEWAY work package (#35, pull request #108), 2026-11-04, with a temporary class `gateway.DrillDecoratorBuilder` (removed afterwards); A28 `decorators_built_only_by_the_assembler` fails (the same line outside `gateway` is the compile error of NC-05).

```text
[ERROR] tr.edu.etu.singleton.ecsp.ArchitectureRulesTest.decorators_built_only_by_the_assembler -- Time elapsed: 0.035 s <<< FAILURE!
Method <tr.edu.etu.singleton.ecsp.gateway.DrillDecoratorBuilder.cached(tr.edu.etu.singleton.ecsp.port.LlmClient, tr.edu.etu.singleton.ecsp.port.LlmCacheStore)> calls constructor <tr.edu.etu.singleton.ecsp.gateway.CachingLlmClient.<init>(tr.edu.etu.singleton.ecsp.port.LlmClient, tr.edu.etu.singleton.ecsp.port.LlmCacheStore, tr.edu.etu.singleton.ecsp.gateway.CacheKeys)> in (DrillDecoratorBuilder.java:11)
```

## 7. Accessibility and visual review
Pending: filled in by the release run.

## 8. Defects and flakiness
Pending: filled in by the release run.

## 9. Refinements and limitations
Pending: filled in by the release run.
