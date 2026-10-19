# Rules for AI coding agents

1. Never modify `AGENTS.md` or `CLAUDE.md` unless the user explicitly asks you to.
2. The `.apikey` file must never be tracked by git and must never be leaked in any way. Before every commit, check that `.apikey` is not tracked and is not part of the commit (`git ls-files --error-unmatch .apikey` must fail and `git diff --cached --name-only` must not list it).

## Development environment

- Build, test and run commands run inside the dev container (`.devcontainer/`). If `tesseract --version` fails you are on the host: prefix the command with `scripts/dev`, for example `scripts/dev ./mvnw -B verify`.
- Never read, print, copy or log the contents of `.apikey`. Tests use WireMock and the offline fake and need no key.
- Read `docs/bil482-spec.md` (the implementation specification) before writing code, and follow its LLM efficiency rules.
