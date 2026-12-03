# explainable-cv-screening-pipeline

ECSP, the Explainable CV Screening Pipeline of team Singleton (BIL482 Design Patterns, Fall 2026). What to build is specified in [`docs/bil482-spec.md`](docs/bil482-spec.md); who builds which part and when is in [`docs/responsibilities.md`](docs/responsibilities.md). Every work package has a GitHub issue generated from these two documents; start with the pinned issue "READ FIRST".

## Quick start

Everything is built, tested and run inside one dev container (`.devcontainer/`); the host needs only Docker, Git and an editor (spec 2.9.3, 17.5).

1. Install Docker (Docker Engine on Linux, Docker Desktop on macOS and Windows with WSL 2) and VS Code with the "Dev Containers" extension.
2. Clone the repository (on Windows inside WSL, never under `/mnt/c`) and create your own `.apikey` in the repository root: one line, your Anthropic key (`printf '%s\n' '<your key>' > .apikey && chmod 600 .apikey`). It is git-ignored and never committed.
3. Open the folder in VS Code and run "Dev Containers: Reopen in Container". The first build takes several minutes; it also activates the git hooks and fetches the NER models.
4. In the container terminal: `cd backend && ./mvnw -B verify` (the merge gate C2 adds `-Dplaywright.install.skip=false clean`; `-Pbackend-only` skips the front-end for a quick back-end build).

From a host terminal, `scripts/dev <command>` runs one command inside the container, for example `scripts/dev ./mvnw -B verify`. After a change of `.devcontainer/`, build the image again once: `docker compose -f .devcontainer/compose.yaml up -d --build dev` (`scripts/dev` builds only when the container is not running).

## Running ECSP

ECSP is never deployed: the executable JAR runs inside the dev container, with the repository root as working directory (spec 17.6). Every command below runs in the container terminal at the repository root.

| Task | Command |
|---|---|
| Build the JAR | `(cd backend && ./mvnw -B package -DskipTests)` |
| Offline run (profile `dev`, fake LLM, synthetic data) | `java -Djava.awt.headless=true -jar backend/ecsp-app/target/ecsp.jar` |
| Live demo (profile `demo`, real Claude) | once: `.apikey` in the repository root and `cp .env.example .env` with `ECSP_ACCESS_TOKEN` and `ECSP_PII_HMAC_KEY` filled in (`openssl rand -hex 32` each); then `java -Djava.awt.headless=true -jar backend/ecsp-app/target/ecsp.jar --spring.profiles.active=demo` |
| Separate data for a rehearsal | append `--ecsp.data-dir=./ecsp-rehearsal-data` |
| Readiness check | `curl -s http://localhost:8080/actuator/health/readiness` answers `{"status":"UP"}` (HTTP 503 while `db` or `ocr` is down) |
| Open | `http://localhost:8080` on the host; log in with the access token (`ECSP_ACCESS_TOKEN` in `demo`; in `dev` the constant `ecsp-dev-token-not-a-secret-00000000`, unless your `.env` sets `ECSP_ACCESS_TOKEN`, which then applies to `dev` too) |
| Stop | Ctrl+C once, then wait for the shell prompt; never `kill -9` |
| Upgrade | `git pull`, rebuild the JAR, start again (Flyway migrates forward) |

Data lives in `./ecsp-data` (git-ignored). Back it up, restore it or purge it only while ECSP is stopped (spec 17.6.2):

| Task | Command |
|---|---|
| Backup | `tar czf ecsp-data-$(date +%F).tgz ecsp-data` (personal data once real CVs were imported: keep it local, delete it at closure) |
| Restore | `rm -rf ecsp-data && tar xzf ecsp-data-<date>.tgz` |
| Purge everything | `rm -rf ecsp-data` |
| Purge one posting | copy [`docs/ops/purge-posting.sql`](docs/ops/purge-posting.sql), set `@POSTING_ID`, run it with H2 `RunScript` as described in spec 17.10.4 P2 |

## Dev container: one-time setup per OS

The dev container is the only supported toolchain (spec 17.5.7); these steps follow spec 17.5.5. Every command after the setup runs in the container terminal, or from a host terminal through `scripts/dev`.

**Ubuntu 24.04**

1. Install Docker Engine from Docker's apt repository (`docker-ce`, `docker-ce-cli`, `containerd.io`, `docker-buildx-plugin`, `docker-compose-plugin`), not the snap.
2. `sudo usermod -aG docker $USER`, then log out and in.
3. Install VS Code and the "Dev Containers" extension.
4. `git clone <repo> ~/src/ecsp`; create `.apikey` in `~/src/ecsp` (one line, the key; `chmod 600 .apikey`).
5. `code ~/src/ecsp`, then "Dev Containers: Reopen in Container". The first build downloads the base image, LibreOffice, Node and the Playwright libraries (several minutes, once); `postCreateCommand` fetches the NER model files (about 260 MB, once).

**macOS (Apple Silicon or Intel)**

1. Install Docker Desktop (the build for your chip) or OrbStack and start it; keep the defaults (Apple Virtualization framework, VirtioFS); Resources: at least 6 GB RAM and 4 CPUs.
2. Install VS Code and the "Dev Containers" extension.
3. `git clone <repo> ~/src/ecsp` (not under Desktop, Documents or any iCloud-synced folder); create `.apikey`.
4. `code ~/src/ecsp`, then "Dev Containers: Reopen in Container". Apple Silicon uses the native arm64 images (no emulation).
5. Only if Vite hot reload misses edits made by a host-side tool: set `ECSP_POLL=true` before the container starts.

**Windows 11**

1. Enable CPU virtualization in BIOS/UEFI; Windows 11 23H2 or later.
2. In an administrator PowerShell: `wsl --install -d Ubuntu-24.04`; reboot; create the Linux user.
3. Install Docker Desktop with the WSL 2 backend; Settings > Resources > WSL integration: enable `Ubuntu-24.04` (optionally cap the memory in `%UserProfile%\.wslconfig`, `[wsl2] memory=8GB`).
4. In the Ubuntu terminal: `git config --global core.autocrlf input`, then `git clone <repo> ~/src/ecsp` inside WSL (never under `/mnt/c`), and create `.apikey` there with an editor that saves LF.
5. Install VS Code on Windows with the "WSL" and "Dev Containers" extensions; from the WSL terminal run `code ~/src/ecsp`, then "Dev Containers: Reopen in Container".
6. Run Claude Code and Codex only in the container terminal, never on the Windows side for this repository.

**IntelliJ IDEA (any OS).** IntelliJ IDEA Ultimate opens `.devcontainer/devcontainer.json` natively, so the IDE, its terminal and the build run in the container. With the free edition, edit on the host, build and test with `scripts/dev` and debug through "Remote JVM Debug" on `localhost:5005`.

After the setup, run the day-1 checks of spec 17.5.8 once and record them in [`docs/qa-notes.md`](docs/qa-notes.md).

## Generic pattern samples

The generic forms of the team-defined patterns live in [`docs/patterns/generic/`](docs/patterns/generic/README.md), outside the Maven build. Compile and run them by hand in the container terminal after a change (no CI, spec 4.31); each demo prints `ALL OK`.

- Audited Step (PAT-09): `javac --release 21 -Xlint:all,-serial -Werror -d target/generic $(find docs/patterns/generic -name '*.java') && java -cp target/generic demo.auditedstep.Demo`

## Agent skills

This repository ships two skills at project scope, so Claude Code and Codex load them automatically when started in this folder. Each skill exists twice with the same content, under `.claude/skills/` (Claude Code) and `.agents/skills/` (Codex); update both copies together.

- [create-uml-seq-diagram](https://github.com/arda-tuz/create-uml-seq-diagram-skill): draws UML 2.5.1 class and sequence diagrams as HTML/SVG. Use `/create-uml-seq-diagram` (Claude Code) or `$create-uml-seq-diagram` (Codex), or just ask for a UML diagram. Needs Python 3.10+ (Chrome or Chromium for the render check and PNG export).
- bil482-update-spec: keeps `docs/bil482-spec.md`, `docs/responsibilities.md` and the work-package issues in step, in both directions. After a change of either document it updates every affected issue; when an issue is edited on GitHub it carries the edit into the documents and regenerates the issues. Use `/bil482-update-spec` (Claude Code) or `$bil482-update-spec` (Codex), or ask to sync the specification and the issues. Needs Python 3.10+, git and the GitHub CLI (`gh`) logged in with write access.
