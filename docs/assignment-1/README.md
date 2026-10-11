# Assignment 1 — Project Output Package

**Course:** BİL482 Design Patterns — TOBB ETÜ, Fall 2026 (Dr. Çiğdem Avcı)
**Team:** Singleton
**Project:** ECSP — Explainable CV Screening Pipeline (LLM-powered, Java 21 backend)
**Version:** 1.6 — 11 October 2026 (Week 4)

| # | Document | ID prefix |
|---|----------|-----------|
| 1 | [Project Definition Document](01-Project-Definition-Document.md) | PDD |
| 2 | [Project Plan Document](02-Project-Plan-Document.md) | PPD |
| 3 | [Software Requirements Specification](03-Software-Requirements-Specification.md) | SRS |
| 4 | [Software Architecture Overview](04-Software-Architecture-Overview.md) | ARC |
| 5 | [Pattern–Use Case Mapping](05-Pattern-Use-Case-Mapping.md) | PAT |

The official submission is this folder in the team's GitHub repository, as required by the assignment; each member commits the parts listed under their name in the documents' task matrices. Copies for the team's Google Drive are in `pdf/` (read-only) and `docx/` (opens as an editable Google Doc). Mermaid diagrams render on GitHub automatically; PNG copies are in `diagrams/`.

## Technology summary

- **Backend & all business logic:** Java 21, Spring Boot 3, Maven
- **LLM:** one provider HTTP API (e.g. Anthropic Claude) behind the `LlmClient` interface
- **OCR:** Tesseract 5 via Tess4J · **PDF:** Apache PDFBox 3 · **DB:** H2 (embedded)
- **Front-end (presentation only):** React + TypeScript

## Traceability conventions

The same identifiers are used in design, code, and tests for the whole term.

| Prefix | Meaning | Example |
|--------|---------|---------|
| `UC-xx` | Use case | `UC-02` Screen Application |
| `FR-xx.y` | Functional requirement belonging to UC-xx | `FR-02.3` |
| `NFR-xx` | Non-functional requirement | `NFR-04` Reproducibility |
| `ARC-xx` | Architectural component | `ARC-08` LLM Gateway |
| `PAT-xx` | Design pattern application | `PAT-03` Strategy |
| `AT-xx` | Acceptance test | `AT-05` |
| `T-xx` | Implementation task = one small commit / pull request (PPD §11) | `T-23` CachingLlmClient |

Commit messages: `T-23 (UC-02): add CachingLlmClient`. Classes realising a use case carry a Javadoc tag (`@useCase UC-02`); tests are named after the use case (`UC02_ScreenApplicationTest`).

## Team

| Member | Owns | GitHub |
|--------|------|--------|
| Mustafa Çevik | UC-01 — pipeline core (Audited Step skeleton), parsing & OCR, anonymization | [@musticevik](https://github.com/musticevik) |
| Hüseyin Arda Tuz | UC-02 — builder, LLM gateway, skill extraction, REST API | [@arda-tuz](https://github.com/arda-tuz) |
| Berkay Yıldız | UC-03 — matching, scoring strategies, prompts | [@Berykay](https://github.com/Berykay) |
| Ali Şahin | UC-04 — memento history (Audited Step trail), justification, explanation, QA | [@alisahin181](https://github.com/alisahin181) |

## Revision notes — v1.6 (11 October 2026)

- Audited Step (PAT-09) shown in the diagrams: pattern collaboration diagram (grouped as one hybrid), architecture diagram (ARC-03, ARC-06), screening sequence diagram and the use case diagram.
- PAT-09 referenced wherever it is used: PAT-01 and PAT-04 sections, ARC component table and package structure, SRS FR-02.2, PDD OBJ-7 / KF-7, PPD roles, walkthrough plan and tasks T-03, T-04, T-47, T-48.

## Revision notes — v1.5 (11 October 2026)

- **PAT-09 Audited Step** added as the team-defined pattern — a hybrid of Template Method and Memento, written in the standard pattern template (intent, motivation, applicability, structure, participants, collaborations, consequences, implementation, sample code, related patterns) (PAT §9).
- **Hybrid Pattern Combinations** section added: five deliberate combinations H-1 … H-5 (PAT §10).
- References to PAT-09 added to the PDD, SRS traceability table and architecture decisions.

## Revision notes — v1.4 (11 October 2026)

| # | Review finding | Fix |
|---|----------------|-----|
| 1 | Milestones promised work scheduled for later weeks | Each phase now lists its task IDs; every milestone contains only tasks scheduled in or before its week (PPD §4). UC-01 completes in Week 10, not by the Week 8 sprint review. |
| 2 | First memento could fail; "before" snapshots claimed to hold LLM results | Memento (state *before* a stage) and `StageRecord` (outcome *after* a stage) separated; first snapshot handles "nothing extracted yet"; final snapshot after the last stage (PAT §5, ARC §4, SRS UC-04). |
| 3 | Template Method error handling incomplete | Validation, snapshot and processing all inside one error handler; a failed stage stops the remaining stages for that application only (PAT §2). |
| 4 | Scoring under-specified | Exact formulas, default weights, empty-preferred rule, range, rounding and tie-break defined (PAT §4, SRS UC-03). |
| 5 | JSON export both in and out of scope | Markdown export only in the core; JSON export is a stretch goal everywhere. |
| 6 | Submission channel unclear | GitHub is the official channel (assignment text); Drive holds copies only. |
| 7 | Over-strong claims; small diagram text | Fairness and offline claims softened; deterministic strategies described as re-scoring without new LLM calls; wide diagrams on landscape pages, architecture and sequence diagrams simplified. |
