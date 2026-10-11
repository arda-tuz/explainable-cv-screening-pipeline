# Project Definition Document (PDD)

**Project:** ECSP — Explainable CV Screening Pipeline
**Team:** Singleton — BİL482 Design Patterns, TOBB ETÜ
**Version:** 1.6 — 11 October 2026 (Week 4)

**Contributors to this document:** Mustafa Çevik, Hüseyin Arda Tuz, Berkay Yıldız, Ali Şahin

---

## Table of Contents

1. [Project Name](#1-project-name)
2. [Project Summary](#2-project-summary)
3. [Objectives](#3-objectives)
4. [Scope](#4-scope)
5. [Target Audience](#5-target-audience)
6. [Key Features](#6-key-features)
7. [Deliverables](#7-deliverables)
8. [Project Success Criteria](#8-project-success-criteria)
9. [Document Task Matrix](#9-document-task-matrix)

---

## 1. Project Name

**ECSP — Explainable CV Screening Pipeline**

## 2. Project Summary

Recruiters screening large numbers of job applications face two problems: decisions are influenced, often unconsciously, by personal attributes unrelated to the job (name, age, gender, photograph), and automated screening tools usually produce a score without any account of how it was reached.

ECSP is an LLM-powered screening system with a **Java 21 backend** in which every application passes through a fixed, ordered pipeline of filters: **parsing (with OCR for scanned CVs) → anonymization (name, age, gender, photo) → skill extraction → job-posting matching → scoring → justification generation**. A large language model (LLM), reached through a provider API, is the analytical core: it extracts skills from free-form CV text, judges how well a candidate's experience satisfies each requirement of a posting, scores the candidate against a rubric and writes the justification.

Two design decisions make this use of an LLM fairer and explainable. First, anonymization runs locally, before any LLM call, so the model is not given the protected attributes it removes. This reduces one important source of bias; it does not by itself guarantee a fair evaluation, because indirect signals (for example school names or career gaps) can remain, and final decisions stay with people. Second, the system saves the candidate profile's state before every stage and records, after every stage, what the stage did — including the prompt version, model and LLM response — so for any candidate it can answer, after the fact, *"why did this candidate receive this score?"*. The scoring method is interchangeable (LLM rubric scoring or deterministic alternatives), letting recruiters choose the evaluation policy for each posting. The project demonstrates how design patterns (Template Method, Strategy, Builder, Memento, Adapter, Decorator and others, plus the team-defined hybrid pattern Audited Step) produce a pipeline that keeps protected attributes away from evaluation, is explainable, provider-independent and easy to extend.

## 3. Objectives

| ID | Objective |
|----|-----------|
| OBJ-1 | Implement a six-stage screening pipeline in Java 21 in which every stage follows one common Template Method skeleton. |
| OBJ-2 | Read text-based PDFs directly and scanned PDFs/images through OCR (Turkish and English). |
| OBJ-3 | Remove name, age/birth date, gender indicators and photographs locally, before any data leaves the system. |
| OBJ-4 | Use an LLM API to extract skills, match them semantically against job requirements, score candidates and generate justifications. |
| OBJ-5 | Keep the system independent of a single LLM vendor: providers are interchangeable behind one Java interface. |
| OBJ-6 | Provide at least three interchangeable scoring strategies selectable per posting at runtime. |
| OBJ-7 | Build the candidate profile stage by stage with a Builder, and — with the team-defined Audited Step pattern — capture a Memento before and a record after each stage to answer "why this score?" queries. |

## 4. Scope

### In scope

- **Backend and all business logic in Java 21** (object-oriented, Spring Boot), exposing a REST API.
- A small **web front-end** for recruiters (React + TypeScript, four pages). The front-end only displays data and sends requests; it contains no screening, scoring or matching logic.
- Importing CVs as text-based PDF, scanned PDF, image (PNG/JPG) or plain text, in English and Turkish.
- **OCR** for scanned PDFs and images (Tesseract via Tess4J), used automatically when a file has no text layer.
- Defining job postings (title, description, required and preferred skills, minimum experience, scoring strategy).
- The six pipeline stages, for single applications and batches.
- **LLM integration** through a provider API: skill extraction, semantic matching, rubric-based scoring and justification generation, with structured (JSON) outputs validated against schemas.
- One LLM provider adapter (e.g. Anthropic Claude) behind a provider-independent Java interface, with response caching, retry and a PII guard on every outgoing request.
- Three scoring strategies: **LLM Rubric Scoring**, **Weighted Skill Match** and **Must-Have-First**.
- Snapshot history per candidate, stage-by-stage explanation and "what-if" re-scoring.
- Ranked result list per job posting; export of results and explanations as Markdown.
- Embedded H2 database (no separate database server).
- Unit, integration and acceptance tests (JUnit 5, with the LLM stubbed in unit tests).

### Stretch goals (only if the core is finished and tested by Week 10)

- A second LLM provider adapter (e.g. OpenAI).
- Parallel batch processing; PostgreSQL instead of H2; JSON export; Turkish UI translation.

The project is deliberately kept to this size so that every team member can explain every part of it.

### Out of scope

- Training or fine-tuning our own machine-learning models; the project uses hosted LLMs through their APIs.
- Handwritten CVs and OCR quality guarantees for very low-resolution scans.
- Business logic in TypeScript/JavaScript; the front-end is presentation only.
- User accounts with roles and authentication beyond a single shared access token.
- Integration with real applicant-tracking systems, job boards or e-mail.
- Interview scheduling, candidate communication and hiring decisions (ECSP ranks and explains; people decide).
- Legal certification of compliance with KVKK/GDPR (the design supports these principles but is not audited).

## 5. Target Audience

- **HR specialists / recruiters** who screen high volumes of applications and need a consistent, bias-reduced first pass.
- **Hiring managers and auditors** who must review or justify why a candidate was ranked where they were.
- **Candidates** (indirectly), who can receive a factual explanation of their evaluation.
- **Course staff and software engineering students**, as a reference for applying design patterns to an LLM-based system.

## 6. Key Features

| ID | Feature | Description |
|----|---------|-------------|
| KF-1 | Application import, parsing & OCR | Read PDF, image and TXT CVs; apply OCR when no text layer exists; split text into sections. |
| KF-2 | Local anonymization | Strip names, ages/birth dates, gendered words and titles, and photographs before any external call. |
| KF-3 | LLM skill extraction | The LLM returns a structured list of skills with the evidence sentence for each. |
| KF-4 | LLM semantic matching | The LLM judges, per requirement of the posting, whether and how strongly the candidate meets it (e.g. "Spring Boot" satisfies "Java backend experience"). |
| KF-5 | Pluggable scoring | LLM Rubric Scoring, Weighted Skill Match or Must-Have-First, chosen per posting. |
| KF-6 | Grounded justification | The LLM writes a readable explanation based only on the recorded match and score data. |
| KF-7 | Score explanation history | Inspect the state saved before each stage and the record of each stage (prompt, model, response); run what-if re-scoring (Audited Step, PAT-09). |
| KF-8 | Provider-independent LLM gateway | Switch LLM provider/model by configuration; caching, retry and PII guard apply to all providers. |
| KF-9 | Web interface & export | Recruiter web UI for postings, rankings and explanations; export to Markdown. |

## 7. Deliverables

| ID | Deliverable | Assignment |
|----|-------------|------------|
| D-1 | Project Definition Document (this document) | Assignment 1 — Week 4 |
| D-2 | Project Plan Document | Assignment 1 — Week 4 |
| D-3 | Software Requirements Specification | Assignment 1 — Week 4 |
| D-4 | Software Architecture Overview (diagram + explanation) | Assignment 1 — Week 4 |
| D-5 | Pattern–Use Case Mapping matrix with justifications | Assignment 1 — Week 4 |
| D-6 | Detailed design of one selected use case (UC-02) with its pattern application, and workshop presentation | Assignment 2 — Weeks 5–6 |
| D-7 | Finalized design and technologies; sprint review presentation | Assignment 3 — Week 8 |
| D-8 | Team-defined pattern Audited Step (PAT-09): defined in Assignment 1, refined with implementation evidence in Week 9 | Assignment 1 + bonus — Week 9 |
| D-9 | Source code (Java 21 backend, web front-end), prompt templates and JSON schemas, test suite and test report, in the GitHub repository | Weeks 5–11 |
| D-10 | Final project documentation, presentation and live demo | Final — Weeks 11–12 |

## 8. Project Success Criteria

| ID | Criterion |
|----|-----------|
| SC-1 | All four use cases (UC-01 … UC-04) are implemented and pass their acceptance tests (AT-01 … AT-10). |
| SC-2 | In a test set of 20 sample CVs (15 text-based, 5 scanned), no name, birth date/age, gendered title or photo appears in any anonymized text **or in any request sent to the LLM API** (verified from the request log). |
| SC-3 | For the 5 scanned CVs, OCR + extraction finds at least 85 % of the skills found from the text-based version of the same CV. |
| SC-4 | Every scored candidate has a justification and a complete history: a snapshot before each of the six stages plus a final one, and one stage record per stage (with prompt version, model and response for LLM stages). |
| SC-5 | A new scoring strategy, pipeline filter or LLM provider can be added by writing one new class (plus registration), without modifying existing pipeline classes. |
| SC-6 | Re-screening the same application with the same posting, strategy, model and prompt version returns the same score (via response caching and temperature 0). |
| SC-7 | On a labelled set of 10 CV–posting pairs, the LLM-based ranking agrees with the team's manual ranking for at least 80 % of pairwise comparisons. |
| SC-8 | At least 80 % of test users (classmates acting as recruiters) rate the explanations as "understandable" or better. |
| SC-9 | Unit-test line coverage of the Java backend core (pipeline, scoring, history) is at least 70 %. |

## 9. Document Task Matrix

| Task | Mustafa Çevik | Hüseyin Arda Tuz | Berkay Yıldız | Ali Şahin |
|------|:------:|:------:|:------:|:------:|
| Project name & summary | **R** | C | C | C |
| Objectives | C | **R** | C | C |
| Scope (in / out) | C | C | **R** | C |
| Target audience | C | C | C | **R** |
| Key features | **R** | C | C | C |
| Deliverables | C | **R** | C | C |
| Success criteria | C | C | **R** | C |
| Review & formatting | C | C | C | **R** |

**R** = responsible, **C** = contributed / reviewed.
