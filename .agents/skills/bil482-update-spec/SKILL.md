---
name: bil482-update-spec
description: Keep the ECSP specification (docs/bil482-spec.md), the work split (docs/responsibilities.md) and the generated GitHub issues of the work packages in step, in both directions. Use when the specification or responsibilities.md changed (update every affected issue), when a work-package issue or one of its excerpt comments was edited on GitHub or a comment asks for a change (carry it into the documents, then regenerate the issues), when a work package is added, moved or rescheduled, or to check that the issues still match the documents.
metadata:
  version: "1.0"
---

# Keep the specification and the work-package issues in step

The issues of this repository are generated views of two documents:

| Source of truth | Holds | Feeds |
|---|---|---|
| `docs/bil482-spec.md` | what ECSP is: types, normative code, rules, tests | every specification excerpt, verbatim |
| `docs/responsibilities.md` | who builds what and when: work packages (part 5), ground rules and Definition of Done (part 1), calendar (part 2), members (part 3), E2E classes (7.5), coverage map (part 9) | issue header, goal, deliverables, dependencies, Definition of Done, rules; the READ FIRST and index issues |

There is one issue per work package (`<WP id>: <title>`, assignee = owner, labels `work-package`, `sprint-N`, `kind:*`, milestone of the sprint) plus the pinned issues "READ FIRST" and the index. Each generated description and each excerpt comment starts with a hidden marker `<!-- bil482-update-spec key=<KEY> part=<i>/<n> ref=<commit> hash=<h> -->`: `ref` is the commit the text was generated from and `hash` reveals any edit made on GitHub since. Comments without the marker (discussion) are never touched.

`scripts/ecsp_issues.py` does the mechanical work (Python 3.10+, git, and `gh` logged in with write access). Run it from the repository root; below, `S` stands for `.claude/skills/bil482-update-spec/scripts/ecsp_issues.py` (Codex: the identical copy under `.agents/skills/`).

| Command | What it does |
|---|---|
| `python3 S status` | every issue: `in sync`, `needs update`, `EDITED` (changed on GitHub), `MISSING` or `ORPHAN` |
| `python3 S diff KEY` | the edits made on GitHub against what was generated, each with its excerpt source and the specification lines it quotes; then what `apply` would write |
| `python3 S apply [KEY ...]` | writes the generated descriptions, excerpt comments, titles, labels, assignees and milestones; keeps ticked checkboxes; refuses `EDITED` issues |
| `python3 S apply --accept-edits KEY` | overwrites an `EDITED` issue once its edits are in the documents |
| `python3 S apply --create` | creates the issues of new work packages (and missing labels and milestones) |
| `python3 S render [KEY ...] --out DIR` | writes the generated issues to files, to read them before publishing |
| `python3 S check` | the work split against the specification: every type, facade method, endpoint, scenario and section assigned exactly once |

KEY is a work-package id (`AR1-SHELL`), `READ-FIRST`, `INDEX` or an issue number. `--ref` defaults to `origin/main` (fetched first): issues always mirror `main`. `--ref WORKTREE` reads the files on disk, to preview an unmerged change with `status`, `diff`, `render` or `check`.

## A. The specification or responsibilities.md changed

1. The change must be merged into `main`; issues never show unmerged text.
2. `python3 S status`. If an issue is `EDITED`, do B for it first, so that nobody's edit is lost.
3. `python3 S check` and fix every error in the documents. A new type, scenario or section that no work package owns is an assignment decision for the team: add it to the right work package in part 5 (and the tables of parts 7 and 9) of `docs/responsibilities.md` by pull request, never by guessing.
4. `python3 S apply`. Edits of descriptions and comments are silent; a new excerpt comment notifies the watchers.
5. Report the issues the script updated.

To see what an unmerged change will touch: `python3 S status --ref WORKTREE` or `python3 S diff KEY --ref WORKTREE`.

## B. An issue was edited on GitHub, or a comment asks for a change

1. `python3 S status` lists the `EDITED` issues; `python3 S diff KEY` prints each edit as `-` generated and `+` GitHub lines, the excerpt it sits in (for example `[spec 13.5.2 code ScreeningService F5 F7]`) and the lines of `docs/bil482-spec.md` it quotes.
2. Decide where each edit belongs:
   - inside a specification excerpt: change those lines of `docs/bil482-spec.md`; every other issue that quotes them follows automatically;
   - header, goal, deliverables, dependencies, reviewer, deadline, Definition of Done or rules: change the work package's block in part 5 (or part 1, 2 or 3) of `docs/responsibilities.md`, keeping its format;
   - wording the script itself writes (headings, the note, the "How to deliver" steps): it is not a document; tell the person, and change the script only for a reason that holds for every issue;
   - a personal note, question or status remark: ask the person to post it as a comment; descriptions hold only generated text.
   For a comment that asks for a change, map what it asks the same way.
3. Make the change the way the specification requires: a substantive change follows the change-request process of 0.12.6 (an issue labelled `change-request`, the version line and version history of the changed document, the affected IDs). Keep the change consistent everywhere the changed identifier, signature or value is cited (search the specification for it). Never edit `AGENTS.md` or `CLAUDE.md`.
4. Verify before committing: `python3 S check --ref WORKTREE` has no error, `python3 S diff KEY --ref WORKTREE` shows no pending difference for the edited parts (the documents now generate what the person wrote), and `python3 S status --ref WORKTREE` lists the other issues the change reaches.
5. Commit on a branch and open a pull request (17.8.1). Before every commit make sure `.apikey` is neither tracked nor staged: `git ls-files --error-unmatch .apikey` must fail and `git diff --cached --name-only` must not list it.
6. After the merge: `python3 S apply --accept-edits KEY` for each edited issue, then `python3 S apply` for the rest.

## C. A new, moved or rescheduled work package

Change part 5 of `docs/responsibilities.md` (and the tables of parts 4, 7 and 9 that list the work package) by pull request; after the merge run `python3 S apply --create`. A work package that no longer exists is reported as `ORPHAN`: close its issue by hand with a comment that names where its work went.

## Rules

- The documents on `main` are the source of truth. If an issue and a document disagree, the document prevails (specification 0.5, rule GR-4).
- A hand edit of a generated description is never the final fix: carry it into the documents and regenerate.
- `apply` writes only from `main`: it refuses `--ref WORKTREE` unless `--allow-worktree` is given, which you pass only when the user explicitly asks; it also refuses to run when this script differs from the copy on `main` (pull first).
- Discussion comments are never edited or deleted; only the marked parts are.
- `.apikey` and its content never appear in a commit, an issue, a log or a command line.

## When something fails

- `... not understood` about `docs/responsibilities.md`: a work-package block lost its format (`- **Owner:** Ali. **Deadline:** ... **Effort:** n EP. **Reviewer:** ... **Kind:** ...`, `- **Builds (n types):** ...`); restore it.
- An excerpt is missing or misplaced after the specification was restructured (renumbered sections, moved code blocks): adapt the constants at the top of the script (`ITEM_ROOTS`, `NO_PACKAGE_BLOCKS`, `E2E_SUPPORT`, ...) in a pull request, then `check` and `render` and read the result before `apply`. Both copies of the skill stay identical.
- `status` reports `EDITED` right after an `apply`, and `diff` shows a character GitHub changed (a `\u0085` escape in quoted code became `^E`): GitHub rewrites some text in issues. Write the same thing differently in the document (specification 2.5 writes `\\x85` for that reason); `check` warns about such escapes.
- GitHub rate limits: the script waits and retries on its own.
