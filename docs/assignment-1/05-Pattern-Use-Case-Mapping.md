# Pattern–Use Case Mapping (PAT)

**Project:** ECSP — Explainable CV Screening Pipeline
**Team:** Singleton — BİL482 Design Patterns, TOBB ETÜ
**Version:** 1.6 — 11 October 2026 (Week 4)

**Contributors to this document:** Mustafa Çevik, Hüseyin Arda Tuz, Berkay Yıldız, Ali Şahin

All patterns below are implemented in the **Java 21 backend**; the TypeScript front-end contains no pattern-based business logic.

---

## Table of Contents

1. [Mapping Matrix](#1-mapping-matrix)
2. [PAT-01 Template Method — pipeline filters](#2-pat-01-template-method--pipeline-filters)
3. [PAT-02 Builder — candidate profile](#3-pat-02-builder--candidate-profile)
4. [PAT-03 Strategy — scoring](#4-pat-03-strategy--scoring)
5. [PAT-04 Memento — score explanation](#5-pat-04-memento--score-explanation)
6. [PAT-07 Adapter — LLM providers and OCR engine](#6-pat-07-adapter--llm-providers-and-ocr-engine)
7. [PAT-08 Decorator — LLM client capabilities](#7-pat-08-decorator--llm-client-capabilities)
8. [Supporting Patterns: Facade, Singleton](#8-supporting-patterns-facade-singleton)
9. [PAT-09 Audited Step — team-defined pattern](#9-pat-09-audited-step--team-defined-pattern)
10. [Hybrid Pattern Combinations](#10-hybrid-pattern-combinations)
11. [Document Task Matrix](#11-document-task-matrix)

---

## 1. Mapping Matrix

● = primary pattern for the use case · ○ = supporting pattern

| Pattern | Category | UC-01 Submit & Anonymize | UC-02 Screen | UC-03 Configure Strategy | UC-04 Explain Score | Component |
|---------|----------|:---:|:---:|:---:|:---:|-----------|
| PAT-01 Template Method | Behavioral | ● | ● | | ○ | ARC-03 |
| PAT-02 Builder | Creational | ○ | ● | | ○ | ARC-04 |
| PAT-03 Strategy | Behavioral | | ○ | ● | ○ | ARC-05 |
| PAT-04 Memento | Behavioral | ○ | ○ | ○ | ● | ARC-06 |
| PAT-05 Facade | Structural | ○ | ○ | ○ | ○ | ARC-02 |
| PAT-06 Singleton | Creational | | | ○ | | ARC-05 |
| PAT-07 Adapter | Structural | ○ | ○ | | | ARC-08, ARC-09 |
| PAT-08 Decorator | Structural | | ○ | | | ARC-08 |
| **PAT-09 Audited Step** (team-defined) | Behavioral, hybrid | ○ | ○ | | ● | ARC-03, ARC-06 |

| Use case | Primary pattern(s) | Reason in one line |
|----------|-------------------|--------------------|
| UC-01 | Template Method | Parsing (incl. OCR) and Anonymization must run through the same controlled skeleton so that validation and a snapshot always happen. |
| UC-02 | Template Method + Builder | The four evaluation stages share the skeleton; each adds one piece of the profile, assembled by the Builder. |
| UC-03 | Strategy | Scoring algorithms (LLM rubric or deterministic) must be interchangeable per posting at runtime. |
| UC-04 | Memento + Audited Step | "Why this score?" requires the profile's state before each stage, captured without exposing internals; stage records add what the LLM was asked and answered; Audited Step guarantees both exist for every stage. |

---

## 2. PAT-01 Template Method — pipeline filters

**Use cases:** UC-01 (●), UC-02 (●), UC-04 (○) · **Requirements:** FR-01.6, FR-02.1, FR-02.2, FR-02.8, FR-04.1

**Why it is appropriate.** All six stages perform the same outer algorithm — check the input, save the state *before* the stage, do the work, record the *outcome* of the stage (status, timing, model, prompt version, token cost), and handle errors — and differ only in the "do the work" step. Template Method fixes the invariant algorithm in a superclass and lets subclasses supply only the varying step. Without it, each filter would duplicate history, metadata and error-handling code, and a filter that forgot to record its history would silently break UC-04.

**How it is applied.** Every step of the skeleton, including validation and the snapshot, runs inside the same error handling. A failed stage marks the application as failed, and `ScreeningPipeline` does not run the remaining stages for that application; the other applications in the batch continue.

```java
public abstract class AbstractPipelineFilter implements PipelineFilter {

    @Override
    public final void process(PipelineContext ctx) {                     // template method
        Instant start = Instant.now();
        try {
            validateInput(ctx);                                           // hook
            ctx.history().saveBefore(stage(), ctx.builder().createMemento(stage()));   // Memento (PAT-04)
            StageOutput out = doProcess(ctx);                             // primitive operation
            ctx.history().record(StageRecord.completed(stage(), out.llmMetadata(), elapsed(start)));
        } catch (LlmUnavailableException e) {
            fail(ctx, Status.LLM_UNAVAILABLE, e, start);
        } catch (RuntimeException e) {                                    // validation, snapshot or processing error
            fail(ctx, onError(e), e, start);
        }
    }

    private void fail(PipelineContext ctx, Status status, Exception e, Instant start) {
        ctx.markFailed(stage(), status, e.getMessage());                 // pipeline stops for this application
        ctx.history().record(StageRecord.failed(stage(), status, e.getMessage(), elapsed(start)));
    }

    protected abstract Stage stage();
    protected abstract StageOutput doProcess(PipelineContext ctx);
    protected void validateInput(PipelineContext ctx) { }                 // optional hook
    protected Status onError(RuntimeException e) { return Status.STAGE_FAILED; }   // optional hook
}

public final class ScreeningPipeline {
    private final List<PipelineFilter> filters;                           // fixed order: Parsing … Justification
    public void run(PipelineContext ctx) {
        for (PipelineFilter f : filters) {
            if (ctx.isFailed()) break;                                    // later stages never run after a failure
            f.process(ctx);
        }
        if (!ctx.isFailed()) ctx.history().saveBefore(Stage.COMPLETED, ctx.builder().createMemento(Stage.COMPLETED));
    }
}

public final class SkillExtractionFilter extends AbstractPipelineFilter {
    private final LlmClient llm;
    public SkillExtractionFilter(LlmClient llm) { this.llm = llm; }

    protected Stage stage() { return Stage.SKILL_EXTRACTION; }
    protected void validateInput(PipelineContext ctx) { ctx.builder().requireAnonymized(); }
    protected StageOutput doProcess(PipelineContext ctx) {
        AnonymizedCv cv = ctx.builder().anonymizedCv();
        LlmResponse r = llm.complete(LlmRequest.of("skill-extraction", 1, Map.of("cv", cv.text()), SkillSet.SCHEMA));
        ctx.builder().withSkills(SkillSet.fromJson(r).keepOnlyEvidencedIn(cv));
        return StageOutput.withLlm(r.metadata());                         // prompt version, model, response, tokens
    }
}
```

Concrete classes: `ParsingFilter`, `AnonymizationFilter`, `SkillExtractionFilter`, `MatchingFilter`, `ScoringFilter`, `JustificationFilter`, held in order by `ScreeningPipeline`.

This skeleton is the `AuditedStep` role of the team-defined pattern **Audited Step (PAT-09, §9)**, which combines it with Memento.

**Benefits.** *Maintainability:* history, metadata, logging and error handling live in one class. *Flexibility:* a new stage (e.g. language detection) is one new subclass added to the list — Open/Closed Principle (NFR-07, SC-5). *Reliability:* `process()` is `final`, so no subclass can skip history recording or error handling; any failure — in validation, snapshotting or processing — is handled the same way and stops the pipeline for that application only.

---

## 3. PAT-02 Builder — candidate profile

**Use cases:** UC-02 (●), UC-01 (○), UC-04 (○) · **Requirements:** FR-02.5, FR-02.6, NFR-04

**Why it is appropriate.** The candidate profile is a complex object whose parts become available one stage at a time (extracted text → anonymized CV → skills → match result → score → justification). (LLM metadata of each stage is kept separately in `StageRecord`s — see PAT-04.) A single constructor would need all parts at once; setters on the final object would make stored results mutable. Builder separates step-by-step construction from the final representation and produces a consistent, immutable object only when all parts are present.

**How it is applied.**

```java
public final class CandidateProfileBuilder {
    private final ApplicationId id;
    private ExtractedText extractedText;     // raw text — discarded after anonymization
    private AnonymizedCv anonymizedCv;
    private SkillSet skills;
    private MatchResult match;
    private Score score;
    private Justification justification;

    public CandidateProfileBuilder withExtractedText(ExtractedText t) { this.extractedText = t; return this; }
    public CandidateProfileBuilder withAnonymizedCv(AnonymizedCv a)  { this.anonymizedCv = a; this.extractedText = null; return this; }
    public CandidateProfileBuilder withSkills(SkillSet s)            { this.skills = s; return this; }
    public CandidateProfileBuilder withMatch(MatchResult r)          { this.match = r; return this; }
    public CandidateProfileBuilder withScore(Score s)                { this.score = s; return this; }
    public CandidateProfileBuilder withJustification(Justification j){ this.justification = j; return this; }

    public CandidateProfile build() {
        requireAllStagesComplete();                                   // invariant check
        return new CandidateProfile(id, anonymizedCv, skills, match, score, justification);
    }
    // createMemento() / restore(...) — see PAT-04
}
```

`withAnonymizedCv` discards the raw extracted text, so personal data does not survive past stage 2 and cannot reach the LLM stages.

**Benefits.** *Modularity:* each stage depends only on the builder method it needs. *Maintainability:* completeness validation is in one place (`build()`). *Reliability:* the final `CandidateProfile` is an immutable Java record, supporting reproducibility (NFR-04) and audit (UC-04).

---

## 4. PAT-03 Strategy — scoring

**Use cases:** UC-03 (●), UC-02 (○), UC-04 (○) · **Requirements:** FR-03.1 – FR-03.5, FR-02.6

**Why it is appropriate.** Different postings need different evaluation policies: a holistic LLM judgement against a rubric, a transparent weighted formula, or a strict knock-out on must-have requirements. These are a family of algorithms with the same input (match result, posting) and output (score) that must be selectable at runtime. Strategy encapsulates each algorithm behind one interface, so the Scoring stage contains no `if/else` or `switch` over policies, and an LLM-based and a deterministic algorithm are interchangeable.

**Scoring rules.** The rules are fixed here so that every implementation produces the same numbers. The inputs come from the Matching stage: for every requirement of the posting a verdict (`MET`, `PARTIAL`, `NOT_MET`) and the candidate's relevant years of experience (a number ≥ 0, validated in Java).

| Symbol | Definition |
|--------|-----------|
| credit(r) | 1.0 for `MET`, 0.5 for `PARTIAL`, 0.0 for `NOT_MET` |
| R, P | required and preferred requirements of the posting; a posting must have at least one required requirement (validated in UC-03) |
| req | average credit over R |
| pref | average credit over P |
| exp | min(1, candidate years ÷ minimum years); exp = 1 when the posting's minimum is 0 |
| w_R, w_P, w_E | weights; default 0.60 / 0.25 / 0.15; each ≥ 0 and together exactly 1.00 (validated in UC-03) |

- **Weighted Skill Match** (deterministic, no LLM call): score = 100 × (w_R·req + w_P·pref + w_E·exp). If P is empty, w_P is shared between w_R and w_E in proportion to their weights (default becomes 0.80 / 0.20). The result therefore always lies in [0, 100].
- **Must-Have-First** (deterministic, no LLM call): if any required requirement is `NOT_MET`, score = 0 and the reason names the missing requirement(s). Otherwise the Weighted Skill Match formula is applied.
- **LLM Rubric Scoring**: the LLM gives an integer 0–10 for each rubric criterion; Java rejects values outside this range. Default rubric and weights: required skills 40 %, depth of relevant experience 25 %, relevant projects 20 %, preferred skills 15 % (weights sum to 100 %). Score = Σ (weight × criterion ÷ 10) × 100, in [0, 100].
- **All strategies:** scores are rounded to one decimal place; in the ranking, equal scores are ordered by application ID so that the ranking is deterministic.

**How it is applied.**

```java
public interface ScoringStrategy {
    String name();
    Score score(MatchResult match, JobPosting posting);   // Score includes per-criterion contributions + metadata
}

public final class LlmRubricScoringStrategy implements ScoringStrategy {
    private final LlmClient llm;                           // LLM scores each rubric criterion 0–10
    public Score score(MatchResult m, JobPosting p) {
        LlmResponse r = llm.complete(LlmRequest.of("rubric-scoring", 1, Map.of("match", m.toJson(), "rubric", p.rubric().toJson()), RubricScores.SCHEMA));
        RubricScores criteria = RubricScores.fromJson(r).validateRange(0, 10);
        return Score.weighted(criteria, p.rubric().weights(), name(), r.metadata());   // arithmetic in Java
    }
}

public final class WeightedSkillMatchStrategy implements ScoringStrategy {
    public Score score(MatchResult m, JobPosting p) {
        Weights w = p.weights().redistributeIfNoPreferred(p.preferred().isEmpty());
        double value = 100 * (w.required() * m.averageCredit(p.required())
                            + w.preferred() * m.averageCredit(p.preferred())
                            + w.experience() * Math.min(1.0, m.relevantYears() / p.minYearsOrOne()));
        return Score.of(round1(value), name(), w.asContributions(m));
    }
}

public final class MustHaveFirstStrategy implements ScoringStrategy {
    private final WeightedSkillMatchStrategy weighted = new WeightedSkillMatchStrategy();
    public Score score(MatchResult m, JobPosting p) {
        List<Requirement> missing = m.notMet(p.required());
        return missing.isEmpty() ? weighted.score(m, p).renamed(name())
                                 : Score.zero(name(), "Missing required: " + missing);
    }
}

public final class ScoringFilter extends AbstractPipelineFilter {
    private final ScoringStrategyProvider strategies;      // StrategyRegistry.INSTANCE in production (PAT-06)
    public ScoringFilter(ScoringStrategyProvider strategies) { this.strategies = strategies; }

    protected Stage stage() { return Stage.SCORING; }
    protected StageOutput doProcess(PipelineContext ctx) {
        Score s = strategies.get(ctx.posting().strategyConfig()).score(ctx.builder().match(), ctx.posting());
        ctx.builder().withScore(s);
        return StageOutput.of(s.llmMetadata());            // empty for deterministic strategies
    }
}
```

The posting stores the strategy name and parameters (UC-03). Each `Score` records strategy, parameters and — for LLM Rubric Scoring — model and prompt version (FR-03.4), which UC-04 displays.

**Benefits.** *Flexibility:* the policy changes per posting without restart (FR-03.2). *Extensibility:* a new strategy (e.g. embedding similarity) is one class plus registration (FR-03.3, SC-5). *Cost and robustness:* the two deterministic strategies need no LLM call, so re-scoring already matched applications after a strategy change (UC-03) works even when the LLM provider is unavailable; screening a *new* application still needs the LLM for skill extraction and matching. *Testability:* each strategy is unit-tested with fixed match results; the LLM strategy with a fake `LlmClient`.

---

## 5. PAT-04 Memento — score explanation

**Use cases:** UC-04 (●), UC-01/02/03 (○) · **Requirements:** FR-04.1 – FR-04.5, FR-03.5

**Why it is appropriate.** To answer "why did this candidate get this score?" after the fact, the system needs the profile's state as it was before each stage. Memento captures an object's internal state without exposing it to other classes and allows it to be restored later. This is exactly what explanation (compare consecutive states), re-screening after a strategy change (restore the state before Scoring) and what-if analysis require — without making the builder's fields public.

A state saved *before* a stage cannot contain what that stage has not produced yet (for example the LLM's answer). The history therefore keeps two kinds of entries:

| Entry | Taken | Contains | Role |
|-------|-------|----------|------|
| `ProfileMemento` | *before* each stage, and once more after the last stage (`Stage.COMPLETED`) | The builder's state at that moment | Memento — restorable, opaque |
| `StageRecord` | *after* each stage | Status, duration, error (if any) and, for LLM stages, prompt version, model, LLM response and token usage | Plain immutable audit record — read directly by the explanation |

What a stage changed = (memento before the next stage) − (memento before this stage); why = that stage's `StageRecord`.

**How it is applied.**

| Memento role | ECSP class |
|--------------|-----------|
| Originator | `CandidateProfileBuilder` — `createMemento(stage)`, `restore(memento)` |
| Memento | `ProfileMemento` — immutable, opaque to everyone except the builder |
| Caretaker | `ScreeningHistory` — stores the mementos and stage records of each application in order; never reads memento contents |

```java
public final class CandidateProfileBuilder {
    public ProfileMemento createMemento(Stage before) {
        if (anonymizedCv == null) {                        // before Parsing or before Anonymization
            return ProfileMemento.redacted(before, id,
                    extractedText == null ? List.of() : extractedText.presentSections(),
                    extractedText == null ? null      : extractedText.method(),
                    extractedText == null ? null      : hash(extractedText));   // never raw text (FR-04.4)
        }
        return new ProfileMemento(before, id, anonymizedCv, skills, match, score, justification);
    }
    public void restore(ProfileMemento m) {                // only the builder can read m
        if (m.isRedacted()) throw new IllegalStateException("Redacted snapshots cannot be restored");
        /* copy the state back */
    }
}
```

- Mementos and stage records are taken automatically by the Template Method skeleton (PAT-01); no filter can skip them. This combination of PAT-01 and PAT-04 is the team-defined pattern **Audited Step (PAT-09, §9)**.
- The first memento (before Parsing) is valid even though nothing has been extracted yet; the redacted memento simply records that no text exists.
- `ExplanationReport` restores each non-redacted memento into a temporary builder, lists the differences between consecutive states, and attaches each stage's `StageRecord`; for the two redacted mementos it shows only their summary (sections present, extraction method). No LLM call is needed to explain a score.
- Re-screening after a strategy change (UC-03) and what-if (UC-04) restore the memento taken before Scoring and rerun only Scoring and Justification.

**Benefits.** *Encapsulation:* history and explanation code never depend on the builder's fields. *Explainability and audit:* every score — including one produced by an LLM — can be traced stage by stage with the exact prompt version, model and response (SC-4). *Cost:* re-scoring reuses earlier LLM results instead of calling the API again. Trade-off: seven snapshots per application cost storage; mitigated by sharing immutable value objects between snapshots instead of deep copying.

---

## 6. PAT-07 Adapter — LLM providers and OCR engine

**Use cases:** UC-02 (○), UC-01 (○) · **Requirements:** FR-02.3, FR-01.2, NFR-03, NFR-07

**Why it is appropriate.** Each LLM vendor exposes a different HTTP API (request format, message roles, JSON-mode options, error codes, token accounting), and Tess4J exposes Tesseract's own API. The domain must not depend on any of them. Adapter converts these incompatible interfaces into the interfaces the domain expects (`LlmClient`, `TextExtractor`).

**How it is applied.**

```java
public final class ClaudeLlmAdapter implements LlmClient {     // adaptee: Anthropic Messages API over HttpClient
    public LlmResponse complete(LlmRequest req) {
        HttpRequest http = toAnthropicRequest(req);            // model, system prompt, messages, temperature 0
        return fromAnthropicResponse(httpClient.send(http, ofString()));  // text → JSON, usage → tokens, errors → domain exceptions
    }
}
// Stretch goal: OpenAiLlmAdapter implements LlmClient — same contract, different vendor API

public final class TesseractOcrAdapter implements TextExtractor {   // adaptee: net.sourceforge.tess4j.Tesseract
    public ExtractedText extract(Document doc) { /* render pages → doOCR → text + confidence */ }
}
```

The active provider and model are chosen in `application.yml`; Spring wires the matching adapter.

**Benefits.** *Provider independence:* adding or switching to another LLM vendor needs one new adapter class and no domain change (SC-5, R-6). *Testability:* domain tests use a fake `LlmClient` / `TextExtractor`. *Isolation of change:* vendor API changes affect only one adapter.

---

## 7. PAT-08 Decorator — LLM client capabilities

**Use cases:** UC-02 (○) · **Requirements:** FR-02.3, FR-02.8, NFR-04, NFR-05, NFR-06, NFR-08

**Why it is appropriate.** Every LLM call needs the same cross-cutting behaviour — block personal data, return cached results, retry on transient errors, log cost — regardless of provider. Putting this into each adapter would duplicate it; putting it into each filter would mix it with business logic. Decorator adds responsibilities to an object dynamically by wrapping it in objects with the same interface, and lets the team combine them in any order by configuration.

**How it is applied.**

```java
public abstract class LlmClientDecorator implements LlmClient {
    protected final LlmClient inner;
    protected LlmClientDecorator(LlmClient inner) { this.inner = inner; }
}

public final class PiiGuardLlmClient extends LlmClientDecorator {
    public LlmResponse complete(LlmRequest req) {
        if (piiDetector.containsPersonalData(req.renderedText())) throw new PiiLeakBlockedException(req.id());
        return inner.complete(req);
    }
}
public final class CachingLlmClient  extends LlmClientDecorator { /* key = provider + model + prompt version + input hash */ }
public final class RetryingLlmClient extends LlmClientDecorator { /* exponential back-off on timeout / 429 / 5xx, max 3 */ }

// wiring (Spring @Configuration)
LlmClient llm = new PiiGuardLlmClient(new CachingLlmClient(new RetryingLlmClient(new ClaudeLlmAdapter(cfg)), cache));
```

**Benefits.** *Privacy:* a second, independent defence ensures no personal data leaves the system (SC-2). *Reproducibility and cost:* caching makes re-runs identical and free (SC-6, NFR-08). *Reliability:* transient API failures are absorbed (NFR-05). *Flexibility:* decorators are added, removed or reordered without touching filters or adapters.

---

## 8. Supporting Patterns: Facade, Singleton

### PAT-05 Facade — `ScreeningService` (ARC-02)

The REST controllers would otherwise need to know about extractors, the pipeline, the strategy registry, the LLM gateway and the history. `ScreeningService` offers one simple interface — `importApplications`, `screen`, `setStrategy`, `explain`, `whatIf` — matching the four use cases. Controllers stay thin, and the same entry point can be reused by a CLI or batch job.

### PAT-06 Singleton — `StrategyRegistry` (ARC-05)

There must be exactly one registry of scoring strategies shared by the Scoring stage, the strategy list endpoint and the explanation report, so that a strategy name always resolves to the same implementation. It is implemented as an **enum singleton** (thread-safe and serialization-safe in Java). To avoid Singleton's usual testability drawback, consumers depend on the `ScoringStrategyProvider` interface, so tests can inject a stub.

---

## 9. PAT-09 Audited Step — team-defined pattern

**Use cases:** UC-04 (●), UC-01 (○), UC-02 (○) · **Requirements:** FR-01.5, FR-02.2, FR-04.1 – FR-04.4 · **Components:** ARC-03, ARC-06

Audited Step is the pattern Team Singleton defines for this course. It is a **hybrid of Template Method and Memento**, with an extra rule that neither pattern gives on its own: *a step cannot run without leaving an audit trail.* It is written below in the usual pattern template (name, intent, motivation, applicability, structure, participants, collaborations, consequences, implementation, sample code, known uses, related patterns).

### 9.1 Name and classification

**Audited Step** — behavioral, hybrid (Template Method + Memento).

### 9.2 Intent

Run a sequence of interchangeable processing steps on one object so that, for **every** step, the object's state **before** the step and the **outcome** of the step are recorded automatically and cannot be skipped — making every result explainable afterwards and allowing processing to be restarted from any recorded step.

### 9.3 Motivation

ECSP builds a candidate profile in six steps, four of which depend on an LLM whose answers are not fully predictable. A recruiter must later be able to ask "why did this candidate receive this score?". Using Template Method alone gives a common step skeleton but does not say what must be recorded. Using Memento alone gives restorable snapshots but leaves it to each step to remember to take them — one forgotten call silently breaks explainability. Neither pattern separates the state *before* a step from the *result* of the step, although they are different things: a snapshot taken before an LLM call cannot contain the LLM's answer.

Audited Step combines the two and adds three rules:

1. **Audit invariant** — the base class takes the "before" snapshot and writes the "after" record itself, in a `final` method; concrete steps cannot bypass it.
2. **Before/after separation** — the restorable *state* (snapshot) and the *evidence* of what happened (step record: inputs, outputs, model, timing, errors) are kept as two different objects.
3. **Fail-stop** — if any part of a step fails (validation, snapshot or work), a failure record is written and the remaining steps do not run for that subject.

### 9.4 Applicability

Use Audited Step when:

- an object is built or transformed by an ordered series of steps, and
- results must be explained or audited after the fact (hiring, credit, medical triage, grading), or
- some steps are non-deterministic or expensive (LLM calls, external services), so re-running from a later step instead of from the start is valuable, or
- some states contain sensitive data that must be stored in a reduced (redacted) form.

Do not use it when steps are trivial and nobody needs to explain the result — the snapshots then cost storage for no benefit.

### 9.5 Structure

```mermaid
classDiagram
    direction LR
    class AuditedStep {
        <<abstract>>
        +execute(ctx) final
        #checkPreconditions(ctx)
        #perform(ctx)* StepResult
        #id()* StepId
    }
    class ConcreteStep {
        #perform(ctx) StepResult
        #id() StepId
    }
    class Snapshotable {
        <<interface>>
        +createSnapshot(before) Snapshot
        +restore(snapshot)
    }
    class Snapshot {
        <<immutable, opaque>>
    }
    class StepRecord {
        <<immutable>>
        +stepId
        +status
        +evidence
        +duration
        +error
    }
    class AuditTrail {
        +before(stepId, snapshot)
        +after(record)
        +snapshotBefore(stepId) Snapshot
        +records() List~StepRecord~
    }
    class StepSequence {
        +run(ctx)
        +replayFrom(stepId, ctx)
    }
    AuditedStep <|-- ConcreteStep
    StepSequence o--> AuditedStep : ordered steps
    AuditedStep ..> Snapshotable : asks for snapshot
    Snapshotable ..> Snapshot : creates / restores
    AuditedStep ..> StepRecord : creates
    AuditedStep --> AuditTrail : writes
    AuditTrail o--> Snapshot : keeps (caretaker)
    AuditTrail o--> StepRecord : keeps
```

### 9.6 Participants

| Participant | Responsibility | In ECSP |
|-------------|---------------|---------|
| **AuditedStep** (abstract) | Defines the `final` template `execute()`: check preconditions → save snapshot *before* → `perform()` → write step record *after*; on any error writes a failure record and stops the sequence. | `AbstractPipelineFilter` |
| **ConcreteStep** | Implements only `perform()` (the step's work) and returns its evidence (e.g. prompt version, model, response). | `ParsingFilter` … `JustificationFilter` |
| **Snapshotable** (Originator) | The object being processed; creates and restores its own snapshots, deciding what (and how much) to store. | `CandidateProfileBuilder` |
| **Snapshot** (Memento) | Immutable, opaque state *before* a step; may be redacted for sensitive states. | `ProfileMemento` |
| **StepRecord** | Immutable evidence of what a step did; readable by anyone. | `StageRecord` |
| **AuditTrail** (Caretaker) | Stores snapshots and records in order; never inspects snapshot contents. | `ScreeningHistory` |
| **StepSequence** | Runs steps in order, stops after a failure, can replay from a recorded step. | `ScreeningPipeline` |

### 9.7 Collaborations

```mermaid
sequenceDiagram
    participant Seq as StepSequence
    participant Step as AuditedStep (ConcreteStep)
    participant Obj as Snapshotable
    participant Trail as AuditTrail
    loop each step in order (until a failure)
        Seq->>Step: execute(ctx)
        Step->>Step: checkPreconditions(ctx)
        Step->>Obj: createSnapshot(stepId)
        Obj-->>Step: Snapshot
        Step->>Trail: before(stepId, snapshot)
        Step->>Step: perform(ctx)
        Step->>Trail: after(StepRecord)
    end
    Note over Seq,Trail: Explain: compare consecutive snapshots + read each StepRecord
    Note over Seq,Trail: Replay from step k: restore snapshotBefore(k), run steps k … n
```

### 9.8 Consequences

| Benefit | Cost / liability |
|---------|------------------|
| **Guaranteed explainability** — every successful run has a snapshot before each step and a record after it; no step can forget. | **Storage** — one snapshot per step per subject; reduced by sharing immutable value objects between snapshots. |
| **Clear separation** of restorable state (snapshot) and evidence (record), which avoids the "snapshot contains the future" mistake. | **Two concepts to learn** instead of one; developers must know which data belongs where. |
| **Partial re-execution** — e.g. re-scoring from the Scoring step without repeating LLM calls for earlier steps. | **Redaction rules** must be designed per subject; a wrong rule could store sensitive data. |
| **Uniform failure handling** — failure records and fail-stop come for free. | **Less freedom** for concrete steps — they cannot change the skeleton (by design). |

### 9.9 Implementation notes

- Make `execute()` `final`; keep `perform()` free of history code.
- Snapshots are created by the subject itself (`createSnapshot`), so the subject decides what is safe to store; in ECSP the two snapshots before anonymization are **redacted** and cannot be restored.
- Take one extra snapshot after the last step so the effect of the last step can also be shown.
- Store step records even for failed steps — they explain why a result is missing.
- Snapshots and records are immutable Java records; the trail is append-only.

### 9.10 Sample code (generic form)

```java
public abstract class AuditedStep<C extends AuditContext> {

    public final void execute(C ctx) {                          // audit invariant: cannot be overridden
        Instant start = Instant.now();
        try {
            checkPreconditions(ctx);
            ctx.trail().before(id(), ctx.subject().createSnapshot(id()));
            StepResult result = perform(ctx);
            ctx.trail().after(StepRecord.success(id(), result.evidence(), since(start)));
        } catch (RuntimeException e) {
            ctx.trail().after(StepRecord.failure(id(), e.getMessage(), since(start)));
            ctx.halt(id());                                     // fail-stop
        }
    }

    protected abstract StepId id();
    protected abstract StepResult perform(C ctx);
    protected void checkPreconditions(C ctx) { }
}

public interface Snapshotable<S extends Snapshot> {
    S createSnapshot(StepId before);                             // may return a redacted snapshot
    void restore(S snapshot);
}

public final class StepSequence<C extends AuditContext> {
    private final List<AuditedStep<C>> steps;
    public void run(C ctx)                     { runFrom(0, ctx); }
    public void replayFrom(StepId k, C ctx)    {                 // e.g. re-score without earlier LLM calls
        ctx.subject().restore(ctx.trail().snapshotBefore(k));
        runFrom(indexOf(k), ctx);
    }
    private void runFrom(int i, C ctx) {
        for (int j = i; j < steps.size() && !ctx.isHalted(); j++) steps.get(j).execute(ctx);
    }
}
```

In ECSP these generic names map to the classes shown in PAT-01 and PAT-04: `AbstractPipelineFilter` = `AuditedStep`, `CandidateProfileBuilder` = `Snapshotable`, `ProfileMemento` = `Snapshot`, `StageRecord` = `StepRecord`, `ScreeningHistory` = `AuditTrail`, `ScreeningPipeline` = `StepSequence`.

### 9.11 Known uses and related patterns

- **Template Method** and **Memento** (GoF) — the two patterns it combines.
- **Command + Memento** (undo/redo) — also stores state around operations, but around user commands that are undone, not around a fixed sequence of steps that must be explained.
- **Event Sourcing** — stores every change as an event; Audited Step stores full snapshots at step boundaries instead, which keeps restoring simple at the cost of storage.
- **Decorator / Interceptor** — could add logging around a step, but can be left out of the wiring by mistake; Audited Step puts the audit into the class hierarchy so it cannot be left out.
- **Pipes and Filters** (POSA) — Audited Step is a way to make each filter of such a pipeline auditable and restartable.

### 9.12 Status

The pattern is defined in this document (Assignment 1). In Week 9 (task T-57, course bonus task "design your own original pattern") the team will refine it with evidence from the implementation — measured snapshot size, the replay used for re-scoring, and tests showing that a step cannot skip the audit.

---

## 10. Hybrid Pattern Combinations

The course covers pattern hybridization in Week 7 ("mixing patterns in layered systems"). ECSP combines patterns deliberately in five places:

| # | Combination | How they are combined | What the combination gives that each pattern alone does not |
|---|-------------|----------------------|-------------------------------------------------------------|
| H-1 | **Template Method + Memento** → **Audited Step (PAT-09)** | The template method takes the snapshot and writes the record; steps only do their work. | History recording that no step can skip; a team-defined pattern (§9). |
| H-2 | **Builder + Memento** | The Builder that assembles the profile is also the Memento's originator. | Snapshots of a *partially built* object; restoring a snapshot puts the builder back in the middle of construction, so re-scoring continues from there. |
| H-3 | **Decorator + Adapter** | A chain of decorators (PII guard → cache → retry) wraps a provider adapter, all behind `LlmClient`. | Privacy, caching and retry apply to any LLM vendor; changing the vendor changes only the innermost object. |
| H-4 | **Strategy + Singleton** | Strategies are looked up by name in one enum-singleton registry, accessed through an interface. | One consistent name → algorithm mapping for scoring, the settings page and the explanation, while staying testable. |
| H-5 | **Facade over Pipes and Filters** | `ScreeningService` hides the pipeline, history, registry and gateway behind four use-case methods. | The web layer stays thin; the pipeline can change without touching controllers. |

### How the patterns work together


```mermaid
flowchart TB
    subgraph AS["PAT-09 Audited Step — team-defined hybrid (Template Method + Memento)"]
        PIPE["StepSequence<br/>ScreeningPipeline"]
        TM["AuditedStep · Template Method<br/>AbstractPipelineFilter.process()"]
        CARE["AuditTrail · Memento Caretaker<br/>ScreeningHistory<br/>snapshots + StageRecords"]
    end
    SVC["Facade<br/>ScreeningService"] --> PIPE
    PIPE --> TM
    TM -- "1 · createMemento()" --> ORIG["Builder = Originator<br/>(Snapshotable in PAT-09)<br/>CandidateProfileBuilder"]
    TM -- "2 · saveBefore() / 4 · record()" --> CARE
    TM -- "3 · doProcess()" --> CONC["Concrete filters"]
    CONC -- "withXxx()" --> ORIG
    CONC -- "Parsing" --> OCR["Adapter<br/>TesseractOcrAdapter / PdfBox"]
    CONC -- "Scoring" --> REG["Singleton<br/>StrategyRegistry"]
    REG --> STR["Strategy<br/>LLM Rubric · Weighted · Must-Have"]
    CONC -- "LLM stages" --> DEC["Decorators<br/>PII guard → Cache → Retry"]
    STR -- "LLM Rubric" --> DEC
    DEC --> ADP["Adapter<br/>LLM provider (e.g. Claude)"]
    ORIG -- "build()" --> PROF["CandidateProfile<br/>(immutable)"]
    CARE -- "UC-04 explain / what-if" --> ORIG
```

Audited Step (Template Method + Memento) guarantees the order of operations and the history of every stage; Builder accumulates the results; Memento records the builder's state before every step while stage records keep each step's LLM inputs and outputs; Strategy decides how the score is computed; Adapter isolates LLM vendors and the OCR engine; Decorator adds privacy, caching and retry to every LLM call; Facade and Singleton keep access simple and consistent.

## 11. Document Task Matrix

| Task | Mustafa Çevik | Hüseyin Arda Tuz | Berkay Yıldız | Ali Şahin |
|------|:------:|:------:|:------:|:------:|
| Mapping matrix | C | C | C | **R** |
| PAT-01 Template Method | **R** | C | C | C |
| PAT-02 Builder | C | **R** | C | C |
| PAT-03 Strategy | C | C | **R** | C |
| PAT-04 Memento | C | C | C | **R** |
| PAT-07 Adapter | **R** | C | C | C |
| PAT-08 Decorator | C | **R** | C | C |
| Supporting patterns (Facade, Singleton) | C | C | **R** | C |
| PAT-09 Audited Step (team-defined pattern) | **R** | C | C | **R** |
| Hybrid combinations, collaboration diagram & review | C | **R** | C | C |

**R** = responsible, **C** = contributed / reviewed.
