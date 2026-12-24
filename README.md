<picture>

[Product quality model — attributes, measurable constraints and verification](docs/quality/QUALITY_MODEL.md)
  <source media="(prefers-color-scheme: dark)" srcset="docs/readme/hero-dark.png">
  <img src="docs/readme/hero-light.png" width="100%" alt="ECSP, the Explainable CV Screening Pipeline. Every score comes with its reasons. The ranking of a job posting and the score card of one candidate.">
</picture>

<p align="center">
  <a href="#what-you-get"><b>What you get</b></a>&nbsp;&nbsp;&nbsp;&nbsp;
  <a href="#how-a-cv-travels"><b>How a CV travels</b></a>&nbsp;&nbsp;&nbsp;&nbsp;
  <a href="#architecture"><b>Architecture</b></a>&nbsp;&nbsp;&nbsp;&nbsp;
  <a href="#design-patterns"><b>Design patterns</b></a>&nbsp;&nbsp;&nbsp;&nbsp;
  <a href="#run-it"><b>Run it</b></a>&nbsp;&nbsp;&nbsp;&nbsp;
  <a href="#tests"><b>Tests</b></a>
</p>

ECSP reads the CVs sent for a job posting and ranks them. It was built to show that a ranking made with a language model can still be something a person can check: the model never sees who the candidate is, it has to quote the CV for everything it claims, the numbers are computed in Java, and every step of every run is kept.

It is the term project of team Singleton for BIL482 Design Patterns (TOBB ETÜ, Fall 2026). The design patterns are the point of the project, so all 21 of them are written by hand in plain Java 21, without a framework doing the work.

## What you get

<table>
  <tr>
    <td width="50%" valign="top">
      <img src="docs/readme/shot-ranking.png" alt="The ranking page of a posting with seven scored applications and one that waits for review">
      <p><b>A ranking you can read.</b> Every row has its score, the strategy that produced it and a one-line reason. An application that still needs a person stays visible, without a rank.</p>
    </td>
    <td width="50%" valign="top">
      <img src="docs/readme/shot-explanation.png" alt="The page of one candidate with the score ring, the summary and the timeline of the six stages">
      <p><b>The whole trail of a candidate.</b> Six stages, each with what it found, how long it took, which prompt version and model it used and what it cost. A snapshot of the profile before every stage can be opened.</p>
    </td>
  </tr>
</table>
<table>
  <tr>
    <td width="50%" valign="top">
      <img src="docs/readme/shot-review.png" alt="The review drawer with the anonymized text of a CV, every personal detail replaced by a placeholder">
      <p><b>Anonymization you can see.</b> A reviewer reads exactly the text the model would receive. Names, contacts, dates of birth and gendered words are placeholders. A CV the anonymizer is not sure about waits here and is never sent on its own.</p>
    </td>
    <td width="50%" valign="top">
      <img src="docs/readme/shot-score.png" alt="The score tab with the contribution of each criterion as a bar and as a table">
      <p><b>Arithmetic in the open.</b> The score is a weighted sum that Java computes from the verdicts. Change the strategy or the weights and re-score, or try another strategy on one candidate as a what-if that saves nothing.</p>
    </td>
  </tr>
</table>

## How a CV travels

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/readme/pipeline-dark.png">
  <img src="docs/readme/pipeline-light.png" width="100%" alt="The six stages of the pipeline: parsing and anonymization run locally, then the privacy gate, then skill extraction, matching, scoring and justification. A snapshot is taken before every stage and a record is written after it.">
</picture>

**Nothing personal leaves the machine.** Parsing and anonymization run locally: PDFBox and Tika read the file, Tesseract reads pages that are only images, and a rule tree, name lists and a local NER model replace personal data with placeholders. Text can reach the model only as a `SanitizedText`, a type that only the privacy gate can create, and the outermost layer around the LLM client scans every outgoing prompt once more. If a detector could not run, or something that looks like a name is left, the application waits for a reviewer.

**The model judges, Java computes.** Every answer of the model must fit a JSON schema and pass a verifier: a quoted piece of evidence has to exist in the anonymized CV, word for word. A rejected answer goes back once with the list of what was wrong. An answer that fails again is refused, and the application says so instead of showing a score.

**Every run can be replayed on paper.** A stage cannot run without a snapshot of the profile being stored first and a stage record being written after it. A scored application therefore always has seven snapshots and six records, and a re-score with another strategy reuses the earlier stages and repeats only scoring and justification.

## Architecture

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/readme/architecture-dark.png">
  <img src="docs/readme/architecture-light.png" width="100%" alt="The layers of ECSP: the browser front end, the web module, the application module, the domain module with its ports, the adapter module, and what lies outside: the Anthropic API, the NER model, the data directory and the key file.">
</picture>

| Module | What lives there | Made of |
|---|---|---|
| `frontend` | The single page application: postings, upload and review, ranking, the explanation of a candidate, settings | React 19, TypeScript, Mantine 9, Vite 8 |
| `backend/ecsp-app` | REST controllers, security, health, configuration and the one class that assembles all objects | 101 Java files |
| `backend/ecsp-application` | The facade `ScreeningService`, the job runner, intake and export | 46 Java files |
| `backend/ecsp-domain` | The pipeline, anonymization, scoring, the verified oracle, the LLM gateway, history, lifecycle and the ports | 296 Java files |
| `backend/ecsp-infrastructure` | Adapters for PDFBox, Tika, Tesseract, ONNX Runtime, the Claude API, JPA and JSON | 65 Java files |

The rules of this picture are not a convention, they are tests. 51 ArchUnit rules fail the build when, for example, the domain imports a library, a controller calls more than one method of the facade, a decorator is built outside the assembler or a stage is written without the template. A set of negative compile tests goes one step further and checks that some code cannot even be written, such as creating a `SanitizedText` outside its package.

## Design patterns

The project uses 21 patterns: 16 from the Gang of Four book, two well-known ones from other sources and three that the team defined for this problem and named itself. Each one is in the code because a requirement needed it, and each has at least one end-to-end scenario and at least one small test that shows the pattern by itself.

| | Pattern | Where it is |
|---|---|---|
| 01 | Template Method | `AbstractPipelineFilter.process` and the six stage filters |
| 02 | Builder | `CandidateProfileBuilder` builds the immutable `CandidateProfile` |
| 03 | Strategy | `ScoringStrategy` with three strategies; `PiiDetector` with four detectors |
| 04 | Memento | `ProfileMemento`, kept by `ScreeningHistory` |
| 05 | Facade | `ScreeningService`, the only entry into the application |
| 06 | Singleton | `StrategyRegistry`, an enum |
| 07 | Adapter | `ClaudeLlmAdapter`, `TesseractOcrAdapter`, `PdfBoxTextExtractor`, `OnnxNerDetector` and others |
| 08 | Decorator | Up to seven layers around `LlmClient`, stacked by `LlmGatewayAssembler` |
| 09 | **Audited Step** (team-defined) | Template Method and Memento together: no stage without a snapshot and a record |
| 10 | Observer | `PipelineEventPublisher` and its listeners, for live progress |
| 11 | Command | `ScreenApplicationCommand`, `RescoreApplicationCommand`, run by `ScreeningJobRunner` |
| 12 | State | `ApplicationLifecycle` with seven state records |
| 13 | Factory Method | `AbstractLlmStageFilter.createVerifier` |
| 14 | Abstract Factory | `LlmProviderFactory`: the Anthropic family and the offline fake family |
| 15 | Composite | The tree of anonymization rules |
| 16 | Chain of Responsibility | Page readers: text layer, then OCR, then unreadable |
| 17 | Proxy | `GuardedOcrEngine` in front of Tesseract |
| 18 | Specification | `Specification<T>` for the rules of postings and strategy parameters |
| 19 | Circuit Breaker | `CircuitBreakerLlmClient` with the states closed, open and half open |
| 20 | **Verified Oracle** (team-defined) | Ask, verify, correct once, refuse |
| 21 | **Sanitized Channel** (team-defined) | Only the gate can create text that may reach the model |

The eight below carry the most weight. The diagrams are drawn from the code as it is.

### Template Method: one fixed order for every stage

`AbstractPipelineFilter.process` is final and fixes what every stage does, in this order: check the input, save a snapshot, do the work, write the record, and on an error mark the run as failed and record that too. A stage only fills in `doProcess`. The three stages that ask the model share a second template, `AbstractLlmStageFilter`: it fixes `doProcess` as well and leaves three smaller steps open, namely build the request, create the verifier for this stage (a Factory Method) and apply the verified answer. A stage that skips the snapshot or catches its own errors cannot be written: an architecture rule and a compile-time test stop it.

<p align="center"><img src="docs/readme/patterns/template-method.png" width="880" alt="UML class diagram of the Template Method in the pipeline filters"></p>

### Audited Step: no stage without its trail

This is the first pattern the team defined itself, a Template Method and a Memento joined on purpose. The diagram shows one stage as it really runs. Before the stage works, the filter asks the builder for a memento of the profile and stores it in the history. After the work, it creates a completed `StageRecord` and adds it. Since the order sits in a final method of a sealed hierarchy, the audit trail is not something a stage remembers to write. It is something a stage cannot avoid.

<p align="center"><img src="docs/readme/patterns/audited-step.png" width="880" alt="UML sequence diagram of one audited stage of the pipeline"></p>

### Strategy and Singleton: a new way to score is one new class

`ScoringFilter` does not know any concrete strategy. It holds a `ScoringStrategyProvider`, asks it for the strategy that the posting is configured with, and calls `score`. A strategy also describes itself (its name, label, default parameters and the rules for its parameters), which is how the settings page can show a form for a strategy it has never heard of. `StrategyRegistry` is an enum with one instance and one catalog: adding a strategy means writing one class and one line in that catalog. `MustHaveFirstStrategy` reuses `WeightedSkillMatchStrategy` by holding one, not by inheriting from it.

<p align="center"><img src="docs/readme/patterns/strategy.png" width="880" alt="UML class diagram of the scoring strategies and their registry"></p>

### Builder and Memento: a profile that grows and can be looked at later

`CandidateProfileBuilder` plays two roles. As a builder it collects what each stage produces (`withSkills`, `withMatch`, `withScore` and so on) and `build()` returns the immutable `CandidateProfile`. As the originator of the Memento pattern it can save its state before a stage (`createMemento`) and take it back (`restore`). `ProfileMemento` is a narrow interface that shows only metadata; the state itself sits in private records nested in the builder, so nobody else can read or change a snapshot. `ScreeningHistory` is the caretaker: it keeps the snapshots and the stage records of a run and never looks inside them.

<p align="center"><img src="docs/readme/patterns/builder-memento.png" width="860" alt="UML class diagram of the profile builder, its mementos and the history that keeps them"></p>

### Decorator and Adapter: layers around one call

`LlmClient` is a port with one operation, `complete`. `ClaudeLlmAdapter` implements it over the JDK `HttpClient` and the Anthropic Messages API. Everything else a call needs is a layer of its own: `LlmGatewayAssembler` stacks up to seven decorators around the adapter, always in the same order, and no other class may build one. Three are always there (the privacy guard, schema validation and retry); the cache, the budget guard, the circuit breaker and the request log are added when they are configured. The privacy guard is outermost, so no prompt can get past it; the cache comes next, so a repeated question costs nothing and gives the same answer.

<p align="center"><img src="docs/readme/patterns/decorator-adapter.png" width="880" alt="UML class diagram of the decorators around the LLM client and the Claude adapter"></p>

### State: an application knows what may happen next

`ApplicationLifecycle` holds exactly one `ApplicationState`. Every state is an immutable record that answers a trigger with the next state, or refuses it: a state overrides only the transitions it permits, and every other one throws. The buttons the browser shows come from the same place (`allowedActions`), so the interface cannot offer a step the lifecycle would refuse.

<p align="center"><img src="docs/readme/patterns/state.png" width="800" alt="UML class diagram of the application lifecycle and its seven states"></p>

### Verified Oracle: the model is asked, never trusted

An LLM stage does not call the model. It hands a question and a verifier to `VerifiedOracle`. The oracle asks, parses the answer and lets the verifier judge it. A rejected answer is asked again once, with a correction that lists what was wrong (`MAX_CORRECTIONS = 1`). If the second answer is rejected too, the oracle throws and the stage fails with a clear status, so a made-up quote can never become a score.

<p align="center"><img src="docs/readme/patterns/verified-oracle.png" width="880" alt="UML sequence diagram of the Verified Oracle: ask, verify, correct once"></p>

### Sanitized Channel: the type system keeps the secret

CV text can travel towards the model only inside a `SanitizedText`. Its constructor is package-private and only `PrivacyGate` calls it, which a compile-time test and an architecture rule both check. `inspect` gives the verdict at the source (`Clean` or `Quarantined`, with the outcomes pass, needs review and block), and `PiiGuardLlmClient` scans every candidate variable of every outgoing prompt and checks that it belongs to the application the request is for.

<p align="center"><img src="docs/readme/patterns/sanitized-channel.png" width="880" alt="UML class diagram of the Sanitized Channel: the gate, the sanitized text, the inspection result and the guard"></p>

## Run it

Everything is built, tested and run inside one dev container. The host needs only Docker, Git and an editor.

1. Clone the repository and open the folder in VS Code with the "Dev Containers" extension, then choose "Reopen in Container". The first build takes several minutes; it also fetches the NER model.
2. In the container terminal, build and start:

   ```bash
   (cd backend && ./mvnw -B package -DskipTests)
   java -Djava.awt.headless=true -jar backend/ecsp-app/target/ecsp.jar
   ```

3. Open `http://localhost:8080` and sign in with the token `ecsp-dev-token-not-a-secret-00000000`.

This is the offline run: the model is replaced by a fake that needs no key and no network, so the whole flow can be tried for free. Sample CVs are in [`data/samples`](data/samples) and sample postings in [`data/postings`](data/postings); all of them are invented.

From a host terminal, `scripts/dev <command>` runs one command inside the container, for example `scripts/dev ./mvnw -B verify`.

| Task | Command |
|---|---|
| Build the JAR | `(cd backend && ./mvnw -B package -DskipTests)` |
| Offline run (profile `dev`, fake model) | `java -Djava.awt.headless=true -jar backend/ecsp-app/target/ecsp.jar` |
| Live run (profile `demo`, real Claude) | Once: put your Anthropic key on one line in `.apikey` in the repository root, and `cp .env.example .env` with `ECSP_ACCESS_TOKEN` and `ECSP_PII_HMAC_KEY` filled in (`openssl rand -hex 32` each). Then: `java -Djava.awt.headless=true -jar backend/ecsp-app/target/ecsp.jar --spring.profiles.active=demo` |
| Separate data for a rehearsal | Append `--ecsp.data-dir=./ecsp-rehearsal-data` |
| Readiness check | `curl -s http://localhost:8080/actuator/health/readiness` answers `{"status":"UP"}` |
| Sign in | The access token: `ECSP_ACCESS_TOKEN` in `demo`. In `dev` the constant above, unless your `.env` sets `ECSP_ACCESS_TOKEN`, which then applies to `dev` too |
| Stop | Ctrl+C once, then wait for the shell prompt |
| Upgrade | `git pull`, build the JAR again, start again. The database migrates forward |

A live run costs little: under one cent per CV with `claude-haiku-5-5`. `.apikey` and `.env` are git-ignored and must never be committed.

Data lives in `./ecsp-data`. Back it up, restore it or purge it only while ECSP is stopped.

| Task | Command |
|---|---|
| Backup | `tar czf ecsp-data-$(date +%F).tgz ecsp-data` |
| Restore | `rm -rf ecsp-data && tar xzf ecsp-data-<date>.tgz` |
| Purge everything | `rm -rf ecsp-data` |
| Purge one posting | Copy [`docs/ops/purge-posting.sql`](docs/ops/purge-posting.sql), set `@POSTING_ID` and run it with the H2 `RunScript` tool |

<details>
<summary><b>Set up the dev container on Ubuntu, macOS or Windows</b></summary>

<br>

**Ubuntu 24.04**

1. Install Docker Engine from Docker's apt repository (`docker-ce`, `docker-ce-cli`, `containerd.io`, `docker-buildx-plugin`, `docker-compose-plugin`), not the snap.
2. `sudo usermod -aG docker $USER`, then log out and in.
3. Install VS Code and the "Dev Containers" extension.
4. `git clone <repo> ~/src/ecsp`.
5. `code ~/src/ecsp`, then "Dev Containers: Reopen in Container". The first build downloads the base image, LibreOffice, Node and the browser libraries of the tests (several minutes, once), and then the NER model files (about 260 MB, once).

**macOS (Apple Silicon or Intel)**

1. Install Docker Desktop (the build for your chip) or OrbStack and start it. Keep the defaults and give it at least 6 GB of RAM and 4 CPUs.
2. Install VS Code and the "Dev Containers" extension.
3. `git clone <repo> ~/src/ecsp`, not under Desktop, Documents or any folder that iCloud syncs.
4. `code ~/src/ecsp`, then "Dev Containers: Reopen in Container". Apple Silicon uses the native arm64 images.
5. Only if hot reload of the front end misses edits made on the host: set `ECSP_POLL=true` before the container starts.

**Windows 11**

1. Enable CPU virtualization in the BIOS or UEFI. Windows 11 23H2 or later.
2. In an administrator PowerShell: `wsl --install -d Ubuntu-24.04`. Reboot and create the Linux user.
3. Install Docker Desktop with the WSL 2 backend and enable `Ubuntu-24.04` under Settings, Resources, WSL integration.
4. In the Ubuntu terminal: `git config --global core.autocrlf input`, then `git clone <repo> ~/src/ecsp` inside WSL, never under `/mnt/c`.
5. Install VS Code on Windows with the "WSL" and "Dev Containers" extensions. From the WSL terminal run `code ~/src/ecsp`, then "Dev Containers: Reopen in Container".

**IntelliJ IDEA.** IntelliJ IDEA Ultimate opens `.devcontainer/devcontainer.json` natively. With the free edition, edit on the host, build and test with `scripts/dev` and debug through "Remote JVM Debug" on `localhost:5005`.

</details>

## Tests

```bash
cd backend && ./mvnw -B -ntp -Dplaywright.install.skip=false clean verify
```

This one command is the merge gate. It builds the front end and the back end and runs everything, in about 15 minutes:

- **End-to-end scenarios through the real application.** The four use cases are driven in a real browser with Playwright, and the API scenarios run against the started application. The model is a WireMock server or the offline fake, so no test of the gate ever calls a real LLM or needs a key. One separate smoke test talks to the real API and runs only when asked for.
- **Privacy sweeps.** A corpus of 20 invented CVs is imported and every channel is searched for their personal data: stored text, snapshots, prompts, logs and exports. A value planted on purpose proves that the sweep would notice a leak.
- **Accessibility.** axe-core checks 20 states of the interface at desktop and phone width with zero violations allowed.
- **The architecture.** 51 ArchUnit rules and the negative compile tests.
- **Pattern tests.** At least one small test per pattern that shows the pattern working by itself.
- **Coverage.** The build fails under 70 % line coverage of the pipeline, scoring and history code.

A pull request is merged only after this command is green on its last commit.

The generic forms of the three team-defined patterns live in [`docs/patterns/generic`](docs/patterns/generic/README.md), outside the Maven build. Compile and run them by hand after a change; each demo prints `ALL OK`:

```bash
javac --release 21 -Xlint:all,-serial -Werror -d target/generic $(find docs/patterns/generic -name '*.java') \
  && java -cp target/generic demo.auditedstep.Demo
```

## Repository

```text
backend/
  ecsp-domain/          the pipeline and every pattern, plain Java
  ecsp-application/     the facade, jobs, intake, export
  ecsp-infrastructure/  adapters: text, OCR, NER, Claude, database, JSON
  ecsp-app/             Spring Boot: REST, security, wiring, and the end-to-end tests
  ecsp-coverage/        the coverage gate
frontend/               the React application
data/                   invented sample CVs and postings
docs/
  bil482-spec.md        the specification: what ECSP is, down to the signatures
  responsibilities.md   who built what, and when
  patterns/generic/     the team-defined patterns in their generic form
  ops/                  the SQL to purge one posting
scripts/dev             runs one command inside the dev container
```

The specification in [`docs/bil482-spec.md`](docs/bil482-spec.md) is the authority for names, packages and behaviour. [`docs/responsibilities.md`](docs/responsibilities.md) holds the split of the work.

## Team Singleton

| | |
|---|---|
| Ali Şahin | [@Alisahin181](https://github.com/Alisahin181) |
| Hüseyin Arda Tuz | [@arda-tuz](https://github.com/arda-tuz) |
| Berkay Yıldız | [@berykay](https://github.com/berykay) |
| Mustafa Çevik | [@musticevik](https://github.com/musticevik) |

BIL482 Design Patterns, TOBB University of Economics and Technology, Fall 2026.
