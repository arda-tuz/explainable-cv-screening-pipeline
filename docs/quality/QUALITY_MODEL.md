# ECSP product quality model

- **Document status:** Proposed quality view; product acceptance is not implied.
- **Assessment status:** `NOT_EVALUATED` — all constraints below; no execution evidence is claimed by this documentation change.
- **Inspected source:** [arda-tuz/explainable-cv-screening-pipeline@f8ff777b9342](https://github.com/arda-tuz/explainable-cv-screening-pipeline/tree/f8ff777b93429a9e5f26068ed76db5514e47adba) (`main`)
- **Source commit / tree:** `f8ff777b93429a9e5f26068ed76db5514e47adba` / `d33c1b38f65a2aa2a2b35f1ab7a6ade22ae51219`
- **Prepared:** 2026-12-24
- **Navigation:** [README](../../README.md)

## Purpose and current maturity

A quality view of the explainable CV-screening product: import/anonymization, six-stage screening, scoring, explanation, persistence and the web UI. It maps the existing product specification to measurable quality attributes without creating a second requirements baseline.

The repository contains Java backend modules, a TypeScript UI, synthetic-corpus tooling and automated tests. This is an implemented course/research product; the presence of tests does not establish their latest result. No build, live model call, user study or performance evaluation was run for this document. No hiring suitability, absence of discrimination, production readiness or fairness result is asserted.

## Source precedence and related work

[bil482-spec.md](../bil482-spec.md) version 2.53 remains the self-contained normative product specification. Its owning sections and current decision/refinement precedence override older summary wording. This quality view preserves SC-1..SC-9, NFR-01..NFR-08, AT-01..AT-10 and referenced acceptance rules; it does not require the specification to depend on this file. In particular, cache replay is the reproducibility contract, no temperature parameter is sent under DEC-LLM-TEMP, the API key is read only from .apikey under OD-8, and development/test/runtime remain in the existing dev container. This document does not restore retired agent files, a committed test-report template, CI or an application runtime image.

No open pull request was returned for this repository at the inspected head. This file adds product quality documentation and a README navigation link; it does not change the existing work allocation or owner decisions.

## Quality-model tailoring and interpretation

This is an original project-specific tailoring inspired by the public descriptions of [ISO/IEC 25010:2023](https://www.iso.org/standard/78176.html) and [ISO/IEC 25023:2016](https://www.iso.org/standard/35747.html). It neither reproduces the standards nor asserts conformity. The attributes below select the product's relevant concerns; they do not claim exhaustive coverage of a standard. Acceptance values come from the repository or an explicitly proposed protocol, not from invented ISO thresholds.

Provenance labels are independent of outcomes: **existing** means a cited source already states the condition (including its original draft status); **proposed** is a new measurable target requiring the normal project review; **calibration-required** means the workload, threshold or reference needs a justified protocol before an acceptance judgement. A linked test is evidence of available verification code, not a passing result. **PLANNED** explicitly identifies a check whose result is not supplied.

## Quality attributes

| ID | Attribute | Criticality | Project rationale |
| --- | --- | --- | --- |
| <a id="ecsp-qa-01"></a>ECSP-QA-01 | Privacy and controlled data boundaries | Critical | Candidate attributes must not leak through anonymized text, outbound requests, stored artifacts or secondary channels; deleting all useful content is not a valid privacy pass. |
| <a id="ecsp-qa-02"></a>ECSP-QA-02 | Functional and evidence correctness | Critical | Scores and extracted skills require valid contracts and supported evidence; what-if operations must preserve the official result. |
| <a id="ecsp-qa-03"></a>ECSP-QA-03 | History integrity and explainability | High | Every official score needs its six-stage trail and a usable explanation, including missing-stage or failure states. |
| <a id="ecsp-qa-04"></a>ECSP-QA-04 | Reproducibility and fault recovery | High | Cached repeatability, failure isolation and atomic scoring must be distinguished from stochastic fresh-provider behavior. |
| <a id="ecsp-qa-05"></a>ECSP-QA-05 | Efficiency and cost accountability | High | Existing latency/cost budgets need their prescribed workload, timing boundary and complete paid-attempt accounting. |
| <a id="ecsp-qa-06"></a>ECSP-QA-06 | Evaluation validity and human interpretability | High | Synthetic recall/ranking and classroom comprehension measure limited objectives, not fair or valid employment decisions. |
| <a id="ecsp-qa-07"></a>ECSP-QA-07 | Accessibility and interaction quality | High | All core workflows, status/error states and explanations need operable and readable UI behavior. |
| <a id="ecsp-qa-08"></a>ECSP-QA-08 | Maintainability and architectural boundaries | High | The product's extension points, Java business-logic boundary and core coverage gate must survive change. |
| <a id="ecsp-qa-09"></a>ECSP-QA-09 | Portability and configuration safety | High | The supported dev-container/browser environment and secret handling must fail clearly without claiming untested deployment portability. |

## Measurable quality constraints

### ECSP-QC-01

- **Attributes and trace:** [ECSP-QA-02](#ecsp-qa-02). [bil482-spec.md](../bil482-spec.md): SC-1, AT-01..AT-10, §18.11.1; API contract §15
- **Metric, unit and scope:** Acceptance-method outcomes and API/schema mismatch count; four use cases at the same release commit.
- **Acceptance condition:** All specified acceptance methods pass, including the refined AT-02/AT-10 variants; public contract mismatches = 0. Overall acceptance keeps the SRS distinction: SC-1..SC-6 must pass; SC-7..SC-9 are measured/reported, with SC-9 additionally enforced by the build gate.
- **Threshold provenance:** existing — SRS acceptance rules.
- **Verification and evidence:** Existing [OpenApiContractTest](../../backend/ecsp-app/src/test/java/tr/edu/etu/singleton/ecsp/api/OpenApiContractTest.java) and [UC02_ScreenApplicationTest](../../backend/ecsp-app/src/test/java/tr/edu/etu/singleton/ecsp/e2e/ui/UC02_ScreenApplicationTest.java), plus the SRS §18 test inventory. Verification is PLANNED for this baseline; inspect actual Surefire results from the prescribed dev-container build, not file counts.
- **Responsible roles:** Product acceptance reviewer; backend/frontend maintainers.
- **Current result:** `NOT_EVALUATED`.

### ECSP-QC-02

- **Attributes and trace:** [ECSP-QA-01](#ecsp-qa-01). [bil482-spec.md](../bil482-spec.md): SC-2, NFR-06, AT-03/10, §18.10.3, §18.11.2
- **Metric, unit and scope:** FAIL-class synthetic-canary hits per specified channel; positive-control detection (%); retained mustExtract surface forms (%).
- **Acceptance condition:** Zero FAIL-class hits across all ten prescribed channel groups. Before interpreting zero hits, positive control detects ≥95% of applicable text-layer FAIL canaries and the planted request control hits. Utility retention ≥98% for the specified text-layer/office forms; section headings and ordinary-name-word cases survive. Review/informational hits remain separately reported.
- **Threshold provenance:** existing — scoped SRS canary oracle; no universal no-PII guarantee.
- **Verification and evidence:** Existing [SC02_NoPiiReachesLlmTest](../../backend/ecsp-app/src/test/java/tr/edu/etu/singleton/ecsp/e2e/api/SC02_NoPiiReachesLlmTest.java) and [PrivacyGate](../../backend/ecsp-domain/src/main/java/tr/edu/etu/singleton/ecsp/anonymization/PrivacyGate.java). Run the prescribed fake-provider sweep and separate live EvalRunner leak procedure. Candidate-origin and static-prompt exceptions stay exactly as specified; no CV content is copied into this model.
- **Responsible roles:** Privacy-boundary maintainer; independent privacy/test reviewer.
- **Current result:** `NOT_EVALUATED`.

### ECSP-QC-03

- **Attributes and trace:** [ECSP-QA-02](#ecsp-qa-02), [ECSP-QA-06](#ecsp-qa-06). [bil482-spec.md](../bil482-spec.md): SC-3, DEC-DATA, §18.11.3
- **Metric, unit and scope:** Skill micro recall and per-CV recall (ratio); five generated image-only PDFs CV07..CV11, with text-layer CV01..CV06 as a reported control.
- **Acceptance condition:** Micro recall ≥0.85 and each image-only CV recall ≥0.70 under the specified canonical/alias matcher. With three runs, use the prescribed mean micro and per-CV figures and report every run. Text-layer control is mandatory; fake-provider regression and live-model evaluation are separate results.
- **Threshold provenance:** existing — SC-3 redefinition.
- **Verification and evidence:** Existing [SC03_OcrSkillRecallTest](../../backend/ecsp-app/src/test/java/tr/edu/etu/singleton/ecsp/e2e/api/SC03_OcrSkillRecallTest.java) measures the lexicon fake path. The live EvalRunner procedure in §18.11.3 is PLANNED unless its revision-matched artifacts are supplied. Do not label a fake-provider pass as measured live extraction quality.
- **Responsible roles:** Evaluation maintainer; independent methods reviewer.
- **Current result:** `NOT_EVALUATED`.

### ECSP-QC-04

- **Attributes and trace:** [ECSP-QA-02](#ecsp-qa-02), [ECSP-QA-01](#ecsp-qa-01). [bil482-spec.md](../bil482-spec.md): AT-02/05/08, FR-04.5, DEC-OCR-GATE, evidence checks §11
- **Metric, unit and scope:** Invalid score/schema/unsupported evidence acceptance count; unauthorized screening of review-gated imports; official-result changes caused by what-if.
- **Acceptance condition:** Accepted scores remain in the specified 0..100 range with valid criterion contracts; unsupported skill evidence is rejected or corrected according to the existing verifier. Required OCR/degraded-mode review cannot be bypassed. What-if changes to official score/history = 0; must-have failure produces the specified zero with a reason.
- **Threshold provenance:** existing — product contracts.
- **Verification and evidence:** Existing [SkillEvidenceVerifier](../../backend/ecsp-domain/src/main/java/tr/edu/etu/singleton/ecsp/pipeline/filters/SkillEvidenceVerifier.java), [skill schema](../../backend/ecsp-infrastructure/src/main/resources/schemas/skill-extraction.v1.schema.json), [UC02_ScreenApplicationTest](../../backend/ecsp-app/src/test/java/tr/edu/etu/singleton/ecsp/e2e/ui/UC02_ScreenApplicationTest.java) and [UC04_ExplainCandidateScoreTest](../../backend/ecsp-app/src/test/java/tr/edu/etu/singleton/ecsp/e2e/ui/UC04_ExplainCandidateScoreTest.java). PLANNED: execute their positive/negative cases and review required human-confirmation states.
- **Responsible roles:** Pipeline/scoring maintainer; product acceptance reviewer.
- **Current result:** `NOT_EVALUATED`.

### ECSP-QC-05

- **Attributes and trace:** [ECSP-QA-03](#ecsp-qa-03). [bil482-spec.md](../bil482-spec.md): SC-4, AT-09/10, §18.11.4
- **Metric, unit and scope:** Snapshot/stage-record count per SCORED application's official run; missing justification/LLM metadata count.
- **Acceptance condition:** Every scored official run has seven snapshots and six completed stage records; LLM records include the prescribed prompt/version/model/response data and the justification exists. Pre-anonymization views remain redacted; missing or failed stages are visible rather than fabricated.
- **Threshold provenance:** existing — SC-4.
- **Verification and evidence:** Existing [SC02_NoPiiReachesLlmTest](../../backend/ecsp-app/src/test/java/tr/edu/etu/singleton/ecsp/e2e/api/SC02_NoPiiReachesLlmTest.java) includes the application sweep; [UC04_ExplainCandidateScoreTest](../../backend/ecsp-app/src/test/java/tr/edu/etu/singleton/ecsp/e2e/ui/UC04_ExplainCandidateScoreTest.java) covers explanation behavior. PLANNED: inspect official-run counts and redaction in revision-matched reports.
- **Responsible roles:** History/persistence maintainer; test reviewer.
- **Current result:** `NOT_EVALUATED`.

### ECSP-QC-06

- **Attributes and trace:** [ECSP-QA-04](#ecsp-qa-04). [bil482-spec.md](../bil482-spec.md): SC-6, NFR-04, AT-06, DEC-LLM-TEMP, §18.11.6
- **Metric, unit and scope:** Score/justification JSON differences and new provider request count for repeat input under the same cache identity.
- **Acceptance condition:** Cached replay: identical score and justification JSON, zero additional provider requests, servedFromCache=true on all applicable calls. Cache-off runs report score spread and are not required to be perfectly deterministic. The retired temperature-0 wording is not reinstated.
- **Threshold provenance:** existing — refined cache contract.
- **Verification and evidence:** Existing [UC02_ScreenApplicationTest](../../backend/ecsp-app/src/test/java/tr/edu/etu/singleton/ecsp/e2e/ui/UC02_ScreenApplicationTest.java); SRS E2E-06 is the replay oracle. PLANNED: replay with a fixed model/prompt/strategy/application/posting key and compare provider journal; report cache-off spread separately.
- **Responsible roles:** Gateway/cache maintainer; evaluation reviewer.
- **Current result:** `NOT_EVALUATED`.

### ECSP-QC-07

- **Attributes and trace:** [ECSP-QA-04](#ecsp-qa-04). [bil482-spec.md](../bil482-spec.md): NFR-05, AT-07, DEC-LLM-ERRORS, §18.11.10
- **Metric, unit and scope:** Retry attempts, backoff durations, partial-score count and remaining-job outcome under prescribed transient, budget, auth and crash cases.
- **Acceptance condition:** Transient errors: at most three total attempts, default 1 s then 2 s backoff ±20% jitter, retry-after honored only within 30 s. Spend-limit/auth/nonretryable errors are not retried; budget exhaustion aborts remaining items per policy. Partial official scores = 0. Restart marks unfinished jobs failed/retryable as specified; automatic resume is not implied.
- **Threshold provenance:** existing — refined failure policy.
- **Verification and evidence:** Existing [LlmFailurePolicyTest](../../backend/ecsp-app/src/test/java/tr/edu/etu/singleton/ecsp/e2e/api/LlmFailurePolicyTest.java) and [RestartRecoveryTest](../../backend/ecsp-app/src/test/java/tr/edu/etu/singleton/ecsp/e2e/api/RestartRecoveryTest.java). PLANNED: run injected provider outcomes and crash/restart cases with recorded transaction/job states.
- **Responsible roles:** Gateway/persistence maintainer; reliability reviewer.
- **Current result:** `NOT_EVALUATED`.

### ECSP-QC-08

- **Attributes and trace:** [ECSP-QA-05](#ecsp-qa-05). [bil482-spec.md](../bil482-spec.md): NFR-02, ST-7, §18.11.10
- **Metric, unit and scope:** Backend/OCR/application/batch/explanation durations; units s or min with the SRS timing boundary.
- **Acceptance condition:** Preserve <2 s backend processing excluding LLM, OCR <5 s/page, <45 s per application, <15 min for 20 sequential applications and explanation <1 s without an LLM request. ST-7 uses the warm second API call, specified UI visibility boundary and fake-provider checks; live application timing sums official stage durations and excludes queue wait. Fake and live results stay separate.
- **Threshold provenance:** existing — NFR-02/ST-7; environment must be recorded.
- **Verification and evidence:** Existing [UC04_ExplainCandidateScoreTest](../../backend/ecsp-app/src/test/java/tr/edu/etu/singleton/ecsp/e2e/ui/UC04_ExplainCandidateScoreTest.java) and §18 ST-7 suite; live EvalRunner metrics --sync is PLANNED. Report hardware/container revision, page count, cold/warm state, sample count and workload; do not replace current budgets with invented P95 thresholds.
- **Responsible roles:** Performance/evaluation maintainer; acceptance reviewer.
- **Current result:** `NOT_EVALUATED`.

### ECSP-QC-09

- **Attributes and trace:** [ECSP-QA-05](#ecsp-qa-05). [bil482-spec.md](../bil482-spec.md): NFR-08, DEC-OPS-13, §1.9, §18.11.10
- **Metric, unit and scope:** Mean costUsd per screened application (USD) over the specified 20-file live workload; paid-attempt accounting completeness.
- **Acceptance condition:** Mean recorded application cost <0.05 USD. Preserve the existing owner budget/Console limit rules (200 USD project budget; 150 USD/month shared workspace limit) and optional, unset-by-default application guard; this document does not claim to verify provider configuration. Paid attempts, corrections and usage are accounted for; cache replay adds no new provider charge.
- **Threshold provenance:** existing — SRS cost policy; prices/configuration need current evidence.
- **Verification and evidence:** PLANNED: prescribed live evaluation totals and request logs with pricing/configuration revision, failed/corrected attempts and cache status; [LlmFailurePolicyTest](../../backend/ecsp-app/src/test/java/tr/edu/etu/singleton/ecsp/e2e/api/LlmFailurePolicyTest.java) covers budget-exhaustion behavior, not a measured average cost.
- **Responsible roles:** Cost/configuration owner; evaluation maintainer.
- **Current result:** `NOT_EVALUATED`.

### ECSP-QC-10

- **Attributes and trace:** [ECSP-QA-06](#ecsp-qa-06). [bil482-spec.md](../bil482-spec.md): SC-7, §18.11.7
- **Metric, unit and scope:** Within-posting pairwise ranking agreement ratio; two five-CV groups, 20 comparisons, three cache-off runs.
- **Acceptance condition:** Existing target ≥0.80; system ties receive no concordance credit. Report each run and mean, specified Wilson interval and tie-aware diagnostics. The official cached figure follows the SRS five-percentage-point selection rule. This is measured/reported under overall acceptance, not proof of fair or valid employment selection.
- **Threshold provenance:** existing — SC-7 evaluation target.
- **Verification and evidence:** PLANNED: existing EvalRunner metrics procedure against the frozen synthetic labels, one configured model and versioned prompts. No real CVs, labels or participant content are introduced into this document.
- **Responsible roles:** Evaluation maintainer; independent methods reviewer.
- **Current result:** `NOT_EVALUATED`.

### ECSP-QC-11

- **Attributes and trace:** [ECSP-QA-06](#ecsp-qa-06), [ECSP-QA-03](#ecsp-qa-03). [bil482-spec.md](../bil482-spec.md): SC-8, NFR-01, §18.11.8/10
- **Metric, unit and scope:** Share of users with median Q1 ≥4 over three explanations; optional first-task time (min).
- **Acceptance condition:** Existing target share ≥0.80 with the specified 20–25 classroom participants, balanced presentation and analysis. Report Wilson interval and validity limits. Optional task-0 median <5 min with five participants remains the stated usability check; simulated users or automated UI passage do not satisfy the human result.
- **Threshold provenance:** existing — SC-8/NFR-01 protocol.
- **Verification and evidence:** PLANNED: consented study using synthetic cached examples and the existing questionnaire/analysis protocol; no new survey answers or personal data collected here. Preserve the distinction between measured/reported SC-8 and automated accessibility checks.
- **Responsible roles:** Usability study lead; independent methods reviewer.
- **Current result:** `NOT_EVALUATED`.

### ECSP-QC-12

- **Attributes and trace:** [ECSP-QA-07](#ecsp-qa-07). [bil482-spec.md](../bil482-spec.md): FE-AC-14, AX-1..AX-4, §18.12
- **Metric, unit and scope:** axe violation count across the prescribed UI-state × viewport matrix; keyboard completion, horizontal overflow and reduced-motion checks.
- **Acceptance condition:** Zero violations for the configured WCAG rule tags in every specified state at 1280×800 and 390×844; no horizontal overflow at 390 px, visible keyboard focus, text-bearing status badges and stopped ecsp-spin under reduced motion. Human visual checks VC-1..VC-7 and keyboard workflow remain required; an axe pass alone is not full accessibility compliance.
- **Threshold provenance:** existing — SRS accessibility scope.
- **Verification and evidence:** Existing [AccessibilityAndVisualTest](../../backend/ecsp-app/src/test/java/tr/edu/etu/singleton/ecsp/e2e/ui/AccessibilityAndVisualTest.java); degraded drawer uses the separately specified degraded-mode test. PLANNED: run the complete state matrix and perform the human screenshot/keyboard review at the evaluated revision.
- **Responsible roles:** Frontend maintainer; accessibility/visual reviewer.
- **Current result:** `NOT_EVALUATED`.

### ECSP-QC-13

- **Attributes and trace:** [ECSP-QA-08](#ecsp-qa-08). [bil482-spec.md](../bil482-spec.md): SC-5, NFR-07, §18.11.5, architecture rules §3/18
- **Metric, unit and scope:** Changed production-file count for the specified strategy extension drill; architectural violation count.
- **Acceptance condition:** The prescribed new-strategy drill changes exactly the new class and one registry file and passes the build. Pipeline-filter extension honestly includes a Stage constant and assembly registration, as refined by the SRS. Architecture violations = 0; no blanket rule suppression or migration of business logic to TypeScript.
- **Threshold provenance:** existing — refined SC-5 and architectural constraints.
- **Verification and evidence:** Existing [ArchitectureRulesTest](../../backend/ecsp-app/src/test/java/tr/edu/etu/singleton/ecsp/ArchitectureRulesTest.java). PLANNED: the SRS throwaway strategy drill and expected-violation drills; source inspection alone is not a successful build.
- **Responsible roles:** Architecture/backend maintainer; independent architecture reviewer.
- **Current result:** `NOT_EVALUATED`.

### ECSP-QC-14

- **Attributes and trace:** [ECSP-QA-08](#ecsp-qa-08). [bil482-spec.md](../bil482-spec.md): SC-9, NFR-07, §18.9, CG-1/2
- **Metric, unit and scope:** Merged JaCoCo LINE coverage ratio for pipeline/scoring/history core and each prescribed package.
- **Acceptance condition:** Bundle ≥0.70; each of pipeline, pipeline.filters, scoring and history ≥0.50. Missing merged data fails closed unless tests are intentionally skipped under the existing rule. Expired bootstrap zero-threshold exceptions are not reintroduced. A >2 percentage-point drop needs its existing PR explanation; assertion-free execution is not adequate test quality.
- **Threshold provenance:** existing — actual Maven thresholds and SRS gate.
- **Verification and evidence:** Existing [parent pom](../../backend/pom.xml) and [coverage module](../../backend/ecsp-coverage/pom.xml). PLANNED: prescribed dev-container clean verify with merged pattern/E2E execution data; retain the actual JaCoCo/Surefire output under target, not a newly committed test report.
- **Responsible roles:** Backend/test maintainer; reviewer.
- **Current result:** `NOT_EVALUATED`.

### ECSP-QC-15

- **Attributes and trace:** [ECSP-QA-09](#ecsp-qa-09), [ECSP-QA-01](#ecsp-qa-01). [bil482-spec.md](../bil482-spec.md): NFR-03/06, OD-8, DEC-DEVENV, DEC-ENGLISH-ONLY
- **Metric, unit and scope:** Unsupported configuration accepted, secret leakage and supported-environment failure counts.
- **Acceptance condition:** All build/test/run commands use the existing dev container; one executable JAR there, no new runtime image/CI. Current English-only behavior and UTF-8 are preserved; browser support is verified against the SRS matrix. The key is only in git-ignored .apikey via the designated reader and never in logs, tracked content or image layers; configuration failures are explicit.
- **Threshold provenance:** existing — current owner refinements, not older NFR wording.
- **Verification and evidence:** Existing [ApiKeyLeakTest](../../backend/ecsp-app/src/test/java/tr/edu/etu/singleton/ecsp/e2e/api/ApiKeyLeakTest.java) and [ClientServerBoundaryTest](../../backend/ecsp-app/src/test/java/tr/edu/etu/singleton/ecsp/e2e/ui/ClientServerBoundaryTest.java); PLANNED: prescribed configuration/browser/environment tests. Never read or copy the real key as evidence.
- **Responsible roles:** Configuration/platform maintainer; security reviewer.
- **Current result:** `NOT_EVALUATED`.

### ECSP-QC-16

- **Attributes and trace:** [ECSP-QA-01](#ecsp-qa-01), [ECSP-QA-06](#ecsp-qa-06), [ECSP-QA-08](#ecsp-qa-08). [bil482-spec.md](../bil482-spec.md): DEC-DATA, §18.10, §18.13, §19 traceability
- **Metric, unit and scope:** Requirement/QC/test linkage coverage; mislabeled, missing or stale evidence count.
- **Acceptance condition:** SC-1..SC-9, NFR-01..08 and AT-01..10 remain traceable; no retired ID is reused. Every acceptance statement identifies release SHA, workload, tool/model/prompt versions and actual artifact. Missing or stale evidence is not PASS. The committed test-report template retired in 2.53 stays retired.
- **Threshold provenance:** proposed — quality-view index over existing evidence rules.
- **Verification and evidence:** [Synthetic-corpus tooling](../../tools/cv-corpus/README.md) and [validator](../../tools/cv-corpus/validate.py) exist; PLANNED: requirement/link review and revision-matched artifact inspection. The model stores no CV data, questionnaire responses, credentials or copied evaluation output.
- **Responsible roles:** Product documentation maintainer; acceptance reviewer.
- **Current result:** `NOT_EVALUATED`.

## Measurement, review and change workflow

1. The requirement owner reconciles this view with the cited baseline and open changes. Existing IDs, stricter requirements and source-specific gates retain precedence; new targets do not silently weaken them.
2. The responsible producer freezes the revision, workload/fixture manifest, environment, measurement boundary and expected oracle. Calibration-required items stay unevaluated until that protocol and threshold are reviewed under the existing project process.
3. The producer records QC ID, commit SHA, run identifier/date, tool/model/configuration versions, unit, sample count/denominator, measured value, failures and artifact location. Record uncertainty or missing dependencies explicitly. Store evidence only in the project's allowed locations; do not commit private data, secrets or prohibited reports.
4. An independent reviewer where required by the project's process checks that the artifact actually supports this scope. Use PASS only with matching evidence, FAIL for an observed violation, BLOCKED for an unresolved prerequisite and NOT_EVALUATED when no evaluation exists. A historical result or a green related PR is not a result for this revision.
5. Critical constraints cannot be offset by a high average quality score. A failing critical condition blocks the corresponding claim or use under the existing project gate; documentation publication alone does not approve operational use.
6. A change to requirements, workload, oracle, boundary or implementation links the affected QA/QC IDs to its existing issue/PR and refreshes evidence. Proposed backlog entries keep their draft status until the normal decision is recorded. This file assigns role responsibilities without assigning a person or inventing a work item.

## Calibration and unresolved measurement decisions

Existing numeric thresholds are retained; the work here supplies no measurements. Before evaluation, freeze the release/container/model/prompt versions, synthetic corpus and label revision, timing boundary, cache mode and pricing evidence. The existing product owners/reviewers resolve ambiguities under the SRS change rules. New datasets, performance percentiles or fairness targets require a separate justified protocol; they are not inferred from current small synthetic sets. Role labels here describe quality responsibilities and do not replace the existing work allocation.

## Tradeoffs and interpretation limits

Privacy scanning must retain specified useful skill text; a zero-leak result with a failed positive control or destroyed utility is invalid. OCR uncertainty requires review and can add latency. Cache replay improves reproducibility and cost while concealing fresh-model variability, so cache-off measurements stay separate. Explanations and ranking agreement are evaluated only on their declared synthetic/classroom scope. No quality score averages away a privacy boundary, invalid official result or broken human-review gate.

## Reviewed repository sources

- [README.md](../../README.md)
- [docs/bil482-spec.md](../../docs/bil482-spec.md)
- [backend/ecsp-app/src/test/java/tr/edu/etu/singleton/ecsp/api/OpenApiContractTest.java](../../backend/ecsp-app/src/test/java/tr/edu/etu/singleton/ecsp/api/OpenApiContractTest.java)
- [backend/ecsp-app/src/test/java/tr/edu/etu/singleton/ecsp/ArchitectureRulesTest.java](../../backend/ecsp-app/src/test/java/tr/edu/etu/singleton/ecsp/ArchitectureRulesTest.java)
- [backend/ecsp-app/src/test/java/tr/edu/etu/singleton/ecsp/e2e/api/SC02_NoPiiReachesLlmTest.java](../../backend/ecsp-app/src/test/java/tr/edu/etu/singleton/ecsp/e2e/api/SC02_NoPiiReachesLlmTest.java)
- [backend/ecsp-app/src/test/java/tr/edu/etu/singleton/ecsp/e2e/api/SC03_OcrSkillRecallTest.java](../../backend/ecsp-app/src/test/java/tr/edu/etu/singleton/ecsp/e2e/api/SC03_OcrSkillRecallTest.java)
- [backend/ecsp-app/src/test/java/tr/edu/etu/singleton/ecsp/e2e/api/LlmFailurePolicyTest.java](../../backend/ecsp-app/src/test/java/tr/edu/etu/singleton/ecsp/e2e/api/LlmFailurePolicyTest.java)
- [backend/ecsp-app/src/test/java/tr/edu/etu/singleton/ecsp/e2e/api/RestartRecoveryTest.java](../../backend/ecsp-app/src/test/java/tr/edu/etu/singleton/ecsp/e2e/api/RestartRecoveryTest.java)
- [backend/ecsp-app/src/test/java/tr/edu/etu/singleton/ecsp/e2e/ui/AccessibilityAndVisualTest.java](../../backend/ecsp-app/src/test/java/tr/edu/etu/singleton/ecsp/e2e/ui/AccessibilityAndVisualTest.java)
- [backend/ecsp-app/src/test/java/tr/edu/etu/singleton/ecsp/e2e/ui/UC02_ScreenApplicationTest.java](../../backend/ecsp-app/src/test/java/tr/edu/etu/singleton/ecsp/e2e/ui/UC02_ScreenApplicationTest.java)
- [backend/ecsp-app/src/test/java/tr/edu/etu/singleton/ecsp/e2e/ui/UC04_ExplainCandidateScoreTest.java](../../backend/ecsp-app/src/test/java/tr/edu/etu/singleton/ecsp/e2e/ui/UC04_ExplainCandidateScoreTest.java)
- [backend/ecsp-app/src/test/java/tr/edu/etu/singleton/ecsp/e2e/api/ApiKeyLeakTest.java](../../backend/ecsp-app/src/test/java/tr/edu/etu/singleton/ecsp/e2e/api/ApiKeyLeakTest.java)
- [backend/ecsp-app/src/test/java/tr/edu/etu/singleton/ecsp/e2e/ui/ClientServerBoundaryTest.java](../../backend/ecsp-app/src/test/java/tr/edu/etu/singleton/ecsp/e2e/ui/ClientServerBoundaryTest.java)
- [backend/ecsp-domain/src/main/java/tr/edu/etu/singleton/ecsp/anonymization/PrivacyGate.java](../../backend/ecsp-domain/src/main/java/tr/edu/etu/singleton/ecsp/anonymization/PrivacyGate.java)
- [backend/ecsp-domain/src/main/java/tr/edu/etu/singleton/ecsp/pipeline/filters/SkillEvidenceVerifier.java](../../backend/ecsp-domain/src/main/java/tr/edu/etu/singleton/ecsp/pipeline/filters/SkillEvidenceVerifier.java)
- [backend/ecsp-infrastructure/src/main/resources/schemas/skill-extraction.v1.schema.json](../../backend/ecsp-infrastructure/src/main/resources/schemas/skill-extraction.v1.schema.json)
- [backend/pom.xml](../../backend/pom.xml)
- [backend/ecsp-coverage/pom.xml](../../backend/ecsp-coverage/pom.xml)
- [tools/cv-corpus/README.md](../../tools/cv-corpus/README.md)
- [tools/cv-corpus/validate.py](../../tools/cv-corpus/validate.py)
