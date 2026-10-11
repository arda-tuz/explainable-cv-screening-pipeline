# Software Architecture Overview (ARC)

**Project:** ECSP — Explainable CV Screening Pipeline
**Team:** Singleton — BİL482 Design Patterns, TOBB ETÜ
**Version:** 1.6 — 11 October 2026 (Week 4)

**Contributors to this document:** Mustafa Çevik, Hüseyin Arda Tuz, Berkay Yıldız, Ali Şahin

---

## Table of Contents

1. [Architectural Style](#1-architectural-style)
2. [Architecture Diagram](#2-architecture-diagram)
3. [Components](#3-components)
4. [Pipeline Processing Model](#4-pipeline-processing-model)
5. [LLM Gateway](#5-llm-gateway)
6. [Text Extraction and OCR](#6-text-extraction-and-ocr)
7. [How the Architecture Realizes the Use Cases](#7-how-the-architecture-realizes-the-use-cases)
8. [Technology and Package Structure](#8-technology-and-package-structure)
9. [Key Architectural Decisions](#9-key-architectural-decisions)
10. [Document Task Matrix](#10-document-task-matrix)

---

## 1. Architectural Style

ECSP is a **client–server web application** whose Java backend uses a **layered architecture with ports and adapters**, and whose domain layer is organized as a **pipes-and-filters** pipeline.

- **Client–server:** a thin React + TypeScript front-end talks to the Java 21 / Spring Boot backend over REST. **All business logic lives in the Java backend**; the front-end only renders data and sends user actions.
- **Layers** (Presentation → Application → Domain → Infrastructure): each layer depends only on the layer below it.
- **Ports and adapters (dependency inversion):** the domain defines interfaces (*ports*) for what it needs from the outside — `LlmClient`, `TextExtractor`, repositories — and the infrastructure layer implements them (*adapters*). The domain therefore does not depend on any LLM vendor, OCR library, database or framework, and can be unit-tested with stubs.
- **Pipes and filters:** each application flows through six independent stages in a fixed order; each stage transforms the candidate profile. Stages are testable in isolation, and new stages can be inserted without changing the others.

The layered and pipes-and-filters styles are the architecture patterns described in *Pattern-Oriented Software Architecture* (Buschmann et al., 1996), covered in Weeks 10–11 of the course.

## 2. Architecture Diagram

```mermaid
flowchart TB
    subgraph CLIENT["Client — browser"]
        FE["Web front-end<br/>React + TypeScript<br/>(presentation only)"]
    end

    subgraph BACKEND["ECSP backend — Java 21 · Spring Boot"]
        subgraph L1["Presentation layer"]
            API["ARC-01 REST API<br/>controllers · DTOs · validation"]
        end
        subgraph L2["Application layer"]
            FAC["ARC-02 ScreeningService (Facade)<br/>use-case orchestration · batching"]
        end
        subgraph L3["Domain layer — pure Java, no framework"]
            direction TB
            PIPE["ARC-03 Pipeline Engine — pipes & filters<br/>Parsing → Anonymization → Skill Extraction<br/>→ Matching → Scoring → Justification<br/>each stage is an Audited Step (PAT-09)"]
            BLD["ARC-04 Candidate Profile Model<br/>CandidateProfileBuilder → CandidateProfile"]
            SCO["ARC-05 Scoring Engine<br/>ScoringStrategy family · StrategyRegistry"]
            HIS["ARC-06 Snapshot History<br/>ProfileMemento · StageRecord · ScreeningHistory<br/>audit trail of PAT-09"]
            PORTS["Ports: LlmClient · TextExtractor · Repositories"]
        end
        subgraph L4["Infrastructure layer — adapters"]
            PER["ARC-07 Persistence & Export<br/>JPA repositories · exporters"]
            GW["ARC-08 LLM Gateway<br/>provider adapters + decorators<br/>prompt templates · schema validation"]
            TXT["ARC-09 Text Extraction & OCR<br/>PDFBox · Tesseract (Tess4J)"]
        end
    end

    DB[("H2 database<br/>(embedded)")]
    LLMAPI["LLM provider API<br/>(e.g. Claude)"]
    TESS["Tesseract engine<br/>(local)"]

    FE -- "REST / JSON" --> API
    API --> FAC
    FAC --> PIPE
    FAC --> HIS
    FAC --> SCO
    PIPE <--> BLD
    PIPE -- "Scoring stage" --> SCO
    PIPE --> HIS
    HIS -. "stores / restores state of" .-> BLD
    PIPE --> PORTS
    SCO --> PORTS
    PORTS -. "implemented by" .-> PER
    PORTS -. "implemented by" .-> GW
    PORTS -. "implemented by" .-> TXT
    PER --> DB
    GW -- "HTTPS · anonymized text only" --> LLMAPI
    TXT --> TESS
```

## 3. Components

| ID | Component | Layer | Responsibility | Main types (planned, Java unless noted) |
|----|-----------|-------|----------------|----------------------------------------|
| ARC-01 | Web front-end & REST API | Presentation | **Front-end (TypeScript):** pages for postings, upload, ranking, settings, explanation; no business rules. **REST API (Java):** HTTP endpoints, request validation, mapping between DTOs and domain objects. | `PostingController`, `ApplicationController`, `ExplanationController`, DTO records; front-end pages |
| ARC-02 | ScreeningService | Application | Single entry point for the four use cases; builds the pipeline, runs batches (one application at a time), isolates failures, manages transactions. | `ScreeningService` |
| ARC-03 | Pipeline Engine | Domain | Common filter skeleton — the `AuditedStep` and `StepSequence` roles of the team-defined Audited Step pattern (PAT-09); runs the six filters in order on a `PipelineContext` and stops at the first failure. | `PipelineFilter`, `AbstractPipelineFilter`, `ParsingFilter`, `AnonymizationFilter`, `SkillExtractionFilter`, `MatchingFilter`, `ScoringFilter`, `JustificationFilter`, `ScreeningPipeline` |
| ARC-04 | Candidate Profile Model | Domain | Builds the profile step by step; produces an immutable `CandidateProfile`; originator of snapshots. | `CandidateProfileBuilder`, `CandidateProfile` (record), `ExtractedText`, `AnonymizedCv`, `SkillSet`, `MatchResult`, `Score`, `Justification` |
| ARC-05 | Scoring Engine | Domain | Interchangeable scoring algorithms and the registry that resolves them by name. | `ScoringStrategy`, `LlmRubricScoringStrategy`, `WeightedSkillMatchStrategy`, `MustHaveFirstStrategy`, `StrategyRegistry` |
| ARC-06 | Snapshot History | Domain | Stores the snapshot taken before every stage (and a final one) and the stage record written after every stage; computes stage differences; supports restore for re-screening and what-if. Plays the `AuditTrail` role of Audited Step (PAT-09). | `ProfileMemento`, `StageRecord`, `ScreeningHistory` (caretaker), `ExplanationReport` |
| ARC-07 | Persistence & Export | Infrastructure | Stores postings, applications, profiles, snapshots and the LLM response cache; exports Markdown. | `JpaApplicationRepository`, `JpaPostingRepository`, `MarkdownExporter` |
| ARC-08 | LLM Gateway | Infrastructure (port in Domain) | Single path for all LLM calls: builds requests from versioned prompt templates, calls the configured provider, validates JSON output, caches, retries, blocks PII, logs cost. | `LlmClient` (port), `ClaudeLlmAdapter` (second provider: stretch), `CachingLlmClient`, `RetryingLlmClient`, `PiiGuardLlmClient`, `PromptTemplateRepository`, `JsonSchemaValidator` |
| ARC-09 | Text Extraction & OCR | Infrastructure (port in Domain) | Gets text from any supported file: PDF text layer, plain text, or OCR for images and scanned pages; reports method and confidence. | `TextExtractor` (port), `PdfBoxTextExtractor`, `TesseractOcrAdapter`, `PlainTextExtractor`, `TextExtractorFactory` |

## 4. Pipeline Processing Model

Every filter follows the same skeleton, defined once in `AbstractPipelineFilter`. This is the team-defined **Audited Step** pattern (PAT-09): Template Method + Memento, with a record written after every stage.

```
process(context)                          // final — the fixed algorithm
  try
  ├─ validateInput(context)               // hook: stage-specific preconditions
  ├─ history.saveBefore(createMemento())  // Memento: state BEFORE the stage
  ├─ doProcess(context)                   // abstract: the stage's work (may call LlmClient)
  └─ history.record(StageRecord)          // AFTER the stage: status, timing, prompt, model, response
  catch any error (validation, snapshot or processing)
  └─ mark application failed + failed StageRecord   // pipeline skips the remaining stages

ScreeningPipeline.run(context): runs the filters in order, stops at the first failure,
and saves a final memento (Stage.COMPLETED) when all six stages succeed.
```

| # | Stage | Runs where | Uses |
|---|-------|-----------|------|
| 1 | Parsing | Local (Java) | ARC-09 TextExtractor (PDFBox / OCR) |
| 2 | Anonymization | **Local (Java) — always before any LLM call** | Rules + dictionaries (TR/EN names, titles, pronouns, date/contact patterns), image removal |
| 3 | Skill Extraction | LLM via ARC-08 | Prompt `skill-extraction.vN`; evidence check in Java |
| 4 | Matching | LLM via ARC-08 | Prompt `requirement-matching.vN` |
| 5 | Scoring | Strategy (ARC-05) — LLM or deterministic | Prompt `rubric-scoring.vN` for LLM Rubric Scoring; arithmetic in Java |
| 6 | Justification | LLM via ARC-08 | Prompt `justification.vN`; only recorded match/score data as input |

```mermaid
sequenceDiagram
    participant S as ScreeningService (ARC-02)
    participant F as Filter skeleton (ARC-03)
    participant B as ProfileBuilder (ARC-04)
    participant H as History (ARC-06)
    participant St as ScoringStrategy (ARC-05)
    participant G as LlmClient (ARC-08)
    participant P as LLM Provider API

    Note over S: POST /screenings from the front-end (ARC-01)
    loop each application · stages 3–6
        S->>F: process(ctx)
        Note over F,H: PAT-09 Audited Step — snapshot before, record after
        F->>B: createMemento(stage)
        F->>H: saveBefore(stage, memento)
        alt Scoring stage
            F->>St: score(match, posting)
            St->>G: complete(rubric prompt)
        else Skill Extraction / Matching / Justification
            F->>G: complete(stage prompt)
        end
        Note over G: PII guard → cache → retry
        G->>P: HTTPS (anonymized text)
        P-->>G: JSON
        G-->>F: validated response
        F->>B: withXxx(result)
        F->>H: record(StageRecord)
    end
    S->>H: saveBefore(COMPLETED, final memento)
    S->>B: build()
    B-->>S: CandidateProfile (immutable)
    Note over S: ranking returned to the front-end
```

**Privacy rule for snapshots.** The snapshot taken before Anonymization would normally hold raw personal data. To satisfy FR-01.5 / FR-04.4, `CandidateProfileBuilder.createMemento()` produces a *redacted* memento while the builder still holds unanonymized text: it records which sections and fields were present, the extraction method and OCR confidence, and a hash of the raw text — never the text itself. Before Parsing, nothing has been extracted yet, so the redacted memento simply records that no text exists. From the Anonymization stage onward, mementos contain the full (already anonymized) state. Prompt versions, model identifiers and LLM responses are not part of a memento — a state saved before a stage cannot contain that stage's result — they are written to the stage record after the stage.

## 5. LLM Gateway

All LLM calls in the system go through one Java interface, `LlmClient`, defined in the domain layer:

```java
public interface LlmClient {
    LlmResponse complete(LlmRequest request);   // request: prompt id + version, variables, JSON schema, model
}
```

The implementation used at runtime is a chain of **decorators** around a **provider adapter**, assembled by configuration:

```
PiiGuardLlmClient          → blocks requests that still contain personal-data patterns
  └─ CachingLlmClient       → returns stored response for (provider, model, prompt version, input hash)
       └─ RetryingLlmClient  → retry with exponential back-off on timeout / 429 / 5xx
            └─ ClaudeLlmAdapter   → translates LlmRequest to the vendor's HTTP API
                                    (another provider = one new adapter class)
```

- **Prompt templates** are versioned files under `src/main/resources/prompts/` (e.g. `skill-extraction.v1.txt`). The CV text is inserted inside clear delimiters and declared as data, not instructions (prompt-injection defence).
- **Structured output:** every request carries a JSON schema; `JsonSchemaValidator` checks the response; invalid output triggers one corrective retry, then a stage failure.
- **Reproducibility:** temperature 0 plus the cache make re-screening return identical results; the model identifier and prompt version are stored with each result.
- **Cost tracking:** each adapter reports token usage; costs are summed per application and per posting.
- **Testing:** unit tests use a `FakeLlmClient` with canned responses; integration tests use WireMock to simulate the provider, including timeouts and HTTP 429. CI never calls a real provider.

## 6. Text Extraction and OCR

`TextExtractorFactory` chooses an extractor from the file type:

| Input | Extractor | Behaviour |
|-------|-----------|-----------|
| `.txt` | `PlainTextExtractor` | UTF-8 read |
| `.pdf` with text layer | `PdfBoxTextExtractor` | Text per page; embedded images detected and dropped |
| `.pdf` page without text layer | `PdfBoxTextExtractor` → `TesseractOcrAdapter` | Page rendered at 300 DPI, OCR with `tur+eng` |
| `.png`, `.jpg` | `TesseractOcrAdapter` | Pre-processing (grayscale, binarization), OCR with `tur+eng` |

All extractors return an `ExtractedText` value object (text, method, per-page confidence). The Parsing filter depends only on the `TextExtractor` port, so the OCR engine can be replaced (e.g. by a cloud OCR service) without changing the pipeline.

## 7. How the Architecture Realizes the Use Cases

| Use case | Realization |
|----------|-------------|
| **UC-01** Submit and Anonymize Application | Upload page (front-end) → `POST /applications` (ARC-01) → `ScreeningService.importApplications()` (ARC-02) → Parsing filter uses ARC-09 (direct text or OCR) → Anonymization filter removes protected attributes locally → builder (ARC-04) holds the anonymized CV; snapshots stored (ARC-06); profile persisted (ARC-07). Because Anonymization is stage 2 and is fixed in one place, no LLM stage can receive protected attributes; the PII guard in ARC-08 is a second line of defence. |
| **UC-02** Screen Application | `ScreeningService.screen()` runs stages 3–6. Skill Extraction, Matching and Justification call the LLM through ARC-08; Scoring delegates to the posting's strategy (ARC-05). Each filter adds its result to the builder; `build()` yields an immutable profile that is stored and ranked. The common skeleton guarantees every stage is validated, snapshotted and logged the same way. Batches are processed one application at a time; one failure does not stop the others. |
| **UC-03** Configure Scoring Strategy | Settings page → `PUT /strategy` → posting stores strategy name and parameters (ARC-07). `ScoringFilter` resolves the strategy through `StrategyRegistry` (ARC-05), so changing it changes no pipeline code. Re-screening restores the snapshot taken before Scoring (ARC-06) and reruns only stages 5–6. |
| **UC-04** Explain Candidate Score | Explanation page → `GET /explanation` → `ScreeningService.explain()` loads the history (ARC-06), compares consecutive mementos, and adds each stage's record (prompt version, model, LLM response) and the per-criterion contributions. No LLM call is needed to explain. What-if restores a memento into a fresh builder and reruns later stages with another strategy without saving. |

## 8. Technology and Package Structure

| Concern | Technology |
|---------|-----------|
| Backend language & business logic | **Java 21** (records, sealed interfaces) |
| Backend framework | Spring Boot 3 (Web, Validation, Data JPA) — used only in presentation, application and infrastructure layers |
| Build | Maven 3.9 |
| OCR | Tesseract 5 via Tess4J |
| PDF | Apache PDFBox 3 |
| LLM | One provider HTTP API (e.g. Claude) via `java.net.http.HttpClient` + Jackson, behind `LlmClient` |
| Database | H2 embedded (file mode) — no separate server |
| Front-end | React 18 + TypeScript + Vite (presentation only) |
| Tests | JUnit 5, Mockito, AssertJ, WireMock, JaCoCo |

```
backend/                                   Java 21 · Maven
└── src/main/java/tr/edu/etu/singleton/ecsp/
    ├── api/              ARC-01  REST controllers, DTOs
    ├── application/      ARC-02  ScreeningService
    ├── pipeline/         ARC-03  PipelineFilter, AbstractPipelineFilter (AuditedStep), ScreeningPipeline (StepSequence)
    │   └── filters/              ParsingFilter … JustificationFilter
    ├── profile/          ARC-04  CandidateProfile, CandidateProfileBuilder, value objects
    ├── scoring/          ARC-05  ScoringStrategy + implementations, StrategyRegistry
    ├── history/          ARC-06  ProfileMemento, StageRecord, ScreeningHistory (AuditTrail), ExplanationReport
    ├── port/                     LlmClient, TextExtractor, repository interfaces
    └── infrastructure/
        ├── persistence/  ARC-07  JPA repositories, exporters
        ├── llm/          ARC-08  provider adapters, decorators, prompts, schema validation
        └── text/         ARC-09  PdfBoxTextExtractor, TesseractOcrAdapter, factory
    src/main/resources/prompts/   versioned prompt templates + JSON schemas
    src/test/java/...             tests named per use case, e.g. UC02_ScreenApplicationTest
frontend/                                  React + TypeScript (presentation only)
data/                                      postings/, samples/ (synthetic CVs, scanned set), labels/
```

## 9. Key Architectural Decisions

| ID | Decision | Rationale |
|----|----------|-----------|
| AD-1 | All business logic in a Java 21 backend; front-end in TypeScript is presentation only | Course focus on object-oriented design patterns; one place for rules; front-end can be replaced without touching logic. |
| AD-2 | Layered + ports and adapters + pipes-and-filters | Matches the sequential screening process; keeps the domain independent of LLM vendors, OCR library, database and Spring. |
| AD-3 | Anonymization fixed as stage 2 and executed locally, before any LLM stage | Privacy and bias reduction: LLM stages only receive anonymized text, and the PII guard checks every request. Anonymization reduces bias but does not alone guarantee fairness (indirect signals can remain); final decisions stay with people. |
| AD-4 | LLM as the analytical core, accessed only through `LlmClient` with decorators | Provider independence; caching, retry and PII guard are applied uniformly; easy stubbing in tests. |
| AD-5 | Temperature 0, JSON schemas, evidence checks, versioned prompts, response cache | Makes LLM results reproducible, verifiable and explainable. |
| AD-6 | Mutable builder during the pipeline, immutable `CandidateProfile` after | Stages add data incrementally, while stored results cannot change afterwards. |
| AD-7 | Snapshot (before) and stage record (after) written by the common filter skeleton, not by each filter — the team-defined Audited Step pattern (PAT-09) | No stage can skip history recording, so every successful screening has a complete explanation. |
| AD-8 | OCR behind the `TextExtractor` port, chosen automatically | Scanned CVs are supported without the pipeline knowing how text was obtained. |

## 10. Document Task Matrix

| Task | Mustafa Çevik | Hüseyin Arda Tuz | Berkay Yıldız | Ali Şahin |
|------|:------:|:------:|:------:|:------:|
| Architectural style & decisions | C | **R** | C | C |
| Architecture diagram | C | **R** | C | C |
| Pipeline processing model & sequence diagram | **R** | C | C | C |
| LLM gateway | C | **R** | C | C |
| Text extraction & OCR | **R** | C | C | C |
| Component descriptions | C | C | **R** | C |
| Use case realization | C | C | C | **R** |
| Technology & package structure, review | C | C | C | **R** |

**R** = responsible, **C** = contributed / reviewed.
