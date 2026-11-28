# QA notes

## Day-1 checks (spec 2.12, 17.5.8)

Everyone runs these once on their own machine and adds a section below. Mark a check `pass`, `fail` (with what you did about it) or `later` (needs code from a later work package).

### Arda - Ubuntu 24.04, amd64 (i7-10750H, 16 GB), Docker Engine 29.9.1 - 19 Oct

Dev image `ecsp-dev:local` built from `.devcontainer/` on Docker Engine (no Docker Desktop). Temurin 21.0.12.1, Maven 3.9.16 through the wrapper.

| # | Result | Notes |
|---|---|---|
| D1 | fail, then pass after the fallback (22 Nov) | On the noble image Tess4J could not load: Lept4J 1.24.0 is built for Leptonica 1.87 and 27 native functions are missing from Ubuntu 24.04's Leptonica 1.82, so `TesseractOcrAdapter.isAvailable()` was false. Applied the documented fallback: `TEMURIN_TAG=21.0.12.1_1-jdk-resolute` (Ubuntu 26.04, Tesseract 5.5.0, Leptonica 1.86, same Temurin). With the AR3-UC01 adapters CV07-CV11 OCR at confidence 94-95, `gate-mixed` reads as MIXED, the near-blank and photo-only pages end `ERR-NO-TEXT`. The E2E class itself comes later. |
| D2 | pass | `git ls-files --eol` shows `i/lf w/lf` for `backend/mvnw` and the scripts. Also tried a clone with `core.autocrlf=true` (what a Windows-side clone would do): scripts stay LF, only `mvnw.cmd` is CRLF. |
| D3 | later | Install part only: the Playwright install put `chromium_headless_shell`, `firefox`, `webkit` and `ffmpeg` into the `pw-browsers` volume and the second run downloaded nothing. On the resolute image (22 Nov) the install took `webkit-ubuntu-26.04` and a `playwright screenshot` with each of the three engines worked. `SupportedBrowsersSmokeTest` (E2E-94) is still to come. Update 28 Nov: with E2E-94 on `main` (#188), WebKit did not start on amd64: the `webkit-2359` bundle Playwright 1.63 downloads is built on Ubuntu 24.04 and needs `libicu*.so.74` and `libxml2.so.2`, which 26.04 does not have (ICU 78, `libxml2.so.16`). The image now adds those two Ubuntu 24.04 packages, pinned by SHA-256, in their own library directory; E2E-94 passes for all three engines, twice in a row. |
| D4 | pass | `scripts/dev touch .d4-probe` gives a file owned by my host user. |
| D5 | pass | `scripts/fetch-models` prints `models ok`; since AR2-NER `/actuator/health` shows `ner` with `model` = `AVAILABLE` (5 Nov). |
| D6 | pass | `.apikey` not tracked, `git check-ignore .apikey` prints it, `cmp AGENTS.md CLAUDE.md` ok. |
| D7 | pass | Started the jar with a 30-char `sk-ant-` value as a bad property, the log shows `sk-ant-***` and never the value. |
| S-BLD-01 | fail (criterion) | `./mvnw -B -Pbackend-only clean verify` is green and `ecsp.jar` has the module jars. But Flyway warns that H2 2.5.252 is newer than what it was verified with (2.3.232). The fallback (Boot-managed H2 2.4.240, Flyway 12.4.0) gives the same warning, so I kept the pinned versions. The warning is harmless, the criterion should change. |
| S-BLD-02 | pass | `spring-context` and `mockito-core` in `ecsp-domain`, `commons-lang3` in `ecsp-application` all stop at `validate` with the module message. Test tree of the two modules: only JUnit, AssertJ and their own dependencies. |
| S-BLD-03 | pass | Lombok in `ecsp-app` stops at `validate`. |
| S-BLD-04 | later | No tests yet. |
| S-BLD-05 | later | Needs `LiveLlmSmokeTest`. |
| S-BLD-06 | pass | `-DskipTests`, `-Dmaven.test.skip=true`, `-Djacoco.skip=true`, `-DskipE2e`, `-Pbackend-only` all green. |
| S-BLD-07 | pass (backend part) | `-Dskip.npm` builds without Node. `frontend/` does not exist yet. |
| S-BLD-08 | later | Needs tests and coverage data. |
| S-BLD-09 | pass | A Javadoc with a stray `<` fails (`malformed HTML`), `{@code <}` passes. |
| S-BLD-10 | pass | `spotless:check` green after `spotless:apply`. |
| S-BLD-11 | later | Needs a `locale-sensitive` test. |
| S-BLD-12 | pass | `spring-boot:run -pl ecsp-app` starts only the app, `ecsp-data/` is created at the repository root, JVM arguments include `-Djava.awt.headless=true`. |
| S-BLD-13 | pass (backend only) | `./mvnw -B -ntp -Pbackend-only -Dplaywright.install.skip=false verify` is green, no `apt-get` call, Maven continues after `exec:exec`. That is not the full C2: `-Pbackend-only` skips the front-end, E2E and the coverage gate. |
| S-BLD-14 | later | Needs `NegativeCompileTest`. |
| S-BLD-15 | pass | No banned artifact. Playwright 1.63.0, Jackson databind 3.1.5, JUnit 6.0.3, PDFBox 3.0.8, ONNX Runtime 1.29.0. |
| S-BLD-16 | pass | `versions:set` rewrote all six POMs (reverted after). |
| S-BLD-17 | fail on noble, pass on resolute (22 Nov) | See D1. One OCR call on CV07 gives 701 letters at confidence 94.7, no `UnsatisfiedLinkError`. |
| S-BLD-18 | pass (without CV01) | `models ok`, the ONNX session loads from the jar natives, `PER` spans found on a sample sentence, with no models the detector is `UnavailableDetector` and the app still starts. CV01 comes with the corpus. |

Host side: `scripts/dev`, `scripts/fetch-models` and the pre-commit hook pass `dash -n`, `bash --posix -n` and `shellcheck -s sh`, so they should behave the same with macOS `/bin/sh` and the WSL shell.

### Arda - arm64 under QEMU on the same machine - 19 Oct

Stand-in for Apple Silicon until someone runs it on a Mac: the dev image built with `docker build --platform linux/arm64` (Docker Engine + `qemu-user-static`), checks run inside it. Everything is slow under emulation (verify about 5 min, app start about 80 s), a real M-series Mac runs native arm64 images.

| # | Result | Notes |
|---|---|---|
| D1 | later | `tesseract 5.3.4`, `eng` and `osd` listed. Same as amd64 for the rest. |
| D3 / S-BLD-13 | later / pass (backend only) | `-Pbackend-only` run with the Playwright install is green, `chromium_headless_shell`, `firefox`, `webkit`, `ffmpeg` installed for arm64. Engines not started yet. |
| D5 | pass | `models ok`, `ner` health `AVAILABLE`. |
| D7 | pass | `sk-ant-***` only. |
| S-BLD-01 | pass (build) | `clean verify` green; Temurin 21.0.12.1, Maven 3.9.16, Node 24.21.0. Same Flyway warning as amd64. |
| app start | pass | jar starts with the dev profile, `/api/...` without token gives 401 `ERR-AUTH-REQUIRED`, health `UP`. |
| S-BLD-18 | pass (without CV01) | 6 Nov, with AR2-NER: the model loads on arm64 and gives the same scores as amd64 (`John Smith` 0.961); `ner` health `AVAILABLE`, app start about 78 s under QEMU. |
| resolute image | partly checked (22 Nov) | `docker build --platform linux/arm64` of the new base: the apt step installs Tesseract 5.5.0 and Leptonica 1.86 for arm64 and the Node archive checksum is OK, then `tar -x` fails with `Function not implemented`. That is QEMU 8.2.2 on this machine: a plain `tar -xf` in the bare `21.0.12.1_1-jdk-resolute` arm64 image fails the same way. The rest of the arm64 build needs a real Mac (or a newer QEMU). |

### Berkay - macOS 27.2 (Apple Silicon), Apple M5 Pro, 24 GB, OrbStack 2.2.5 (Docker 29.8.2, arm64) - 23 Nov

Dev image `ecsp-dev:local` built natively for arm64 (resolute base) in about 2 min, no emulation. Temurin 21.0.12.1, Maven 3.9.16 through the wrapper, Tesseract 5.5.0 (Leptonica 1.86), Node 24.21.0. Checks run on `main` at `6067344`. `main` has no composition root yet (MU4-INTEG), so the app stops at startup (`No qualifying bean of type 'ScreeningService'`); the `ocr` and `ner` checks below call, in the container, the same adapter methods the two health indicators read.

| # | Result | Notes |
|---|---|---|
| D1 | later (Tesseract part pass) | `UC01_SubmitAndAnonymizeApplicationTest` does not exist yet: the D1 command is green with `No tests to run`. `tesseract --version` gives 5.5.0, `--list-langs` gives `eng` and `osd`. Tess4J 5.20.0 loads the natives (`event=ocr.native.loaded tesseract=5.5.0`), `TesseractOcrAdapter.isAvailable()` is true (what the `ocr` health reports as `UP`), and a rendered two-line English image OCRs to the exact text, 13 words at confidence 96.4. |
| D2 | n/a | WSL check. On this clone `git ls-files --eol backend/mvnw scripts/dev` shows `i/lf w/lf` anyway. |
| D3 | later | Install part only: the `pw-browsers` volume already held `chromium_headless_shell`, `firefox`, `webkit` and `ffmpeg` for arm64, and the Playwright install step of the gate run downloaded nothing. `npx playwright@1.63.0 install chromium firefox webkit` fetched only the full Chromium (the build installs the headless shell), a second run fetched nothing. A `playwright screenshot` with each of the three engines worked. `SupportedBrowsersSmokeTest` (E2E-94) is still to come. |
| D4 | n/a | Linux check. Tried anyway: `scripts/dev touch .d4-probe` (container user UID 1000) gives a file owned by my host user (UID 501); OrbStack maps the owner. |
| D5 | later (model part pass) | `scripts/fetch-models` prints `models ok`. `NerModels.load(models, true, 60s).status()` is available, the value the `ner` health reports as `model` = `AVAILABLE`. `/actuator/health` itself needs an app that starts (MU4-INTEG). See the note on ONNX Runtime below. |
| D6 | pass | `git ls-files --error-unmatch .apikey` fails, `git check-ignore .apikey` prints `.apikey`, `cmp AGENTS.md CLAUDE.md` ok. |
| D7 | pass | Started the jar with a 41-char fake `sk-ant-` value as `--server.port`: the log shows `Invalid value 'sk-ant-***'` and never the value. |
| S-BLD-13 | pass | C2 with the bootstrap coverage flags (`-Dplaywright.install.skip=false clean verify -Dcoverage.minimum=0.0 -Dcoverage.package.minimum=0.0`) is green in about 25 s on `6067344`; no `apt-get` call. |

ONNX Runtime on the M5: in the container, a JVM whose command line is longer than about 7 to 8 KB dies with `Segmentation fault` as soon as ONNX Runtime 1.29.0 initializes (`OrtEnvironment.getEnvironment()`), right after `onnxruntime cpuid_info warning: Unknown CPU vendor` (the CPU reports implementer `0x61`, part `0x000`). Padding the class path or a system property to 8,000 characters is enough; with 6,000 it works. The same class path passed as an `@argfile`, `java -jar` and the Surefire fork (manifest class path) keep the command line short and work. So a run that puts the full class path on the command line (an IDE launch without class path shortening, a hand-written `java -cp`) crashes on this Mac instead of degrading to `UnavailableDetector`. C8 (`spring-boot:run`) could not be tried, because the app does not start on `main` yet.

### Windows 11 + WSL 2

Not run yet.

## Anonymization check on English CVs - Arda - 6 Nov

All CVs in this project are English, always (GR-13). Please don't add a CV, CV text or sample name in another language, not even for a quick try.

Setup: 693 short English CVs written for this check, because the corpus isn't in yet. Real NER model and dictionaries, `Anonymizer` + `PrivacyGate`, amd64. No parsing, no OCR, no section hints, so this doesn't replace E2E-109. Each CV has the candidate in the header, 680 of them also have one other person in the text: 20 names. The full name ran in 16 kinds of sentence, the other forms in 3.

Other people's names:

| Written as | CVs | Removed | Left, goes to review | Left, no warning |
|---|---|---|---|---|
| Oliver Bennett | 320 | 314 | 6 | 0 |
| Dr. Bennett | 60 | 60 | 0 | 0 |
| O. Bennett | 60 | 53 | 5 | 2 |
| OLIVER BENNETT | 60 | 53 | 0 | 7 |
| oliver bennett | 60 | 25 | 4 | 31 |
| Bennett | 60 | 49 | 0 | 11 |
| Oliver | 60 | 46 | 0 | 14 |

- The candidate's own name never stayed, also in 35 extra CVs that repeat it as `MARY CARTER`, `Carter's`, `M. Carter`, `Carter, Mary`, `mary carter` and `Mary`.
- Fixed in this round: `O'Neill` and `O'Brien` were lost with a straight apostrophe (the full-name row had 3 silent cases, all `O'Neill`), and a tagged `[` crashed the finder, which turned NER off for the gate on that CV. No crash in the last run.
- `Siobhan O'Neill` still becomes `[PERSON] O'Neill` in 4 of 16 sentences and `Anne-Marie Fox` stays in 2. All 6 go to review.

Open, for AR4-NERCAL on the real corpus:

- The silent cases above. Most are lower-case names and lone first names or surnames (9.20 already lists the lone first name as a risk). The sentence matters too: 38 of the 65 are in `Received the Team Award from ...`.
- `Stack: Python, Docker, AWS.` becomes `Stack: [PERSON], Docker, [PERSON].` and the CV goes to review with `DETECTOR_DISAGREEMENT`. If someone confirms it like that, the LLM doesn't see those two skills.
- 3 of 8 sentences with only company names go to review (`Goldman Sachs`, `Morgan Stanley`, `Johnson Controls`, `Ernst Young`). Safe but noisy, these belong in the allowlist.
- `PrivacyGate.residualNames` reads `spans()` and not the status, so a NER timeout at the gate looks like "nothing found". The anonymizer step still reports a dead model, this only matters when NER fails at the gate alone.
- The corpus should have at least one `O'Brien` style name so E2E-109 covers it.

## End-to-end run of UC-01 on the corpus - Arda - 22 Nov

`main` has no composition root yet (MU4-INTEG), so this ran on a local wiring that is never committed: the 3.5.2 blocks that exist (block 2 compiles verbatim), the offline fake LLM of BE2-ILLM (#111, not merged) and no gateway chain. New dev image (Ubuntu 26.04), real OCR, real NER, H2 file database, `dev` profile. Everything below was driven over HTTP and through the UI with Playwright.

Works: health and readiness (`db`, `ocr`), the token gate, system info, strategies, postings, setting a strategy (idempotent), upload of all 38 corpus files with the per-file codes of 8.2.5, duplicate guard, mixed batches, the part limits, review (CONFIRM and REJECT), screening and rescoring with the fake LLM, the ranking, the SC-5 drill strategy. No CV text, name, file name or key in the log. In the UI: upload, the review drawer, CONFIRM, "Screen all pending" and the scored ranking; no console error after the font fix.

Update 22 Nov, after the anonymization fixes (spec 2.22, 2.23), measured with the real extractors, NER and gate on the corpus:

- 7 of the 15 CVs the manifest expects to pass now pass (was 1). CV16 is no longer BLOCKed. The National Insurance numbers, the UK street addresses ("Close", "Mews", "Crescent", "Gardens"), "Room 12" and a US date of birth that stayed in the text before are now removed: the leak sweep over every planted value finds 0 (was 18).
- Still in review, on purpose: CV02, CV03, CV04, CV06 and ADV01 do not print the candidate's name (corpus generator, `cvgen.py`), so `NAME_NOT_FOUND` is right; CV07-CV11 and the gate files are OCR origin. CV05, CV16, CV18, CV19 keep a `capitalized-bigram` finding for employer names without a company suffix ("Sample Health", "Sample Design", "New York"): the narrow rule only skips a pair when an org word follows directly or "<org> of" comes before, because a wider window let names like "Chidi Whitlock Acme Ltd" through.
- The synthetic English-CV check gives exactly the same 693 rows as before.

Open, for AR4-NERCAL (#68) unless noted:

- Only 1 of the 14 CVs the manifest expects to pass comes out ANONYMIZED, the rest go to review. Main reasons: the `capitalized-bigram` check of the gate takes employer names like "Sample Logistics" for a person ("Sample" is in `surnames.en.txt`), plus `NAME_NOT_FOUND` (CV02, CV03, CV06, CV08), `NAME_LOW_CONFIDENCE` and `DETECTOR_DISAGREEMENT`. In the review drawer an employer like "Cloud Storage Inc." also shows up as `[PERSON]`.
- CV16: the gazetteer marks "Close" of a street name as a person, then the receipt check finds the word "close" in the text and the clean CV is BLOCKed (`KNOWN_VALUE_SURVIVED`).
- National Insurance numbers stay in the text (CV12, CV14, CV16, CV18, CV20): the `NINO_UK` pattern leaves out the `Q` prefix the corpus uses ("QQ 12 34 56 A"), and the address label "National Insurance:" is not a known ID label. CV12 was screened with it. This is in the rule package (AL1-RULES), not calibration; AT-03 will catch it.
- Manifest vs. what the files give: CV11 page 2 has 32 words, so it also gets `OCR_PAGE_TOO_FEW_WORDS`; CV10 (two columns) loses most sections under OCR; CV20 keeps its skills inside an ODT frame, which Tika gives as one line, so there is no SKILLS section; CV07-CV11 have no `/Author` although the manifest lists one; `gate-lowdpi` measures 70.5 confidence over 72 words.
- One time only: after the app was killed with `docker rm -f`, one application that had been shown as NEEDS_REVIEW came back as RECEIVED with its run still open, and restart recovery marked it `ERR-IMPORT-INTERRUPTED` (row version 2, no stage records, run finished by recovery). Graceful stops and five more forced kills with the same steps lost nothing, so it could not be reproduced. Recovery did what 13.8.7 says. Cause found in the H2 2.5.252 code: with `WRITE_DELAY=0` the MVStore background writer is off, and `MVStore.commit()` skips its store when another store moved the version on while it waited for the lock, so a commit can stay in memory until the next write. Fixed by `WRITE_DELAY=100` (spec 17.1.4): the background writer then writes every commit within about 0.1 s. A stress test (8 and 2 writer threads, the import write pattern, kill -9 after idle, 16 rounds) lost nothing with either setting, so the race is rare.

## AR3-E2E: the UC-01 acceptance scenarios on a local wiring - Arda - 23 Nov

`UC01_SubmitAndAnonymizeApplicationTest` is merged with `@Disabled("#52: pending S4 integration")` (GR-7). Before that it ran with the annotation switched off on the same kind of local wiring as above (never committed): the real Claude adapter of BE2-ILLM against the WireMock fake Claude of BE2-FAKECLAUDE, real Tesseract 5.5.0, the real NER model, Chromium.

- `AT04_batchWithBadFilesContinues` and `requestAboveContainerLimitIsRejected` pass end to end.
- `AT01_textPdfWithoutOcr`, `AT02_imageOnlyPdfUsesOcr` and `AT02_lowConfidenceOcrNeedsReview` pass every step up to the first `GET /api/applications/{id}/explanation`, which answers 404 until BE3-UC04 (#54) adds the endpoint. The PARSING records and snapshots that the endpoint will show were read from the database instead and match the assertions (CV01: `pagesTextLayer=1`, `pagesOcr=0`, the snapshot before ANONYMIZATION redacted with CONTACT, EDUCATION, EXPERIENCE, SKILLS; `gate-mixed`: `1`/`1`, 1.2 s for its OCR page; `gate-lowdpi-7pt`: PARSING COMPLETED).
- Fixed on the way: the Upload page put the files the browser kept back (too large, wrong type) before the accepted ones, because react-dropzone reports the rejected files first; the rows now follow the order the user picked the files in.
- Measured again on the new dev image: `gate-lowdpi-7pt` reads all 72 words at confidence 70.5 (flagged by confidence only), `gate-borderline-72dpi-10pt` 90.9, `gate-mixed` page 2 about 50 words. Tesseract reads `SwiftUI` as `SwiftUl` in CV08 (capital I and lower-case l are the same glyph in that font). A 2,048-byte prefix of CV01 opens in PDFBox 3 as a page without text (`ERR-NO-TEXT`); 256 bytes or fewer give `ERR-UPLOAD-CORRUPT`. Spec 2.29.
- CV05 still goes to review with `RESIDUAL_PII_AFTER_PASS` (employer and college names, see above), so `AT04` needs the next anonymization fix before it can be green in S4.

Decided 23 Nov (spec 2.31): the `tr-locale` execution no longer runs `e2e` classes (it selects `locale-sensitive & !e2e`); the seven E2E classes of 18.1.2 lost the tag and the dotless-i check stays on `RuleGroupTest` and `PiiDetectorEnsembleTest`. The finding was: the `tr-locale` execution cannot run any class that uses Playwright. Playwright for Java 1.63.0 lower-cases enum names and header names with the JVM default locale (`String.toLowerCase()` without a locale in `Serialization$ToLowerCaseSerializer`, `LocatorUtils`, `RawHeaders` and others). Under tr-TR `ColorScheme.LIGHT` becomes `lıght`, so `E2ETestBase.openContext` fails at `browser.newContext(..)` with "colorScheme: expected one of (dark|light|no-preference|no-override)"; `AriaRole.LINK` would become `lınk` and the `Authorization` header `authorızatıon`. Every `locale-sensitive` class that extends `E2ETestBase` (18.1.2) is affected, so the second run of QA-AC-01 cannot pass as written.

Update 23 Nov, anonymization fix for the over-review left above (spec 2.30). AR3-E2E needs CV05 to come out ANONYMIZED, and it went to review on two gate findings, "Sample Travel" (in "Sample Travel Booking LLC") and "Placeholder Hill" (in "Placeholder Hill College"), while the anonymizer turned the city "San Antonio, TX" into `[PERSON]`.

- G-4 now also skips: a pair before a school word when the first word is no list surname and no "of" follows; a pair whose org word comes after one more capitalized non-name word; a US city of a closed list ("New York", "San Antonio", "Fort Worth", ...) before its state code. `person-dictionary-pair` keeps those cities too.
- Corpus (real extractors, NER and gate): 10 of the 15 CVs the manifest expects to pass now pass (was 7): CV05, CV16 and CV18 are new, and "San Antonio, TX" now stays in CV05 and CV17. Still in review: CV02 ("Example Merchant Services Ltd", Merchant is a list surname), CV19 ("Sample Design Collective", no org word), the CVs without a printed name and the OCR-origin ones. The leak sweep over every planted value finds 0, the synthetic 693-row check is unchanged.
- An adversarial review of the first version found real leaks, now closed: "two list surnames before a state code" let "Reported to Hui Liu, TX office" through (Hui, Liu, Jun, Li, Wei are only on the surname list), a "San"/"Santa" prefix let "San Lee, CA" through, and two gap words let "Wang Xiaoming Acme Health Ltd" through. The city check is now a closed list and only one gap word is allowed.
- Kept as findings on purpose, each checked: "Chidi Whitlock Ltd", "Chidi Whitlock Acme Ltd", "Chidi Whitlock, NY", "Hui Liu, TX", "Hill Smith, NY", "Hill Smith College", "Hill Smith, MD", "San Lee, CA", "Wang Xiaoming Acme Health Ltd", "Grace Hopper, TX" (redacted as a person), "Jordan Valley University". Caught by NER only, the bigram check lets them pass: "Chidi Whitlock College", "Deepak Sharma College Principal", "Dr Raj Kumar Acme Health Ltd". A name made of a given name that is not on the list and a surname right before a school word, or two words before an org word, depends on NER.

## AR4-NERCAL: NER calibration on the corpus - Arda - 28 Nov

Run on `main` with the composition root of MU4-INTEG, the pinned English model and the regenerated corpus (#182). Each stage-2 detector was wrapped to record its spans and the raw NER scores (the thresholds are applied by the callers, so one run covers every threshold). Throw-away harness, not committed.

Name recall on the corpus, 130 occurrences of a candidate's name part in the extracted texts:

| RULES | SEED | NER (>= 0.5) | GAZETTEER | union | + propagation |
|---|---|---|---|---|---|
| 130 | 40 | 32 | 35 | 130 | 130 |

- Leaks 0. All 20 CVs now end with the status the manifest expects (was 18 of 20: CV02 "Example Merchant" and CV19 "Sample Design" were taken for names by the bigram check). Stage 2 with the gate: 0.54 s per CV (median), 1.2 s at most.
- 23 of the 45 raw NER person spans are skills or titles, some with very high scores (`Docker` 0.98, `GitLab CI` 0.99). No threshold separates them from names; the allowlist does.
- Threshold sweep (anonymizer / gate): 0.5/0.3, 0.5/0.2, 0.5/0.1, 0.4/0.2, 0.3/0.15. The 65 names of the English CV check that stayed without a warning are the same 65 in every setting; lower thresholds only add reviews. So 0.5 and 0.3 stay, now measured.
- What helped instead: the gate now flags a list first name followed by a list surname written all in lower case or all in capitals (`emily clarke`, `SIOBHAN O'NEILL`, rule `name-pair`, G-5 in spec 9.22.8). Silent cases 65 -> 35, over-reviewed clean CVs 3 -> 1, corpus unchanged (leaks 0, 20 of 20). Plus 7 employer phrases in `skills-allowlist.txt`.
- Still silent: lone first names (14) and surnames (11) such as `Received the Team Award from Bennett`, initials (2), and 8 lower-case or capital names with a word that is not in the name lists (`nigel fairweather`, `wei chen`). Flagging every lone list name would send almost every CV to review. They are the residual risk of spec 9.20; review and the SC-2 sweep cover them.
- Not done here: the gate still reads only the spans of its NER run, not its status, so a NER timeout at the gate alone counts as "nothing found" (the anonymizer step still reports a failed model). Noted in the 6 Nov section; rare, left for later.

## AR4-E2E: UC-01, extraction fidelity and OCR recall - Arda - 28 Nov

`UC01_SubmitAndAnonymizeApplicationTest` (15 methods), `TextExtractionFidelityTest` (4) and `SC03_OcrSkillRecallTest` (1) run green on `main` with the real composition root, real OCR, real NER and the WireMock fake Claude.

SC-3 in the merge gate (E2E-73, `target/e2e-artifacts/sc3-ci.json`): micro recall 0.96 over CV07-CV11 (CV07, CV09, CV10, CV11 1.00; CV08 0.80, `SwiftUI` comes out of OCR as `SwiftUl`). The lexicon fake only counts skills it names, and `fake-llm/skills.tsv` named none of `Swift`, `iOS`, `Android`, `RTOS` and the like, so the test could not pass before; the 13 missing skills of the image-only CVs are appended (spec 10.9.3). The text-layer control is 0.46, low for the same reason (most of their skills are not in the lexicon yet; #194 adds 26).

Found and fixed on the way (each one made a scenario fail for a real reason):

- `Skills: Python, Julia, ...` became `Skills: [PERSON], Julia, ...`: the model scores `Python` 0.98 as a person, and `python`, `java`, `react`, `git` and 30 more common skill words were not in `skills-allowlist.txt`. Added. English CV check: reviews 141 -> 122 of 693, leaks unchanged.
- For candidate `Rose Grant`, the body line `rose garden` lost `rose`: the reversed variant `Grant, Rose` also matched `Grant\nrose` across the line break without the comma, and the NER adapter joined spans across line breaks. Both now stop at a line break (the reversed form only crosses one after a comma).
- For candidate `Erin Morgan` / `Daniel Ford`, `Morgan Stanley Bank` and `Ford Motor Company` became `[CANDIDATE] ...`: gate 3 of 9.10.3 only looked for an institution word right next to the token. It now also accepts an allowlisted pair (`morgan stanley`, `ford motor`), and the dictionary pair rule and gate G-4 skip allowlisted pairs too.
- `078051120` (9 digits) was taken for a UK phone number. `phone-uk` now skips a bare run of nine digits only; a first try that required 10 or 11 digits let `0176 1234 5678` (German mobile) and `061 202 700` (Irish landline) through, found by the review below, so the length is not checked.
- The Upload page hid the whole file list block when the queue was empty, so after "Clear list" there was no "Import 0 files" button (16.12.3.2, E2E-97). The block now always shows, with both buttons disabled when the list is empty.
- Spec rows that did not match the normative rules: E2E-18 (`marital-line` replaces the whole line, label included), the UK street types of 9.7.4 (only before a comma and a town, as 9.7.1 says), E2E-103 A2 (CV15's text box is stored twice by Word; every line of it must come out once, `SQL` itself is also in the experience section) and A4 (Tika leaves photo alt text out of the body text).

After all of it: corpus leaks 0, the planted-value sweep finds 0, 20 of 20 manifest statuses, English CV check unchanged on names (35 silent, all lone first names, surnames, initials or names outside the lists).

Adversarial review of these anonymization changes (one reviewer, reading the diff): the phone length check above was a real leak and is undone. Left as residual risk: a person whose name is an allowlisted employer pair (`Reported to Morgan Stanley, Head of Data`) is no longer flagged; and a candidate named Morgan who worked at Morgan Stanley now goes to review as BLOCK (`KNOWN_VALUE_SURVIVED`), because the receipt still holds `morgan`, the same as for a candidate Stanford at Stanford University before. Both are safe for the LLM; the first is rare.
