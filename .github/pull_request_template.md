**Work package**
<work package id> - closes #<issue>

**What changed**
-

**Patterns touched (PAT/H ids) and traceability (FR/NFR/AT ids)**
-

**How it was verified**
- [ ] Merge gate (17.7.3): C2 green in the dev container on the rebased branch: `<BUILD SUCCESS line, date, commit id>`
- [ ] E2E / acceptance test added or updated: <test class and method>
- [ ] UI checked in both themes (Lumen, Ink) at 1280x800 and 390x844 (if UI changed)

**Checklist**
- [ ] No secrets, real personal data, CV text or LLM payloads in code, logs, fixtures or screenshots
- [ ] `.apikey` is neither tracked nor staged (`git ls-files --error-unmatch .apikey` fails); `AGENTS.md` and `CLAUDE.md` unchanged or changed together on request
- [ ] Prompt change = new version file; no edited Flyway migration
- [ ] Definition of Done checked by me (no reviewer requested)
