# Software Requirements Specification (SRS)

**Project:** ECSP — Explainable CV Screening Pipeline
**Team:** Singleton — BİL482 Design Patterns, TOBB ETÜ
**Version:** 1.6 — 11 October 2026 (Week 4)

**Contributors to this document:** Mustafa Çevik, Hüseyin Arda Tuz, Berkay Yıldız, Ali Şahin

---

## Table of Contents

1. [Introduction](#1-introduction)
2. [Product Perspective](#2-product-perspective)
3. [Product Functions](#3-product-functions)
4. [User Characteristics](#4-user-characteristics)
5. [Constraints](#5-constraints)
6. [System Features (Use Case Based)](#6-system-features-use-case-based)
   - [6.1 Use Case Diagram](#61-use-case-diagram)
   - [6.2 UC-01 Submit and Anonymize Application](#62-uc-01-submit-and-anonymize-application)
   - [6.3 UC-02 Screen Application Against Job Posting](#63-uc-02-screen-application-against-job-posting)
   - [6.4 UC-03 Configure Scoring Strategy](#64-uc-03-configure-scoring-strategy)
   - [6.5 UC-04 Explain Candidate Score](#65-uc-04-explain-candidate-score)
7. [Non-Functional Requirements](#7-non-functional-requirements)
8. [External Interface Requirements](#8-external-interface-requirements)
9. [Requirements Traceability Summary](#9-requirements-traceability-summary)
10. [Document Task Matrix](#10-document-task-matrix)

---

## 1. Introduction

This document specifies the requirements of ECSP, an LLM-powered system that screens job applications through an ordered, explainable, bias-reducing pipeline. It defines the four core use cases (UC-01 … UC-04) that the design, implementation and tests will follow throughout the term.

**Definitions**

| Term | Meaning |
|------|---------|
| Application | One CV submitted for one job posting. |
| Filter / stage | One step of the pipeline: Parsing, Anonymization, Skill Extraction, Matching, Scoring, Justification. |
| Candidate profile | The structured data built up about an application as it passes the stages. |
| Snapshot | A saved copy of the candidate profile state taken immediately before a stage runs (Memento), plus one final snapshot after the last stage. |
| Stage record | An immutable record written immediately after a stage: status, duration, error if any, and — for LLM stages — prompt version, model, response and token usage. |
| Scoring strategy | An interchangeable algorithm that turns a match result into a 0–100 score. |
| Protected attributes | Name, age / birth date, gender indicators, photograph (plus contact data: e-mail, phone, address). |
| LLM | Large language model reached through a provider's HTTP API (e.g. Anthropic Claude, OpenAI). |
| LLM gateway | The backend component through which every LLM call passes (provider adapter + caching, retry, PII guard). |
| Prompt template | A versioned text file with placeholders, used to build an LLM request for one stage. |
| OCR | Optical character recognition; converts scanned pages/images into text. |

## 2. Product Perspective

ECSP is a **new, self-contained web application** developed as the term project of BİL482. It does not extend an existing system.

- The **backend** is written in **Java 21 (Spring Boot)** and contains all business logic: the pipeline, anonymization, OCR integration, LLM orchestration, scoring strategies, history and explanations. It exposes a REST/JSON API.
- The **front-end** is a React + TypeScript single-page application used by recruiters. It only displays data and calls the REST API; no screening, matching or scoring logic exists in TypeScript.
- **External systems:** one or more **LLM provider APIs** (HTTPS) and the local **Tesseract OCR engine** (through Tess4J). An embedded H2 database stores postings, applications, profiles and histories.

```mermaid
flowchart LR
    U(["Recruiter / Auditor<br/>(browser)"]) --> FE["Web front-end<br/>React + TypeScript<br/>(presentation only)"]
    FE -- "REST / JSON" --> BE["ECSP backend<br/>Java 21 · Spring Boot<br/>(all business logic)"]
    BE --> DB[("H2 database<br/>(embedded)")]
    BE --> OCR["Tesseract OCR<br/>(local, via Tess4J)"]
    BE -- "HTTPS, anonymized text only" --> LLM["LLM provider API<br/>(e.g. Claude)"]
```

## 3. Product Functions

- **F1** Import applications (single file or batch) for a selected job posting.
- **F2** Extract text from PDF/TXT directly and from scanned PDFs/images through OCR; split text into sections.
- **F3** Anonymize locally: remove name, age/birth date, gendered titles/pronouns, contact data and photographs.
- **F4** Extract skills with the LLM, each with an evidence quote from the CV.
- **F5** Match the candidate against each requirement of the posting with the LLM (semantic matching).
- **F6** Score the match with the strategy selected for the posting (LLM Rubric Scoring or deterministic strategies).
- **F7** Generate a grounded written justification with the LLM.
- **F8** Record a snapshot before each stage and a stage record after each stage (prompt version, model, response), and explain any score from that history; run what-if re-scoring.
- **F9** Rank applications per posting and export results/explanations as Markdown.
- **F10** Manage job postings and choose the LLM model by configuration.

## 4. User Characteristics

| User | Description | Skill level |
|------|-------------|-------------|
| HR Specialist (primary) | Creates postings, uploads applications, runs screenings, chooses scoring strategies. | Comfortable with web applications; no programming or AI knowledge assumed. |
| Hiring Manager / Auditor | Reviews rankings and asks why a candidate got a score. | Non-technical; uses the explanation page and exported reports. |
| Administrator (secondary) | Deploys the system, sets API keys, provider/model and spending limits. | Technical; edits configuration files and environment variables. |
| LLM Provider (external system actor) | Answers LLM requests sent by the backend. | — |

## 5. Constraints

- **Language for backend & business logic:** **Java 21**, object-oriented, built with Maven; framework Spring Boot 3. All domain classes, patterns and algorithms are implemented in Java.
- **Front-end:** React + TypeScript, limited to presentation (forms, tables, charts) and REST calls. TypeScript is not used anywhere else.
- **Course constraints:** design patterns must be applied visibly — at minimum Template Method, Strategy, Builder and Memento as described; the team defines a pattern of its own — Audited Step (PAT-09), a hybrid of Template Method and Memento.
- **LLM usage:** only through provider HTTP APIs; no model training. Temperature 0 and structured JSON output for every pipeline call. API keys are supplied via environment variables, never committed.
- **Privacy:** protected attributes must not reach the LLM or any stage after Anonymization, including stored snapshots and logs.
- **Input:** text-based PDF, scanned PDF, PNG/JPG, TXT; English and Turkish; max. 10 MB and 10 pages per file.
- **Data:** only synthetic sample CVs are used; no real personal data is stored in the repository.
- **Budget:** LLM spending capped as in the Project Plan (§9.2).
- **Schedule:** fixed by the course weeks — final submission in Week 11 (30 Nov 2026), presentation and demo in Week 12 (see Project Plan §4). **Team:** four members, equal workload.
- **Size:** the core scope is kept small enough that every member can explain every part; extra features are stretch goals (Project Plan §1).

## 6. System Features (Use Case Based)

### 6.1 Use Case Diagram

```mermaid
flowchart LR
    HR(["👤 HR Specialist"])
    HM(["👤 Hiring Manager / Auditor"])
    LLM(["⚙️ LLM Provider API<br/>«external system»"])

    subgraph ECSP["ECSP — Explainable CV Screening Pipeline"]
        UC1(["UC-01 Submit and Anonymize Application"])
        UC2(["UC-02 Screen Application Against Job Posting"])
        UC3(["UC-03 Configure Scoring Strategy"])
        UC4(["UC-04 Explain Candidate Score"])
        UCo(["Extract Text / OCR"])
        UCa(["Anonymize Profile"])
        UCs(["Capture Snapshot & Stage Record<br/>(Audited Step, PAT-09)"])
        UCl(["Call LLM"])
    end

    HR --- UC1
    HR --- UC2
    HR --- UC3
    HR --- UC4
    HM --- UC4

    UC1 -. "«include»" .-> UCo
    UC1 -. "«include»" .-> UCa
    UC1 -. "«include»" .-> UCs
    UC2 -. "«include»" .-> UC1
    UC2 -. "«include»" .-> UCs
    UC2 -. "«include»" .-> UCl
    UC4 -. "«extend»" .-> UC2
    UC4 -. "«include» (what-if)" .-> UCl
    UCl --- LLM
```

UC-02 includes UC-01 when the application has not yet been imported. UC-04 can be invoked after UC-02 has produced a score. "Capture Snapshot & Stage Record" is performed automatically before every stage (snapshot) and after every stage (stage record) by the team-defined Audited Step pattern (PAT-09). "Call LLM" always goes through the LLM gateway (anonymized data only).

### 6.2 UC-01 Submit and Anonymize Application

| Field | Description |
|-------|-------------|
| **ID / Title** | UC-01 — Submit and Anonymize Application |
| **Main Actor** | HR Specialist |
| **Goal** | Bring a candidate's CV — digital or scanned — into the system as structured, anonymized text that later stages (and the LLM) can evaluate without seeing protected attributes. |
| **Preconditions** | The target job posting exists. The file is PDF, PNG/JPG or TXT, at most 10 MB. |
| **Postconditions** | The application has an ID, a parsed and anonymized candidate profile, the text-extraction method (direct or OCR, with confidence) two redacted snapshots (before Parsing, before Anonymization) and the stage records of these two stages. Status is `ANONYMIZED` (or `NEEDS_REVIEW`). No raw personal data is stored in the profile, snapshots or logs. No data has been sent to the LLM yet. |

**Main flow**

1. The HR Specialist opens the posting in the web UI and uploads one or more CV files.
2. The backend validates file type, size and page count.
3. The system creates an application ID and starts building the candidate profile.
4. The system records a snapshot before the Parsing stage.
5. The Parsing filter extracts text: directly from the PDF text layer or TXT file; if the file is an image or a PDF page has no text layer, it renders the page at 300 DPI and runs **OCR** (Turkish + English), recording the OCR confidence.
6. The Parsing filter splits the text into sections (contact, education, experience, skills, other).
7. The system records a redacted snapshot before the Anonymization stage.
8. The Anonymization filter, **running locally in Java**, removes names, ages/birth dates, gendered titles and pronouns (TR/EN), e-mail addresses, phone numbers, addresses and photographs, replacing them with neutral tokens (e.g. `[CANDIDATE]`, `[EMAIL]`).
9. The system stores the anonymized profile and the UI shows the application ID and status `ANONYMIZED`.

**Alternative / exception flows**

- **2a.** Unsupported, oversized or unreadable file → error shown for that file; no application created; other files continue.
- **5a.** OCR confidence below the threshold (e.g. 60 %) → status `NEEDS_REVIEW`; the recruiter can view the extracted text and confirm or reject it.
- **5b.** No text can be obtained even with OCR → status `REJECTED_UNPARSEABLE`, reason recorded.
- **8a.** A protected-attribute pattern is detected but cannot be removed safely → status `NEEDS_REVIEW`; the application is excluded from LLM processing until confirmed.

**Functional requirements**

| ID | Requirement |
|----|-------------|
| FR-01.1 | The system shall accept PDF, PNG/JPG and TXT files, individually or in batches, through the web UI and the REST API. |
| FR-01.2 | The system shall use OCR automatically for images and for PDF pages without a text layer, in Turkish and English, and record the method and confidence. |
| FR-01.3 | The system shall split CV text into contact, education, experience, skills and other sections. |
| FR-01.4 | The system shall remove names, birth dates/ages, gendered titles and pronouns (EN/TR), contact data and embedded images, locally, before any LLM call. |
| FR-01.5 | The system shall never store raw protected attributes in the profile, any snapshot or the logs. |
| FR-01.6 | A failure in one file shall not stop processing of other files in a batch. |

### 6.3 UC-02 Screen Application Against Job Posting

| Field | Description |
|-------|-------------|
| **ID / Title** | UC-02 — Screen Application Against Job Posting |
| **Main Actor** | HR Specialist · **Secondary actor:** LLM Provider API |
| **Goal** | Obtain an evidence-based score, a justification and a ranking position for each application to a posting. |
| **Preconditions** | The posting exists with requirements and a scoring strategy. The application is `ANONYMIZED` (otherwise UC-01 is performed first). An LLM provider is configured. |
| **Postconditions** | The candidate profile is complete (skills with evidence, per-requirement match, score, justification) and immutable. A snapshot exists before every stage plus a final one, and a stage record exists for every stage, recording the prompt version, model and response used by LLM stages. The ranking is updated. Status is `SCORED`. |

**Main flow**

1. The HR Specialist starts screening for a posting (one application or all pending applications) in the web UI.
2. For each application, the system records a snapshot and runs **Skill Extraction**: the anonymized CV text is sent through the LLM gateway with the skill-extraction prompt; the LLM returns JSON (`skill`, `level`, `years`, `evidence`). The backend validates the JSON against the schema and drops any skill whose evidence quote does not appear in the CV text.
3. The system records a snapshot and runs **Matching**: the extracted skills, experience summary and posting requirements are sent to the LLM, which returns, per requirement, `met / partially met / not met`, a strength value (0–1) and a reason.
4. The system records a snapshot and runs **Scoring**, delegating to the posting's strategy (default: LLM Rubric Scoring, which asks the LLM to score each rubric criterion; the Java code validates ranges and computes the weighted total 0–100).
5. The system records a snapshot and runs **Justification**: the LLM writes a short explanation using only the recorded match and score data (matched/missing requirements, strongest evidence, strategy used).
   After each of steps 2–5 the system writes a stage record (status, duration, prompt version, model, response); after step 5 it saves a final snapshot. If any stage fails, the remaining stages are not run for that application.
6. The system builds the final, immutable candidate profile and stores it.
7. The UI shows the ranked list with scores and short justifications.
8. Optionally, the HR Specialist exports the ranking and justifications as Markdown.

**Alternative / exception flows**

- **1a.** Application not yet imported → UC-01 is performed first.
- **2a / 3a / 5a.** LLM returns invalid JSON → the gateway re-asks once with the validation error; if still invalid, the stage fails and the application is marked `LLM_INVALID_OUTPUT`.
- **2b.** LLM API timeout, HTTP 429 or 5xx → retry with back-off (max. 3 attempts); then status `LLM_UNAVAILABLE`; the batch continues; no partial score is stored.
- **2c.** The PII guard detects personal data in an outgoing request → the request is blocked, the application goes to `NEEDS_REVIEW`.
- **3b.** No skills extracted → Matching still runs; the justification states that no listed requirements were evidenced.

**Functional requirements**

| ID | Requirement |
|----|-------------|
| FR-02.1 | The system shall run the stages strictly in the order Skill Extraction → Matching → Scoring → Justification after UC-01. |
| FR-02.2 | Every stage shall follow the same processing skeleton (validate → snapshot → process → record), as defined by the Audited Step pattern (PAT-09). |
| FR-02.3 | Every LLM call shall go through the LLM gateway, use a versioned prompt template, temperature 0 and a JSON output schema. |
| FR-02.4 | Every extracted skill shall carry an evidence quote that exists in the anonymized CV text; others shall be discarded. |
| FR-02.5 | The match result shall state, per posting requirement, the verdict, strength and reason. |
| FR-02.6 | Each scored application shall have a score in [0, 100], per-criterion scores and a justification. |
| FR-02.7 | The system shall rank applications per posting by descending score and export rankings and justifications in Markdown. |
| FR-02.8 | LLM failures in one application shall not stop the batch, and no partial results shall be stored as a score. |

### 6.4 UC-03 Configure Scoring Strategy

| Field | Description |
|-------|-------------|
| **ID / Title** | UC-03 — Configure Scoring Strategy |
| **Main Actor** | HR Specialist |
| **Goal** | Choose, per posting, how match results are turned into scores, and adjust the strategy's parameters. |
| **Preconditions** | The posting exists. |
| **Postconditions** | The posting refers to the selected strategy with valid parameters. Subsequent screenings use it. Existing scores are unchanged unless re-screening is requested; each score records the strategy, parameters, model and prompt version that produced it. |

**Main flow**

1. The HR Specialist opens the posting's settings page; the system lists the available strategies with descriptions and parameters:
   - *LLM Rubric Scoring* (default) — the LLM scores each rubric criterion (e.g. required skills, depth of experience, relevant projects, education fit) on 0–10; Java computes the weighted total. Parameters: criteria and weights.
   - *Weighted Skill Match* — deterministic, no LLM call; score = 100 × (w_R·req + w_P·pref + w_E·exp), where req/pref are the average credits of required/preferred requirements (met 1, partially met 0.5, not met 0) and exp = min(1, relevant years ÷ minimum years). Default weights 0.60 / 0.25 / 0.15; if the posting has no preferred requirements, w_P is shared between w_R and w_E proportionally (0.80 / 0.20).
   - *Must-Have-First* — deterministic, no LLM call; 0 if any required requirement is "not met" (the reason names it), otherwise the Weighted Skill Match formula.
   - All results are in [0, 100], rounded to one decimal; equal scores are ranked by application ID. Exact rules: Pattern–Use Case Mapping §4.
2. The HR Specialist selects a strategy and optionally edits parameters.
3. The backend validates the parameters: weights are ≥ 0 and sum to exactly 100 %; the rubric has at least one criterion; the posting has at least one required requirement.
4. The system saves the selection to the posting.
5. The system asks whether existing applications should be re-screened; if yes, it restores each application's snapshot taken before Scoring and reruns only Scoring and Justification.

**Alternative / exception flows**

- **2a.** Unknown strategy → error listing valid strategies.
- **3a.** Invalid parameters → rejected with the rule explained; previous configuration kept.

**Functional requirements**

| ID | Requirement |
|----|-------------|
| FR-03.1 | The system shall provide at least three scoring strategies, at least one LLM-based and at least one deterministic. |
| FR-03.2 | The strategy shall be selectable per posting at runtime, without restarting or recompiling. |
| FR-03.3 | Adding a new strategy shall require only a new Java class and its registration, not changes to the pipeline. |
| FR-03.4 | Every stored score shall record the strategy, parameters, model and prompt version that produced it. |
| FR-03.5 | Re-screening after a strategy change shall reuse earlier stage results and rerun only Scoring and Justification. |

### 6.5 UC-04 Explain Candidate Score

| Field | Description |
|-------|-------------|
| **ID / Title** | UC-04 — Explain Candidate Score |
| **Main Actor** | Hiring Manager / Auditor (also HR Specialist) · **Secondary actor:** LLM Provider API (what-if only) |
| **Goal** | Answer "why did this candidate receive this score?" by showing how the profile changed at each stage and what the LLM was asked and answered. |
| **Preconditions** | The application has status `SCORED`, so its snapshots and stage records exist. |
| **Postconditions** | An explanation has been displayed or exported. Official score and history are unchanged (read-only, except what-if results which are kept separately). |

**Main flow**

1. The actor opens a candidate from the ranking page.
2. The system loads the snapshots and stage records in stage order.
3. For each stage, the system shows what the stage changed — the difference between the snapshot before it and the snapshot before the next stage (or the final snapshot) (e.g. "Text extracted via OCR, confidence 91 %"; "Skill Extraction found: Java (evidence: '…'), SQL, Docker"; "Matching: 4/5 required requirements met, missing: Kubernetes").
4. For LLM stages, the system shows from the stage record the prompt template and version, the model, and the structured response.
5. The system shows the scoring strategy, its parameters and the contribution of each criterion to the final score.
6. The system shows the final justification.
7. Optionally, the actor runs a **what-if**: restore the snapshot before Scoring, apply a different strategy (or model), and compare the result side by side; the result is not saved as the official score.
8. Optionally, the actor exports the explanation report.

**Alternative / exception flows**

- **2a.** Application not found or not yet scored → the system shows the current status and completed stages.
- **3a.** A snapshot is missing or corrupted → the gap is marked in the report and the application is flagged for re-screening.
- **7a.** LLM unavailable during what-if → only the deterministic strategies are offered (they re-use the stored match result and need no LLM call).

**Functional requirements**

| ID | Requirement |
|----|-------------|
| FR-04.1 | The system shall store one snapshot before each of the six stages and one after the last stage, and one stage record after each stage, for every screened application. |
| FR-04.2 | The system shall display stage-by-stage differences between consecutive snapshots together with each stage's record. |
| FR-04.3 | Snapshots and stage records shall be immutable; stage records of LLM stages shall include prompt version, model and response. |
| FR-04.4 | The pre-anonymization snapshot shall contain only a redacted summary, no raw personal data. |
| FR-04.5 | What-if comparisons shall not overwrite the official score or history. |

## 7. Non-Functional Requirements

| ID | Category | Requirement |
|----|----------|-------------|
| NFR-01 | Usability | A first-time recruiter can create a posting, upload CVs and see a ranking within 5 minutes without training. Justifications use plain language (target: ≥ 80 % "understandable", SC-8). Error messages state the cause and the next step. The UI is in English (Turkish translation is a stretch goal); CVs may be Turkish or English. |
| NFR-02 | Performance | Excluding LLM response time, backend processing of one application is under 2 s (OCR: under 5 s per page). End-to-end screening of one application completes in under 45 s; a batch of 20 applications completes in under 15 min with sequential processing (parallel processing is a stretch goal). Opening an explanation takes under 1 s (no LLM call). |
| NFR-03 | Portability | Backend runs unchanged on Windows, macOS and Linux with Java 21 as one executable JAR or a Docker image; front-end runs in current Chrome, Firefox, Edge and Safari. UTF-8 and Turkish characters are handled everywhere. The LLM model can be changed by configuration; a new provider needs only one new adapter class. |
| NFR-04 | Reliability — reproducibility | Same application, posting, strategy, model and prompt version always yield the same score and justification (temperature 0 + response cache). |
| NFR-05 | Reliability — fault tolerance | LLM timeouts/rate limits are retried with back-off; a failure in one application or stage does not stop a batch; results are written in a transaction so a crash never leaves a partial score. When the LLM is unavailable, already matched applications can still be re-scored with the deterministic strategies; screening new applications requires the LLM. |
| NFR-06 | Privacy & security | Protected attributes never appear in LLM requests, logs, snapshots or exports; a PII guard checks every outgoing LLM request. CV text is passed to the LLM as delimited data and cannot change instructions (prompt-injection defence). API keys are read from environment variables. |
| NFR-07 | Maintainability | Business logic only in Java; new filters, strategies and LLM providers are added without modifying existing pipeline classes (Open/Closed); prompts are versioned files; backend core coverage ≥ 70 %. |
| NFR-08 | Cost | Average LLM cost per screened application stays under 0.05 USD; total spending stays within the project budget. |

## 8. External Interface Requirements

### 8.1 User Interfaces (web front-end, presentation only)

| Page | Purpose | Use case |
|------|---------|----------|
| Postings | List/create job postings | UC-02, UC-03 |
| Upload | Drag-and-drop CV upload, per-file status (incl. OCR / `NEEDS_REVIEW`) | UC-01 |
| Ranking | Ranked candidates with score and one-line justification; start screening; export | UC-02 |
| Posting settings | Choose scoring strategy and parameters; trigger re-screening | UC-03 |
| Candidate explanation | Stage timeline, evidence, LLM prompt/response view, what-if comparison | UC-04 |

### 8.2 REST API (Java backend)

| Method & path | Purpose | Use case |
|---------------|---------|----------|
| `POST /api/postings/{id}/applications` (multipart) | Upload and anonymize CVs | UC-01 |
| `POST /api/postings/{id}/screenings` | Screen one or all pending applications | UC-02 |
| `GET /api/postings/{id}/ranking` | Ranked results | UC-02 |
| `GET /api/strategies` · `PUT /api/postings/{id}/strategy` | List / set scoring strategy | UC-03 |
| `GET /api/applications/{id}/explanation` | Stage-by-stage explanation | UC-04 |
| `POST /api/applications/{id}/what-if` | What-if re-scoring | UC-04 |
| `GET /api/postings/{id}/export` | Markdown export | UC-02 |

### 8.3 Software Interfaces

| Interface | Usage |
|-----------|-------|
| LLM provider HTTPS API (core: one provider, e.g. Anthropic Messages API) | Skill extraction, matching, rubric scoring, justification; JSON output. Accessed only through a provider adapter. |
| Tesseract 5 via Tess4J | OCR of scanned pages and images (`eng`, `tur`). |
| Apache PDFBox 3 | PDF text extraction, image detection, page rendering for OCR. |
| H2 embedded database (JPA/Hibernate) | Persistence of postings, applications, profiles, snapshots, LLM response cache. |
| Jackson | JSON for API, LLM payloads, schema validation, exports. |

### 8.4 Communication Interfaces

HTTPS between browser and backend and between backend and LLM providers. No other network communication.

## 9. Requirements Traceability Summary

| Use case | Functional requirements | Acceptance tests | Architecture components (ARC) | Primary pattern | Supporting patterns |
|----------|------------------------|------------------|-------------------------------|-----------------|---------------------|
| UC-01 | FR-01.1 – FR-01.6 | AT-01 – AT-04 | ARC-01, ARC-02, ARC-03, ARC-04, ARC-06, ARC-07, ARC-09 | PAT-01 | PAT-02, PAT-04, PAT-05, PAT-07, PAT-09 |
| UC-02 | FR-02.1 – FR-02.8 | AT-05 – AT-07 | ARC-01 … ARC-08 | PAT-01, PAT-02 | PAT-03, PAT-04, PAT-05, PAT-07, PAT-08, PAT-09 |
| UC-03 | FR-03.1 – FR-03.5 | AT-08 | ARC-01, ARC-02, ARC-05, ARC-06, ARC-07, ARC-08 | PAT-03 | PAT-04, PAT-05, PAT-06 |
| UC-04 | FR-04.1 – FR-04.5 | AT-09, AT-10 | ARC-01, ARC-02, ARC-04, ARC-06, ARC-07, ARC-08 | PAT-04, PAT-09 | PAT-01, PAT-02, PAT-03, PAT-05 |

## 10. Document Task Matrix

| Task | Mustafa Çevik | Hüseyin Arda Tuz | Berkay Yıldız | Ali Şahin |
|------|:------:|:------:|:------:|:------:|
| Introduction, product perspective & functions | C | **R** | C | C |
| User characteristics & constraints | C | C | **R** | C |
| Use case diagram | C | **R** | C | C |
| UC-01 specification | **R** | C | C | C |
| UC-02 specification | C | **R** | C | C |
| UC-03 specification | C | C | **R** | C |
| UC-04 specification | C | C | C | **R** |
| Non-functional & interface requirements | **R** | C | C | C |
| Traceability summary & review | C | C | C | **R** |

**R** = responsible, **C** = contributed / reviewed.
