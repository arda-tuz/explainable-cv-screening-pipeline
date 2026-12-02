# SC-2 live leak sweep (EvalRunner leaks, 18.11.2)

Generated 2026-11-30T18:47:01.390305705Z. SC-2 live sweep passed: 0 FAIL-class hits.

## Positive control

- (a) CV01 text layer: 10 of 10 (pass)
- (a) CV05 text layer: 9 of 9 (pass)
- (b) hand-built request with CV02's e-mail: hit (pass)

## Run

- requests: 89
- applications: 23
- acknowledged findings: 0

## Hits per CV and channel

| CV | channel | found (FAIL) | found (informational) |
|---|---|---|---|
| CV13 | anonymizedText | 0 | 1 |
| CV13 | database | 0 | 1 |
| CV13 | llm_request_log | 0 | 1 |
| CV13 | request | 0 | 1 |
| CV15 | anonymizedText | 0 | 1 |
| CV15 | database | 0 | 1 |
| CV15 | llm_request_log | 0 | 1 |
| CV15 | request | 0 | 1 |

## FAIL-class hits (masked)

None.

## Cross-contamination

None.

## Template wording

Pronoun and title tokens found in the fixed system text of the prompt templates. The normative justification.v1 text names "he, she, his or her" (section 11) although 18.10.3 assumes pronoun-free templates; these are counted here and do not fail the sweep (change request).

- PRONOUN he: 276
- PRONOUN her: 230
- PRONOUN his: 276
- PRONOUN she: 230

## Utility (step 6)

140 of 140 mustExtract skills present in anonymizedText (pass); 73 of 73 section headings kept
