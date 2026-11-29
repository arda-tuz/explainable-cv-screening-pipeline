# Canned wrong answers (spec 18.3.6)

Each file is a complete stage answer that passes the stage's JSON Schema. A scenario serves it on attempt 1 with
`ClaudeStubs.on(claude).forMarker(..).onStage(..).flaky(1).answerFromFile("<name>")`; attempt 2 gets the fake answer.

## How the files were made

`main` has no composition root yet (MU4-INTEG), so the pipeline could not produce the real stage inputs. The base
answers were made with the production `FakeResponses` (the same code the transformer calls) on these inputs:

- Stage 3: the text layer of `data/samples/CV01.pdf` (PDFBox), with the manifest's PII values of CV01 replaced by the
  tokens `[CANDIDATE]`, `[EMAIL]`, `[PHONE]`, `[ADDRESS]`, `[URL]`, `[DATE_OF_BIRTH]`, `[NATIONAL_ID]` and
  `PromptRenderer.neutralize` applied. This approximates the anonymized CV01 text.
- Stage 4: `facts_json` built from that stage-3 answer in the shape of `PromptBlocks.facts`; posting `P01` with its
  requirements numbered R1..R5 (REQUIRED) and R6..R9 (PREFERRED) in file order.
- Stage 5: the default rubric (`required_skills`, `experience_depth`, `relevant_projects`, `preferred_skills`) over
  that stage-4 answer.
- Stage 6: a score breakdown of those four criteria.

When the first full UC-02 run works (S4), regenerate each base answer from the real transformer output for CV01 and
P01 (dump the journal with `Journal.redactedDump`), apply the same one edit, and update this file.

## Files

| File | Stage | Base | Edit |
|---|---|---|---|
| `skills-fabricated-quote.json` | 3 | written by hand | the only item of all four lists is the skill `Kubernetes` with evidence `Led a Kubernetes migration for 40 services` (not in CV01); with any item whose evidence is found the verifier would drop Kubernetes and accept the answer (11.6.4 step 3, DEC-STG-10), so the rejection `EVIDENCE_NOT_FOUND` of E2E-12 needs every other list empty |
| `project-summary-with-name.json` | 3 | fake answer for CV01 | one project (the fake gives none for CV01) whose `summary` is `Pair-programmed the billing module with Dashiell Kowalczyk` (CV01's `pii.fullName`); its evidence is a CV01 line |
| `matching-unknown-requirement.json` | 4 | fake answer for CV01 and P01 | the verdict of `R5` has `requirement_id` `R99` |
| `rubric-missing-criterion.json` | 5 | fake answer for the default rubric | criterion `relevant_projects` removed |
| `justification-ungrounded-number.json` | 6 | fake answer | `summary` starts with `The candidate has worked with Java since 2011.` |
| `matching-met-unknown-ref.json` | 4 | fake answer for CV01 and P01 | `R1`: `MET`, `evidence_refs` = `["X99"]` |
| `experience-overlap-skills.json` | 3 | written for E2E-96 | the four entries of the 11.6.5 worked example; each evidence is one line of the DOCX text below |
| `experience-overlap-matching.json` | 4 | written for E2E-96 | P01 verdicts over the facts of `experience-overlap-skills.json`, `relevant_experience_ids` = `E1`..`E4` |
| `ex-1-matching.json` | 4 | written for E2E-50 | `P-EX1` (12.9) and the `CV_042` text of `ScoringStrategyMatrixTest` (facts S1 Java, S2 Spring Boot, S3 PostgreSQL, S4 Docker, E1 01/2020-08/2022): R1 MET, R2 MET, R3 PARTIAL, R4 MET, R5 NOT_MET, `relevant_experience_ids` = `E1` (2.7 years); used by EX-1, EX-3a, EX-4 and EX-5 |
| `ex-2-matching.json` | 4 | written for E2E-50 | `P-EX2` and `CV_043` (S1 SQL, S2 Excel, S3 pandas, E1 01/2023-05/2024): R1 MET, R2 PARTIAL, R3 NOT_MET, R4 MET, `E1` (1.4 years); used by EX-2a/b/c |
| `ex-3b-matching.json` | 4 | written for E2E-50 | `P-EX1` and `CV_044` (S1 Java, S2 Docker, S3 Kubernetes, E1 01/2015-12/2020): R1 MET, R2 NOT_MET, R3 NOT_MET, R4 MET, R5 MET, `E1` (6.0 years); used by EX-3b and EX-5 |
| `ex-5-matching.json` | 4 | written for E2E-50 | `P-EX1` and `CV_045` (S1 Java, S2 SQL, S3 Spring, S4 Docker, E1 03/2021-10/2023): R1 MET, R2 PARTIAL, R3 MET, R4 MET, R5 NOT_MET, `E1` (2.7 years); APP-000045 of EX-5 |
| `ex-4-rubric-attempt1.json` | 5 | written for E2E-50 | default rubric: `required_skills` 8, `experience_depth` 5, `relevant_projects` 6, `preferred_skills` omitted (RB-1 `MISSING_CRITERION`) |
| `ex-4-rubric-attempt2.json` | 5 | written for E2E-50 | the corrective answer of EX-4: 8, 5, 6, 4 |

## E2E-96 DOCX text

`relevantYearsOfOverlappingJobs` must build its text DOCX with exactly these four lines (the evidence quotes of
`experience-overlap-skills.json` are copied from them):

```text
Software Engineer (full-time), 2019-09 to 2022-03: built Java order services.
Backend Engineer (full-time), 2021-01 to 2023-06: built Spring Boot payment APIs.
Java Consultant (part-time), 2025-01 to present: reviews Java code for a retail team.
Engineering Intern (internship), 2018-06 to 2018-08: wrote JUnit tests.
```

## E2E-50 CV texts

The CV texts of the worked examples are the constants `CV_042`, `CV_043`, `CV_044`, `CV_045` and `CV_047` of
`ScoringStrategyMatrixTest`. Stage 3 is the fake's own answer for them (lexicon skills in lexicon order, one
experience entry per `MM/YYYY - MM/YYYY` line), which is what makes the fact ids cited by the `ex-*-matching` files
exist. Changing a CV text or `fake-llm/skills.tsv` requires checking those ids again.
