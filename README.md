# explainable-cv-screening-pipeline

ECSP, the Explainable CV Screening Pipeline of team Singleton (BIL482 Design Patterns, Fall 2026). What to build is specified in [`docs/bil482-spec.md`](docs/bil482-spec.md); who builds which part and when is in [`docs/responsibilities.md`](docs/responsibilities.md). Every work package has a GitHub issue generated from these two documents; start with the pinned issue "READ FIRST".

## Agent skills

This repository ships two skills at project scope, so Claude Code and Codex load them automatically when started in this folder. Each skill exists twice with the same content, under `.claude/skills/` (Claude Code) and `.agents/skills/` (Codex); update both copies together.

- [create-uml-seq-diagram](https://github.com/arda-tuz/create-uml-seq-diagram-skill): draws UML 2.5.1 class and sequence diagrams as HTML/SVG. Use `/create-uml-seq-diagram` (Claude Code) or `$create-uml-seq-diagram` (Codex), or just ask for a UML diagram. Needs Python 3.10+ (Chrome or Chromium for the render check and PNG export).
- bil482-update-spec: keeps `docs/bil482-spec.md`, `docs/responsibilities.md` and the work-package issues in step, in both directions. After a change of either document it updates every affected issue; when an issue is edited on GitHub it carries the edit into the documents and regenerates the issues. Use `/bil482-update-spec` (Claude Code) or `$bil482-update-spec` (Codex), or ask to sync the specification and the issues. Needs Python 3.10+, git and the GitHub CLI (`gh`) logged in with write access.
