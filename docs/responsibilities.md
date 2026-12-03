# ECSP - Responsibilities and Schedule

Version 1.17, 2026-12-03. Companion of `bil482-spec.md` (version 2.49); both are mirrored by the GitHub issues of the work packages (rule GR-12). The specification says **what** ECSP is; this file says **who** builds each part, **in which sprint**, and **how** the work is handed over. Plain numbers such as 9.22 or 13.5.1 always refer to sections of the specification; this file's own parts are written Part 1 to Part 12 (part 1.2 is the Definition of Done). Identifiers such as PAT-21, AT-03 or E2E-75 are defined in the specification.

Scope: development of the product only. Reports, other documents, presentations and course assignment packages are not part of this plan (part 11).

## Contents

- Part 1. Ground rules
- Part 2. Calendar
- Part 3. Members: areas, patterns and load
- Part 4. Sprint plans
- Part 5. Work packages
- Part 6. Shared files ("growing types")
- Part 7. Tests and pattern evidence
- Part 8. Files and directories
- Part 9. Specification coverage map
- Part 10. Success criteria, measurements, risks and closure
- Part 11. Out of scope
- Part 12. How completeness and balance were checked

## Part 1. Ground rules

- **GR-1 Work package (WP).** The unit of work. Every WP has one owner, one sprint and one deadline. Its id reads owner-sprint-name: `AR1-SHELL` is Arda's WP of sprint 1. A WP is **done** when its pull request is merged into `main` through the merge gate (C2 green inside the dev container, the `BUILD SUCCESS` line in the pull-request description, 17.7.3) and the Definition of Done (part 1.2) holds.
- **GR-2 Deadlines.** Ali finishes the work of S1, S2 and S3 by **Thursday 23:59** of the sprint week; Arda, Berkay and Mustafa by **Friday 23:59**. S4 ends for everyone on **Tuesday 10 Nov 23:59**, the end of the project. Earlier merges are welcome.
- **GR-3 Dependencies only between sprints.** A WP uses only work merged in an **earlier** sprint, or work of **its own owner** in the same sprint. Inside a sprint nobody waits for anybody. The plan has exactly two planned exceptions, both short and on a Saturday morning: the kickoff day (S0) and the integration morning (S4), see part 2.
- **GR-4 The specification is authoritative.** Names, packages, signatures and behaviour come from the specification. Code that the specification gives as normative is reproduced, not redesigned. A deviation needs a change request (0.12.6) before it is merged.
- **GR-5 Shared files.** A few files are extended by several WPs ("growing types", part 6). The first WP creates the file; every later WP adds only its own members in its own region and never edits a member of another WP. The pull request lists the members it adds.
- **GR-6 Pattern evidence travels with the code.** The L3 class, NC case and ArchUnit rule of a pattern are delivered by the WP named in part 7, normally the WP that writes the pattern's code.
- **GR-7 End-to-end tests (ATDD).** E2E scenarios are written against the test support of S2 (base class, fake Claude). An E2E class written in S3 is merged with a class-level `@Disabled("#<issue>: pending S4 integration")`, the issue id being the WP's issue as rule ST-6 of 18.2.5 requires; so in S1-S3 no C2 run starts the application context (only L3, `NegativeCompileTest`, `ArchitectureRulesTest` and the front-end build run, and `main` stays green). Making a class green in S4 means removing that annotation in a green C2 run; at the end no `@Disabled` remains (QA-AC-01). Canonical class and method names come from 18.4 and 18.5.
- **GR-8 Reviews.** Nobody waits for a review (PO-4, change request #84). The owner opens the pull request, checks it against the Definition of Done (part 1.2), runs the merge gate and squash merges it; no reviewer is requested. Anyone may comment on a pull request, and whoever builds on a WP reads its code when they start.
- **GR-9 Naming.** One GitHub issue per WP, titled `<WP id>: <summary>` and assigned to the owner. Branch `wp/<wp id in lower case>-<short-summary>` (for example `wp/be2-gateway-caching-client`). Pull-request title `<WP id>: <imperative, lower-case summary>`; the squash commit on `main` is the title (17.8.1).
- **GR-10 Late work.** An owner who sees that a WP will miss its deadline tells the team the same day. The members of the next sprint keep working against the normative code of the specification and rebase when the WP lands. If a WP is more than two days late, the owner and the members who depend on it apply the cut order of 4.3 (first PAT-19, then PAT-17, ...), never a never-cut pattern (PAT-01..PAT-09, PAT-11, PAT-12, PAT-13, PAT-20, PAT-21).
- **GR-11 Help is not reassignment.** Pairing is welcome (add a `Co-authored-by:` trailer, 17.8.1); ownership and the deadline stay with the owner. Moving a WP to another member is a change request (0.12.6) agreed with that member.
- **GR-12 Issues mirror the documents.** Every WP has one GitHub issue generated from the specification and this file: title `<WP id>: <summary>`, assignee = owner (GitHub accounts in part 3), labels `work-package`, `sprint-N` and `kind:*`, milestone of the sprint. Two more generated issues are pinned: "READ FIRST" with the binding rules and the index of all WP issues. The descriptions and excerpt comments of these issues are generated views of the two documents (each part starts with a hidden `bil482-update-spec` marker); discussion goes into new comments. When the specification or this file changes on `main`, the author of the change runs the repository skill `bil482-update-spec` (`.claude/skills/bil482-update-spec/`, the same copy under `.agents/skills/` for Codex), which rewrites every affected issue. When a generated issue is edited on GitHub, the same skill carries the edit into the specification (or into this file) through a pull request and then regenerates the issues. If an issue and the documents disagree, the documents prevail (GR-4).
- **GR-13 All CVs are English.** Every CV created or used for this project is English, always: sample corpus, fixtures, test data, demos, evaluations and manual tries (OD-9, DEC-ENGLISH-ONLY, change request #122). Nobody adds a CV, CV text or sample name in Turkish or any other language, and nobody plans tests for them.

### 1.1 Security rules (binding for every member and every AI coding agent)

- **API key (`.apikey`).** Every developer keeps a file named `.apikey` in the top directory of the repository. The file holds exactly one line: the API key on the first line. The application reads the API key from this file. `.apikey` is listed in `.gitignore`. It is never tracked by git and never pushed under any circumstances. The key is never leaked in any way, including logs, error messages, test output, screenshots and container images. The key is used only in requests to the Anthropic API.
- **`AGENTS.md` and `CLAUDE.md`.** (1) AI agents never change `AGENTS.md` or `CLAUDE.md` unless the user explicitly asks for it. (2) The `.apikey` file must never be tracked by git and must never leak in any way; before every commit an AI agent checks that `.apikey` is not tracked and not part of the commit.
- The pre-commit hook of 17.7.2 enforces the mechanical part (key file, key pattern, identical agent files, prompt pins, front-end rules); the owner checks the rest.

### 1.2 Definition of Done (every WP)

The owner checks every item before merging and writes `DoD checked` in the pull-request description, naming each item that does not apply with its reason (for example `DoD-12 n/a: no UI change`).

| # | Item | How it is checked |
|---|---|---|
| DoD-1 | Every type and member listed for the WP in part 5 exists with the package, kind, modifiers, record components and signatures of its section; nothing else public was added (package-private helpers allowed, 3.4). | Owner against 3.4 and the named sections. |
| DoD-2 | Every pattern participant carries its Javadoc role line exactly as in the "Pattern role(s)" column of 3.4; non-participants carry none. | `grep -rn "Pattern:" backend/*/src/main/java` against 3.4. |
| DoD-3 | Pattern code (`ecsp-domain`, `ecsp-application`) imports only the JDK allow-list (DEC-PAT-35); no library type, no static mutable state, constructor injection with `Objects.requireNonNull`, records copy collections, CV-derived records override `toString`, `Optional` only as a return type (J-rules of 0.8.1). | Enforcer, A2, A39, A42; owner. |
| DoD-4 | C2 (`./mvnw -B -ntp -Dplaywright.install.skip=false verify`) is green on the rebased branch inside the dev container; the `BUILD SUCCESS` line, date and commit are in the description (17.7.3). Until MU4-OPS switches the SC-9 gate on in S4, C2 may run with the coverage bootstrap flags of 18.9 (2.9 C14); never after that and never in the final runs of 10 Nov. S1 bootstrap (change request #97, 17.7.3): until `main` holds the front-end (MU1-FE) and the first `pipeline` classes (AL2-PIPELINE), the gate is `./mvnw -B -ntp -Pbackend-only clean verify`, and the description names this rule and the missing condition. | Line in the pull-request description. |
| DoD-5 | The pattern evidence of part 7 for this WP exists and passes (L3 cases complete, NC fixture with its diagnostic, ArchUnit rule); every E2E scenario of the WP uses the canonical method name of 18.4/18.5 (rule GR-7 for `@Disabled`). | Owner against sections 5 and 7. |
| DoD-6 | No test outside DEC-TEST-16: behaviour is proven end to end; a non-E2E test is only a pattern-demonstration test that names its pattern; assertion-free tests are rejected. | Owner against 18.7.5. |
| DoD-7 | Every new configuration key is in `EcspProperties` and 17.1 with its default; every new error code is thrown by code of the same pull request and is a row of 15.3.3 with its `ErrorTexts` entry, or matches `ErrorTexts.INTERNAL_PREFIXES`. Until `ErrorTexts` exists on `main` (change request #101), the row of 15.3.3 is enough and the description lists the codes; the WP that creates `ErrorTexts` writes the entries of every code already on `main` (15.3.5). | Owner against 15.3.3 and 17.1; `ConfigurationFailFastTest`. |
| DoD-8 | No CV text, raw extracted text, upload file name or LLM payload is logged or persisted outside the audited places (FR-01.5, NFR-06, 14.9). | Owner; `LogLeakTest` (E2E-68) from S4. |
| DoD-9 | Retired: the Q&A notes file is a document (part 11). | - |
| DoD-10 | Title and branch follow GR-9; the description lists the delivered types, the members added to shared files (GR-5) and links any deviation to a `change-request` issue. | Owner. |
| DoD-11 | Commits come from the owner's own GitHub account (PO-3); the owner pushes at least twice a week while the WP is open (PO-2). | GitHub history. |
| DoD-12 | Front-end WPs satisfy the FE-AC items of their screen, show no horizontal scrolling at 390 px, pass the axe-core matrix of 18.12.1 and were reviewed in both themes (Lumen, Ink; the application has no dark scheme, OQ-61) at 1280x800 and 390x844, with screenshots in the pull request (pixel perfection, 18.12.3). | Owner; `AccessibilityAndVisualTest` from S4. |
| DoD-13 | `.apikey` is never tracked, staged, committed or pushed, and its content appears nowhere (part 1.1). | Pre-commit hook (17.7.2); `ApiKeyLeakTest` (E2E-108) from S4. |
| DoD-14 | `AGENTS.md` and `CLAUDE.md` are byte-identical and unchanged unless the owner asked; AI-agent work followed their rules (part 1.1). | Pre-commit hook; owner. |
| DoD-15 | Code that builds or sends an LLM request follows the LLM efficiency rules of 11.0 and 10.0.1 (gateway only, `claude-haiku-5-5`, effort from configuration, cached prefix, minimal context, per-stage `max_tokens`). | `ClaudeRequestShapeTest`, `ClaudeContract` (18.3.3); owner. |

Extra items by kind of WP:

| Kind | Extra items |
|---|---|
| Pattern core (types with a role tag in `ecsp-domain` or `ecsp-application`) | The L3 class of 18.7 for the pattern is complete; the teaching points of the pattern's section in 4 are reflected in the Javadoc of the central participant (one paragraph). |
| Adapter (role `Adapter (Adapter) - PAT-07`) | The library appears only in its allowed package (A5..A8, A51); every library exception is translated into a typed, coded exception of `port`; the adapter is proven against the real library, never a mock. |
| LLM stage (prompts, stage filters, rubric strategy) | Prompt and schema files are pinned in `prompts.lock`; verifier rule codes come from the fixed vocabulary of 11.2.4; the WireMock scenario answers of 18.3.6 exist for the stage; `max_tokens` and cache qualification follow 11.0.1. |
| REST / Facade (F-methods, endpoints, DTOs) | Every endpoint documents its problem responses (15.3); a controller calls exactly one `ScreeningService` method (A13); from MU4-FEWIRE on, a change of an endpoint or DTO rewrites `frontend/openapi/openapi.json` with C12 in the same pull request. |
| E2E (S4) | Every scenario of the WP is green in two consecutive C2 runs (no flake, 18.2.5). |

### 1.3 Merge and integration rules

- **MI-1** `main` is always green: a pull request is merged only after C2 passes on the rebased branch and its line is in the description (17.7.3; S1 bootstrap of DoD-4 until the front-end and the first `pipeline` classes are on `main`).
- **MI-2** Configuration keys, error codes and ArchUnit rules are added in the same pull request as the code that reads, throws or is protected by them.
- **MI-3** Until MU4-FEWIRE the committed `frontend/openapi/openapi.json` is the contract-first file of MU1-CONTRACT; `OpenApiContractTest` is written in S3 and made green in S4 after the regeneration. `src/api/generated/**` is never committed (16.4.1).
- **MI-4** `V1__init.sql` is written completely by MU1-DB and never edited after its merge; a later schema need is a new `V2__<snake_case>.sql` file agreed with Mustafa first. Prompt changes are new version files (11.3.4).
- **MI-5** A sprint starts from `main` as it stands on Saturday morning. A WP merged late is picked up by a rebase the same day it lands.

## Part 2. Calendar

| Sprint | Dates (2026) | Deadline Ali | Deadline Arda, Berkay, Mustafa | Focus |
|---|---|---|---|---|
| S0 | Sat 17 Oct (kickoff day, part of week 1) | AL0-KERNEL: Sat 17 Oct 21:00 | AR0-SKEL: Sat 17 Oct 15:00 | repository skeleton, shared kernel |
| S1 | Sat 17 Oct - Fri 23 Oct | Thu 22 Oct 23:59 | Fri 23 Oct 23:59 | value types, rule tree, ports, application shell, schema, front-end foundation |
| S2 | Sat 24 Oct - Fri 30 Oct | Thu 29 Oct 23:59 | Fri 30 Oct 23:59 | pipeline, oracle, anonymization chain, gateway, persistence, facade skeleton, E2E support |
| S3 | Sat 31 Oct - Fri 6 Nov | Thu 5 Nov 23:59 | Fri 6 Nov 23:59 | use-case code, endpoints, pages, E2E scenarios written |
| S4 | Sat 7 Nov - Tue 10 Nov | Tue 10 Nov 23:59 | Tue 10 Nov 23:59 | integration, green suite, measurements, generic samples, closure |

Working days used for the balance: weeks 1-3 have 7 days (Ali 6: Saturday to Thursday); week 4 has 4 days for everyone (Saturday to Tuesday).

**Kickoff day (S0, Saturday 17 Oct).** 09:00 start. Arda builds the skeleton (AR0-SKEL) and merges it by 15:00. Ali writes the kernel from 09:00 in parallel (plain Java at the paths of 2.2.1) and merges it on top of the skeleton by 21:00. Meanwhile Berkay prepares the posting data `data/postings/P01..P05.json` and, from 15:00, the ArchUnit harness of BE1-ARCH; Mustafa starts the front-end foundation (MU1-FE) and the contract-first API file (MU1-CONTRACT), which do not need the kernel. Everybody rebases on Saturday evening.

**Integration morning (S4, Saturday 7 Nov).** Mustafa puts `EcspAssembly` together (skeleton, block 1, blocks 7-9, plus blocks 2-6 that their owners hand over) with the final `EcspConfiguration` beans (MU4-INTEG), runs the first full C2 with every E2E class and merges by 12:00. The composition root can only be compiled now: its `Ports` record and fields use types that MU3-JOBS and others finish in S3 (change request #89). Until 12:00 the others write the E2E scenarios still open in their S4 WPs (they only need the test support to compile); from 12:00 everyone makes their scenarios green and fixes the defects reported to them.

## Part 3. Members: areas, patterns and load

The four members, the names used in this file and their GitHub accounts (issue assignees):

| Member | Name in this file | GitHub account |
|---|---|---|
| Ali Şahin | Ali | `Alisahin181` |
| Hüseyin Arda Tuz | Arda | `arda-tuz` |
| Berkay Yıldız | Berkay | `berykay` |
| Mustafa Çevik | Mustafa | `musticevik` |

### 3.1 The twelve areas and the team's preferences

Preferences given by the team (areas of the overview page): Ali 2, 3, 5; Arda 1, 4, 6, 8; Mustafa 10, 11, 12; Berkay 9. Nobody asked for area 7. Preferences guided the split; the rules "equal load" and "no waiting inside a sprint" decided where they collided.

| # | Area | Owner(s) | Preference |
|---|---|---|---|
| 1 | Platform and test infrastructure | Arda (skeleton, dev container, shell, API leaves); Berkay (ArchUnit and NC harness, E2E base, fake Claude); Ali (corpus generation); Mustafa (coverage gate, operations, EvalRunner core) | Arda: kept the platform core; the test infrastructure went to Berkay to balance S1-S2 |
| 2 | Domain model | Ali (kernel, Specification core); Berkay (posting, profile and history values); Mustafa (lifecycle, State) | Ali: kernel and Specification; the value types sit with the profile and history work of area 9, the lifecycle with the facade that drives it |
| 3 | Pipeline engine | Ali (engine and all six filters) | Ali: yes |
| 4 | Text extraction and OCR | Arda | Arda: yes |
| 5 | Anonymization rules | Ali (rule tree, recognizers, names, dictionaries); Arda (anonymizer and redaction) | Ali: rules yes; the redaction step stays with the gate chain of area 6 because the gate needs it in the same sprint |
| 6 | Privacy gate and NER | Arda | Arda: yes |
| 7 | LLM gateway | Berkay | not requested; Berkay had the capacity |
| 8 | LLM stages, verification and scoring | Ali (Verified Oracle, prompts and schemas, stage filters, verifiers, evidence); Arda (request factory, stage outputs, scoring strategies and registry) | Arda: scoring part yes; the oracle and stage filters stay with the pipeline owner |
| 9 | Profile, history and explanation | Berkay (builder, mementos, trails, explanation, what-if, Markdown export) | Berkay: yes |
| 10 | Application layer and REST API | Mustafa (facade, jobs, posting, ranking and job endpoints, error model); each use-case owner adds the endpoints of their use case (Arda UC-01 and strategies, Berkay UC-04) | Mustafa: yes |
| 11 | Front-end | Mustafa | Mustafa: yes |
| 12 | Persistence and export | Mustafa (schema, repositories, JSON, JPA); Berkay (Markdown export) | Mustafa: yes |

### 3.2 Load (effort points)

Effort points (EP) estimate the work of a WP: one EP per line of normative code to write, test and review, fixed estimates for configuration, data and front-end work, 120 EP per L3 class, 25 per NC case, 8 per ArchUnit rule, 35 per E2E scenario written and 15 per scenario made green. The target is the same number of EP per working day for everybody.

| Member | Week 1 (S0+S1) | Week 2 (S2) | Week 3 (S3) | Week 4 (S4) | Total | Target | EP per day (weeks 1-4) |
|---|---|---|---|---|---|---|---|
| Ali | 2230 | 2269 | 2304 | 1570 | 8373 (99.5%) | 8415 | 372 / 378 / 384 / 392 |
| Arda | 2665 | 2794 | 2883 | 1402 | 9744 (101.9%) | 9563 | 381 / 399 / 412 / 350 |
| Berkay | 2659 | 2622 | 2586 | 1583 | 9450 (98.8%) | 9563 | 380 / 375 / 369 / 396 |
| Mustafa | 2646 | 2628 | 2617 | 1645 | 9536 (99.7%) | 9563 | 378 / 375 / 374 / 411 |

Target: 383 EP per working day. Every member-week is within 10 % of it and every total within 3 %; Ali's target is lower because his weeks 1-3 have six days.

### 3.3 Per member

#### Ali Şahin (Ali)

- **Patterns and architectural patterns:** PAT-01 Template Method, PAT-09 Audited Step (team-defined) (template and step sequence), PAT-10 Observer (publisher and listener contract), PAT-13 Factory Method, PAT-15 Composite, PAT-18 Specification (core), PAT-20 Verified Oracle (team-defined), H-1 Template Method + Memento, H-6 Observable Audited Step, Pipes and filters architectural.
- **Pattern evidence:** 6 L3 classes (`RuleGroupTest`, `AbstractPipelineFilterTest`, `ScreeningPipelineTest`, `PipelineEventPublisherTest`, `AbstractLlmStageFilterTest`, `VerifiedOracleTest`); NC cases NC-01, NC-08; 10 ArchUnit rules (A12, A14, A15, A16, A17, A18, A30, A31, A37, A45).
- **E2E classes (36 scenarios):** `UC02_ScreenApplicationTest` (16), `LlmFailurePolicyTest` (4), `InjectionCvTest` (2), `UC02_PiiGuardTest` (1), `SC02_NoPiiReachesLlmTest` (2), `AnonymizationLeakTest` (1), `AnonymizationToggleTest` (3), `UC01_RobustnessTest` (1), `UC01_NeedsReviewFlowTest` (6).

| Sprint | Work packages | EP |
|---|---|---|
| S0 | `AL0-KERNEL` Shared kernel and Specification core | 387 |
| S1 | `AL1-RULES` Anonymization rule tree (Composite), PII patterns, name rules, dictionaries + BuildDictionaries; `AL1-TEXTKEY` TextKey + InjectionScan (oracle helpers without dependencies) | 1843 |
| S2 | `AL2-PIPELINE` Pipeline engine: Template Method, StepSequence, Observer; `AL2-ORACLE` Verified Oracle core + AbstractLlmStageFilter (Factory Method); `AL2-PROMPTS` Prompt repository + prompt files, JSON schemas, prompts.lock; `AL2-CORPUS` Test CV corpus content part 1: CV01-CV10, labels, adversarial set | 2269 |
| S3 | `AL3-EVIDENCE` EvidenceMatcher + ExperienceMonths; `AL3-PARSING` ParsingFilter; `AL3-STAGES` LLM stage filters + verifiers; `AL3-FILTERS` AnonymizationFilter + ScoringFilter (the six filters stay with one owner); `AL3-CORPUS` Corpus tooling: generator, manifest, validate.py, CorpusCheck, labels check; `AL3-E2E` E2E scenarios written ATDD-style against the test support (compile only until S4) | 2304 |
| S4 | `AL4-SAMPLE-VO` PAT-20 Verified Oracle generic sample + demo; `AL4-E2E` E2E scenarios written and made green; `AL4-EVAL` EvalRunner leaks subcommand + live SC-2 sweep with sc2-report.md (18.11.2) | 1570 |

#### Hüseyin Arda Tuz (Arda)

- **Patterns and architectural patterns:** PAT-03 Strategy (scoring strategies and the detector set), PAT-06 Singleton, PAT-07 Adapter (text, OCR, NER), PAT-16 Chain of Responsibility, PAT-17 Proxy, PAT-21 Sanitized Channel (team-defined), H-4 Strategy + Singleton, H-7 Self-describing Strategy (strategies), Ports and adapters architectural (adapter rules A4, A5, A51), Composition Root architectural (skeleton and early blocks).
- **Pattern evidence:** 6 L3 classes (`PiiDetectorEnsembleTest`, `PrivacyGateTest`, `PageReaderChainTest`, `GuardedOcrEngineTest`, `ScoringStrategiesTest`, `StrategyRegistryTest`); NC cases NC-02, NC-03, NC-06; 13 ArchUnit rules (A4, A5, A22, A23, A24, A25, A32, A33, A34, A35, A36, A46, A51).
- **E2E classes (18 scenarios):** `UC01_SubmitAndAnonymizeApplicationTest` (13), `TextExtractionFidelityTest` (4), `SC03_OcrSkillRecallTest` (1).

| Sprint | Work packages | EP |
|---|---|---|
| S0 | `AR0-SKEL` Repository skeleton: reactor and module POMs, Maven Wrapper, dev container, editor/VCS files, agent files, pre-commit hook | 462 |
| S1 | `AR1-SANVAL` Sanitized Channel value types; `AR1-PORTS` LLM port contracts + LlmException family; `AR1-SHELL` Application shell: properties, startup guard, profiles/yml, security chain, logging, EcspConfiguration core; `AR1-PLATFORM` Platform completion: dev image with Tesseract/Node/Playwright, 3-OS day-1 checks (2.12), .claude settings; `AR1-APILEAF` API leaf classes, OpenAPI configuration, SPA serving | 2203 |
| S2 | `AR2-ENSEMBLE` Detector ensemble (Strategy, Null Object, Decorator); `AR2-ANON` Anonymizer + overlap resolution + redaction; `AR2-GATE` PrivacyGate (Sanitized Channel gate) + assembly block 3; `AR2-REQF` LlmRequestFactory (sole minter) + prompt blocks; `AR2-NER` Local English NER adapter, models.lock, fetch script, health; `AR2-LLMOUT` LLM stage output DTOs; `AR2-SCORING` Scoring Strategy contract, deterministic strategies, provider, Scores, StrategyLabels | 2794 |
| S3 | `AR3-UC01` UC-01 code: page chain, OCR proxy, text adapters, intake, importer, system facts, F5/F7/F8/F19 + endpoints + DTOs + assembly block 2; `AR3-PATTESTS` Pattern evidence of the S2 bricks: ScoringStrategiesTest, NC-02/NC-03/NC-06, rules A22/A23; `AR3-SCORING` Rubric strategy, RubricScoreVerifier, StrategyRegistry (Singleton), F12/F13 + endpoints; `AR3-E2E` E2E scenarios written ATDD-style against the test support (compile only until S4) | 2883 |
| S4 | `AR4-SAMPLE-SC` PAT-21 Sanitized Channel generic sample + demo; `AR4-E2E` E2E scenarios written and made green; `AR4-SC5` SC-5 extension drill on branch demo/sc5-new-strategy: MinimumExperienceFirstStrategy + one registry line (12.10.2, 18.11.5); `AR4-NERCAL` NER calibration on the corpus (thresholds, per-detector recall artifact) | 1402 |

#### Berkay Yıldız (Berkay)

- **Patterns and architectural patterns:** PAT-02 Builder, PAT-04 Memento, PAT-07 Adapter (Claude transports), PAT-08 Decorator, PAT-09 Audited Step (team-defined) (trails, sandboxed variant, generic sample), PAT-14 Abstract Factory, PAT-18 Specification (posting rules), PAT-19 Circuit Breaker, H-2 Builder + Memento, H-3 Decorator + Adapter (+ Abstract Factory), H-7 Self-describing Strategy (posting rules), Layered architecture architectural (AD-2) (global rules), Ports and adapters architectural (global rules), Value Object architectural (evidence; every owner writes records).
- **Pattern evidence:** 7 L3 classes (`PostingRulesTest`, `CandidateProfileBuilderTest`, `ProfileMementoTest`, `ScreeningHistoryTest`, `ProviderFactoriesTest`, `LlmGatewayAssemblerTest`, `CircuitBreakerLlmClientTest`); NC cases NC-07, NC-00, NC-05; 18 ArchUnit rules (A1, A2, A3, A6, A10, A19, A20, A21, A26, A27, A28, A29, A38, A39, A40, A42, A43, A50).
- **E2E classes (43 scenarios):** `UC03_ConfigureScoringStrategyTest` (10), `UC04_ExplainCandidateScoreTest` (10), `ExplanationApiE2ETest` (4), `MarkdownExportTest` (2), `ClaudeRequestShapeTest` (1), `ProviderFamilyTest` (3), `LlmCircuitBreakerTest` (4), `ApiKeyLeakTest` (1), `UploadIntakeTest` (1), `InputFormatMatrixTest` (2), `UploadApiE2ETest` (1), `OcrDisabledTest` (1), `OcrGuardTest` (1), `AnonymizationDegradedModeTest` (1), `ScoringStrategyMatrixTest` (1).

| Sprint | Work packages | EP |
|---|---|---|
| S1 | `BE1-VALUES` Posting, profile and history value types + P01-P05 posting data; `BE1-BUILDER` CandidateProfileBuilder + mementos (Builder, Memento); `BE1-TRAILS` Audit trails, screening history and runs (Audited Step trail side); `BE1-PORTTEXT` Text and OCR ports; `BE1-ARCH` ArchUnit suite and NegativeCompile harness with the global rules | 2659 |
| S2 | `BE2-E2EBASE` E2E base class, contexts, support classes, fixture packs; `BE2-FAKECLAUDE` WireMock fake Claude: transformer, contract rules, stubs, canned answers, journal; `BE2-GATEWAY` Gateway decorators (cache, budget, schema, retry, request log); `BE2-ILLM` Claude/batch/fake adapters, schemas, provider factories (Abstract Factory) + assembly block 4 | 2622 |
| S3 | `BE3-GWASM` Gateway assembly, PII guard, circuit breaker + assembly block 6; `BE3-UC04` ExplanationAssembler, WhatIfSandbox, export, F15/F16/F18 + endpoints + explanation DTOs; `BE3-E2E` E2E scenarios written ATDD-style against the test support (compile only until S4) | 2586 |
| S4 | `BE4-SAMPLE-AS` PAT-09 Audited Step generic sample + demo; `BE4-E2E` E2E scenarios written and made green; `BE4-F17` Ranking Markdown export F17 + endpoint; `BE4-LIVE` LiveLlmSmokeTest (L7) + EvalRunner metrics subcommand: SC-3, SC-6 spread, SC-7, NFR-02/06/08 live checks (18.11) | 1583 |

#### Mustafa Çevik (Mustafa)

- **Patterns and architectural patterns:** PAT-05 Facade, PAT-07 Adapter (JPA, JSON, MDC), PAT-10 Observer (job progress, MDC listener), PAT-11 Command, PAT-12 State, H-5 Facade over Pipes and Filters, Client-server architectural (AD-1), Layered architecture architectural (AD-2) (facade evidence), Repository architectural, Unit of Work architectural, Composition Root architectural (final blocks).
- **Pattern evidence:** 4 L3 classes (`ApplicationLifecycleTest`, `ScreeningJobRunnerTest`, `ApplicationScreenerTest`, `ScreeningServiceTest`); NC cases NC-04; 8 ArchUnit rules (A7, A8, A9, A11, A13, A47, A48, A49).
- **E2E classes (21 scenarios):** `AccessTokenGateTest` (1), `SecurityHeadersTest` (1), `LogLeakTest` (1), `ConfigurationFailFastTest` (6), `AccessibilityAndVisualTest` (2), `SupportedBrowsersSmokeTest` (1), `ClientServerBoundaryTest` (1), `ApiErrorModelE2ETest` (1), `OpenApiContractTest` (1), `PersistenceRoundTripTest` (2), `ConcurrentReviewTest` (1), `PurgePostingScriptTest` (1), `JobApiE2ETest` (1), `RestartRecoveryTest` (1).

| Sprint | Work packages | EP |
|---|---|---|
| S1 | `MU1-LIFECYCLE` Application lifecycle (State); `MU1-DB` Flyway V1 schema + JPA entities; `MU1-FE` Front-end foundation: toolchain, config, design system, app shell, routing, auth + login, shared components, API plumbing; `MU1-CONTRACT` Contract-first openapi.json from 15.4/15.5 so the client is generated before the controllers exist; `MU1-FEPAGES` Pages Postings and Posting settings on the generated client | 2646 |
| S2 | `MU2-CORPUS` Test CV corpus content part 2: CV11-CV20, labels; `MU2-REPO` Repository ports; `MU2-JSON` Persistence JSON mapping; `MU2-PERSIST` JPA adapters, transactions, Spring port wiring; `MU2-APPVIEWS` Application views, commands, exceptions, error codes; `MU2-FACADE` ScreeningService skeleton + F4/F6, error model, PostingController/ApplicationController skeletons, posting/application DTOs | 2628 |
| S3 | `MU3-JOBS` Jobs (Command, Unit of Work), restart recovery, ranking, F9/F10/F11/F14 + JobController + job/ranking DTOs; `MU3-CORE` Facade posting methods F1-F3 + endpoints + posting DTOs; `MU3-FEPAGES` Pages Upload, Ranking (job polling) and Candidate explanation; `MU3-MDC` MdcPipelineListener; `MU3-EVAL` ecsp-tools project: EvalRunner entry, backend launcher, REST client, manifest/labels, user-study subcommand (2.11, 18.11.8); `MU3-E2E` E2E scenarios written ATDD-style against the test support (compile only until S4) | 2617 |
| S4 | `MU4-E2E` E2E scenarios written and made green; `MU4-INTEG` Integration morning: EcspAssembly (skeleton, block 1, blocks 7-9, merge of all blocks), final EcspConfiguration beans, first full C2 run, failure triage; `MU4-FEWIRE` Front-end final wiring: C12 contract regeneration from the controllers, drift fixes, UI polish; `MU4-OPS` SC-9 coverage gate switched on, purge SQL (docs/ops/purge-posting.sql), README run section (17.6), final double C2 run and closure checklist (17.8.2) | 1645 |

## Part 4. Sprint plans

### 4.1 S0 - Kickoff day (Sat 17 Oct)

| Member | Work packages (deadline) | EP |
|---|---|---|
| Ali | `AL0-KERNEL` [#3](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/3) Shared kernel and Specification core (Sat 17 Oct 21:00) | 387 |
| Arda | `AR0-SKEL` [#4](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/4) Repository skeleton: reactor and module POMs, Maven Wrapper, dev container, editor/VCS files, agent files, pre-commit hook (Sat 17 Oct 15:00) | 462 |
| Berkay | - | 0 |
| Mustafa | - | 0 |

Planned sequencing (GR-3): AL0-KERNEL is merged on top of AR0-SKEL on the same day.

### 4.2 S1 - Foundations (Sat 17 Oct - Fri 23 Oct)

| Member | Work packages (deadline) | EP |
|---|---|---|
| Ali | `AL1-RULES` [#5](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/5) Anonymization rule tree (Composite), PII patterns, name rules, dictionaries + BuildDictionaries (Thu 22 Oct 23:59)<br>`AL1-TEXTKEY` [#6](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/6) TextKey + InjectionScan (oracle helpers without dependencies) (Thu 22 Oct 23:59) | 1843 |
| Arda | `AR1-SANVAL` [#7](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/7) Sanitized Channel value types (Fri 23 Oct 23:59)<br>`AR1-PORTS` [#8](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/8) LLM port contracts + LlmException family (Fri 23 Oct 23:59)<br>`AR1-SHELL` [#9](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/9) Application shell: properties, startup guard, profiles/yml, security chain, logging, EcspConfiguration core (Fri 23 Oct 23:59)<br>`AR1-PLATFORM` [#10](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/10) Platform completion: dev image with Tesseract/Node/Playwright, 3-OS day-1 checks (2.12), .claude settings (Fri 23 Oct 23:59)<br>`AR1-APILEAF` [#11](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/11) API leaf classes, OpenAPI configuration, SPA serving (Fri 23 Oct 23:59) | 2203 |
| Berkay | `BE1-VALUES` [#12](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/12) Posting, profile and history value types + P01-P05 posting data (Fri 23 Oct 23:59)<br>`BE1-BUILDER` [#13](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/13) CandidateProfileBuilder + mementos (Builder, Memento) (Fri 23 Oct 23:59)<br>`BE1-TRAILS` [#14](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/14) Audit trails, screening history and runs (Audited Step trail side) (Fri 23 Oct 23:59)<br>`BE1-PORTTEXT` [#15](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/15) Text and OCR ports (Fri 23 Oct 23:59)<br>`BE1-ARCH` [#16](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/16) ArchUnit suite and NegativeCompile harness with the global rules (Fri 23 Oct 23:59) | 2659 |
| Mustafa | `MU1-LIFECYCLE` [#17](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/17) Application lifecycle (State) (Fri 23 Oct 23:59)<br>`MU1-DB` [#18](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/18) Flyway V1 schema + JPA entities (Fri 23 Oct 23:59)<br>`MU1-FE` [#19](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/19) Front-end foundation: toolchain, config, design system, app shell, routing, auth + login, shared components, API plumbing (Fri 23 Oct 23:59)<br>`MU1-CONTRACT` [#20](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/20) Contract-first openapi.json from 15.4/15.5 so the client is generated before the controllers exist (Fri 23 Oct 23:59)<br>`MU1-FEPAGES` [#21](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/21) Pages Postings and Posting settings on the generated client (Fri 23 Oct 23:59) | 2646 |

### 4.3 S2 - Cores and adapters (Sat 24 Oct - Fri 30 Oct)

| Member | Work packages (deadline) | EP |
|---|---|---|
| Ali | `AL2-PIPELINE` [#22](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/22) Pipeline engine: Template Method, StepSequence, Observer (Thu 29 Oct 23:59)<br>`AL2-ORACLE` [#23](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/23) Verified Oracle core + AbstractLlmStageFilter (Factory Method) (Thu 29 Oct 23:59)<br>`AL2-PROMPTS` [#24](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/24) Prompt repository + prompt files, JSON schemas, prompts.lock (Thu 29 Oct 23:59)<br>`AL2-CORPUS` [#25](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/25) Test CV corpus content part 1: CV01-CV10, labels, adversarial set (Thu 29 Oct 23:59) | 2269 |
| Arda | `AR2-ENSEMBLE` [#26](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/26) Detector ensemble (Strategy, Null Object, Decorator) (Fri 30 Oct 23:59)<br>`AR2-ANON` [#27](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/27) Anonymizer + overlap resolution + redaction (Fri 30 Oct 23:59)<br>`AR2-GATE` [#28](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/28) PrivacyGate (Sanitized Channel gate) + assembly block 3 (Fri 30 Oct 23:59)<br>`AR2-REQF` [#29](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/29) LlmRequestFactory (sole minter) + prompt blocks (Fri 30 Oct 23:59)<br>`AR2-NER` [#30](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/30) Local English NER adapter, models.lock, fetch script, health (Fri 30 Oct 23:59)<br>`AR2-LLMOUT` [#31](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/31) LLM stage output DTOs (Fri 30 Oct 23:59)<br>`AR2-SCORING` [#32](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/32) Scoring Strategy contract, deterministic strategies, provider, Scores, StrategyLabels (Fri 30 Oct 23:59) | 2794 |
| Berkay | `BE2-E2EBASE` [#33](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/33) E2E base class, contexts, support classes, fixture packs (Fri 30 Oct 23:59)<br>`BE2-FAKECLAUDE` [#34](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/34) WireMock fake Claude: transformer, contract rules, stubs, canned answers, journal (Fri 30 Oct 23:59)<br>`BE2-GATEWAY` [#35](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/35) Gateway decorators (cache, budget, schema, retry, request log) (Fri 30 Oct 23:59)<br>`BE2-ILLM` [#36](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/36) Claude/batch/fake adapters, schemas, provider factories (Abstract Factory) + assembly block 4 (Fri 30 Oct 23:59) | 2622 |
| Mustafa | `MU2-CORPUS` [#37](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/37) Test CV corpus content part 2: CV11-CV20, labels (Fri 30 Oct 23:59)<br>`MU2-REPO` [#38](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/38) Repository ports (Fri 30 Oct 23:59)<br>`MU2-JSON` [#39](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/39) Persistence JSON mapping (Fri 30 Oct 23:59)<br>`MU2-PERSIST` [#40](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/40) JPA adapters, transactions, Spring port wiring (Fri 30 Oct 23:59)<br>`MU2-APPVIEWS` [#41](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/41) Application views, commands, exceptions, error codes (Fri 30 Oct 23:59)<br>`MU2-FACADE` [#42](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/42) ScreeningService skeleton + F4/F6, error model, PostingController/ApplicationController skeletons, posting/application DTOs (Fri 30 Oct 23:59) | 2628 |

### 4.4 S3 - Use-case code and tests (Sat 31 Oct - Fri 6 Nov)

| Member | Work packages (deadline) | EP |
|---|---|---|
| Ali | `AL3-EVIDENCE` [#43](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/43) EvidenceMatcher + ExperienceMonths (Thu 5 Nov 23:59)<br>`AL3-PARSING` [#44](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/44) ParsingFilter (Thu 5 Nov 23:59)<br>`AL3-STAGES` [#45](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/45) LLM stage filters + verifiers (Thu 5 Nov 23:59)<br>`AL3-FILTERS` [#46](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/46) AnonymizationFilter + ScoringFilter (the six filters stay with one owner) (Thu 5 Nov 23:59)<br>`AL3-CORPUS` [#47](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/47) Corpus tooling: generator, manifest, validate.py, CorpusCheck, labels check (Thu 5 Nov 23:59)<br>`AL3-E2E` [#48](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/48) E2E scenarios written ATDD-style against the test support (compile only until S4) (Thu 5 Nov 23:59) | 2304 |
| Arda | `AR3-UC01` [#49](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/49) UC-01 code: page chain, OCR proxy, text adapters, intake, importer, system facts, F5/F7/F8/F19 + endpoints + DTOs + assembly block 2 (Fri 6 Nov 23:59)<br>`AR3-PATTESTS` [#50](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/50) Pattern evidence of the S2 bricks: ScoringStrategiesTest, NC-02/NC-03/NC-06, rules A22/A23 (Fri 6 Nov 23:59)<br>`AR3-SCORING` [#51](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/51) Rubric strategy, RubricScoreVerifier, StrategyRegistry (Singleton), F12/F13 + endpoints (Fri 6 Nov 23:59)<br>`AR3-E2E` [#52](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/52) E2E scenarios written ATDD-style against the test support (compile only until S4) (Fri 6 Nov 23:59) | 2883 |
| Berkay | `BE3-GWASM` [#53](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/53) Gateway assembly, PII guard, circuit breaker + assembly block 6 (Fri 6 Nov 23:59)<br>`BE3-UC04` [#54](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/54) ExplanationAssembler, WhatIfSandbox, export, F15/F16/F18 + endpoints + explanation DTOs (Fri 6 Nov 23:59)<br>`BE3-E2E` [#55](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/55) E2E scenarios written ATDD-style against the test support (compile only until S4) (Fri 6 Nov 23:59) | 2586 |
| Mustafa | `MU3-JOBS` [#56](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/56) Jobs (Command, Unit of Work), restart recovery, ranking, F9/F10/F11/F14 + JobController + job/ranking DTOs (Fri 6 Nov 23:59)<br>`MU3-CORE` [#57](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/57) Facade posting methods F1-F3 + endpoints + posting DTOs (Fri 6 Nov 23:59)<br>`MU3-FEPAGES` [#58](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/58) Pages Upload, Ranking (job polling) and Candidate explanation (Fri 6 Nov 23:59)<br>`MU3-MDC` [#59](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/59) MdcPipelineListener (Fri 6 Nov 23:59)<br>`MU3-EVAL` [#60](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/60) ecsp-tools project: EvalRunner entry, backend launcher, REST client, manifest/labels, user-study subcommand (2.11, 18.11.8) (Fri 6 Nov 23:59)<br>`MU3-E2E` [#61](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/61) E2E scenarios written ATDD-style against the test support (compile only until S4) (Fri 6 Nov 23:59) | 2617 |

### 4.5 S4 - Integration, green suite, measurements (Sat 7 Nov - Tue 10 Nov)

| Member | Work packages (deadline) | EP |
|---|---|---|
| Ali | `AL4-SAMPLE-VO` [#62](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/62) PAT-20 Verified Oracle generic sample + demo (Tue 10 Nov 23:59)<br>`AL4-E2E` [#63](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/63) E2E scenarios written and made green (Tue 10 Nov 23:59)<br>`AL4-EVAL` [#64](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/64) EvalRunner leaks subcommand + live SC-2 sweep with sc2-report.md (18.11.2) (Tue 10 Nov 23:59) | 1570 |
| Arda | `AR4-SAMPLE-SC` [#65](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/65) PAT-21 Sanitized Channel generic sample + demo (Tue 10 Nov 23:59)<br>`AR4-E2E` [#66](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/66) E2E scenarios written and made green (Tue 10 Nov 23:59)<br>`AR4-SC5` [#67](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/67) SC-5 extension drill on branch demo/sc5-new-strategy: MinimumExperienceFirstStrategy + one registry line (12.10.2, 18.11.5) (Tue 10 Nov 23:59)<br>`AR4-NERCAL` [#68](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/68) NER calibration on the corpus (thresholds, per-detector recall artifact) (Tue 10 Nov 23:59) | 1402 |
| Berkay | `BE4-SAMPLE-AS` [#69](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/69) PAT-09 Audited Step generic sample + demo (Tue 10 Nov 23:59)<br>`BE4-E2E` [#70](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/70) E2E scenarios written and made green (Tue 10 Nov 23:59)<br>`BE4-F17` [#71](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/71) Ranking Markdown export F17 + endpoint (Tue 10 Nov 23:59)<br>`BE4-LIVE` [#72](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/72) LiveLlmSmokeTest (L7) + EvalRunner metrics subcommand: SC-3, SC-6 spread, SC-7, NFR-02/06/08 live checks (18.11) (Tue 10 Nov 23:59) | 1583 |
| Mustafa | `MU4-E2E` [#73](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/73) E2E scenarios written and made green (Tue 10 Nov 23:59)<br>`MU4-INTEG` [#74](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/74) Integration morning: EcspAssembly (skeleton, block 1, blocks 7-9, merge of all blocks), final EcspConfiguration beans, first full C2 run, failure triage (Sat 7 Nov 12:00)<br>`MU4-FEWIRE` [#75](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/75) Front-end final wiring: C12 contract regeneration from the controllers, drift fixes, UI polish (Tue 10 Nov 23:59)<br>`MU4-OPS` [#76](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/76) SC-9 coverage gate switched on, purge SQL (docs/ops/purge-posting.sql), README run section (17.6), final double C2 run and closure checklist (17.8.2) (Tue 10 Nov 23:59) | 1645 |

Planned sequencing (GR-3): every other S4 WP that runs the application starts its green phase after MU4-INTEG (Saturday 12:00); until then its owner writes the scenarios that are still open.

## Part 5. Work packages

Ordered by sprint and member. "Builds" lists the types (by package); "Shared-file parts" refers to part 6; "Uses" lists the WPs of earlier sprints (and own WPs) whose code this WP compiles against; "Used by" lists later WPs of other members that build on it.

### 5.1 S0

#### AL0-KERNEL - Shared kernel and Specification core

- **Owner:** Ali. **Deadline:** Sat 17 Oct 21:00. **Effort:** 387 EP. **Kind:** code. **Issue:** [#3](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/3).
- **Delivers:** Kickoff, Saturday 17 Oct, merged by 21:00. Packages `kernel` and `spec` exactly as 5.2 and 5.3. Written from 09:00 in parallel with AR0-SKEL (plain Java at the paths of 2.2.1), merged on top of the skeleton as soon as it lands. Until the merge the others compile against the kernel code of the spec locally and rebase on Saturday evening.
- **Builds (24 types):** `kernel` (all 22 types: ApplicationId, ApplicationStatus, Decimals, ExtractionMethod, Fingerprinter, Invariants, JobId, JobStatus, JobType, LlmCallMetadata, PipelineFailure, PostingId, RequirementKind, ReviewReason, RunId, RunKind, SectionType, SkillLevel, Stage, StageStatus, TokenType, Verdict); `spec`: Specification, Violation.
- **Specification:** 4.22, 5.2, 5.3, 5.11.
- **Uses:** AR0-SKEL.
- **Used by:** AR1-APILEAF, AR1-PORTS, AR1-SANVAL, BE1-BUILDER, BE1-TRAILS, BE1-VALUES, MU1-DB, MU1-LIFECYCLE, AR2-ANON, AR2-ENSEMBLE, AR2-GATE, AR2-LLMOUT, AR2-NER, AR2-REQF, AR2-SCORING, BE2-GATEWAY, BE2-ILLM, MU2-APPVIEWS, MU2-FACADE, MU2-JSON, MU2-PERSIST, MU2-REPO, AR3-SCORING, AR3-UC01, BE3-UC04, MU3-JOBS, AR4-SC5.

#### AR0-SKEL - Repository skeleton: reactor and module POMs, Maven Wrapper, dev container, editor/VCS files, agent files, pre-commit hook

- **Owner:** Arda. **Deadline:** Sat 17 Oct 15:00. **Effort:** 462 EP. **Kind:** code. **Issue:** [#4](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/4).
- **Delivers:** Kickoff, Saturday 17 Oct, merged by 15:00. Skeleton from the normative files: `backend/pom.xml` and the five module POMs (2.4, 2.5), Maven Wrapper (2.8), `EcspApplication` (2.9.2), the dev container `.devcontainer/*` (2.9.3, 17.5.1), `scripts/dev`, `.editorconfig`, `.gitignore`, `.gitattributes`, `AGENTS.md` = `CLAUDE.md` (2.10), `scripts/git-hooks/pre-commit` and `scripts/check-prompt-lock.sh` (17.7.2) activated by `git config core.hooksPath scripts/git-hooks` in `postCreateCommand`, a first `README.md` (quick start). Exit: `./mvnw -B compile` is green with the empty modules inside the dev container and the hook refuses a staged `.apikey`.
- **Builds (1 type):** `root`: EcspApplication.
- **Files:** `backend/pom.xml`, the five module POMs, `backend/mvnw`, `mvnw.cmd`, `backend/.mvn/**`; `backend/ecsp-coverage/pom.xml`; `scripts/dev`; `scripts/git-hooks/pre-commit`, `scripts/check-prompt-lock.sh`; `.devcontainer/devcontainer.json`, `compose.yaml`, `Dockerfile`, `Dockerfile.dockerignore`; `.gitignore`, `.gitattributes`, `.editorconfig`; `AGENTS.md`, `CLAUDE.md`; `README.md`.
- **Specification:** 2.1, 2.2.1, 2.3, 2.4, 2.5.1, 2.5.2, 2.5.3, 2.5.4, 2.5.5, 2.6, 2.7.1, 2.7.2, 2.7.3, 2.8, 2.9.1, 2.9.2, 2.9.3, 2.10, 2.13, 3.2, 17.1.11, 17.5.1, 17.5.4, 17.7.2, 17.11, 18.1, 18.9.
- **Used by:** AL0-KERNEL, BE1-ARCH, MU1-CONTRACT, MU1-FE, AL2-CORPUS, MU2-CORPUS, MU3-EVAL.

### 5.2 S1

#### AL1-RULES - Anonymization rule tree (Composite), PII patterns, name rules, dictionaries + BuildDictionaries

- **Owner:** Ali. **Deadline:** Thu 22 Oct 23:59. **Effort:** 1719 EP. **Kind:** code. **Issue:** [#5](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/5).
- **Delivers:** The Composite rule tree and every leaf of 9.5-9.11 (normalization and folding, PII patterns and validators, protected fields, gendered terms and pronouns, candidate-name detection and propagation, third-party persons), the rule budget of 9.18 and the dictionaries of 9.14: `tools/dictionaries/BuildDictionaries.java` with its queries and supplements, run once, outputs committed under `ecsp-domain/src/main/resources/anonymization/`.
- **Builds (29 types):** `anonymization.rules` (all 29 types: AnonymizationInput, AnonymizationRule, BudgetedText, CandidateNameDetector, CandidateNameRule, ClasspathDictionarySource, DictionaryRule, DictionarySource, GenderedTermRule, Leaves, Lexicon, NameProfile, NameSeed, NameTokenGate, NameVariants, NeutralWording, PatternRule, PiiPatterns, PronounRule, ProtectedFieldLineRule, ReferenceLineRule, RuleBudgetExceededException, RuleCatalog, RuleGroup, Span, TextFold, TextNormalizer, TextWords, Validators).
- **Pattern evidence:** L3 `RuleGroupTest`.
- **Files:** `backend/ecsp-domain/src/main/resources/anonymization/**` (dictionaries); `tools/dictionaries/BuildDictionaries.java`, `queries/*.sparql`, `supplement/*.txt`.
- **Specification:** 2.11, 4.19, 9.1, 9.2, 9.3, 9.5, 9.6, 9.7, 9.8, 9.9, 9.10, 9.11, 9.14, 9.18, 9.21.
- **Uses:** AL0-KERNEL.
- **Used by:** AR2-ANON, AR2-ENSEMBLE, AR2-GATE, AR2-NER.

#### AL1-TEXTKEY - TextKey + InjectionScan (oracle helpers without dependencies)

- **Owner:** Ali. **Deadline:** Thu 22 Oct 23:59. **Effort:** 124 EP. **Kind:** code. **Issue:** [#6](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/6).
- **Delivers:** `TextKey` and `InjectionScan` (11.6.1, 11.6.3). They depend only on the kernel, so they are built early for the evidence work of S3.
- **Builds (2 types):** `oracle`: InjectionScan, TextKey.
- **Specification:** 11.6.

#### AR1-SANVAL - Sanitized Channel value types

- **Owner:** Arda. **Deadline:** Fri 23 Oct 23:59. **Effort:** 139 EP. **Kind:** code. **Issue:** [#7](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/7).
- **Delivers:** Sanitized Channel value types (9.15.5, 5.12). `PiiFingerprints` is created here without `issue(..)`; that member needs `KnownValues` and `Lexicon` and is added by AR2-ENSEMBLE (growing member).
- **Builds (7 types):** `anonymization`: Clearance, DetectorProvenance, PiiFinding, PiiFingerprints, PrivacyScope, RedactionSpan, SanitizedText.
- **Specification:** 4.27, 5.12, 9.15.
- **Uses:** AL0-KERNEL.
- **Used by:** AL2-PIPELINE, MU2-APPVIEWS, MU2-JSON, MU2-PERSIST, MU2-REPO, AL3-FILTERS, BE3-GWASM, BE3-UC04, MU3-JOBS.

#### AR1-PORTS - LLM port contracts + LlmException family

- **Owner:** Arda. **Deadline:** Fri 23 Oct 23:59. **Effort:** 650 EP. **Kind:** code. **Issue:** [#8](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/8).
- **Delivers:** The LLM-side ports of 10.3 and 11.2-11.4: `LlmClient`, `LlmRequest`, `LlmResponse`, `ModelSelection`, `PromptVariable`, `RenderedPrompt`, `PromptRenderer`, `PromptTemplate`, `PromptTemplateRepository`, `CorrectionText`, `ModelCatalog`, `PriceTable`, the gateway support ports and the `LlmException` family.
- **Builds (28 types):** `port`: CorrectionText, LlmAvailability, LlmBudgetExhaustedException, LlmCacheStore, LlmClient, LlmException, LlmInvalidOutputException, LlmRequest, LlmRequestLog, LlmResponse, LlmSchemaViolationException, LlmTransientException, LlmTruncatedException, LlmUnavailableException, ModelCatalog, ModelSelection, PiiLeakBlockedException, PriceTable, PromptRenderer, PromptTemplate, PromptTemplateRepository, PromptVariable, RenderedPrompt, ResponseSchemaValidator, Sleeper, SpendLedger, StructuredOutputParser, UnknownModelException.
- **Specification:** 4.27, 10.3, 10.11, 11.2, 11.3, 11.4.
- **Uses:** AL0-KERNEL, AR1-SANVAL.
- **Used by:** AL2-ORACLE, AL2-PIPELINE, AL2-PROMPTS, BE2-E2EBASE, BE2-GATEWAY, BE2-ILLM, MU2-APPVIEWS, MU2-PERSIST, AL3-EVIDENCE, AL3-STAGES, BE3-GWASM, BE3-UC04.

#### AR1-SHELL - Application shell: properties, startup guard, profiles/yml, security chain, logging, EcspConfiguration core

- **Owner:** Arda. **Deadline:** Fri 23 Oct 23:59. **Effort:** 877 EP. **Kind:** code. **Issue:** [#9](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/9).
- **Delivers:** Spring Boot shell: `EcspProperties` (17.1.9), `EcspStartupGuard` (17.1.10), `application.yml`, profiles and overlays (17.1.4-17.1.8), `.env.example` (17.1.11), the security chain (17.2), logging with request id, PII scrubbing and key masking plus `logback-spring.xml` (17.3), Actuator settings (17.4), and the core of `EcspConfiguration` (3.5.4): properties registration, startup guard bean and `ecspJobIds`. The readiness group starts as `readinessState,db` (AR3-UC01 adds `ocr`).
- **Builds (12 types):** `infrastructure.config`: EcspConfiguration, EcspProperties, EcspStartupGuard; `infrastructure.config.logging`: ApiKeyMask, ApiKeyMaskingConverter, ApiKeyMaskingThrowableConverter, PiiScrubber, PiiScrubbingMembersCustomizer, RequestIdFilter; `infrastructure.config.security`: AccessTokenFilter, ProblemAuthenticationEntryPoint, SecurityConfiguration.
- **Shared-file parts:** CFG:core.
- **Files:** `backend/ecsp-app/src/main/resources/application*.yml`, `logback-spring.xml`; `.env.example`.
- **Specification:** 3.5, 8.15, 10.10, 14.2, 17.0, 17.1.1, 17.1.2, 17.1.3, 17.1.4, 17.1.5, 17.1.6, 17.1.8, 17.1.9, 17.1.10, 17.1.11, 17.2, 17.3.2, 17.3.3, 17.3.4, 17.3.5, 17.3.7, 17.3.8, 17.4, 17.6.3, 17.11.
- **Used by:** BE2-E2EBASE, BE2-FAKECLAUDE.

#### AR1-PLATFORM - Platform completion: dev image with Tesseract/Node/Playwright, 3-OS day-1 checks (2.12), .claude settings

- **Owner:** Arda. **Deadline:** Fri 23 Oct 23:59. **Effort:** 300 EP. **Kind:** code. **Issue:** [#10](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/10).
- **Delivers:** Dev image completed with the Tesseract 5.3.4 packages and `eng`/`osd` traineddata (17.5.2), Node and the Playwright browsers; the day-1 checks of 2.12 and 17.5.8 run on Ubuntu, macOS and Windows/WSL and recorded in `docs/qa-notes.md` (17.5.8); `.claude/settings.json` deny rules (17.1.11); `.github/pull_request_template.md` (17.8.1); README section on the dev container (17.5.5).
- **Files:** `.devcontainer/devcontainer.json`, `compose.yaml`, `Dockerfile`, `Dockerfile.dockerignore`; `.claude/settings.json`; `.github/pull_request_template.md`; `README.md`.
- **Specification:** 2.9.3, 2.12, 2.13, 8.7, 17.5.2, 17.5.5, 17.5.8, 17.11.
- **Uses:** AR0-SKEL.

#### AR1-APILEAF - API leaf classes, OpenAPI configuration, SPA serving

- **Owner:** Arda. **Deadline:** Fri 23 Oct 23:59. **Effort:** 237 EP. **Kind:** code. **Issue:** [#11](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/11).
- **Delivers:** API leaf classes that no use case owns: `ApiJsonConfiguration`, `ValidationTexts`, `ApiErrors`, `OpenApiConfiguration` (15.9), `ApiIds`, `ApiParameterException`, `SpaForwardController` and `SpaResourceConfig` (15.11, 16.16.2).
- **Builds (9 types):** `api`: ApiErrors, ApiIds, ApiJsonConfiguration, ApiParameterException, FieldErrorDto, OpenApiConfiguration, SpaForwardController, ValidationTexts; `infrastructure.config`: SpaResourceConfig.
- **Specification:** 15.1, 15.9, 15.11, 16.16.
- **Uses:** AL0-KERNEL, AR0-SKEL.
- **Used by:** BE3-UC04, MU3-JOBS.

#### BE1-VALUES - Posting, profile and history value types + P01-P05 posting data

- **Owner:** Berkay. **Deadline:** Fri 23 Oct 23:59. **Effort:** 1258 EP. **Kind:** code. **Issue:** [#12](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/12).
- **Delivers:** Value types of 5.4-5.7: package `posting` including `PostingRules` (the PAT-18 leaf rules of 12.7), the profile parts of 5.5, the history values of 5.6, `ExplanationGap`, `GapSubject`, `UnknownStrategyException` and the sandbox values; the posting data `data/postings/P01..P05.json` (18.10.2).
- **Builds (43 types):** `explanation`: ExplanationGap, GapSubject; `history`: ProfileMemento, RedactedSummary, ScreeningRun, StageChange, StageRecord; `posting` (all 12 types: AssignedRequirements, JobPosting, PostingRules, Requirement, RequirementDraft, Requirements, RubricCriterion, RubricParameters, StrategyBinding, StrategyConfig, StrategyParameters, WeightedParameters); `profile`: AnonymizedCv, CandidateFact, CriterionContribution, DegreeLevel, DocumentHints, EducationEntry, EmploymentType, ExperienceEntry, ExtractedText, Justification, MatchResult, PageText, ProjectEntry, ProjectHighlight, RequirementVerdict, Score, Skill, SkillCategory, SkillSet, SkillSupport; `sandbox`: CriterionDelta, PolicySubstitution, SandboxRefusedException; `scoring`: UnknownStrategyException.
- **Pattern evidence:** L3 `PostingRulesTest`.
- **Files:** `data/postings/P01..P05.json`.
- **Specification:** 4.22, 5.4, 5.5, 5.6, 5.7, 5.11, 8.10, 12.7, 18.10.2.
- **Uses:** AL0-KERNEL.
- **Used by:** AL2-PIPELINE, AR2-ANON, AR2-ENSEMBLE, AR2-GATE, AR2-LLMOUT, AR2-NER, AR2-REQF, AR2-SCORING, MU2-APPVIEWS, MU2-FACADE, MU2-JSON, MU2-PERSIST, MU2-REPO, AL3-EVIDENCE, AL3-FILTERS, AL3-PARSING, AL3-STAGES, AR3-SCORING, AR3-UC01, MU3-JOBS, AR4-SC5.

#### BE1-BUILDER - CandidateProfileBuilder + mementos (Builder, Memento)

- **Owner:** Berkay. **Deadline:** Fri 23 Oct 23:59. **Effort:** 617 EP. **Kind:** code. **Issue:** [#13](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/13).
- **Delivers:** `CandidateProfileBuilder`, `CandidateProfile`, `MementoState` and `MementoCodec` (7.2, 4.6, 4.8).
- **Builds (4 types):** `profile`: CandidateProfile, CandidateProfileBuilder, MementoCodec, MementoState.
- **Pattern evidence:** L3 `CandidateProfileBuilderTest`, `ProfileMementoTest`; NC NC-07; ArchUnit A19, A20, A21.
- **Files:** `backend/ecsp-domain/src/test/compile-fail/NC-nn/`.
- **Specification:** 4.6, 4.8, 4.28, 5.5, 5.11, 7.0, 7.1, 7.2, 7.7.
- **Uses:** AL0-KERNEL, BE1-VALUES.
- **Used by:** AL2-PIPELINE, MU2-JSON, MU2-PERSIST, MU2-REPO, AR3-UC01, MU3-JOBS.

#### BE1-TRAILS - Audit trails, screening history and runs (Audited Step trail side)

- **Owner:** Berkay. **Deadline:** Fri 23 Oct 23:59. **Effort:** 425 EP. **Kind:** code. **Issue:** [#14](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/14).
- **Delivers:** `ReadableTrail`, `AuditTrail`, `TrailEntries`, `ScreeningHistory`, `SandboxTrail`, the missing-entry exceptions and the run model `Runs`/`OpenedRun` (7.3, 7.4).
- **Builds (10 types):** `history`: AuditTrail, EntryOrigin, MissingRecordException, MissingSnapshotException, OpenedRun, ReadableTrail, Runs, SandboxTrail, ScreeningHistory, TrailEntries.
- **Pattern evidence:** L3 `ScreeningHistoryTest`.
- **Specification:** 4.8, 4.25, 7.0, 7.1, 7.3, 7.4, 7.7.
- **Uses:** AL0-KERNEL, BE1-VALUES.
- **Used by:** AL2-PIPELINE, MU2-APPVIEWS, MU2-PERSIST, MU2-REPO, AR3-UC01, MU3-JOBS.

#### BE1-PORTTEXT - Text and OCR ports

- **Owner:** Berkay. **Deadline:** Fri 23 Oct 23:59. **Effort:** 85 EP. **Kind:** code. **Issue:** [#15](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/15).
- **Delivers:** Text and OCR ports of 8.3 and 8.7.
- **Builds (9 types):** `port`: DocumentFacts, DocumentKind, DocumentProbe, OcrEngine, OcrFailedException, OcrHints, OcrResult, SourceDocument, TextExtractor.
- **Specification:** 8.3.
- **Uses:** BE1-VALUES.
- **Used by:** AL2-PIPELINE, MU2-APPVIEWS, AL3-PARSING, AR3-UC01.

#### BE1-ARCH - ArchUnit suite and NegativeCompile harness with the global rules

- **Owner:** Berkay. **Deadline:** Fri 23 Oct 23:59. **Effort:** 274 EP. **Kind:** code. **Issue:** [#16](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/16).
- **Delivers:** `ArchitectureRulesTest` (3.6.2) with the global rules and `NegativeCompileTest` with the fixture layout of 2.7.4 and the control case NC-00. Every other rule and case is added by the work package listed in part 7 (append-only, own region).
- **Builds (2 types):** `root`: ArchitectureRulesTest, NegativeCompileTest.
- **Pattern evidence:** NC NC-00; ArchUnit A1, A2, A3, A10, A39, A40, A42, A43.
- **Files:** `backend/ecsp-domain/src/test/compile-fail/NC-nn/`; `backend/ecsp-app/src/test/java/**/ArchitectureRulesTest.java`.
- **Specification:** 2.7.4, 3.1, 3.3, 3.6, 18.8.
- **Uses:** AR0-SKEL.

#### MU1-LIFECYCLE - Application lifecycle (State)

- **Owner:** Mustafa. **Deadline:** Fri 23 Oct 23:59. **Effort:** 400 EP. **Kind:** code. **Issue:** [#17](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/17).
- **Delivers:** Application states, transitions, `ScreeningPlan` and `LifecycleViolationException` (5.8, 4.16). Rule A47 follows in MU2-FACADE because the ArchUnit harness is built in the same sprint by another member.
- **Builds (13 types):** `lifecycle` (all 13 types: AnonymizedState, ApplicationAction, ApplicationLifecycle, ApplicationState, ApplicationStates, LifecycleViolationException, NeedsReviewState, ReceivedState, RetryableFailureState, ScoredState, ScreeningPlan, ScreeningState, TerminalState).
- **Pattern evidence:** L3 `ApplicationLifecycleTest`.
- **Specification:** 4.16, 5.8, 5.11.
- **Uses:** AL0-KERNEL.
- **Used by:** AR3-UC01, BE3-UC04.

#### MU1-DB - Flyway V1 schema + JPA entities

- **Owner:** Mustafa. **Deadline:** Fri 23 Oct 23:59. **Effort:** 546 EP. **Kind:** code. **Issue:** [#18](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/18).
- **Delivers:** `V1__init.sql` complete (14.3.2) and the JPA entities (14.6). V1 is never edited after its merge; a later schema need is a `V2__<snake_case>.sql` agreed with Mustafa first.
- **Builds (16 types):** `infrastructure.persistence`: ApplicationEntity, CandidateProfileEntity, HeaderRow, LlmRequestLogEntity, LlmResponseCacheEntity, PersistenceLog, PostingEntity, PostingRequirementEntity, ProfileSnapshotEntity, RankingProjection, RunEntryEntity, ScreeningJobEntity, ScreeningJobItemEntity, ScreeningRunEntity, Sequences, StageRecordEntity.
- **Files:** `backend/ecsp-infrastructure/src/main/resources/db/migration/V1__init.sql`.
- **Specification:** 5.9, 14.0, 14.1, 14.2, 14.3, 14.6, 14.12.
- **Uses:** AL0-KERNEL.

#### MU1-FE - Front-end foundation: toolchain, config, design system, app shell, routing, auth + login, shared components, API plumbing

- **Owner:** Mustafa. **Deadline:** Fri 23 Oct 23:59. **Effort:** 1000 EP. **Kind:** front-end. **Issue:** [#19](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/19).
- **Delivers:** Front-end foundation (16.0-16.11, 16.13-16.16): toolchain and configuration files, `main.tsx`, the `app/` plumbing (router, query client, layouts, auth token, problem handling, formatting), `api/http.ts`, `api/upload.ts`, the shared components, the design system and theme, i18n with `en.json`, the Login page and the Maven frontend plugin integration (2.5.4, 16.16.1).
- **Files:** `frontend/package.json`, `package-lock.json`, `.node-version`, `.npmrc`, `index.html`, `vite.config.ts`, `tsconfig.json`, `biome.json`, `postcss.config.cjs`; `frontend/src/main.tsx`, `src/app/**` (except `useJobPolling.ts`), `src/api/http.ts`, `src/api/upload.ts`, `src/theme/**`, `src/i18n/index.ts`, shared `src/components/**`, `src/pages/login/**`; `frontend/src/i18n/en.json` (each page package adds its strings).
- **Specification:** 0.12.13, 2.5.4, 16.0, 16.1, 16.2, 16.3, 16.4.4, 16.4.5, 16.4.6, 16.6, 16.7, 16.8, 16.9, 16.10, 16.11, 16.12.1, 16.13, 16.14, 16.15, 16.16, 16.18.
- **Uses:** AR0-SKEL.

#### MU1-CONTRACT - Contract-first openapi.json from 15.4/15.5 so the client is generated before the controllers exist

- **Owner:** Mustafa. **Deadline:** Fri 23 Oct 23:59. **Effort:** 250 EP. **Kind:** front-end. **Issue:** [#20](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/20).
- **Delivers:** Contract-first `frontend/openapi/openapi.json`, written from 15.4, 15.5, 15.9 and 16.5 with all 19 operationIds, plus `orval.config.ts` and the client generation (16.4). It lets the pages be built before the controllers exist; MU4-FEWIRE replaces it with the springdoc output. No mock server is introduced.
- **Files:** `frontend/orval.config.ts`, `frontend/openapi/openapi.json`.
- **Specification:** 15.9, 16.4.1, 16.4.2, 16.4.3, 16.5.
- **Uses:** AR0-SKEL.

#### MU1-FEPAGES - Pages Postings and Posting settings on the generated client

- **Owner:** Mustafa. **Deadline:** Fri 23 Oct 23:59. **Effort:** 450 EP. **Kind:** front-end. **Issue:** [#21](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/21).
- **Delivers:** Pages Postings (16.12.2) and Posting settings (16.12.5) on the generated client, with `PostingFormModal`, `RequirementsEditor`, `StrategyPicker`, `StrategyParametersForm`, `WeightedParametersForm`, `RubricParametersForm` and `WeightTotal`.
- **Files:** `frontend/src/pages/postings/**`, `src/pages/settings/**` and their components; `frontend/src/i18n/en.json` (each page package adds its strings).
- **Specification:** 0.12.13, 16.12.2, 16.12.5.
- **Uses:** MU1-CONTRACT, MU1-FE.

### 5.3 S2

#### AL2-PIPELINE - Pipeline engine: Template Method, StepSequence, Observer

- **Owner:** Ali. **Deadline:** Thu 29 Oct 23:59. **Effort:** 899 EP. **Kind:** code. **Issue:** [#22](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/22).
- **Delivers:** Pipeline engine (6.1-6.8): `PipelineFilter` and `AbstractPipelineFilter` (Template Method), `PipelineContext`, `StageOutput`, the failure families, `ScreeningPipeline` (StepSequence), the Observer types, `StageFacts` and `OcrGate` (8.11; built here because the text-extraction block of the assembly needs it in S3).
- **Builds (16 types):** `pipeline`: AbstractPipelineFilter, InputValidationException, PipelineContext, PipelineEvent, PipelineEventPublisher, PipelineException, PipelineFilter, PipelineListener, ReviewFlag, ReviewRequiredException, ScreeningPipeline, StageFailure, StageOutput, UnparseableDocumentException; `pipeline.filters`: OcrGate, StageFacts.
- **Pattern evidence:** L3 `AbstractPipelineFilterTest`, `ScreeningPipelineTest`, `PipelineEventPublisherTest`; NC NC-01; ArchUnit A12, A14, A15, A17, A18, A37, A45.
- **Files:** `backend/ecsp-domain/src/test/compile-fail/NC-nn/`.
- **Specification:** 4.5, 4.14, 4.25, 4.28, 6.0, 6.1, 6.2, 6.4, 6.5, 6.6, 6.7, 6.8, 6.9, 6.10, 6.11, 6.12, 8.11.
- **Uses:** AL0-KERNEL, AR1-PORTS, AR1-SANVAL, BE1-BUILDER, BE1-PORTTEXT, BE1-TRAILS, BE1-VALUES.
- **Used by:** AR3-UC01, BE3-UC04, MU3-JOBS, MU3-MDC.

#### AL2-ORACLE - Verified Oracle core + AbstractLlmStageFilter (Factory Method)

- **Owner:** Ali. **Deadline:** Thu 29 Oct 23:59. **Effort:** 421 EP. **Kind:** code. **Issue:** [#23](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/23).
- **Delivers:** `VerifiedOracle`, `VerifiedAnswer`, `OutputVerifier`, `Verification` (11.2) and `AbstractLlmStageFilter` (6.3, Factory Method).
- **Builds (5 types):** `oracle`: OutputVerifier, Verification, VerifiedAnswer, VerifiedOracle; `pipeline`: AbstractLlmStageFilter.
- **Pattern evidence:** L3 `AbstractLlmStageFilterTest`, `VerifiedOracleTest`; NC NC-08; ArchUnit A16, A30, A31.
- **Files:** `backend/ecsp-domain/src/test/compile-fail/NC-nn/`.
- **Specification:** 4.5, 4.17, 4.26, 6.3, 11.0, 11.2, 11.14.
- **Uses:** AL0-KERNEL, AR1-PORTS, AL2-PIPELINE.
- **Used by:** AR3-SCORING.

#### AL2-PROMPTS - Prompt repository + prompt files, JSON schemas, prompts.lock

- **Owner:** Ali. **Deadline:** Thu 29 Oct 23:59. **Effort:** 549 EP. **Kind:** code. **Issue:** [#24](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/24).
- **Delivers:** `FilePromptTemplateRepository` (11.3.3), the four prompt files and the four schema files of 11.8-11.11 (full text normative) and `prompts.lock` (11.3.4).
- **Builds (1 type):** `infrastructure.llm`: FilePromptTemplateRepository.
- **Files:** `backend/ecsp-infrastructure/src/main/resources/prompts/*.prompt.md`, `prompts/prompts.lock`; `backend/ecsp-infrastructure/src/main/resources/schemas/*.schema.json`.
- **Specification:** 10.7, 11.0, 11.1, 11.3, 11.8, 11.9, 11.10, 11.11, 11.14.
- **Uses:** AL0-KERNEL, AR1-PORTS.

#### AL2-CORPUS - Test CV corpus content part 1: CV01-CV10, labels, adversarial set

- **Owner:** Ali. **Deadline:** Thu 29 Oct 23:59. **Effort:** 400 EP. **Kind:** test data. **Issue:** [#25](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/25).
- **Delivers:** Corpus content part 1 (18.10.1): the content JSON of CV01-CV10 with planted values and labels, the adversarial set (prompt-injection CV, text-box DOCX and its licence note) and the SC-7 ranking labels of group G1 (18.10.4).
- **Files:** `data/samples/` content of CV01-CV10, adversarial set; `data/labels/` G1.
- **Specification:** 18.10.1, 18.10.4.
- **Uses:** AR0-SKEL.

#### AR2-ENSEMBLE - Detector ensemble (Strategy, Null Object, Decorator)

- **Owner:** Arda. **Deadline:** Fri 30 Oct 23:59. **Effort:** 804 EP. **Kind:** code. **Issue:** [#26](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/26).
- **Delivers:** Detector ensemble of 9.22.1-9.22.7: the `PiiDetector` Strategy family, `NormalizedDocument`, `HeaderZone`, `SeedHarvester`, `GazetteerDetector`, `UnavailableDetector` (Null Object), `PropagatingPiiDetector` (Decorator), `KnownValues`, `SpanUnion`; adds `PiiFingerprints.issue(..)`.
- **Builds (15 types):** `anonymization`: DetectedSpan, DetectionInput, DetectorReport, DetectorStatus, GazetteerDetector, HeaderZone, KnownValues, NormalizedDocument, PiiDetector, PiiDetectorEnsemble, PropagatingPiiDetector, RuleTreeDetector, SeedHarvester, SpanUnion, UnavailableDetector.
- **Pattern evidence:** L3 `PiiDetectorEnsembleTest`.
- **Specification:** 4.7, 5.12, 9.1, 9.3, 9.22.
- **Uses:** AL0-KERNEL, AL1-RULES, AR1-SANVAL, BE1-VALUES.

#### AR2-ANON - Anonymizer + overlap resolution + redaction

- **Owner:** Arda. **Deadline:** Fri 30 Oct 23:59. **Effort:** 359 EP. **Kind:** code. **Issue:** [#27](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/27).
- **Delivers:** `Anonymizer`, `AnonymizationResult`, `OverlapResolver`, `Redactor`, `RedactionAction` and `ReviewTerms` (9.12, 9.13, 9.16, 9.17.2).
- **Builds (6 types):** `anonymization`: AnonymizationResult, Anonymizer, OverlapResolver, RedactionAction, Redactor, ReviewTerms.
- **Specification:** 9.1, 9.2, 9.3, 9.4, 9.12, 9.13, 9.16, 9.17, 9.18, 9.21.
- **Uses:** AL0-KERNEL, AL1-RULES, AR1-SANVAL, BE1-VALUES, AR2-ENSEMBLE.
- **Used by:** AL3-FILTERS.

#### AR2-GATE - PrivacyGate (Sanitized Channel gate) + assembly block 3

- **Owner:** Arda. **Deadline:** Fri 30 Oct 23:59. **Effort:** 374 EP. **Kind:** code. **Issue:** [#28](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/28).
- **Delivers:** `GuardScanner`, `Inspection`, `PrivacyGate`, `GateOutcome` (9.15.3-9.15.5, 9.22.8) and `EcspAssembly` block 3 (anonymization, merged on the integration morning (6.3)).
- **Builds (4 types):** `anonymization`: GateOutcome, GuardScanner, Inspection, PrivacyGate.
- **Shared-file parts:** ASM:3.
- **Pattern evidence:** L3 `PrivacyGateTest`; ArchUnit A32, A33, A34, A35, A36, A46.
- **Specification:** 3.5, 4.27, 9.1, 9.2, 9.3, 9.15, 9.16, 9.22.
- **Uses:** AL0-KERNEL, AL1-RULES, AR1-SANVAL, BE1-VALUES, AR2-ANON, AR2-ENSEMBLE.
- **Used by:** AL3-FILTERS, BE3-GWASM.

#### AR2-REQF - LlmRequestFactory (sole minter) + prompt blocks

- **Owner:** Arda. **Deadline:** Fri 30 Oct 23:59. **Effort:** 365 EP. **Kind:** code. **Issue:** [#29](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/29).
- **Delivers:** `LlmRequestFactory` (the sole minter), `PromptBlocks`, `PromptJson`, `JustificationInput` and `ShortText` (11.5, 11.6.4, 11.11.2).
- **Builds (5 types):** `oracle`: JustificationInput, LlmRequestFactory, PromptBlocks, PromptJson, ShortText.
- **Specification:** 4.27, 11.5, 11.6, 11.11.
- **Uses:** AL0-KERNEL, AR1-PORTS, AR1-SANVAL, BE1-VALUES, AR2-GATE.
- **Used by:** AL3-STAGES.

#### AR2-NER - Local English NER adapter, models.lock, fetch script, health

- **Owner:** Arda. **Deadline:** Fri 30 Oct 23:59. **Effort:** 398 EP. **Kind:** code. **Issue:** [#30](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/30).
- **Delivers:** `OnnxNerDetector` (Adapter over OpenNLP), `NerModels`, `NerModel`, `NerModelStatus`, `NerHealthIndicator`, `ner/models.lock`, `scripts/fetch-models` and the git-ignored `models/` (9.22.4, 17.4, 17.5).
- **Builds (5 types):** `infrastructure.config.health`: NerHealthIndicator; `infrastructure.ner` (all 4 types: NerModel, NerModelStatus, NerModels, OnnxNerDetector).
- **Pattern evidence:** ArchUnit A51.
- **Files:** `backend/ecsp-infrastructure/src/main/resources/ner/models.lock`; `scripts/fetch-models`, `models/` (git-ignored).
- **Specification:** 4.11, 9.22, 17.4.
- **Uses:** AL0-KERNEL, AL1-RULES, AR1-SHELL, BE1-VALUES, AR2-ENSEMBLE.

#### AR2-LLMOUT - LLM stage output DTOs

- **Owner:** Arda. **Deadline:** Fri 30 Oct 23:59. **Effort:** 281 EP. **Kind:** code. **Issue:** [#31](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/31).
- **Delivers:** Stage output records of `port.llm` (11.8.3, 11.9.3, 11.10.3, 11.11.4).
- **Builds (4 types):** `port.llm` (all 4 types: JustificationOutput, RequirementMatchingOutput, RubricScoringOutput, SkillExtractionOutput).
- **Specification:** 11.8, 11.9, 11.10, 11.11, 11.12.
- **Uses:** AL0-KERNEL, BE1-VALUES.
- **Used by:** AL3-STAGES.

#### AR2-SCORING - Scoring Strategy contract, deterministic strategies, provider, Scores, StrategyLabels

- **Owner:** Arda. **Deadline:** Fri 30 Oct 23:59. **Effort:** 213 EP. **Kind:** code. **Issue:** [#32](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/32).
- **Delivers:** Strategy contract and deterministic strategies (12.1-12.4, 12.7): `ScoringStrategy`, `ScoringStrategyProvider`, `StrategyDescriptor`, `ScoringInput`, `Scores`, `WeightedSkillMatchStrategy`, `MustHaveFirstStrategy`, `RegisteredStrategyProvider` and `StrategyLabels`. Its pattern evidence is AR3-PATTESTS.
- **Builds (9 types):** `api`: StrategyLabels; `scoring`: MustHaveFirstStrategy, RegisteredStrategyProvider, Scores, ScoringInput, ScoringStrategy, ScoringStrategyProvider, StrategyDescriptor, WeightedSkillMatchStrategy.
- **Specification:** 4.7, 4.22, 4.28, 5.7, 12.1, 12.2, 12.3, 12.4, 12.7, 12.9, 12.11.
- **Uses:** AL0-KERNEL, AR1-SANVAL, BE1-VALUES, AR2-LLMOUT.
- **Used by:** AL3-FILTERS, BE3-UC04, MU3-JOBS.

#### BE2-E2EBASE - E2E base class, contexts, support classes, fixture packs

- **Owner:** Berkay. **Deadline:** Fri 30 Oct 23:59. **Effort:** 795 EP. **Kind:** code. **Issue:** [#33](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/33).
- **Delivers:** E2E base (18.2): `E2ETestBase`, the Spring contexts, `E2eSupportConfiguration`, every support class of 18.2.4, `application-test.yml` (17.1.7), the fixture key `e2e/test.apikey`, the fixture packs (18.10.5) and the fixtures generated at test time (18.10.6).
- **Builds (2 types):** `e2e`: E2ETestBase; `e2e.support`: E2eSupportConfiguration.
- **Files:** `backend/ecsp-app/src/test/java/**/e2e/E2ETestBase.java`, `e2e/support/**`; `backend/ecsp-app/src/test/resources/application-test.yml`, `e2e/test.apikey`.
- **Specification:** 17.1.7, 18.2, 18.10.5, 18.10.6.
- **Uses:** AR1-PORTS, AR1-SHELL, BE2-FAKECLAUDE, BE2-ILLM.
- **Used by:** AL3-E2E, AR3-E2E, MU3-E2E.

#### BE2-FAKECLAUDE - WireMock fake Claude: transformer, contract rules, stubs, canned answers, journal

- **Owner:** Berkay. **Deadline:** Fri 30 Oct 23:59. **Effort:** 500 EP. **Kind:** code. **Issue:** [#34](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/34).
- **Delivers:** WireMock fake Claude (18.3): `FakeClaudeTransformer`, `ClaudeContract`, `ClaudeStubs`, the canned scenario answers of 18.3.6 and the journal helpers. Kept with BE2-E2EBASE because `E2ETestBase` starts it.
- **Files:** `backend/ecsp-app/src/test/java/**/e2e/E2ETestBase.java`, `e2e/support/**`; `backend/ecsp-app/src/test/resources/` WireMock files and `e2e/scenario-answers/`.
- **Specification:** 18.3.
- **Uses:** AR1-SHELL, BE2-ILLM, AL2-PROMPTS.
- **Used by:** AL3-E2E, AR3-E2E, MU3-E2E.

#### BE2-GATEWAY - Gateway decorators (cache, budget, schema, retry, request log)

- **Owner:** Berkay. **Deadline:** Fri 30 Oct 23:59. **Effort:** 226 EP. **Kind:** code. **Issue:** [#35](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/35).
- **Delivers:** Gateway decorators (10.4.2, 10.4.4-10.4.6, 10.4.8, 10.4.9): `LlmClientDecorator`, `CachingLlmClient` with `CacheKeys`, `BudgetGuardLlmClient`, `SchemaValidatingLlmClient`, `RetryingLlmClient`, `RequestLoggingLlmClient`, their settings and `LlmProviderFactory`.
- **Builds (10 types):** `gateway`: BudgetGuardLlmClient, BudgetSettings, CacheKeys, CachingLlmClient, LlmClientDecorator, LlmProviderFactory, RequestLoggingLlmClient, RetrySettings, RetryingLlmClient, SchemaValidatingLlmClient.
- **Pattern evidence:** NC NC-05; ArchUnit A26, A27, A28.
- **Files:** `backend/ecsp-domain/src/test/compile-fail/NC-nn/`.
- **Specification:** 4.12, 10.0, 10.1, 10.4, 10.13, 10.14.
- **Uses:** AL0-KERNEL, AR1-PORTS.

#### BE2-ILLM - Claude/batch/fake adapters, schemas, provider factories (Abstract Factory) + assembly block 4

- **Owner:** Berkay. **Deadline:** Fri 30 Oct 23:59. **Effort:** 1101 EP. **Kind:** code. **Issue:** [#36](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/36).
- **Delivers:** `infrastructure.llm` (10.5-10.10, 10.12): `ClaudeLlmAdapter`, `ClaudeBatchLlmAdapter`, `MessagesJson`, `ApiKey`, `ApiKeyFile`, `SchemaFiles`, `SchemaTransformer`, `NetworkntSchemaValidator`, `FakeLlmClient`, `FakeResponses` with `fake-llm/` resources, the provider factories and model catalogs, `JacksonStructuredOutputParser` (10.8); `EcspAssembly` block 4 and the helpers `stageModels`, `selection`, `promptVersions`, `priceTable` (merged on the integration morning, 6.3).
- **Builds (16 types):** `infrastructure.json`: JacksonStructuredOutputParser; `infrastructure.llm`: AnthropicProviderFactory, ApiKey, ApiKeyFile, ClaudeBatchLlmAdapter, ClaudeLlmAdapter, ClaudeSettings, ConfiguredModelCatalog, FakeLlmClient, FakeModelCatalog, FakeProviderFactory, FakeResponses, MessagesJson, NetworkntSchemaValidator, SchemaFiles, SchemaTransformer.
- **Shared-file parts:** ASM:4, ASM:helpers.
- **Pattern evidence:** L3 `ProviderFactoriesTest`; ArchUnit A6, A29, A50.
- **Files:** `backend/ecsp-infrastructure/src/main/resources/fake-llm/**` (incl. `skills.tsv`).
- **Specification:** 3.5, 4.11, 4.18, 10.0, 10.1, 10.5, 10.6, 10.7, 10.8, 10.9, 10.10, 10.12, 10.14, 11.12.
- **Uses:** AL0-KERNEL, AR1-PORTS, BE2-GATEWAY, AL2-PROMPTS.

#### MU2-CORPUS - Test CV corpus content part 2: CV11-CV20, labels

- **Owner:** Mustafa. **Deadline:** Fri 30 Oct 23:59. **Effort:** 400 EP. **Kind:** test data. **Issue:** [#37](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/37).
- **Delivers:** Corpus content part 2 (18.10.1): the content JSON of CV11-CV20 with planted values and labels and the SC-7 ranking labels of group G2 (18.10.4).
- **Files:** `data/samples/` content of CV11-CV20; `data/labels/` G2.
- **Specification:** 18.10.1, 18.10.4.
- **Uses:** AR0-SKEL.
- **Used by:** AL3-CORPUS.

#### MU2-REPO - Repository ports

- **Owner:** Mustafa. **Deadline:** Fri 30 Oct 23:59. **Effort:** 282 EP. **Kind:** code. **Issue:** [#38](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/38).
- **Delivers:** Repository ports and read models (14.4.1-14.4.5, 13.2) with `TransactionRunner`.
- **Builds (12 types):** `port`: ApplicationHeader, ApplicationRecord, ApplicationRepository, ConcurrentUpdateException, DuplicateDocumentException, HistoryRepository, NotFoundException, OfficialScore, PostingRepository, ProfileRepository, RankingEntry, TransactionRunner.
- **Pattern evidence:** NC NC-04.
- **Files:** `backend/ecsp-domain/src/test/compile-fail/NC-nn/`.
- **Specification:** 7.8, 13.2, 14.1, 14.4.
- **Uses:** AL0-KERNEL, AR1-SANVAL, BE1-BUILDER, BE1-TRAILS, BE1-VALUES, MU1-LIFECYCLE.
- **Used by:** AR3-UC01, BE3-UC04.

#### MU2-JSON - Persistence JSON mapping

- **Owner:** Mustafa. **Deadline:** Fri 30 Oct 23:59. **Effort:** 198 EP. **Kind:** code. **Issue:** [#39](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/39).
- **Delivers:** Persistence JSON mapping (14.5): `EcspJson`, `EcspJsonModule`, `MementoStateJson`, `DomainJson` and the mixins.
- **Builds (6 types):** `infrastructure.json`: DomainJson, EcspJson, EcspJsonModule, MementoStateJson, MementoStateMixin, StrategyParametersMixin.
- **Pattern evidence:** ArchUnit A8.
- **Specification:** 4.11, 5.10, 14.1, 14.5.
- **Uses:** AL0-KERNEL, AR1-SANVAL, BE1-BUILDER, BE1-VALUES.

#### MU2-PERSIST - JPA adapters, transactions, Spring port wiring

- **Owner:** Mustafa. **Deadline:** Fri 30 Oct 23:59. **Effort:** 784 EP. **Kind:** code. **Issue:** [#40](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/40).
- **Delivers:** JPA adapters (14.7 except `JpaJobRepository`), `StoredTrail`, the LLM stores, `SpringTransactionRunner` (14.8), the `MementoStateJson` and `DomainJson` beans of `EcspConfiguration`, and the Spring wiring of `EcspAssembly.Ports` (merged on the integration morning (6.3)).
- **Builds (9 types):** `infrastructure.persistence`: JpaApplicationRepository, JpaHistoryRepository, JpaLlmCacheStore, JpaLlmRequestLog, JpaPostingRepository, JpaProfileRepository, JpaSpendLedger, StoredTrail; `infrastructure.tx`: SpringTransactionRunner.
- **Shared-file parts:** CFG:json, CFG:ports.
- **Pattern evidence:** ArchUnit A7, A11.
- **Specification:** 3.5, 4.11, 5.9, 10.11, 13.16, 14.0, 14.1, 14.7, 14.8, 14.12.
- **Uses:** AL0-KERNEL, AR1-PORTS, AR1-SANVAL, BE1-BUILDER, BE1-TRAILS, BE1-VALUES, MU1-DB, MU1-LIFECYCLE, MU2-JSON, MU2-REPO.

#### MU2-APPVIEWS - Application views, commands, exceptions, error codes

- **Owner:** Mustafa. **Deadline:** Fri 30 Oct 23:59. **Effort:** 285 EP. **Kind:** code. **Issue:** [#41](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/41).
- **Delivers:** Views, commands and exceptions of 13.3 and 13.4 for postings, applications, ranking, uploads and system info, plus `ErrorCodes`.
- **Builds (19 types):** `application`: ApplicationSummary, ApplicationView, CountBucket, CreatePostingCommand, FailureView, ImportItem, ImportResult, JobRefusedException, PostingSummary, PostingView, RankingCounts, RankingRow, RankingView, ReviewDecision, RuleViolationException, SystemInfoView, UpdatePostingCommand, UploadedFile; `application.job`: ErrorCodes.
- **Specification:** 13.3, 13.4.
- **Uses:** AL0-KERNEL, AR1-PORTS, AR1-SANVAL, BE1-PORTTEXT, BE1-TRAILS, BE1-VALUES, MU1-LIFECYCLE, MU2-REPO.
- **Used by:** AR3-UC01.

#### MU2-FACADE - ScreeningService skeleton + F4/F6, error model, PostingController/ApplicationController skeletons, posting/application DTOs

- **Owner:** Mustafa. **Deadline:** Fri 30 Oct 23:59. **Effort:** 679 EP. **Kind:** code. **Issue:** [#42](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/42).
- **Delivers:** `ScreeningService` skeleton (`Collaborators`, fields, constructor, shared private helpers) with F4 and F6; `ApiExceptionHandler` and `ErrorTexts` (15.3); `PostingController` and `ApplicationController` with their first endpoints; the DTOs of 15.4 these need (posting, requirement, strategy configuration, application summary, failure view, problem detail).
- **Builds (19 types):** `api`: ApiConstraints, ApiExceptionHandler, ApplicationController, ApplicationSummaryDto, ErrorTexts, FailureViewDto, HalfStep, HalfStepValidator, PostingController, PostingViewDto, ProblemDetailDto, RequirementDraftDto, RequirementDto, RubricCriterionDto, RubricParametersDto, StrategyConfigDto, StrategyParametersDto, WeightedParametersDto; `application`: ScreeningService.
- **Shared-file parts:** SS:skeleton, F4, F6, EP:getPosting, EP:listApplications.
- **Pattern evidence:** ArchUnit A9, A13, A47, A48, A49.
- **Specification:** 4.9, 13.0, 13.1, 13.5, 13.18, 15.0, 15.1, 15.2, 15.3, 15.4, 15.5, 15.10, 15.12.
- **Uses:** AL0-KERNEL, BE1-VALUES, MU1-LIFECYCLE, MU2-APPVIEWS, MU2-REPO.
- **Used by:** AR3-SCORING, AR3-UC01, BE3-UC04.

### 5.4 S3

#### AL3-EVIDENCE - EvidenceMatcher + ExperienceMonths

- **Owner:** Ali. **Deadline:** Thu 5 Nov 23:59. **Effort:** 93 EP. **Kind:** code. **Issue:** [#43](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/43).
- **Delivers:** `EvidenceMatcher` and `ExperienceMonths` (11.6.2, 11.6.5).
- **Builds (2 types):** `oracle`: EvidenceMatcher, ExperienceMonths.
- **Specification:** 4.26, 11.6.
- **Uses:** AL0-KERNEL, AL1-TEXTKEY, AR1-PORTS, BE1-VALUES.
- **Used by:** MU4-INTEG.

#### AL3-PARSING - ParsingFilter

- **Owner:** Ali. **Deadline:** Thu 5 Nov 23:59. **Effort:** 60 EP. **Kind:** code. **Issue:** [#44](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/44).
- **Delivers:** `ParsingFilter` (6.9.1, 8.14).
- **Builds (1 type):** `pipeline.filters`: ParsingFilter.
- **Specification:** 6.9, 6.12, 8.11, 8.14.
- **Uses:** AL0-KERNEL, BE1-PORTTEXT, BE1-VALUES, AL2-PIPELINE.
- **Used by:** MU4-INTEG.

#### AL3-STAGES - LLM stage filters + verifiers

- **Owner:** Ali. **Deadline:** Thu 5 Nov 23:59. **Effort:** 458 EP. **Kind:** code. **Issue:** [#45](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/45).
- **Delivers:** `SkillExtractionFilter`, `MatchingFilter`, `JustificationFilter` and their verifiers (11.7-11.11).
- **Builds (6 types):** `pipeline.filters`: JustificationFilter, JustificationGroundingVerifier, MatchingFilter, RequirementCoverageVerifier, SkillEvidenceVerifier, SkillExtractionFilter.
- **Specification:** 4.17, 4.26, 6.9, 6.12, 11.0, 11.1, 11.7, 11.8, 11.9, 11.11, 11.14, 13.9.
- **Uses:** AL0-KERNEL, AL1-TEXTKEY, AR1-PORTS, BE1-VALUES, AL2-ORACLE, AL2-PIPELINE, AR2-LLMOUT, AR2-REQF, AL3-EVIDENCE.
- **Used by:** MU4-INTEG.

#### AL3-FILTERS - AnonymizationFilter + ScoringFilter (the six filters stay with one owner)

- **Owner:** Ali. **Deadline:** Thu 5 Nov 23:59. **Effort:** 93 EP. **Kind:** code. **Issue:** [#46](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/46).
- **Delivers:** `AnonymizationFilter` (9.4) and `ScoringFilter` (12.8), so that one member owns all six filters.
- **Builds (2 types):** `pipeline.filters`: AnonymizationFilter, ScoringFilter.
- **Specification:** 6.9, 6.12, 9.4, 12.8.
- **Uses:** AL0-KERNEL, AR1-SANVAL, BE1-VALUES, AL2-PIPELINE, AR2-ANON, AR2-GATE, AR2-SCORING.
- **Used by:** MU4-INTEG.

#### AL3-CORPUS - Corpus tooling: generator, manifest, validate.py, CorpusCheck, labels check

- **Owner:** Ali. **Deadline:** Thu 5 Nov 23:59. **Effort:** 900 EP. **Kind:** test data. **Issue:** [#47](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/47).
- **Delivers:** Corpus generation and checks (18.10, 2.11): the `tools/cv-corpus/` recipe run by the team, the 20 CV files in their formats, `manifest.json`, the `gate/`, `negative/` and `adversarial/` fixtures, `validate.py` and `CorpusCheck`; optional `realworld/` CVs.
- **Files:** `data/samples/*.pdf|docx|odt` (generated), `manifest.json`, `gate/`, `negative/`, `adversarial/`, optional `realworld/`; `tools/cv-corpus/**`.
- **Specification:** 2.11, 8.17, 18.10.1, 18.10.2, 18.10.3, 18.10.7.
- **Uses:** AL2-CORPUS, MU2-CORPUS.
- **Used by:** MU4-INTEG.

#### AL3-E2E - E2E scenarios written ATDD-style against the test support (compile only until S4)

- **Owner:** Ali. **Deadline:** Thu 5 Nov 23:59. **Effort:** 700 EP. **Kind:** E2E tests. **Issue:** [#48](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/48).
- **E2E:** `UC02_ScreenApplicationTest` 16 written; `LlmFailurePolicyTest` 4 written.
- **Specification:** 0.12.12, 18.4, 18.5.
- **Uses:** BE2-E2EBASE, BE2-FAKECLAUDE.
- **Used by:** MU4-INTEG.

#### AR3-UC01 - UC-01 code: page chain, OCR proxy, text adapters, intake, importer, system facts, F5/F7/F8/F19 + endpoints + DTOs + assembly block 2

- **Owner:** Arda. **Deadline:** Fri 6 Nov 23:59. **Effort:** 2246 EP. **Kind:** code. **Issue:** [#49](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/49).
- **Delivers:** UC-01 code: `extraction` (page chain PAT-16, OCR proxy PAT-17, text-layer gate), `infrastructure.text` adapters (PDFBox, Tika, Tesseract, `SectionSplitter` with the algorithm of 8.13.4), `application.intake`, `ApplicationImporter` (13.6), the review flow (13.7), `SystemFacts` (13.14), `OcrHealthIndicator` together with the `ocr` member of the readiness group in `application.yml` (17.1.4); Facade F5, F7, F8, F19 with their endpoints and DTOs, `SystemInfoController`; `EcspAssembly` block 2 (merged on the integration morning, 6.3).
- **Builds (38 types):** `api`: ApplicationViewDto, DetectorProvenanceDto, ImportItemDto, ImportResultDto, PiiFindingDto, RedactionSpanDto, ReviewDecisionDto, StageModelDto, SystemInfoController, SystemInfoViewDto, UploadRejectedException; `application`: ApplicationImporter, SystemFacts; `application.intake`: FileTypeDetector, OfficeZipGuard, UploadChecks; `extraction` (all 9 types: GuardedOcrEngine, OcrPageReader, OcrStats, PageInput, PageReader, PageReaders, TextLayerPageReader, TextLayerQualityGate, UnreadablePageReader); `infrastructure.config.health`: OcrHealthIndicator; `infrastructure.text` (all 12 types: ImagePreprocessor, OfficeTempFile, PageImageScanner, PageTextNormalizer, PdfBoxDocumentProbe, PdfBoxTextExtractor, SectionKind, SectionSplitter, TessdataLocator, TesseractOcrAdapter, TextExtractorFactory, TikaOfficeTextExtractor).
- **Shared-file parts:** F5, F7, F8, F19, EP:importApplications, EP:getApplication, EP:reviewApplication, EP:getSystemInfo, ASM:2.
- **Pattern evidence:** L3 `PageReaderChainTest`, `GuardedOcrEngineTest`; ArchUnit A4, A5.
- **Specification:** 0.12.9, 3.5, 4.11, 4.20, 4.21, 8.0, 8.1, 8.2, 8.3, 8.4, 8.5, 8.6, 8.7, 8.8, 8.9, 8.10, 8.12, 8.13, 8.14, 8.15, 8.16, 8.17, 9.17, 13.1, 13.5, 13.6, 13.7, 13.14, 13.15, 13.18, 15.4, 15.5, 15.6, 15.10, 17.4, 17.5.3.
- **Uses:** AL0-KERNEL, AR1-PORTS, AR1-SANVAL, AR1-SHELL, BE1-BUILDER, BE1-PORTTEXT, BE1-TRAILS, BE1-VALUES, MU1-LIFECYCLE, AL2-PIPELINE, MU2-APPVIEWS, MU2-FACADE, MU2-REPO.
- **Used by:** MU4-INTEG.

#### AR3-PATTESTS - Pattern evidence of the S2 bricks: ScoringStrategiesTest, NC-02/NC-03/NC-06, rules A22/A23

- **Owner:** Arda. **Deadline:** Fri 6 Nov 23:59. **Effort:** 211 EP. **Kind:** code. **Issue:** [#50](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/50).
- **Delivers:** Pattern evidence of the S2 packages: `ScoringStrategiesTest` (PAT-03, H-7), NC-02, NC-03, NC-06, rules A22 and A23. Moved one sprint after the code to keep S2 within the weekly load.
- **Pattern evidence:** L3 `ScoringStrategiesTest`; NC NC-02, NC-03, NC-06; ArchUnit A22, A23.
- **Files:** `backend/ecsp-domain/src/test/compile-fail/NC-nn/`.
- **Specification:** 4.7, 12.11.
- **Uses:** AR1-PORTS, AR2-GATE, AR2-SCORING.
- **Used by:** MU4-INTEG.

#### AR3-SCORING - Rubric strategy, RubricScoreVerifier, StrategyRegistry (Singleton), F12/F13 + endpoints

- **Owner:** Arda. **Deadline:** Fri 6 Nov 23:59. **Effort:** 321 EP. **Kind:** code. **Issue:** [#51](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/51).
- **Delivers:** `LlmRubricScoringStrategy` (it also joins `ScoringStrategiesTest`, which AR3-PATTESTS delivered with the two deterministic strategies), `RubricScoreVerifier`, `ScoringServices`, `StrategyRegistry` (12.5, 12.6, 11.10.4); Facade F12, F13; `StrategyController`, the `setStrategy` endpoint and `StrategyDescriptorDto`.
- **Builds (6 types):** `api`: StrategyController, StrategyDescriptorDto; `scoring`: LlmRubricScoringStrategy, RubricScoreVerifier, ScoringServices, StrategyRegistry.
- **Shared-file parts:** F12, F13, EP:listStrategies, EP:setStrategy.
- **Pattern evidence:** L3 `StrategyRegistryTest`; ArchUnit A24, A25.
- **Specification:** 0.12.9, 4.7, 4.10, 4.28, 11.10, 12.3, 12.5, 12.6, 12.11, 13.5, 13.10, 13.15, 15.4, 15.5, 15.10.
- **Uses:** AL0-KERNEL, BE1-VALUES, AL2-ORACLE, AR2-LLMOUT, AR2-REQF, AR2-SCORING, MU2-FACADE.
- **Used by:** MU4-INTEG.

#### AR3-E2E - E2E scenarios written ATDD-style against the test support (compile only until S4)

- **Owner:** Arda. **Deadline:** Fri 6 Nov 23:59. **Effort:** 105 EP. **Kind:** E2E tests. **Issue:** [#52](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/52).
- **Delivers:** The UC-01 acceptance scenarios first: E2E-01, E2E-02 (both AT-02 methods) and E2E-04 of `UC01_SubmitAndAnonymizeApplicationTest`; the other UC-01 scenarios follow in AR4-E2E.
- **E2E:** `UC01_SubmitAndAnonymizeApplicationTest` 3 written (E2E-01, E2E-02, E2E-04).
- **Uses:** BE2-E2EBASE, BE2-FAKECLAUDE.
- **Used by:** MU4-INTEG.

#### BE3-GWASM - Gateway assembly, PII guard, circuit breaker + assembly block 6

- **Owner:** Berkay. **Deadline:** Fri 6 Nov 23:59. **Effort:** 387 EP. **Kind:** code. **Issue:** [#53](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/53).
- **Delivers:** `PiiGuardLlmClient`, `CircuitBreakerLlmClient` with `BreakerState` and `BreakerSettings`, `GatewayParts`, `LlmGatewayAssembler`, `LlmGateway` (10.4.3, 10.4.7, 10.4.10); `EcspAssembly` blocks 5 and 6 (merged on the integration morning (6.3)).
- **Builds (7 types):** `gateway`: BreakerSettings, BreakerState, CircuitBreakerLlmClient, GatewayParts, LlmGateway, LlmGatewayAssembler, PiiGuardLlmClient.
- **Shared-file parts:** ASM:5, ASM:6.
- **Pattern evidence:** L3 `LlmGatewayAssemblerTest`, `CircuitBreakerLlmClientTest`.
- **Specification:** 3.5, 4.12, 4.23, 4.27, 4.28, 10.0, 10.1, 10.2, 10.4, 10.13, 10.14.
- **Uses:** AR1-PORTS, AR1-SANVAL, AR2-GATE, BE2-GATEWAY.
- **Used by:** MU4-INTEG.

#### BE3-UC04 - ExplanationAssembler, WhatIfSandbox, export, F15/F16/F18 + endpoints + explanation DTOs

- **Owner:** Berkay. **Deadline:** Fri 6 Nov 23:59. **Effort:** 939 EP. **Kind:** code. **Issue:** [#54](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/54).
- **Delivers:** `ExplanationAssembler` and the explanation values (7.5), `WhatIfSandbox`, `OfficialRun`, `WhatIfComparison` (7.6), `MarkdownExporter` and `RankingDocument` (14.10), `WhatIfRequest`; Facade F15, F16, F18; `ExplanationController` and the explanation DTOs of 15.4.2.
- **Builds (46 types):** `api`: AnonymizationChangeDto, ComparisonRowDto, CriterionContributionDto, EducationEntryDto, EvidenceViewDto, ExperienceEntryDto, ExplanationController, ExplanationGapDto, ExplanationReportDto, JustificationChangeDto, JustificationDto, LlmCallMetadataDto, LlmTotalsDto, MatchingChangeDto, ParsingChangeDto, ProjectEntryDto, ProjectHighlightDto, RedactedSummaryDto, RequirementVerdictViewDto, RunSummaryDto, ScoreDto, ScoringChangeDto, SkillDto, SkillExtractionChangeDto, SnapshotViewDto, StageChangeDto, StageExplanationDto, StageRecordDto, WhatIfComparisonDto, WhatIfRequestDto, WhatIfSideDto; `application`: WhatIfRequest; `application.export`: MarkdownExporter, RankingDocument; `explanation`: ChangeDetails, ExplainedVerdict, ExplanationAssembler, ExplanationEvidence, ExplanationReport, LlmTotals, SnapshotEntry, StageExplanation, StageSummaries; `sandbox`: OfficialRun, WhatIfComparison, WhatIfSandbox.
- **Shared-file parts:** F15, F16, F18, EP:getExplanation, EP:runWhatIf, EP:exportExplanationMarkdown.
- **Pattern evidence:** ArchUnit A38.
- **Specification:** 0.12.9, 4.25, 7.0, 7.1, 7.5, 7.6, 7.7, 13.1, 13.3, 13.5, 13.11, 13.13, 13.15, 13.18, 14.10, 15.4, 15.5, 15.8, 15.10.
- **Uses:** AL0-KERNEL, AR1-APILEAF, AR1-PORTS, AR1-SANVAL, BE1-BUILDER, BE1-TRAILS, BE1-VALUES, MU1-LIFECYCLE, AL2-PIPELINE, AR2-SCORING, MU2-FACADE, MU2-REPO.
- **Used by:** MU4-INTEG.

#### BE3-E2E - E2E scenarios written ATDD-style against the test support (compile only until S4)

- **Owner:** Berkay. **Deadline:** Fri 6 Nov 23:59. **Effort:** 1260 EP. **Kind:** E2E tests. **Issue:** [#55](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/55).
- **E2E:** `UC03_ConfigureScoringStrategyTest` 10 written; `UC04_ExplainCandidateScoreTest` 10 written; `ExplanationApiE2ETest` 4 written; `MarkdownExportTest` 2 written; `ClaudeRequestShapeTest` 1 written; `ProviderFamilyTest` 3 written; `LlmCircuitBreakerTest` 4 written; `ApiKeyLeakTest` 1 written; `UploadIntakeTest` 1 written.
- **Specification:** 0.12.12, 18.4, 18.5.
- **Uses:** BE2-E2EBASE, BE2-FAKECLAUDE.
- **Used by:** MU4-INTEG.

#### MU3-JOBS - Jobs (Command, Unit of Work), restart recovery, ranking, F9/F10/F11/F14 + JobController + job/ranking DTOs

- **Owner:** Mustafa. **Deadline:** Fri 6 Nov 23:59. **Effort:** 1295 EP. **Kind:** code. **Issue:** [#56](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/56).
- **Delivers:** Command machinery (13.8): `ScreeningJobRunner`, `ApplicationScreener`, the commands, `JobRepository` and `TransactionalJobRepository`, the progress board, `RestartRecovery`; `JpaJobRepository` (14.7.5); `RankingAssembler` (13.12); `ScreeningRequest`, `JobView`; Facade F9, F10, F11, F14; `JobController`, the `getRanking` endpoint and the job and ranking DTOs.
- **Builds (27 types):** `api`: JobController, JobCurrentItemDto, JobItemFailureDto, JobViewDto, RankingCountsDto, RankingRowDto, RankingViewDto, ScreeningRequestDto; `application`: JobView, RankingAssembler, ScreeningRequest; `application.job`: ApplicationScreener, ItemOutcome, JobItemCommand, JobItemCommands, JobItemRow, JobProgress, JobProgressBoard, JobProgressTracker, JobRepository, MatchCoverage, RescoreApplicationCommand, RestartRecovery, ScreenApplicationCommand, ScreeningJobRunner, TransactionalJobRepository; `infrastructure.persistence`: JpaJobRepository.
- **Shared-file parts:** F9, F10, F11, F14, EP:startScreening, EP:getJob, EP:startRescoring, EP:getRanking.
- **Pattern evidence:** L3 `ScreeningJobRunnerTest`, `ApplicationScreenerTest`.
- **Specification:** 0.12.9, 4.14, 4.15, 6.10, 6.11, 13.1, 13.3, 13.5, 13.8, 13.9, 13.10, 13.12, 13.15, 13.16, 13.18, 14.4, 14.7, 15.4, 15.5, 15.7, 15.10, 17.6.3.
- **Uses:** AL0-KERNEL, AR1-APILEAF, AR1-SANVAL, BE1-BUILDER, BE1-TRAILS, BE1-VALUES, MU1-DB, MU1-LIFECYCLE, AL2-PIPELINE, AR2-SCORING, MU2-APPVIEWS, MU2-FACADE, MU2-JSON, MU2-REPO.
- **Used by:** BE4-F17.

#### MU3-CORE - Facade posting methods F1-F3 + endpoints + posting DTOs

- **Owner:** Mustafa. **Deadline:** Fri 6 Nov 23:59. **Effort:** 253 EP. **Kind:** code. **Issue:** [#57](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/57).
- **Delivers:** Facade F1-F3 (create, update and list postings) with their endpoints and DTOs.
- **Builds (3 types):** `api`: CreatePostingCommandDto, PostingSummaryDto, UpdatePostingCommandDto.
- **Shared-file parts:** F1, F2, F3, EP:listPostings, EP:createPosting, EP:updatePosting.
- **Pattern evidence:** L3 `ScreeningServiceTest`.
- **Specification:** 4.9, 4.28, 13.5, 13.10, 13.18, 15.4, 15.5, 15.10.
- **Uses:** MU2-APPVIEWS, MU2-FACADE.

#### MU3-FEPAGES - Pages Upload, Ranking (job polling) and Candidate explanation

- **Owner:** Mustafa. **Deadline:** Fri 6 Nov 23:59. **Effort:** 750 EP. **Kind:** front-end. **Issue:** [#58](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/58).
- **Delivers:** Pages Upload (16.12.3), Ranking with job polling (16.12.4, `useJobPolling`) and Candidate explanation (16.12.6) with their components (`ReviewDrawer`, `JobProgressPanel`, `MarkdownPreviewDrawer`, `ContributionChart`, `ContributionTable`, `JsonPanel`, `EvidenceQuote`, `CvText`).
- **Files:** `frontend/src/pages/upload/**`, `ranking/**`, `explanation/**`, `src/app/useJobPolling.ts` and their components; `frontend/src/i18n/en.json` (each page package adds its strings).
- **Specification:** 0.12.13, 16.8, 16.12.3, 16.12.4, 16.12.6, 16.14, 16.18.
- **Uses:** MU1-FEPAGES.

#### MU3-MDC - MdcPipelineListener

- **Owner:** Mustafa. **Deadline:** Fri 6 Nov 23:59. **Effort:** 14 EP. **Kind:** code. **Issue:** [#59](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/59).
- **Delivers:** `MdcPipelineListener` (17.3.6).
- **Builds (1 type):** `infrastructure.config.logging`: MdcPipelineListener.
- **Specification:** 4.11, 4.14, 17.3.6.
- **Uses:** AL2-PIPELINE.

#### MU3-EVAL - ecsp-tools project: EvalRunner entry, backend launcher, REST client, manifest/labels, user-study subcommand (2.11, 18.11.8)

- **Owner:** Mustafa. **Deadline:** Fri 6 Nov 23:59. **Effort:** 200 EP. **Kind:** code. **Issue:** [#60](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/60).
- **Delivers:** `ecsp-tools` (2.11): `tools/pom.xml`, the `EvalRunner` entry point and subcommand dispatch, the backend launcher (profile `demo`, batch or sync transport), the REST client, manifest and label loading and the `user-study` subcommand (analysis of 18.11.8 only).
- **Files:** `tools/pom.xml`, `tools/src/**` (EvalRunner core, `user-study`).
- **Specification:** 2.11, 18.10.7, 18.11.8.
- **Uses:** AR0-SKEL.
- **Used by:** AL4-EVAL, BE4-LIVE.

#### MU3-E2E - E2E scenarios written ATDD-style against the test support (compile only until S4)

- **Owner:** Mustafa. **Deadline:** Fri 6 Nov 23:59. **Effort:** 105 EP. **Kind:** E2E tests. **Issue:** [#61](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/61).
- **E2E:** `AccessTokenGateTest` 1 written; `SecurityHeadersTest` 1 written; `LogLeakTest` 1 written.
- **Specification:** 18.4, 18.5.
- **Uses:** BE2-E2EBASE, BE2-FAKECLAUDE.

### 5.5 S4

#### AL4-SAMPLE-VO - PAT-20 Verified Oracle generic sample + demo

- **Owner:** Ali. **Deadline:** Tue 10 Nov 23:59. **Effort:** 270 EP. **Kind:** code. **Issue:** [#62](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/62).
- **Delivers:** Generic sample of PAT-20 Verified Oracle (4.26) under `docs/patterns/generic/`, compiled and run by the README command (prints `ALL OK`).
- **Builds (16 types):** `patterns.verifiedoracle` (all 16 types: Attempt, Coordinator, CorrectionNote, InvalidAnswerException, Oracle, OracleException, OracleUnavailableException, Parser, Question, RawAnswer, StructuralViolationException, TruncatedAnswerException, Verdict, VerifiedAnswer, Verifier, Violation).
- **Files:** `docs/patterns/generic/**`.
- **Specification:** 4.26.

#### AL4-E2E - E2E scenarios written and made green

- **Owner:** Ali. **Deadline:** Tue 10 Nov 23:59. **Effort:** 1100 EP. **Kind:** E2E tests. **Issue:** [#63](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/63).
- **E2E:** `UC02_ScreenApplicationTest` 16 made green; `LlmFailurePolicyTest` 4 made green; `InjectionCvTest` 2 written; `InjectionCvTest` 2 made green; `UC02_PiiGuardTest` 1 written; `UC02_PiiGuardTest` 1 made green; `SC02_NoPiiReachesLlmTest` 2 written; `SC02_NoPiiReachesLlmTest` 2 made green; `AnonymizationLeakTest` 1 written; `AnonymizationLeakTest` 1 made green; `AnonymizationToggleTest` 3 written; `AnonymizationToggleTest` 3 made green; `UC01_RobustnessTest` 1 written; `UC01_RobustnessTest` 1 made green; `UC01_NeedsReviewFlowTest` 6 written; `UC01_NeedsReviewFlowTest` 6 made green.
- **Specification:** 9.21, 11.14, 18.4, 18.5, 18.11.4.
- **Uses:** AL3-E2E, MU4-INTEG.

#### AL4-EVAL - EvalRunner leaks subcommand + live SC-2 sweep with sc2-report.md (18.11.2)

- **Owner:** Ali. **Deadline:** Tue 10 Nov 23:59. **Effort:** 200 EP. **Kind:** code. **Issue:** [#64](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/64).
- **Delivers:** `EvalRunner leaks` (the `PiiAssertions` algorithm over a recording proxy) and the live SC-2 sweep with `sc2-report.md` (18.11.2).
- **Files:** `tools/src/**` `leaks` subcommand.
- **Specification:** 0.12.4, 17.7.4, 18.11.2.
- **Uses:** MU3-EVAL, MU4-INTEG.

#### AR4-SAMPLE-SC - PAT-21 Sanitized Channel generic sample + demo

- **Owner:** Arda. **Deadline:** Tue 10 Nov 23:59. **Effort:** 331 EP. **Kind:** code. **Issue:** [#65](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/65).
- **Delivers:** Generic sample of PAT-21 Sanitized Channel (4.27) under `docs/patterns/generic/`, compiled and run by the README command (prints `ALL OK`).
- **Builds (21 types):** `patterns.sanitizedchannel` (all 21 types: BlockedException, BoundaryAssembler, BoundaryGuard, ChannelBuilder, ChannelInput, ChannelPayload, Clearance, ClearedValue, Detector, Finding, Gatekeeper, Inspection, KeyedDigest, Message, Receipt, SanitizedDocument, Sanitizer, SanitizerResult, Scope, Sink, SinkDecorator).
- **Files:** `docs/patterns/generic/**`.
- **Specification:** 4.27.

#### AR4-E2E - E2E scenarios written and made green

- **Owner:** Arda. **Deadline:** Tue 10 Nov 23:59. **Effort:** 795 EP. **Kind:** E2E tests. **Issue:** [#66](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/66).
- **E2E:** `UC01_SubmitAndAnonymizeApplicationTest` 10 written (E2E-11, E2E-13, E2E-14, E2E-17, E2E-18, E2E-19, E2E-97, E2E-103, E2E-104, E2E-107); `UC01_SubmitAndAnonymizeApplicationTest` 13 made green; `TextExtractionFidelityTest` 4 written; `TextExtractionFidelityTest` 4 made green; `SC03_OcrSkillRecallTest` 1 written; `SC03_OcrSkillRecallTest` 1 made green.
- **Specification:** 0.12.12, 8.17, 18.4, 18.5.
- **Uses:** AR3-E2E, MU4-INTEG.

#### AR4-SC5 - SC-5 extension drill on branch demo/sc5-new-strategy: MinimumExperienceFirstStrategy + one registry line (12.10.2, 18.11.5)

- **Owner:** Arda. **Deadline:** Tue 10 Nov 23:59. **Effort:** 126 EP. **Kind:** code. **Issue:** [#67](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/67).
- **Delivers:** SC-5 drill (12.10.2, 18.11.5) on the throw-away branch `demo/sc5-new-strategy`: `MinimumExperienceFirstStrategy` plus one registry line; diff stat, build result and click-through recorded. Never merged to `main`.
- **Builds (1 type):** `scoring`: MinimumExperienceFirstStrategy.
- **Specification:** 0.12.4, 6.13, 12.10, 18.11.5.
- **Uses:** AL0-KERNEL, BE1-VALUES, AR2-SCORING, AR3-SCORING.

#### AR4-NERCAL - NER calibration on the corpus (thresholds, per-detector recall artifact)

- **Owner:** Arda. **Deadline:** Tue 10 Nov 23:59. **Effort:** 150 EP. **Kind:** code. **Issue:** [#68](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/68).
- **Delivers:** NER thresholds calibrated on the corpus and the per-detector recall artifact (9.22.13). Start from the English CV check in `docs/qa-notes.md`: lower-case and ALL-CAPS names and lone first names or surnames of other people can stay in the text without a warning.
- **Specification:** 9.22.
- **Uses:** MU4-INTEG.

#### BE4-SAMPLE-AS - PAT-09 Audited Step generic sample + demo

- **Owner:** Berkay. **Deadline:** Tue 10 Nov 23:59. **Effort:** 343 EP. **Kind:** code. **Issue:** [#69](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/69).
- **Delivers:** Generic sample of PAT-09 Audited Step (4.25) under `docs/patterns/generic/`, compiled and run by the README command (prints `ALL OK`).
- **Builds (17 types):** `patterns.auditedstep` (all 17 types: AuditContext, AuditTrail, AuditedStep, Comparison, DurableStore, MissingEntryException, OfficialTrail, ReadableTrail, Sandbox, ScratchTrail, Snapshot, Snapshotable, Step, StepId, StepRecord, StepSequence, TrailEntries).
- **Files:** `docs/patterns/generic/**`.
- **Specification:** 4.25.

#### BE4-E2E - E2E scenarios written and made green

- **Owner:** Berkay. **Deadline:** Tue 10 Nov 23:59. **Effort:** 890 EP. **Kind:** E2E tests. **Issue:** [#70](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/70).
- **E2E:** `UC03_ConfigureScoringStrategyTest` 10 made green; `UC04_ExplainCandidateScoreTest` 10 made green; `ExplanationApiE2ETest` 4 made green; `MarkdownExportTest` 2 made green; `ClaudeRequestShapeTest` 1 made green; `ProviderFamilyTest` 3 made green; `LlmCircuitBreakerTest` 4 made green; `ApiKeyLeakTest` 1 made green; `UploadIntakeTest` 1 made green; `InputFormatMatrixTest` 2 written; `InputFormatMatrixTest` 2 made green; `UploadApiE2ETest` 1 written; `UploadApiE2ETest` 1 made green; `OcrDisabledTest` 1 written; `OcrDisabledTest` 1 made green; `OcrGuardTest` 1 written; `OcrGuardTest` 1 made green; `AnonymizationDegradedModeTest` 1 written; `AnonymizationDegradedModeTest` 1 made green; `ScoringStrategyMatrixTest` 1 written; `ScoringStrategyMatrixTest` 1 made green.
- **Specification:** 8.17, 10.14, 12.9, 18.4, 18.5.
- **Uses:** BE3-E2E, MU4-INTEG.

#### BE4-F17 - Ranking Markdown export F17 + endpoint

- **Owner:** Berkay. **Deadline:** Tue 10 Nov 23:59. **Effort:** 50 EP. **Kind:** code. **Issue:** [#71](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/71).
- **Delivers:** Facade F17 (ranking export) and the `exportRankingMarkdown` endpoint; it needs `RankingAssembler` (MU3-JOBS) and `MarkdownExporter` (BE3-UC04), both of S3.
- **Shared-file parts:** F17, EP:exportRankingMarkdown.
- **Specification:** 13.5, 13.13, 14.10, 15.5, 15.8, 15.10.
- **Uses:** BE3-UC04, MU3-JOBS.

#### BE4-LIVE - LiveLlmSmokeTest (L7) + EvalRunner metrics subcommand: SC-3, SC-6 spread, SC-7, NFR-02/06/08 live checks (18.11)

- **Owner:** Berkay. **Deadline:** Tue 10 Nov 23:59. **Effort:** 300 EP. **Kind:** code. **Issue:** [#72](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/72).
- **Delivers:** `LiveLlmSmokeTest` (L7, 17.7.4) and the `EvalRunner metrics` subcommand: SC-3, the SC-6 spread, SC-7 with `Metrics.pairwise`/`Metrics.wilson`, the live NFR-02, NFR-06 and NFR-08 checks (18.11).
- **Files:** `tools/src/**` `metrics` subcommand and `Metrics`.
- **Specification:** 0.12.4, 11.13, 17.7.4, 17.9, 18.11.3, 18.11.6, 18.11.7, 18.11.10.
- **Uses:** MU3-EVAL, MU4-INTEG.

#### MU4-E2E - E2E scenarios written and made green

- **Owner:** Mustafa. **Deadline:** Tue 10 Nov 23:59. **Effort:** 945 EP. **Kind:** E2E tests. **Issue:** [#73](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/73).
- **E2E:** `AccessTokenGateTest` 1 made green; `SecurityHeadersTest` 1 made green; `LogLeakTest` 1 made green; `ConfigurationFailFastTest` 6 written; `ConfigurationFailFastTest` 6 made green; `AccessibilityAndVisualTest` 2 written; `AccessibilityAndVisualTest` 2 made green; `SupportedBrowsersSmokeTest` 1 written; `SupportedBrowsersSmokeTest` 1 made green; `ClientServerBoundaryTest` 1 written; `ClientServerBoundaryTest` 1 made green; `ApiErrorModelE2ETest` 1 written; `ApiErrorModelE2ETest` 1 made green; `OpenApiContractTest` 1 written; `OpenApiContractTest` 1 made green; `PersistenceRoundTripTest` 2 written; `PersistenceRoundTripTest` 2 made green; `ConcurrentReviewTest` 1 written; `ConcurrentReviewTest` 1 made green; `PurgePostingScriptTest` 1 written; `PurgePostingScriptTest` 1 made green; `JobApiE2ETest` 1 written; `JobApiE2ETest` 1 made green; `RestartRecoveryTest` 1 written; `RestartRecoveryTest` 1 made green.
- **Specification:** 14.12, 15.12, 17.3.8, 18.4, 18.5, 18.11.10, 18.12.
- **Uses:** MU3-E2E, MU4-INTEG.

#### MU4-INTEG - Integration morning: EcspAssembly (skeleton, block 1, blocks 7-9, merge of all blocks), final EcspConfiguration beans, first full C2 run, failure triage

- **Owner:** Mustafa. **Deadline:** Sat 7 Nov 12:00. **Effort:** 150 EP. **Kind:** code. **Issue:** [#74](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/74).
- **Delivers:** Integration morning, Saturday 7 Nov, merged by 12:00: `EcspAssembly` (3.5.2) with its skeleton (constants, records `Ports` and `Overrides`, fields, constructor head, `start()`, `close()`, accessors), block 1 and blocks 7-9, merged together with blocks 2-6 from their owners; the final `EcspConfiguration` beans (3.5.4) including `ecspClock` and the `EcspAssembly` bean, the first full C2 run with every E2E class, and the triage of each failure to the owner of the failing part.
- **Builds (2 types):** `infrastructure.config`: EcspAssembly, MonotonicClock.
- **Shared-file parts:** ASM:skeleton, ASM:1, ASM:7, ASM:8, ASM:9, CFG:final.
- **Specification:** 3.5, 3.8.
- **Uses:** AL3-CORPUS, AL3-E2E, AL3-EVIDENCE, AL3-FILTERS, AL3-PARSING, AL3-STAGES, AR3-E2E, AR3-PATTESTS, AR3-SCORING, AR3-UC01, BE3-E2E, BE3-GWASM, BE3-UC04, MU3-CORE, MU3-E2E, MU3-EVAL, MU3-FEPAGES, MU3-JOBS, MU3-MDC.
- **Used by:** AL4-E2E, AL4-EVAL, AR4-E2E, AR4-NERCAL, BE4-E2E, BE4-LIVE.

#### MU4-FEWIRE - Front-end final wiring: C12 contract regeneration from the controllers, drift fixes, UI polish

- **Owner:** Mustafa. **Deadline:** Tue 10 Nov 23:59. **Effort:** 300 EP. **Kind:** front-end. **Issue:** [#75](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/75).
- **Delivers:** `frontend/openapi/openapi.json` regenerated from the controllers with C12 (16.4.1), client regenerated, drift fixed in the pages, visual polish against 18.12.3 (pixel perfection).
- **Files:** `frontend/orval.config.ts`, `frontend/openapi/openapi.json`.
- **Specification:** 15.9, 16.4.1, 16.18.
- **Uses:** MU4-INTEG.

#### MU4-OPS - SC-9 coverage gate switched on, purge SQL (docs/ops/purge-posting.sql), README run section (17.6), final double C2 run and closure checklist (17.8.2)

- **Owner:** Mustafa. **Deadline:** Tue 10 Nov 23:59. **Effort:** 250 EP. **Kind:** code. **Issue:** [#76](https://github.com/arda-tuz/explainable-cv-screening-pipeline/issues/76).
- **Delivers:** SC-9 gate switched on (bootstrap flags removed, 18.9), `docs/ops/purge-posting.sql` (17.10.4), README run section with the start of the packaged JAR in profile `demo` and its readiness check (17.6.1), the final double C2 run on `main` (SC-1), one C2 run per machine type by its owner (NFR-03: Ubuntu, macOS, Windows) and the closure checklist (17.8.2).
- **Files:** `backend/ecsp-coverage/pom.xml`; `docs/ops/purge-posting.sql`; `README.md`.
- **Specification:** 0.12.4, 2.5.5, 14.11, 17.6.1, 17.6.2, 17.8.2, 17.10, 17.11, 18.9, 18.11.1, 18.11.9.
- **Uses:** MU4-INTEG.

## Part 6. Shared files ("growing types")

Rule GR-5 applies. The creating WP writes the type with its final package, kind, modifiers and Javadoc role line; every later WP adds only its own members. Regions are kept in the order of the specification's normative code so that merges are textual only.

### 6.1 `ScreeningService` (13.5)

| Facade method | Signature | Endpoint (15.5.0) | WP | Sprint |
|---|---|---|---|---|
| skeleton | `Collaborators`, fields, constructor, shared private helpers | - | MU2-FACADE | S2 |
| F1 | `PostingView createPosting(CreatePostingCommand)` | `POST /api/postings` (`createPosting`) | MU3-CORE (Mustafa) | S3 |
| F2 | `PostingView updatePosting(PostingId, UpdatePostingCommand)` | `PUT /api/postings/{postingId}` (`updatePosting`) | MU3-CORE (Mustafa) | S3 |
| F3 | `List<PostingSummary> listPostings()` | `GET /api/postings` (`listPostings`) | MU3-CORE (Mustafa) | S3 |
| F4 | `PostingView getPosting(PostingId)` | `GET /api/postings/{postingId}` (`getPosting`) | MU2-FACADE (Mustafa) | S2 |
| F5 | `ImportResult importApplications(PostingId, List<UploadedFile>)` | `POST /api/postings/{postingId}/applications` (`importApplications`) | AR3-UC01 (Arda) | S3 |
| F6 | `List<ApplicationSummary> listApplications(PostingId, Set<ApplicationStatus>)` | `GET /api/postings/{postingId}/applications` (`listApplications`) | MU2-FACADE (Mustafa) | S2 |
| F7 | `ApplicationView getApplication(ApplicationId)` | `GET /api/applications/{applicationId}` (`getApplication`) | AR3-UC01 (Arda) | S3 |
| F8 | `ApplicationView reviewApplication(ApplicationId, ReviewDecision)` | `POST /api/applications/{applicationId}/review` (`reviewApplication`) | AR3-UC01 (Arda) | S3 |
| F9 | `JobView startScreening(PostingId, ScreeningRequest)` | `POST /api/postings/{postingId}/screenings` (`startScreening`) | MU3-JOBS (Mustafa) | S3 |
| F10 | `JobView getJob(JobId)` | `GET /api/jobs/{jobId}` (`getJob`) | MU3-JOBS (Mustafa) | S3 |
| F11 | `RankingView ranking(PostingId)` | `GET /api/postings/{postingId}/ranking` (`getRanking`) | MU3-JOBS (Mustafa) | S3 |
| F12 | `List<StrategyDescriptor> strategies()` | `GET /api/strategies` (`listStrategies`) | AR3-SCORING (Arda) | S3 |
| F13 | `PostingView setStrategy(PostingId, StrategyConfig)` | `PUT /api/postings/{postingId}/strategy` (`setStrategy`) | AR3-SCORING (Arda) | S3 |
| F14 | `JobView startRescoring(PostingId)` | `POST /api/postings/{postingId}/rescorings` (`startRescoring`) | MU3-JOBS (Mustafa) | S3 |
| F15 | `ExplanationReport explain(ApplicationId)` | `GET /api/applications/{applicationId}/explanation` (`getExplanation`) | BE3-UC04 (Berkay) | S3 |
| F16 | `WhatIfComparison whatIf(ApplicationId, WhatIfRequest)` | `POST /api/applications/{applicationId}/what-if` (`runWhatIf`) | BE3-UC04 (Berkay) | S3 |
| F17 | `String exportRankingMarkdown(PostingId)` | `GET /api/postings/{postingId}/export` (`exportRankingMarkdown`) | BE4-F17 (Berkay) | S4 |
| F18 | `String exportExplanationMarkdown(ApplicationId)` | `GET /api/applications/{applicationId}/explanation/export` (`exportExplanationMarkdown`) | BE3-UC04 (Berkay) | S3 |
| F19 | `SystemInfoView systemInfo()` | `GET /api/system/info` (`getSystemInfo`) | AR3-UC01 (Arda) | S3 |

The owner of an F-method also writes its endpoint, the DTOs of 15.4 it needs and the `Collaborators` component it uses, in the same pull request. F17 waits for S4 because it needs `RankingAssembler` (MU3-JOBS) and `MarkdownExporter` (BE3-UC04), both finished in S3.

### 6.2 Controllers (15.10)

| Controller | Created by | Endpoints added by others |
|---|---|---|
| `PostingController` | MU2-FACADE (`getPosting`) | `listPostings` (MU3-CORE), `createPosting` (MU3-CORE), `updatePosting` (MU3-CORE), `setStrategy` (AR3-SCORING), `getRanking` (MU3-JOBS), `exportRankingMarkdown` (BE4-F17), `MARKDOWN` and `markdown(..)` of 15.10.1 (BE3-UC04, change request #171) |
| `ApplicationController` | MU2-FACADE (`listApplications`) | `importApplications` (AR3-UC01), `getApplication` (AR3-UC01), `reviewApplication` (AR3-UC01) |
| `JobController` | MU3-JOBS (`startScreening`, `getJob`, `startRescoring`) | - |
| `StrategyController` | AR3-SCORING (`listStrategies`) | - |
| `ExplanationController` | BE3-UC04 (`getExplanation`, `runWhatIf`, `exportExplanationMarkdown`) | - |
| `SystemInfoController` | AR3-UC01 (`getSystemInfo`) | - |

### 6.3 `EcspAssembly` (3.5.2) and `EcspConfiguration` (3.5.4)

`EcspAssembly` compiles only when the types of its `Ports` record and fields exist, and some of them come in S3 (MU3-JOBS). So the class is merged once, on the integration morning, in the MU4-INTEG pull request (change request #89; GR-3 allows that morning). Each block is still written and tested by the WP named below and handed to MU4-INTEG before the morning.

| Part | Content | WP | Sprint |
|---|---|---|---|
| ASM:skeleton | constants, records `Ports` and `Overrides`, fields, constructor head, `start()`, `close()`, accessors | MU4-INTEG (Mustafa) | S4 |
| ASM:1 | block 1: kernel services (clock, sleeper, random, fingerprinter) | MU4-INTEG (Mustafa) | S4 |
| ASM:2 | block 2: text extraction (OCR adapter, proxy, page chain, extractors, OCR gate) | AR3-UC01 (Arda) | S3, merged S4 |
| ASM:3 | block 3: anonymization (rule trees, NER models, detector ensemble, anonymizer, gate) | AR2-GATE (Arda) | S2, merged S4 |
| ASM:4 | block 4: LLM provider family (HTTP client, provider factory switch, model catalog, prices) | BE2-ILLM (Berkay) | S2, merged S4 |
| ASM:helpers | `stageModels`, `selection`, `promptVersions`, `priceTable` | BE2-ILLM (Berkay) | S2, merged S4 |
| ASM:5 | block 5: prompt-version check (needs `LlmRequestFactory.promptIdOf`, S2) | BE3-GWASM (Berkay) | S3, merged S4 |
| ASM:6 | block 6: gateway chain (guard, cache, budget, schema, breaker, retry, request log) | BE3-GWASM (Berkay) | S3, merged S4 |
| ASM:7 | block 7: Verified Oracle, request factory, strategy registry binding | MU4-INTEG (Mustafa) | S4 |
| ASM:8 | block 8: the six-filter pipeline | MU4-INTEG (Mustafa) | S4 |
| ASM:9 | block 9: application layer (importer, screener, job runner, recovery, sandbox, explanation, system facts, Facade); the three lines that build `WhatIfSandbox`, `ExplanationAssembler` and `MarkdownExporter` and their three `Collaborators` arguments are written by BE3-UC04 (change request #171) | MU4-INTEG (Mustafa) | S4 |
| CFG:core | `EcspConfiguration`: properties, guard, job ids | AR1-SHELL (Arda) | S1 |
| CFG:json | `EcspConfiguration`: `MementoStateJson` and `DomainJson` beans | MU2-PERSIST (Mustafa) | S2 |
| CFG:ports | `EcspConfiguration`: the JPA adapters as `EcspAssembly.Ports` | MU2-PERSIST (Mustafa) | S2, merged S4 |
| CFG:final | `EcspConfiguration`: `ecspClock`, the `EcspAssembly` bean, `ScreeningService`, `OcrEngine`, `NerModels` beans (this one replaces the temporary bean AR2-NER added for the health indicator) and `start()` call | MU4-INTEG (Mustafa) | S4 |

### 6.4 Other shared files

| File | Created by | Extended by |
|---|---|---|
| `ArchitectureRulesTest` | BE1-ARCH (harness and global rules) | every WP with ArchUnit rules in part 7.4, one field per rule |
| `NegativeCompileTest` and `compile-fail/` | BE1-ARCH (harness, NC-00) | the WPs of part 7.3, one fixture directory and one table row per case |
| `ApiExceptionHandler`, `ErrorTexts`, `ErrorCodes` | MU2-FACADE, MU2-APPVIEWS (with the texts of every code already on `main`, change request #101) | every WP that introduces an error code after `ErrorTexts` exists on `main` adds its mapping and text (DoD-7) |
| `PostingController`, `ApplicationController` | MU2-FACADE | see 6.2 |
| `frontend/src/i18n/en.json` | MU1-FE | MU1-FEPAGES, MU3-FEPAGES (strings of their pages) |
| `frontend/openapi/openapi.json` | MU1-CONTRACT (contract-first) | MU4-FEWIRE (regenerated), then every endpoint change (1.2, REST kind) |
| `README.md` | AR0-SKEL (quick start) | AR1-PLATFORM (dev container), MU4-OPS (run section), the three generic-sample WPs (one command each) |
| `PiiFingerprints` | AR1-SANVAL | AR2-ENSEMBLE (`issue(..)`) |

## Part 7. Tests and pattern evidence

### 7.1 Pattern ownership

| Pattern | Name | Owner | Work packages |
|---|---|---|---|
| PAT-01 | Template Method | Ali | AL2-PIPELINE, AL2-ORACLE |
| PAT-02 | Builder | Berkay | BE1-BUILDER |
| PAT-03 | Strategy | Arda (scoring strategies and the detector set) | AR2-SCORING, AR3-PATTESTS, AR2-ENSEMBLE |
| PAT-04 | Memento | Berkay | BE1-BUILDER, BE1-TRAILS |
| PAT-05 | Facade | Mustafa | MU2-FACADE, MU3-CORE |
| PAT-06 | Singleton | Arda | AR3-SCORING |
| PAT-07 | Adapter | Arda (text, OCR, NER); Berkay (Claude transports); Mustafa (JPA, JSON, MDC) | AR3-UC01, AR2-NER, BE2-ILLM, MU2-PERSIST, MU2-JSON, MU3-MDC |
| PAT-08 | Decorator | Berkay | BE2-GATEWAY, BE3-GWASM |
| PAT-09 | Audited Step (team-defined) | Berkay (trails, sandboxed variant, generic sample); Ali (template and step sequence) | BE1-TRAILS, BE3-UC04, BE4-SAMPLE-AS, AL2-PIPELINE |
| PAT-10 | Observer | Ali (publisher and listener contract); Mustafa (job progress, MDC listener) | AL2-PIPELINE, MU3-JOBS, MU3-MDC |
| PAT-11 | Command | Mustafa | MU3-JOBS |
| PAT-12 | State | Mustafa | MU1-LIFECYCLE |
| PAT-13 | Factory Method | Ali | AL2-ORACLE, AL3-STAGES |
| PAT-14 | Abstract Factory | Berkay | BE2-ILLM |
| PAT-15 | Composite | Ali | AL1-RULES |
| PAT-16 | Chain of Responsibility | Arda | AR3-UC01 |
| PAT-17 | Proxy | Arda | AR3-UC01 |
| PAT-18 | Specification | Ali (core); Berkay (posting rules) | AL0-KERNEL, BE1-VALUES |
| PAT-19 | Circuit Breaker | Berkay | BE3-GWASM |
| PAT-20 | Verified Oracle (team-defined) | Ali | AL2-ORACLE, AL3-STAGES, AL3-EVIDENCE, AL4-SAMPLE-VO |
| PAT-21 | Sanitized Channel (team-defined) | Arda | AR1-SANVAL, AR1-PORTS, AR2-GATE, AR2-REQF, AR4-SAMPLE-SC |
| H-1 | Template Method + Memento | Ali | AL2-PIPELINE |
| H-2 | Builder + Memento | Berkay | BE1-BUILDER |
| H-3 | Decorator + Adapter (+ Abstract Factory) | Berkay | BE3-GWASM, BE2-ILLM |
| H-4 | Strategy + Singleton | Arda | AR3-SCORING |
| H-5 | Facade over Pipes and Filters | Mustafa | MU3-CORE |
| H-6 | Observable Audited Step | Ali | AL2-PIPELINE |
| H-7 | Self-describing Strategy | Arda (strategies); Berkay (posting rules) | AR3-PATTESTS, BE1-VALUES |
| Client-server | architectural (AD-1) | Mustafa | MU1-FE, MU2-FACADE |
| Layered architecture | architectural (AD-2) | Berkay (global rules); Mustafa (facade evidence) | BE1-ARCH, MU3-CORE |
| Ports and adapters | architectural | Berkay (global rules); Arda (adapter rules A4, A5, A51) | BE1-ARCH, AR3-UC01, AR2-NER |
| Pipes and filters | architectural | Ali | AL2-PIPELINE |
| Repository | architectural | Mustafa | MU2-REPO, MU2-PERSIST |
| Unit of Work | architectural | Mustafa | MU2-PERSIST, MU3-JOBS |
| Composition Root | architectural | Arda (skeleton and early blocks); Mustafa (final blocks) | AR1-SHELL, MU4-INTEG |
| Value Object | architectural | Berkay (evidence; every owner writes records) | BE1-BUILDER |

The three team-defined patterns have three different owners: Audited Step (Berkay), Verified Oracle (Ali), Sanitized Channel (Arda). Each also builds the generic sample of its pattern.

### 7.2 L3 pattern-demonstration classes (18.7)

| Class | Owner | WP | Sprint |
|---|---|---|---|
| `RuleGroupTest` | Ali | AL1-RULES | S1 |
| `PostingRulesTest` | Berkay | BE1-VALUES | S1 |
| `CandidateProfileBuilderTest` | Berkay | BE1-BUILDER | S1 |
| `ProfileMementoTest` | Berkay | BE1-BUILDER | S1 |
| `ScreeningHistoryTest` | Berkay | BE1-TRAILS | S1 |
| `ApplicationLifecycleTest` | Mustafa | MU1-LIFECYCLE | S1 |
| `AbstractPipelineFilterTest` | Ali | AL2-PIPELINE | S2 |
| `ScreeningPipelineTest` | Ali | AL2-PIPELINE | S2 |
| `PipelineEventPublisherTest` | Ali | AL2-PIPELINE | S2 |
| `AbstractLlmStageFilterTest` | Ali | AL2-ORACLE | S2 |
| `VerifiedOracleTest` | Ali | AL2-ORACLE | S2 |
| `PiiDetectorEnsembleTest` | Arda | AR2-ENSEMBLE | S2 |
| `PrivacyGateTest` | Arda | AR2-GATE | S2 |
| `ProviderFactoriesTest` | Berkay | BE2-ILLM | S2 |
| `PageReaderChainTest` | Arda | AR3-UC01 | S3 |
| `GuardedOcrEngineTest` | Arda | AR3-UC01 | S3 |
| `ScoringStrategiesTest` | Arda | AR3-PATTESTS | S3 |
| `StrategyRegistryTest` | Arda | AR3-SCORING | S3 |
| `LlmGatewayAssemblerTest` | Berkay | BE3-GWASM | S3 |
| `CircuitBreakerLlmClientTest` | Berkay | BE3-GWASM | S3 |
| `ScreeningJobRunnerTest` | Mustafa | MU3-JOBS | S3 |
| `ApplicationScreenerTest` | Mustafa | MU3-JOBS | S3 |
| `ScreeningServiceTest` | Mustafa | MU3-CORE | S3 |

### 7.3 Negative compile cases (2.7.4, 18.7.4)

| Case | Owner | WP | Sprint |
|---|---|---|---|
| NC-00 | Berkay | BE1-ARCH | S1 |
| NC-01 | Ali | AL2-PIPELINE | S2 |
| NC-02 | Arda | AR3-PATTESTS | S3 |
| NC-03 | Arda | AR3-PATTESTS | S3 |
| NC-04 | Mustafa | MU2-REPO | S2 |
| NC-05 | Berkay | BE2-GATEWAY | S2 |
| NC-06 | Arda | AR3-PATTESTS | S3 |
| NC-07 | Berkay | BE1-BUILDER | S1 |
| NC-08 | Ali | AL2-ORACLE | S2 |

### 7.4 ArchUnit rules (3.6.1)

A41 and A44 are retired (3.6.1). Every other rule is enabled by the WP below, in the same pull request as the code it protects or, when the harness did not exist yet, one sprint later.

| Rules | Owner | WP | Sprint |
|---|---|---|---|
| A19, A20, A21 | Berkay | BE1-BUILDER | S1 |
| A1, A2, A3, A10, A39, A40, A42, A43 | Berkay | BE1-ARCH | S1 |
| A12, A14, A15, A17, A18, A37, A45 | Ali | AL2-PIPELINE | S2 |
| A16, A30, A31 | Ali | AL2-ORACLE | S2 |
| A32, A33, A34, A35, A36, A46 | Arda | AR2-GATE | S2 |
| A51 | Arda | AR2-NER | S2 |
| A26, A27, A28 | Berkay | BE2-GATEWAY | S2 |
| A6, A29, A50 | Berkay | BE2-ILLM | S2 |
| A8 | Mustafa | MU2-JSON | S2 |
| A7, A11 | Mustafa | MU2-PERSIST | S2 |
| A9, A13, A47, A48, A49 | Mustafa | MU2-FACADE | S2 |
| A4, A5 | Arda | AR3-UC01 | S3 |
| A22, A23 | Arda | AR3-PATTESTS | S3 |
| A24, A25 | Arda | AR3-SCORING | S3 |
| A38 | Berkay | BE3-UC04 | S3 |

A1 starts with `Application` and `Infrastructure` as optional layers (change request #95, 3.6.2 scaffold check 4). Berkay switches both back to `layer` in his first pull request after `main` holds classes in both layers.

### 7.5 End-to-end classes (18.4, 18.5, 18.1.3)

| Class | Owner | Scenarios | E2E ids | Written | Green |
|---|---|---|---|---|---|
| `AnonymizationLeakTest` | Ali | 1 | E2E-109 | S4 | S4 |
| `AnonymizationToggleTest` | Ali | 3 | E2E-60, E2E-82, E2E-83 | S4 | S4 |
| `InjectionCvTest` | Ali | 2 | E2E-51, E2E-52 | S4 | S4 |
| `LlmFailurePolicyTest` | Ali | 4 | E2E-31, E2E-32, E2E-33, E2E-34 | S3 | S4 |
| `SC02_NoPiiReachesLlmTest` | Ali | 2 | E2E-03, E2E-84 | S4 | S4 |
| `UC01_NeedsReviewFlowTest` | Ali | 6 | E2E-15, E2E-16, E2E-20, E2E-74, E2E-91, E2E-92 | S4 | S4 |
| `UC01_RobustnessTest` | Ali | 1 | E2E-76 | S4 | S4 |
| `UC02_PiiGuardTest` | Ali | 1 | E2E-75 | S4 | S4 |
| `UC02_ScreenApplicationTest` | Ali | 16 | E2E-05, E2E-06, E2E-07, E2E-12, E2E-21, E2E-22, E2E-23, E2E-24, E2E-25, E2E-26, E2E-27, E2E-28, E2E-29, E2E-30, E2E-95, E2E-96 | S3 | S4 |
| `SC03_OcrSkillRecallTest` | Arda | 1 | E2E-73 | S4 | S4 |
| `TextExtractionFidelityTest` | Arda | 4 | E2E-53, E2E-54, E2E-55, E2E-102 | S4 | S4 |
| `UC01_SubmitAndAnonymizeApplicationTest` | Arda | 13 | E2E-01, E2E-02, E2E-04, E2E-11, E2E-13, E2E-14, E2E-17, E2E-18, E2E-19, E2E-97, E2E-103, E2E-104, E2E-107 | S3 (3), S4 (10) | S4 |
| `AnonymizationDegradedModeTest` | Berkay | 1 | E2E-110 | S4 | S4 |
| `ApiKeyLeakTest` | Berkay | 1 | E2E-108 | S3 | S4 |
| `ClaudeRequestShapeTest` | Berkay | 1 | E2E-111 | S3 | S4 |
| `ExplanationApiE2ETest` | Berkay | 4 | E2E-48, E2E-80, E2E-98, E2E-99 | S3 | S4 |
| `InputFormatMatrixTest` | Berkay | 2 | E2E-105, E2E-106 | S4 | S4 |
| `LlmCircuitBreakerTest` | Berkay | 4 | E2E-63, E2E-64, E2E-65, E2E-66 | S3 | S4 |
| `MarkdownExportTest` | Berkay | 2 | E2E-88, E2E-89 | S3 | S4 |
| `OcrDisabledTest` | Berkay | 1 | E2E-61 | S4 | S4 |
| `OcrGuardTest` | Berkay | 1 | E2E-62 | S4 | S4 |
| `ProviderFamilyTest` | Berkay | 3 | E2E-58, E2E-59, E2E-113 | S3 | S4 |
| `ScoringStrategyMatrixTest` | Berkay | 1 | E2E-50 | S4 | S4 |
| `UC03_ConfigureScoringStrategyTest` | Berkay | 10 | E2E-08, E2E-35, E2E-36, E2E-37, E2E-38, E2E-39, E2E-40, E2E-41, E2E-72, E2E-93 | S3 | S4 |
| `UC04_ExplainCandidateScoreTest` | Berkay | 10 | E2E-09, E2E-10, E2E-42, E2E-43, E2E-44, E2E-45, E2E-46, E2E-47, E2E-49, E2E-112 | S3 | S4 |
| `UploadApiE2ETest` | Berkay | 1 | E2E-78 | S4 | S4 |
| `UploadIntakeTest` | Berkay | 1 | E2E-57 | S3 | S4 |
| `AccessTokenGateTest` | Mustafa | 1 | E2E-69 | S3 | S4 |
| `AccessibilityAndVisualTest` | Mustafa | 2 | E2E-71, E2E-100 | S4 | S4 |
| `ApiErrorModelE2ETest` | Mustafa | 1 | E2E-77 | S4 | S4 |
| `ClientServerBoundaryTest` | Mustafa | 1 | E2E-101 | S4 | S4 |
| `ConcurrentReviewTest` | Mustafa | 1 | E2E-87 | S4 | S4 |
| `ConfigurationFailFastTest` | Mustafa | 6 | - | S4 | S4 |
| `JobApiE2ETest` | Mustafa | 1 | E2E-79 | S4 | S4 |
| `LogLeakTest` | Mustafa | 1 | E2E-68 | S3 | S4 |
| `OpenApiContractTest` | Mustafa | 1 | - | S4 | S4 |
| `PersistenceRoundTripTest` | Mustafa | 2 | E2E-85, E2E-86 | S4 | S4 |
| `PurgePostingScriptTest` | Mustafa | 1 | E2E-90 | S4 | S4 |
| `RestartRecoveryTest` | Mustafa | 1 | E2E-67 | S4 | S4 |
| `SecurityHeadersTest` | Mustafa | 1 | E2E-70 | S3 | S4 |
| `SupportedBrowsersSmokeTest` | Mustafa | 1 | E2E-94 | S4 | S4 |

Also owned: `LiveLlmSmokeTest` (L7, Berkay, BE4-LIVE); `ArchitectureRulesTest` and `NegativeCompileTest` (parts 7.3, 7.4). E2E-56 and E2E-81 are retired in the specification. `ConfigurationFailFastTest` and `OpenApiContractTest` have no E2E id; their case counts are estimates.

## Part 8. Files and directories

Java types are listed per WP in part 5. Every other file of the repository tree of 2.2.1:

| File or directory | WP | Specification |
|---|---|---|
| `backend/pom.xml`, the five module POMs, `backend/mvnw`, `mvnw.cmd`, `backend/.mvn/**` | AR0-SKEL | 2.3-2.5, 2.8 |
| `backend/ecsp-coverage/pom.xml` | AR0-SKEL, MU4-OPS | 2.5.5, 18.9 |
| `backend/ecsp-domain/src/main/resources/anonymization/**` (dictionaries) | AL1-RULES | 9.14 |
| `backend/ecsp-domain/src/test/compile-fail/NC-nn/` | BE1-ARCH, AL2-PIPELINE, AL2-ORACLE, AR3-PATTESTS, MU2-REPO, BE2-GATEWAY, BE1-BUILDER | 2.7.4 |
| `backend/*/src/test/java/**` L3 classes | see 7.2 | 18.7 |
| `backend/ecsp-infrastructure/src/main/resources/db/migration/V1__init.sql` | MU1-DB | 14.3.2 |
| `backend/ecsp-infrastructure/src/main/resources/prompts/*.prompt.md`, `prompts/prompts.lock` | AL2-PROMPTS | 11.3, 11.8-11.11 |
| `backend/ecsp-infrastructure/src/main/resources/schemas/*.schema.json` | AL2-PROMPTS | 10.7, 11.8-11.11 |
| `backend/ecsp-infrastructure/src/main/resources/fake-llm/**` (incl. `skills.tsv`) | BE2-ILLM | 10.9 |
| `backend/ecsp-infrastructure/src/main/resources/ner/models.lock` | AR2-NER | 9.22.4, 17.5 |
| `backend/ecsp-app/src/main/resources/application*.yml`, `logback-spring.xml` | AR1-SHELL | 17.1, 17.3 |
| `backend/ecsp-app/src/test/java/**/ArchitectureRulesTest.java` | BE1-ARCH, rule owners (7.4) | 3.6 |
| `backend/ecsp-app/src/test/java/**/e2e/E2ETestBase.java`, `e2e/support/**` | BE2-E2EBASE, BE2-FAKECLAUDE | 18.2, 18.3 |
| `backend/ecsp-app/src/test/java/**/e2e/ui/**`, `e2e/api/**`, `e2e/live/**`, `api/**` test classes | E2E owners (7.5) | 18.4, 18.5 |
| `backend/ecsp-app/src/test/resources/application-test.yml`, `e2e/test.apikey` | BE2-E2EBASE | 17.1.7, 17.1.11 |
| `backend/ecsp-app/src/test/resources/` WireMock files and `e2e/scenario-answers/` | BE2-FAKECLAUDE | 18.3 |
| `frontend/package.json`, `package-lock.json`, `.node-version`, `.npmrc`, `index.html`, `vite.config.ts`, `tsconfig.json`, `biome.json`, `postcss.config.cjs` | MU1-FE | 16.1, 16.2 |
| `frontend/orval.config.ts`, `frontend/openapi/openapi.json` | MU1-CONTRACT, MU4-FEWIRE | 16.4 |
| `frontend/src/main.tsx`, `src/app/**` (except `useJobPolling.ts`), `src/api/http.ts`, `src/api/upload.ts`, `src/theme/**`, `src/i18n/index.ts`, shared `src/components/**`, `src/pages/login/**` | MU1-FE | 16.3-16.15 |
| `frontend/src/pages/postings/**`, `src/pages/settings/**` and their components | MU1-FEPAGES | 16.12.2, 16.12.5 |
| `frontend/src/pages/upload/**`, `ranking/**`, `explanation/**`, `src/app/useJobPolling.ts` and their components | MU3-FEPAGES | 16.12.3, 16.12.4, 16.12.6 |
| `frontend/src/i18n/en.json` (each page package adds its strings) | MU1-FE, MU1-FEPAGES, MU3-FEPAGES | 16.15 |
| `data/postings/P01..P05.json` | BE1-VALUES | 18.10.2 |
| `data/samples/` content of CV01-CV10, adversarial set; `data/labels/` G1 | AL2-CORPUS | 18.10.1, 18.10.4 |
| `data/samples/` content of CV11-CV20; `data/labels/` G2 | MU2-CORPUS | 18.10.1, 18.10.4 |
| `data/samples/*.pdf|docx|odt` (generated), `manifest.json`, `gate/`, `negative/`, `adversarial/`, optional `realworld/` | AL3-CORPUS | 18.10 |
| `docs/ops/purge-posting.sql` | MU4-OPS | 17.10.4 |
| `docs/patterns/generic/**` | AR4-SAMPLE-SC, AL4-SAMPLE-VO, BE4-SAMPLE-AS | 4.25-4.27 |
| `tools/pom.xml`, `tools/src/**` (EvalRunner core, `user-study`) | MU3-EVAL | 2.11 |
| `tools/src/**` `leaks` subcommand | AL4-EVAL | 18.11.2 |
| `tools/src/**` `metrics` subcommand and `Metrics` | BE4-LIVE | 18.11.3, 18.11.7 |
| `tools/cv-corpus/**` | AL3-CORPUS | 18.10.7 |
| `tools/dictionaries/BuildDictionaries.java`, `queries/*.sparql`, `supplement/*.txt` | AL1-RULES | 9.14.2 |
| `scripts/dev` | AR0-SKEL | 2.9.3 |
| `scripts/git-hooks/pre-commit`, `scripts/check-prompt-lock.sh` | AR0-SKEL | 17.7.2, 11.3.4 |
| `scripts/fetch-models`, `models/` (git-ignored) | AR2-NER | 17.5 |
| `.devcontainer/devcontainer.json`, `compose.yaml`, `Dockerfile`, `Dockerfile.dockerignore` | AR0-SKEL, AR1-PLATFORM | 2.9.3, 17.5 |
| `.claude/settings.json` | AR1-PLATFORM | 17.1.11 |
| `.github/pull_request_template.md` | AR1-PLATFORM | 17.8.1 |
| `.env.example` | AR1-SHELL | 17.1.11 |
| `.gitignore`, `.gitattributes`, `.editorconfig` | AR0-SKEL | 2.10, 17.1.11 |
| `AGENTS.md`, `CLAUDE.md` | AR0-SKEL | 2.10.3 |
| `README.md` | AR0-SKEL, AR1-PLATFORM, MU4-OPS | 2.9, 17.5, 17.6 |
| `.apikey` (never tracked; every developer keeps their own) | everyone | 17.1.11 |

## Part 9. Specification coverage map

Every section of the specification maps to work packages or to one of these tags: **REF** background, index or rationale, nothing to build; **ALL** binding rules every owner applies inside their own WPs; **OUT** out of scope (part 11); **MOVED** content moved from the specification into this file on 2026-10-16.

| Section | Title | Work packages / tag |
|---|---|---|
| 0.1 | Title block | REF |
| 0.2 | Purpose of this document | REF |
| 0.3 | Audience | REF |
| 0.4 | How to read this document | REF |
| 0.5 | Precedence and the standalone rule | ALL |
| 0.6 | Normative language | REF |
| 0.7 | Identifier conventions | ALL |
| 0.8 | Notation conventions | REF |
| 0.9 | Owner directives (highest priority) | ALL |
| 0.10 | Glossary | REF |
| 0.11 | Abbreviations | REF |
| 0.12.1 | Where each ID family is defined | REF |
| 0.12.2 | Key features | REF |
| 0.12.3 | Deliverables | OUT |
| 0.12.4 | Project success criteria | MU4-OPS, AL4-EVAL, BE4-LIVE, AR4-SC5 |
| 0.12.5 | Execution and management objectives | ALL |
| 0.12.6 | Team organization, communication and change management | MOVED, ALL |
| 0.12.7 | Product functions | REF |
| 0.12.8 | Constraints | ALL |
| 0.12.9 | Use cases: preconditions, flows and postconditions | AR3-UC01, MU3-JOBS, AR3-SCORING, BE3-UC04 |
| 0.12.10 | Functional requirements | REF |
| 0.12.11 | Non-functional requirements | ALL |
| 0.12.12 | Acceptance tests | AL3-E2E, AR4-E2E, BE3-E2E |
| 0.12.13 | User interface pages | MU1-FE, MU1-FEPAGES, MU3-FEPAGES |
| 1.1 | Product summary | REF |
| 1.2 | Objectives | REF |
| 1.3 | Actors | REF |
| 1.4 | Use cases | REF |
| 1.5 | Scope: core and stretch | REF |
| 1.6 | Out of scope | REF |
| 1.7 | Decision log | ALL |
| 1.8 | Design refinements and alternatives not taken | REF |
| 1.9 | Cost model summary | REF |
| 2.0 | Decisions taken in this section | ALL |
| 2.1 | Technology stack and exact versions (DEC-STACK) | AR0-SKEL |
| 2.2.1 | Tree (canonical; with the packages of section 3.2 and the files of sections 16 and 17) | AR0-SKEL |
| 2.2.2 | Placement rules | ALL |
| 2.3 | Maven reactor | AR0-SKEL |
| 2.4 | `backend/pom.xml` (complete, normative) | AR0-SKEL |
| 2.5.1 | `backend/ecsp-domain/pom.xml` (complete) | AR0-SKEL |
| 2.5.2 | `backend/ecsp-application/pom.xml` (complete) | AR0-SKEL |
| 2.5.3 | `backend/ecsp-infrastructure/pom.xml` (complete) | AR0-SKEL |
| 2.5.4 | `backend/ecsp-app/pom.xml` (complete) | AR0-SKEL, MU1-FE |
| 2.5.5 | `backend/ecsp-coverage/pom.xml` (complete) | AR0-SKEL, MU4-OPS |
| 2.6 | Lifecycle bindings (what `./mvnw verify` does, in order) | AR0-SKEL |
| 2.7.1 | Test locations | AR0-SKEL |
| 2.7.2 | Selection switches | AR0-SKEL |
| 2.7.3 | Test JVM settings (all modules) | AR0-SKEL |
| 2.7.4 | Negative compile fixtures (DEC-BUILD-10) | BE1-ARCH |
| 2.7.5 | Mockito (if a future test needs it) | REF |
| 2.8 | Maven Wrapper | AR0-SKEL |
| 2.9.1 | Canonical commands (run from `backend/` inside the dev container) | AR0-SKEL |
| 2.9.2 | `EcspApplication` (main class referenced by `spring-boot-maven-plugin`) | AR0-SKEL |
| 2.9.3 | The dev container: where every command runs (DEC-DEVENV, build view) | AR0-SKEL, AR1-PLATFORM |
| 2.10 | Editor and version-control files | AR0-SKEL |
| 2.11 | `tools/` (test CV recipe and evaluation runner, outside the reactor) | MU3-EVAL, AL3-CORPUS, AL1-RULES |
| 2.12 | First-build verification spike (day-1 checks, before feature code) | AR1-PLATFORM |
| 2.13 | Acceptance criteria of this section | AR0-SKEL, AR1-PLATFORM |
| 2.14 | Alignment with other sections | REF |
| 3.0 | Decisions taken in this section | ALL |
| 3.1 | Architectural style | ALL, BE1-ARCH |
| 3.2 | Modules and packages | AR0-SKEL, ALL |
| 3.3 | Dependency rules | BE1-ARCH, ALL |
| 3.4 | Complete class inventory | ALL |
| 3.5 | Composition root | AR1-SHELL, AR2-GATE, BE2-ILLM, AR3-UC01, BE3-GWASM, MU4-INTEG, MU2-PERSIST |
| 3.6 | ArchUnit rules (complete) | BE1-ARCH, ALL |
| 3.7 | Components ARC-01..ARC-09 mapped to code | REF |
| 3.8 | Runtime view (one sequence per use case) | MU4-INTEG |
| 3.9 | Architectural decisions AD-1..AD-8 (with updates) | ALL |
| 3.10 | Requirements this section places on other sections | REF |
| 4.1 | Purpose of the catalog and the admission test (anti-soup rule) | REF |
| 4.2 | House rules for raw-Java pattern code | ALL |
| 4.3 | Catalog at a glance | REF |
| 4.4 | Pattern-to-use-case matrix | REF |
| 4.5 | PAT-01 Template Method - pipeline filter skeleton | AL2-PIPELINE, AL2-ORACLE |
| 4.6 | PAT-02 Builder - candidate profile | BE1-BUILDER |
| 4.7 | PAT-03 Strategy - scoring | AR2-SCORING, AR3-SCORING, AR3-PATTESTS, AR2-ENSEMBLE |
| 4.8 | PAT-04 Memento - profile snapshots | BE1-BUILDER, BE1-TRAILS |
| 4.9 | PAT-05 Facade - application entry point | MU2-FACADE, MU3-CORE |
| 4.10 | PAT-06 Singleton - strategy registry (enum, immutable catalog) | AR3-SCORING |
| 4.11 | PAT-07 Adapter - every library and vendor edge | AR3-UC01, AR2-NER, BE2-ILLM, MU2-PERSIST, MU2-JSON, MU3-MDC |
| 4.12 | PAT-08 Decorator - LLM gateway capabilities | BE2-GATEWAY, BE3-GWASM |
| 4.13 | Summary of the course patterns' evidence (4.5 .. 4.12) | REF |
| 4.14 | PAT-10 Observer - stage progress side channel | AL2-PIPELINE, MU3-JOBS, MU3-MDC |
| 4.15 | PAT-11 Command - asynchronous screening and rescoring jobs | MU3-JOBS |
| 4.16 | PAT-12 State - application lifecycle | MU1-LIFECYCLE |
| 4.17 | PAT-13 Factory Method - stage-specific output verifiers | AL2-ORACLE, AL3-STAGES |
| 4.18 | PAT-14 Abstract Factory - LLM provider family | BE2-ILLM |
| 4.19 | PAT-15 Composite - anonymization rule tree (toggleable subtrees) | AL1-RULES |
| 4.20 | PAT-16 Chain of Responsibility - per-page text resolution | AR3-UC01 |
| 4.21 | PAT-17 Proxy - synchronization and counting proxy for the native OCR engine | AR3-UC01 |
| 4.22 | PAT-18 Specification - posting and strategy-parameter rules (non-GoF) | AL0-KERNEL, BE1-VALUES, AR2-SCORING |
| 4.23 | PAT-19 Circuit Breaker - Decorator + GoF State (non-GoF stability pattern) | BE3-GWASM |
| 4.24 | Team-defined patterns: admission rule, roster and how to read 4.25-4.27 | REF |
| 4.25 | PAT-09 Audited Step v2 (team-defined) | AL2-PIPELINE, BE1-TRAILS, BE3-UC04, BE4-SAMPLE-AS |
| 4.26 | PAT-20 Verified Oracle (team-defined) | AL2-ORACLE, AL3-STAGES, AL3-EVIDENCE, AL4-SAMPLE-VO |
| 4.27 | PAT-21 Sanitized Channel (team-defined) | AR1-SANVAL, AR1-PORTS, AR2-GATE, AR2-REQF, BE3-GWASM, AR4-SAMPLE-SC |
| 4.28 | Hybrid pattern combinations (H-1..H-7) | AL2-PIPELINE, BE1-BUILDER, BE3-GWASM, AR3-SCORING, MU3-CORE, AR2-SCORING |
| 4.29 | REJECTED list (anti-soup evidence) | REF |
| 4.30 | Java 21 features vs classic patterns | ALL |
| 4.31 | How the patterns work together | REF |
| 4.X | Cross-section rulings (unnumbered heading in section 4) | ALL |
| 5.1 | Modelling rules (apply to every type in this section) | ALL |
| 5.2 | Package `kernel` (shared kernel, DEC-PAT-01) | AL0-KERNEL |
| 5.3 | Package `spec` (Specification, PAT-18) | AL0-KERNEL |
| 5.4 | Package `posting` (job posting and strategy configuration) | BE1-VALUES |
| 5.5 | Package `profile` (candidate profile parts, PAT-02 Product and Parts) | BE1-VALUES, BE1-BUILDER |
| 5.6 | Package `history` (value types only) | BE1-VALUES |
| 5.7 | Package `scoring` (strategy-side value types) | AR2-SCORING, BE1-VALUES |
| 5.8 | Package `lifecycle` (application lifecycle, State PAT-12) | MU1-LIFECYCLE |
| 5.9 | What is persisted where | MU1-DB, MU2-PERSIST |
| 5.10 | JSON representation conventions (persistence) | MU2-JSON |
| 5.11 | Acceptance criteria for the domain model | AL0-KERNEL, BE1-VALUES, BE1-BUILDER, MU1-LIFECYCLE |
| 5.12 | Anonymization ensemble value types (DEC-ANON-ENSEMBLE) | AR1-SANVAL, AR2-ENSEMBLE |
| 6.0 | Decisions taken in this section | AL2-PIPELINE |
| 6.1 | Files | AL2-PIPELINE |
| 6.2 | `PipelineFilter`, `AbstractPipelineFilter`, `StageFailure` (PAT-01 level 1, PAT-09 Audited | AL2-PIPELINE |
| 6.3 | `AbstractLlmStageFilter<O>` (PAT-01 level 2, PAT-13 Creator, PAT-20 Client) | AL2-ORACLE |
| 6.4 | `StageOutput` and stage facts | AL2-PIPELINE |
| 6.5 | `PipelineContext` and `ReviewFlag` (Audited Step AuditContext) | AL2-PIPELINE |
| 6.6 | Failure families and the status / error-code mapping | AL2-PIPELINE |
| 6.7 | `ScreeningPipeline` (Audited Step StepSequence, Observer notifier, H-6) | AL2-PIPELINE |
| 6.8 | Observer: `PipelineEvent`, `PipelineListener`, `PipelineEventPublisher` (PAT-10, H-6) | AL2-PIPELINE |
| 6.9 | The six filters (`pipeline.filters`) | AL2-PIPELINE, AL3-PARSING, AL3-FILTERS, AL3-STAGES |
| 6.10 | Stage range semantics per use case and run kind | AL2-PIPELINE, MU3-JOBS |
| 6.11 | Concurrency, transactions and logging | AL2-PIPELINE, MU3-JOBS |
| 6.12 | Invariants and acceptance criteria | AL2-PIPELINE, AL3-STAGES, AL3-FILTERS, AL3-PARSING |
| 6.13 | Adding a filter (SC-5, NFR-07) | AR4-SC5 |
| 7.0 | Decisions taken in this section | BE1-BUILDER, BE1-TRAILS, BE3-UC04 |
| 7.1 | Classes specified in this section | BE1-BUILDER, BE1-TRAILS, BE3-UC04 |
| 7.2 | `CandidateProfileBuilder` (Builder ConcreteBuilder, Memento Originator, Audited Step Snaps | BE1-BUILDER |
| 7.3 | Trails: `ReadableTrail`, `AuditTrail`, `ScreeningHistory`, `SandboxTrail` | BE1-TRAILS |
| 7.4 | Run model (DEC-HIST) | BE1-TRAILS |
| 7.5 | Explanation (UC-04 steps 2-6, 2a, 3a) | BE3-UC04 |
| 7.6 | What-if: the Sandboxed variant of Audited Step (UC-04 step 7, 7a, FR-04.5) | BE3-UC04 |
| 7.7 | Acceptance criteria and evidence | BE1-BUILDER, BE1-TRAILS, BE3-UC04 |
| 7.8 | Port signatures used by this section | MU2-REPO |
| 8.0 | Decisions taken in this section | AR3-UC01 |
| 8.1 | Files and packages | AR3-UC01 |
| 8.2 | Upload intake (UC-01 step 2, alternative flow 2a, FR-01.1, FR-01.6) | AR3-UC01 |
| 8.3 | `TextExtractor` port and `TextExtractorFactory` | BE1-PORTTEXT, AR3-UC01 |
| 8.4 | DOCX and ODT path (Tika Adapter) and shared page normalization | AR3-UC01 |
| 8.5 | PDF path: `PdfBoxTextExtractor` (Adapter over PDFBox 3, Client of the page chain) | AR3-UC01 |
| 8.6 | Page reading chain (PAT-16, package `extraction`) | AR3-UC01 |
| 8.7 | OCR: port, Tess4J Adapter, tessdata location | AR3-UC01, AR1-PLATFORM |
| 8.8 | `GuardedOcrEngine` (PAT-17 Proxy, package `extraction`) | AR3-UC01 |
| 8.9 | Preprocessing of rendered PDF pages | AR3-UC01 |
| 8.10 | `ExtractedText` assembly | AR3-UC01, BE1-VALUES |
| 8.11 | OCR gate (DEC-OCR-GATE): where it lives and what extraction guarantees | AL2-PIPELINE, AL3-PARSING |
| 8.12 | Language (English only, no detection) | AR3-UC01 |
| 8.13 | Section splitting (FR-01.3) | AR3-UC01 |
| 8.14 | End-to-end flow of stage 1 (how the pieces fit) and time budget | AR3-UC01, AL3-PARSING |
| 8.15 | Configuration and constants used by this section | AR3-UC01, AR1-SHELL |
| 8.16 | Error codes of this section (summary) | AR3-UC01 |
| 8.17 | Acceptance criteria, E2E scenarios and fixtures | AR3-UC01, AR4-E2E, BE4-E2E, AL3-CORPUS |
| 9.1 | Decisions taken in this section | AL1-RULES, AR2-ENSEMBLE, AR2-ANON, AR2-GATE |
| 9.2 | Requirements, guarantees and acceptance criteria | AL1-RULES, AR2-ANON, AR2-GATE |
| 9.3 | Package and file layout | AL1-RULES, AR2-ENSEMBLE, AR2-ANON, AR2-GATE |
| 9.4 | Data path of stage 2 | AR2-ANON, AL3-FILTERS |
| 9.5 | Normalization and folding | AL1-RULES |
| 9.6 | The rule tree (Composite, PAT-15) | AL1-RULES |
| 9.7 | Recognizer catalog | AL1-RULES |
| 9.8 | Protected-field catalog (what is removed, what is kept) | AL1-RULES |
| 9.9 | Gendered terms and pronouns | AL1-RULES |
| 9.10 | Candidate name: detection and propagation | AL1-RULES |
| 9.11 | Third-party persons (`persons` group) | AL1-RULES |
| 9.12 | Conflict resolution and single-pass redaction | AR2-ANON |
| 9.13 | `Anonymizer` and `AnonymizationResult` | AR2-ANON |
| 9.14 | Dictionaries | AL1-RULES |
| 9.15 | Sanitized Channel types (PAT-21): receipt, findings, detector, gate | AR1-SANVAL, AR2-GATE |
| 9.16 | Residual check and NEEDS_REVIEW reasons | AR2-GATE, AR2-ANON |
| 9.17 | Review flow (anonymization side) | AR2-ANON, AR3-UC01 |
| 9.18 | Safety limits | AL1-RULES, AR2-ANON |
| 9.19 | What is stored, what is logged, what never exists outside memory | ALL |
| 9.20 | KVKK / GDPR notes and residual risks | REF |
| 9.21 | Worked examples (synthetic data) | AL1-RULES, AR2-ANON, AL4-E2E |
| 9.22 | Hybrid local detector ensemble (DEC-ANON-ENSEMBLE) | AR2-ENSEMBLE, AR2-NER, AR2-GATE, AR4-NERCAL |
| 10.0 | Decisions taken in this section | BE2-GATEWAY, BE2-ILLM, BE3-GWASM |
| 10.1 | Files | BE2-GATEWAY, BE2-ILLM, BE3-GWASM |
| 10.2 | Request path at a glance | BE3-GWASM |
| 10.3 | Port types (`port`, ecsp-domain, JDK only) | AR1-PORTS |
| 10.4 | The Decorator chain (`gateway`, ecsp-domain) | BE2-GATEWAY, BE3-GWASM |
| 10.5 | Provider family (Abstract Factory, PAT-14) | BE2-ILLM |
| 10.6 | `ClaudeLlmAdapter` (Anthropic Messages API, PAT-07) | BE2-ILLM |
| 10.7 | Schemas: `SchemaFiles`, `SchemaTransformer`, `NetworkntSchemaValidator` | BE2-ILLM, AL2-PROMPTS |
| 10.8 | `JacksonStructuredOutputParser` (`infrastructure.json`) | BE2-ILLM |
| 10.9 | Offline provider: `FakeLlmClient` and `FakeResponses` | BE2-ILLM |
| 10.10 | Model catalog configuration, profiles and prices | BE2-ILLM, AR1-SHELL |
| 10.11 | Persistence contract of the cache store and the request log | MU2-PERSIST, AR1-PORTS |
| 10.12 | Message Batches transport for evaluation runs (`ClaudeBatchLlmAdapter`, DEC-GW-16) | BE2-ILLM |
| 10.13 | Observability (System.Logger events of this section) | BE2-GATEWAY, BE3-GWASM |
| 10.14 | Acceptance criteria | BE2-GATEWAY, BE2-ILLM, BE3-GWASM, BE4-E2E |
| 10.15 | Requirements this section places on other sections | REF |
| 11.0 | Decisions taken in this section | AL2-ORACLE, AL2-PROMPTS, AL3-STAGES |
| 11.1 | Files | AL2-PROMPTS, AL3-STAGES |
| 11.2 | Verified Oracle mechanics (PAT-20) | AL2-ORACLE, AR1-PORTS |
| 11.3 | Prompt template files | AL2-PROMPTS, AR1-PORTS |
| 11.4 | `PromptRenderer` (Sanitized Channel ChannelBuilder, PAT-21) | AR1-PORTS |
| 11.5 | `LlmRequestFactory` (Question builder, sole minter) | AR2-REQF |
| 11.6 | Evidence machinery (Evidence index and Arbiter of PAT-20) | AL1-TEXTKEY, AL3-EVIDENCE, AR2-REQF |
| 11.7 | Rules shared by all verifiers | AL3-STAGES |
| 11.8 | Stage 3 - Skill extraction (`skill-extraction.v1`, FR-02.4, UC-02 step 2) | AL2-PROMPTS, AR2-LLMOUT, AL3-STAGES |
| 11.9 | Stage 4 - Requirement matching (`requirement-matching.v1`, FR-02.5, UC-02 step 3) | AL2-PROMPTS, AR2-LLMOUT, AL3-STAGES |
| 11.10 | Stage 5 - Rubric scoring (`rubric-scoring.v1`, `LLM_RUBRIC` only, FR-02.6, UC-02 step 4) | AL2-PROMPTS, AR2-LLMOUT, AR3-SCORING |
| 11.11 | Stage 6 - Grounded justification (`justification.v1`, UC-02 step 5, UC-02 3b) | AL2-PROMPTS, AR2-REQF, AR2-LLMOUT, AL3-STAGES |
| 11.12 | Mapping the answers to the DTOs (requirements on the parser adapter) | BE2-ILLM, AR2-LLMOUT |
| 11.13 | Cost per stage (NFR-08) | BE4-LIVE |
| 11.14 | Acceptance criteria | AL2-ORACLE, AL2-PROMPTS, AL3-STAGES, AL4-E2E |
| 12.1 | Package map | AR2-SCORING |
| 12.2 | The Strategy contract | AR2-SCORING |
| 12.3 | Scoring rules (exact) | AR2-SCORING, AR3-SCORING |
| 12.4 | Arithmetic helper and the deterministic strategies | AR2-SCORING |
| 12.5 | `LlmRubricScoringStrategy` (the LLM judges, Java computes) | AR3-SCORING |
| 12.6 | The Singleton catalog and the per-assembly provider (PAT-06, H-4) | AR3-SCORING |
| 12.7 | Parameter validation with Specification (PAT-18, H-7) | BE1-VALUES, AR2-SCORING |
| 12.8 | The Context: `ScoringFilter` behaviour (class in 6.9.5) | AL3-FILTERS |
| 12.9 | Worked examples (replayed by `ScoringStrategyMatrixTest`) | AR2-SCORING, BE4-E2E |
| 12.10 | Adding a new strategy (FR-03.3, SC-5) | AR4-SC5 |
| 12.11 | Acceptance criteria | AR2-SCORING, AR3-SCORING, AR3-PATTESTS |
| 13.0 | Decisions taken in this section | MU2-FACADE, ALL |
| 13.1 | Files and classes specified in this section | MU2-FACADE, MU3-JOBS, AR3-UC01, BE3-UC04 |
| 13.2 | Ports: contracts used and methods required | MU2-REPO |
| 13.3 | View, command and request records (package `application`) | MU2-APPVIEWS, MU3-JOBS, BE3-UC04 |
| 13.4 | Exceptions that leave the application layer | MU2-APPVIEWS |
| 13.5 | `ScreeningService` (Facade, PAT-05) | MU2-FACADE, MU3-CORE, MU3-JOBS, AR3-UC01, AR3-SCORING, BE3-UC04, BE4-F17 |
| 13.6 | UC-01 import: `ApplicationImporter` | AR3-UC01 |
| 13.7 | Review flow (UC-01 5a/8a, UC-02 2c, DEC-PAT-32) | AR3-UC01 |
| 13.8 | Jobs: Command (PAT-11) and Observer (PAT-10) machinery | MU3-JOBS |
| 13.9 | UC-02 flow: screening | MU3-JOBS, AL3-STAGES |
| 13.10 | UC-03 flow: strategy configuration and rescoring | AR3-SCORING, MU3-JOBS, MU3-CORE |
| 13.11 | UC-04 flow: explanation, export and what-if | BE3-UC04 |
| 13.12 | Ranking assembly and count buckets | MU3-JOBS |
| 13.13 | Export flows (FR-02.7, UC-02 step 8, UC-04 step 8) | BE3-UC04, BE4-F17 |
| 13.14 | System information (F10) | AR3-UC01 |
| 13.15 | Alternative and exception flows of the use cases mapped to behaviour | AR3-UC01, MU3-JOBS, AR3-SCORING, BE3-UC04 |
| 13.16 | Concurrency, idempotency and transactions | MU2-PERSIST, MU3-JOBS |
| 13.17 | Log events of this section (17.3 format L5, identifiers only) | ALL |
| 13.18 | Acceptance criteria | MU2-FACADE, MU3-CORE, MU3-JOBS, AR3-UC01, BE3-UC04 |
| 13.19 | Requirements this section places on other sections | REF |
| 14.0 | Decisions taken in this section | MU1-DB, MU2-PERSIST |
| 14.1 | Classes and files specified in this section | MU1-DB, MU2-REPO, MU2-JSON, MU2-PERSIST |
| 14.2 | Storage layout and datasource | MU1-DB, AR1-SHELL |
| 14.3 | Schema | MU1-DB |
| 14.4 | Repository ports (complete) | MU2-REPO, MU3-JOBS |
| 14.5 | JSON mapping (`infrastructure.json`) | MU2-JSON |
| 14.6 | JPA entities (`infrastructure.persistence`) | MU1-DB |
| 14.7 | Adapters | MU2-PERSIST, MU3-JOBS |
| 14.8 | Transactions, concurrency and exception translation | MU2-PERSIST |
| 14.9 | What is never stored | ALL |
| 14.10 | Markdown export (`application.export`) | BE3-UC04, BE4-F17 |
| 14.11 | Backup and purge (schema-specific part; procedures in 17.6.2 and 17.10.4) | MU4-OPS |
| 14.12 | Acceptance criteria | MU1-DB, MU2-PERSIST, MU4-E2E |
| 14.13 | Requirements this section places on other sections | REF |
| 15.0 | Decisions taken in this section | MU2-FACADE |
| 15.1 | Files and classes specified in this section | MU2-FACADE, AR1-APILEAF |
| 15.2 | Conventions | MU2-FACADE, ALL |
| 15.3 | Error model | MU2-FACADE |
| 15.4 | DTO records | MU2-FACADE, MU3-CORE, MU3-JOBS, AR3-UC01, AR3-SCORING, BE3-UC04 |
| 15.5 | Endpoint reference | MU2-FACADE, MU3-CORE, MU3-JOBS, AR3-UC01, AR3-SCORING, BE3-UC04, BE4-F17 |
| 15.6 | Multipart upload (UC-01, FR-01.1, FR-01.5, FR-01.6) | AR3-UC01 |
| 15.7 | Job polling contract (UC-02, UC-03, PAT-10/PAT-11 effects) | MU3-JOBS |
| 15.8 | Markdown downloads (FR-02.7 export, UC-04 step 8) | BE3-UC04, BE4-F17 |
| 15.9 | OpenAPI contract (springdoc-openapi 3.1.1) | AR1-APILEAF, MU1-CONTRACT, MU4-FEWIRE |
| 15.10 | Controllers (normative code) | MU2-FACADE, MU3-CORE, MU3-JOBS, AR3-UC01, AR3-SCORING, BE3-UC04, BE4-F17 |
| 15.11 | SPA fallback and static resources | AR1-APILEAF |
| 15.12 | Acceptance criteria and evidence | MU2-FACADE, MU4-E2E |
| 15.13 | Requirements this section places on other sections | REF |
| 16.0 | Binding rules: "no business logic in TypeScript" | MU1-FE |
| 16.1 | Toolchain, versions and package.json | MU1-FE |
| 16.2 | Configuration files | MU1-FE |
| 16.3 | Folder structure (`frontend/src`) | MU1-FE |
| 16.4.1 | Contract workflow (simplest direct path, no running backend needed for the build) | MU1-CONTRACT, MU4-FEWIRE |
| 16.4.2 | `frontend/orval.config.ts` | MU1-CONTRACT |
| 16.4.3 | Operations used by the UI (operationIds, hooks, facade methods) | MU1-CONTRACT |
| 16.4.4 | `src/api/http.ts` (Orval mutator: base handling, Authorization header, problem+json, 401) | MU1-FE |
| 16.4.5 | `src/api/upload.ts` (one multipart request with neutral part names) | MU1-FE |
| 16.4.6 | `src/app/download.ts` | MU1-FE |
| 16.5 | Generated TypeScript types (illustrative, key DTOs) | MU1-CONTRACT |
| 16.6 | Authentication handling (shared access token) | MU1-FE |
| 16.7 | Routing (React Router 8.4.0, data mode) | MU1-FE |
| 16.8 | Server state (TanStack Query 5.104.0) | MU1-FE, MU3-FEPAGES |
| 16.9 | Error handling (RFC 9457 problem+json -> UI) | MU1-FE |
| 16.10 | App shell (`AppLayout`, `PostingLayout`) | MU1-FE |
| 16.11 | Shared components (`src/components`) | MU1-FE |
| 16.12.1 | Login (`/login`) | MU1-FE |
| 16.12.2 | Postings (`/postings`) - UC-02/UC-03 entry | MU1-FEPAGES |
| 16.12.3 | Upload (`/postings/:postingId/upload`) - UC-01, AT-01..AT-04 | MU3-FEPAGES |
| 16.12.4 | Ranking (`/postings/:postingId/ranking`) - UC-02, AT-05..AT-07 | MU3-FEPAGES |
| 16.12.5 | Posting settings (`/postings/:postingId/settings`) - UC-03, AT-08 | MU1-FEPAGES |
| 16.12.6 | Candidate explanation (`/applications/:applicationId`) - UC-04, AT-09, AT-10 | MU3-FEPAGES |
| 16.13 | Design system (Mantine theme and tokens) | MU1-FE |
| 16.14 | Accessibility requirements (WCAG 2.2 AA) | MU1-FE, MU3-FEPAGES |
| 16.15 | Internationalization | MU1-FE |
| 16.16 | Build integration and serving | MU1-FE, AR1-APILEAF |
| 16.17 | Testing | ALL |
| 16.18 | Acceptance criteria for the front-end | MU1-FE, MU3-FEPAGES, MU4-FEWIRE |
| 17.0 | Decisions taken in this section | AR1-SHELL, ALL |
| 17.1.1 | Files and precedence | AR1-SHELL |
| 17.1.2 | Profiles | AR1-SHELL |
| 17.1.3 | Configuration key reference | AR1-SHELL |
| 17.1.4 | `application.yml` (complete) | AR1-SHELL |
| 17.1.5 | `application-dev.yml` | AR1-SHELL |
| 17.1.6 | `application-demo.yml` | AR1-SHELL |
| 17.1.7 | `application-test.yml` (test resources) | BE2-E2EBASE |
| 17.1.8 | Overlays `application-quality.yml` and `application-live-smoke.yml` | AR1-SHELL |
| 17.1.9 | `EcspProperties` (ecsp-app, not pattern code) | AR1-SHELL |
| 17.1.10 | `EcspStartupGuard` (cross-field and profile rules) | AR1-SHELL |
| 17.1.11 | Secrets, `.apikey`, `.env`, `.gitignore`, `.gitattributes` | AR0-SKEL, AR1-SHELL, ALL |
| 17.2 | Security | AR1-SHELL |
| 17.3.1 | Rules (binding) | ALL |
| 17.3.2 | Routing of `System.Logger` (DEC-OPS-08) | AR1-SHELL |
| 17.3.3 | MDC keys | AR1-SHELL |
| 17.3.4 | Structured output per profile | AR1-SHELL |
| 17.3.5 | `RequestIdFilter` | AR1-SHELL |
| 17.3.6 | `MdcPipelineListener` | MU3-MDC |
| 17.3.7 | `PiiScrubbingMembersCustomizer` (defence in depth, `demo` only) and the API key mask (ever | AR1-SHELL |
| 17.3.8 | Verification | AR1-SHELL, MU4-E2E |
| 17.3.9 | Event registry (who emits which `event=` name) | ALL |
| 17.4 | Actuator: health and info | AR1-SHELL, AR2-NER, AR3-UC01 |
| 17.5.1 | Prerequisites and dev container files | AR0-SKEL |
| 17.5.2 | OCR stack (inside the dev image) | AR1-PLATFORM |
| 17.5.3 | tessdata auto-detection (`TessdataLocator`, infrastructure.text) | AR3-UC01 |
| 17.5.4 | Build and run | AR0-SKEL |
| 17.5.5 | One-time setup per OS | AR1-PLATFORM |
| 17.5.6 | Daily flow and AI agents in the container | ALL |
| 17.5.7 | No toolchain outside the dev container | ALL |
| 17.5.8 | Day-1 checks | AR1-PLATFORM |
| 17.6.1 | Start, stop and profiles | MU4-OPS |
| 17.6.2 | Data directory, backup, restore and purge | MU4-OPS |
| 17.6.3 | Shutdown and restart behaviour (NFR-05, DEC-PAT-45, DEC-OPS-15) | AR1-SHELL, MU3-JOBS |
| 17.7.1 | Principles | ALL |
| 17.7.2 | `scripts/git-hooks/pre-commit` | AR0-SKEL |
| 17.7.3 | Merge gate: `./mvnw verify` in the dev container | ALL |
| 17.7.4 | Live-LLM runs (developer machines only) | BE4-LIVE, AL4-EVAL |
| 17.8.1 | Issues, branches, commits (PO-1..PO-4) | MOVED, ALL |
| 17.8.2 | Closure (no release) | MU4-OPS, ALL |
| 17.9 | LLM cost operations (NFR-08, R-7, PO-7) | BE4-LIVE, ALL |
| 17.10 | Data retention, KVKK and purge | MU4-OPS |
| 17.11 | Acceptance criteria of this section | AR0-SKEL, AR1-SHELL, AR1-PLATFORM, MU4-OPS |
| 17.12 | Requirements this section places on other sections | REF |
| 18.0 | Decisions taken in this section | ALL |
| 18.1 | Test strategy and levels | ALL, AR0-SKEL |
| 18.2 | E2E infrastructure | BE2-E2EBASE |
| 18.3 | WireMock fake Claude | BE2-FAKECLAUDE |
| 18.4 | Acceptance scenarios E2E-01..E2E-10 (one per AT, normative) | AL3-E2E, AL4-E2E, AR4-E2E, BE3-E2E, BE4-E2E, MU3-E2E, MU4-E2E |
| 18.5 | Alternative-flow, matrix and pattern-evidence scenarios E2E-11 onward | AL3-E2E, AL4-E2E, AR4-E2E, BE3-E2E, BE4-E2E, MU3-E2E, MU4-E2E |
| 18.6 | Test-name reconciliation | REF |
| 18.7 | Pattern-demonstration tests (L3) | ALL |
| 18.8 | ArchUnit suite (L5) | BE1-ARCH, ALL |
| 18.9 | Coverage gate (SC-9, NFR-07) | AR0-SKEL, MU4-OPS |
| 18.10.1 | Files (canonical paths, DEC-TEST-08) and the 20-CV matrix | AL2-CORPUS, MU2-CORPUS, AL3-CORPUS |
| 18.10.2 | `Pnn.json` and `manifest.json` | BE1-VALUES, AL3-CORPUS |
| 18.10.3 | Planted-value oracle for SC-2 (former `canaries.json`, superseded) | AL3-CORPUS |
| 18.10.4 | Labels | AL2-CORPUS, MU2-CORPUS |
| 18.10.5 | Fixture packs (test resources, not under `data/`) | BE2-E2EBASE |
| 18.10.6 | Fixtures generated at test time (never committed) | BE2-E2EBASE |
| 18.10.7 | Generation recipe (`tools/cv-corpus/`) and evaluation tools (`tools/`, section 2.11) | AL3-CORPUS, MU3-EVAL |
| 18.11.1 | SC-1 - all four use cases pass their acceptance tests | MU4-OPS |
| 18.11.2 | SC-2 - no protected attribute in anonymized text or any LLM request | AL4-EVAL |
| 18.11.3 | SC-3 - OCR skill recall >= 85 % | BE4-LIVE |
| 18.11.4 | SC-4 - complete history for every scored candidate | AL4-E2E |
| 18.11.5 | SC-5 - one new class plus registration | AR4-SC5 |
| 18.11.6 | SC-6 - same input gives the same score | BE4-LIVE |
| 18.11.7 | SC-7 - pairwise ranking agreement >= 80 % | BE4-LIVE |
| 18.11.8 | SC-8 - explanations rated understandable by >= 80 % of users | MU3-EVAL, OUT |
| 18.11.9 | SC-9 - core line coverage >= 70 % | MU4-OPS |
| 18.11.10 | NFR spot checks reported with the SC figures | BE4-LIVE, MU4-E2E |
| 18.12 | Accessibility and visual checks (`AccessibilityAndVisualTest`, E2E-71) | MU4-E2E |
| 18.13 | Test report template (`docs/test-report.md`) | OUT |
| 18.14 | Acceptance criteria of this section | ALL |
| 18.15 | Requirements on other sections | REF |
| 19.0 | Decisions taken in this section | MOVED |
| 19.1 | Work split, schedule and Definition of Done (moved) | MOVED |
| 19.2 | Stretch backlog | OUT |
| 19.3 | Definition of Done (moved) | MOVED |
| 19.4 | Traceability matrix (UC -> FR -> ARC -> PAT -> classes -> tests) | REF |
| 19.5 | Risk register (R-1..R-11 updated, new risks R-12 onward; R-26..R-28 added 2026-10-13) | ALL |
| 19.6 | Index of identifiers introduced by this specification (rule 0.7.4-2) | REF |
| 19.7 | Consolidated open decisions for the owner | REF |

## Part 10. Success criteria, measurements, risks and closure

### 10.1 Success criteria (0.12.4, 18.11)

| Criterion | Meaning | Who | WP | Procedure |
|---|---|---|---|---|
| SC-1 | all four use cases pass AT-01..AT-10 | E2E owners make their scenarios green; Mustafa runs the final double C2 on `main` | AL4-E2E, AR4-E2E, BE4-E2E, MU4-OPS | 18.11.1 |
| SC-2 | no protected attribute in anonymized text or any LLM request | merge-gate part: Ali (`SC02_NoPiiReachesLlmTest`, `AnonymizationLeakTest`); live sweep: Ali | AL4-E2E, AL4-EVAL | 18.11.2 |
| SC-3 | OCR skill recall >= 85 % | merge-gate signal: Arda (`SC03_OcrSkillRecallTest`); live figure: Berkay (`EvalRunner metrics`) | AR4-E2E, BE4-LIVE | 18.11.3 |
| SC-4 | complete history for every scored candidate | Ali (E2E-05 A4/A5, E2E-03 A13) | AL4-E2E | 18.11.4 |
| SC-5 | one new class plus registration | Arda (drill on `demo/sc5-new-strategy`) | AR4-SC5 | 18.11.5 |
| SC-6 | same input gives the same score | Ali (E2E-06); live spread: Berkay | AL4-E2E, BE4-LIVE | 18.11.6 |
| SC-7 | pairwise ranking agreement >= 80 % | Berkay (`EvalRunner metrics`, labels by Ali and Mustafa) | BE4-LIVE | 18.11.7 |
| SC-8 | explanations rated understandable | `EvalRunner user-study` analysis: Mustafa; the study session itself is out of scope | MU3-EVAL | 18.11.8 |
| SC-9 | core line coverage >= 70 % | Mustafa (gate on, figure from the final C2) | MU4-OPS | 18.11.9 |
| NFR spot checks | NFR-01, -02, -04, -05, -06, -08 | NFR-01 flow: Mustafa (`AccessibilityAndVisualTest`); live NFR-02/-06/-08: Berkay; NFR-04/-05: E2E owners | MU4-E2E, BE4-LIVE | 18.11.10 |

### 10.2 Risk watchers (19.5)

The watcher follows the indicator of the risk in 19.5 and raises it in the team channel; the mitigation itself is part of the WPs.

| Watcher | Risks |
|---|---|
| Ali | R-2, R-5, R-9, R-11, R-15 |
| Arda | R-3, R-4, R-13, R-21, R-26, R-27, R-28 |
| Berkay | R-1, R-7, R-8, R-14, R-17, R-20, R-22, R-25 |
| Mustafa | R-6, R-10, R-12, R-18, R-19, R-23, R-24 |
| - | R-16 (agreement of the design documents D-1..D-5 with the code: documents are out of scope) |

### 10.3 Closure (17.8.2)

Mustafa runs the closure checklist in MU4-OPS on Tuesday 10 Nov. Every member revokes the API key held in their own `.apikey` and deletes their local data directory as the checklist says; nothing is tagged or released.

## Part 11. Out of scope

Not assigned, by the owner's rule that only the development of the product is planned:

- Course deliverables and documents: D-1..D-8 and D-10 of 0.12.3 (project definition, plan, requirements, architecture overview, pattern matrix, detailed design, presentations, final documentation, live demo), `docs/assignment-N/`, `docs/meetings/`, the Q&A notes of `docs/qa-notes.md` (old DoD-9; the day-1 check records that 17.5.8 keeps there are part of AR1-PLATFORM).
- The test report `docs/test-report.md` (18.13) and the narrative parts of reports. The figures themselves are produced by the WPs of part 10.1 (C2 reports, `EvalRunner` reports).
- The SC-8 user study as a session: recruiting classmates, running it and the questionnaire file `data/labels/user-study/questionnaire.en.md`. Only the `EvalRunner user-study` analysis is code (MU3-EVAL).
- Presentations, demo rehearsals and the instructor communication of 0.12.6.
- Spike report documents (2.12, 9.22.13). The measurements themselves are planned: day-1 checks in AR1-PLATFORM (recorded as 17.5.8 asks), NER calibration in AR4-NERCAL.
- Stretch backlog items SB-3..SB-8 (19.2): not planned; a started item becomes a new WP by change request.
- Maintenance of `bil482-spec.md` itself: changes follow the change request of 0.12.6.

## Part 12. How completeness and balance were checked

The plan is data; a script checked it against the specification before this file was written:

- 567 types with code in the specification (incl. the 60 DTO records of 15.4, the security classes of 17.2.3 and the generic samples of 4.25-4.27): each has exactly one WP.
- 23 L3 classes, NC-00..NC-08 and the 49 active ArchUnit rules: each has exactly one WP.
- The 111 active E2E scenarios of 18.4 and 18.5 in 39 classes, plus `ConfigurationFailFastTest`, `OpenApiContractTest` and `LiveLlmSmokeTest`: each class has one owner, every scenario is written once and made green once.
- F1..F19, the 19 operationIds of 15.5.0, the nine blocks of `EcspAssembly` and its helpers: each has exactly one WP.
- Every level-3 section of the specification (or each of its subsections) appears in the coverage map of part 9; every WP appears in it at least once.
- Dependency rule GR-3: no WP uses work of another member from the same or a later sprint, except the two planned Saturday mornings.
- Balance: every member-week within 10 % and every total within 3 % of the common EP-per-day target.

