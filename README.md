# explainable-cv-screening-pipeline

## Agent skills

This repository ships the [create-uml-seq-diagram](https://github.com/arda-tuz/create-uml-seq-diagram-skill) skill at project scope, so Claude Code and Codex load it automatically when started in this folder:

- Claude Code: `.claude/skills/create-uml-seq-diagram/` (use `/create-uml-seq-diagram` or just ask for a UML diagram)
- Codex: `.agents/skills/create-uml-seq-diagram/` (use `$create-uml-seq-diagram` or just ask for a UML diagram)

It draws UML 2.5.1 class and sequence diagrams as HTML/SVG and needs Python 3.10+ (Chrome or Chromium for the render check and PNG export). Both folders hold the same copy; update them together.
