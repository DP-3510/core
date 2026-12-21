# Step C8 review — core docs sweep (rounds 1–2)

- Step: C8 (docs stage)
- Review round: 2 (focused re-review of round-1 blocking findings)
- Date: 2026-12-15
- Reviewer: independent reviewer subagent (did not write the code)
- Verdict: **APPROVED** (re-review; round 1 was CHANGES_REQUESTED, resolved)

## Evidence inspected

- `git status --short` / `git diff --stat` in `/home/main/Projects/Repositories/own/sdks/core`:
  docs/README/CHANGELOG changes are confined to `docs/1.5.0/**` (39 files), `README.md`,
  `CHANGELOG.md`, plus `expl/README.md` and `expl/environment/file-logging.env.example`
  (docs-adjacent example updates consistent with the `<run>`→`current-run` rename; see
  non-blocking observation). All `.java` modifications and untracked `.java` files belong to
  earlier approved steps (C1–C7) and were not reviewed here.
- `docs/1.5.0/terminal/README.md` command tables vs
  `core/src/main/java/io/github/dp3510/core/setters/CommandSetter.java` (lines 23–77) and
  `HelpCommand.java` (lines 25–56): all 26 canonical registrations present
  (7 main + 12 status + 7 management), zero old/alias names.
- `docs/1.5.0/components/FileLogging.md` vs
  `core/src/main/java/io/github/dp3510/core/tools/debugging/FileLoggingController.java`
  (`RUN_FOLDER_NAME="current-run"` line 21, `LEGACY_RUN_FOLDER_NAME="<run>"` line 22,
  `isRunDirectoryName`/`isActiveRunCollisionIndex` lines 188–220: digits-only `N>=2`,
  no leading zeros, `Integer.parseInt` overflow → not recognized — matches doc claims).
- `docs/1.5.0/components/TerminalProgress.md` vs
  `core/src/main/java/io/github/dp3510/core/tools/progress/TerminalProgressLineBuilder.java`
  (`PROGRESS_NAME_MAX_LENGTH=24`, `PROGRESS_DESCRIPTION_MAX_LENGTH=48`,
  `PROGRESS_PERCENT_WIDTH=13`, `PROGRESS_ETA_WIDTH=9`, `FIXED_COLUMNS_OVERHEAD=53`,
  `MIN_BAR_WIDTH=10`, `MIN_LINE_WIDTH=71`, `MAX_LINE_WIDTH=120`, percent `setScale(9)`,
  `~` truncation marker via `AnsiText.truncate`, ETA `~HH:MM:SS`/`~--:--:--` capped at
  `99:59:59`) and `TerminalProgressDisplayController.java`
  (`MAX_VISIBLE_PROGRESS_ROWS=8`, collapsed `… +N more` row built as a synthetic
  zero-percent `PERCENT`/`RUNNING` strict line — matches the doc's claim that the summary
  row shows `0.000000000%` and `~--:--:--`).
- `CHANGELOG.md` `[1.5.1]` section: verified against code — rename list matches C7
  registrations, new commands (`$ env`, `$ env-var`, `$ env-edit`, `$ log-audit`) exist as
  untracked new classes, deadlock fix names
  (`captureDirectWriteQuietly`, `printStreamFailure`, deferred `ProcessingResult`) match
  the C3b review evidence, `successWithoutOutput`/`errorWithoutOutput`
  (ProcessingResult.java:144,201,208), `isOverridden`/`fetchOverriddenKeys`
  (Environment.java:173,182), `Output.formatTable`/`printTable` (Output.java:102–218),
  `LxTerminalLeaseOwnerInt.java` all exist.
- Greps run by reviewer:
  - `<run>` across `docs/1.5.0/`, `README.md`, `CHANGELOG.md`, `expl/`, `docker/`:
    remaining hits are only intentional legacy-migration/historical references
    (FileLogging.md:111, getting-started.md:236, platform-support.md:80–94,
    logging-and-diagnostics.md:35, README.md:78, CHANGELOG.md:137–139,210).
  - Old command names (`debugging-stats`, `runtime-stats`, `network-stats`,
    `vault-stats`, `clients-stats`, `secrets-stats`, `all-secrets-stats`, `perf-stats`,
    `modules-stats`, `add-modules-stats`, `edit-env`, `edit-env-var`, `rebuild-conf`,
    `rebuild-config`, `rebuild-tools`, `load-ntw-secrets`, `load-network-secrets`,
    `remove-secrets`, `gc-collect`, `stats`, `clnts-stats`, `clnt-stats`, `run-stats`,
    `src-stats`) across `docs/1.5.0/`, `README.md`, `expl/`, `docker/`: **zero hits**.
  - Code-fence parity check on every changed `.md`: all even (no broken fences).

## Findings

### Blocking

1. **Two stale "only one live progress session" claims survived the docs sweep** — they
   contradict the nested-session model implemented in C3b/C3c and correctly documented in
   `docs/1.5.0/components/TerminalProgress.md` ("A second `start` while sessions are live
   no longer fails: it creates a nested child session") and the fixed
   `docs/1.5.0/known-issues.md:69` bullet:
   - `docs/1.5.0/terminal/README.md:241-242` — "…`completeFailed()`). Only one live progress
     session may be active per progress controller at a time." (last sentence of the
     "Progress output" section; the paragraph was rewritten by C8 but this stale sentence
     was kept).
   - `docs/1.5.0/integration/README.md:233-235` — "Only one live progress session may be
     active per controller, so layer sessions must be sequential with the
     `core-bootstrap` session, which always completes before terminal startup." (file was
     edited by C8 for the command-name sweep at line ~246 but this stale claim was missed).
   Required fix: rewrite both sentences to describe nested sessions (stack of live sessions
   per controller, display capped at 8 rows with `… +N more`, see
   `../components/TerminalProgress.md`), or remove the exclusivity claim. Acceptance
   criterion "docs accuracy" is violated by a false behavioral contract in two places.

### Non-blocking observations

- `docs/1.5.0/terminal/README.md` command-table descriptions are elaborations of the
  `$ help` strings (e.g. `$ rtm-stats` adds "modules, clients, tools, and secret metadata";
  `$ env-edit` adds "existing runtime"; `$ ld-ntw-sec` adds "depending on configurations").
  They are arguably more precise and consistent with `CommandSetter`; no action required.
- `$ sec-stats` and `$ allsec-stats` both register `AllSecretsStatusCommand` and print the
  same "Loaded secrets" section, yet the docs (and `$ help`) give them different
  descriptions. This mirrors the help text exactly, so docs are faithful; the underlying
  duplication was already noted as non-blocking in the C7 review.
- Scope note: `expl/README.md` and `expl/environment/file-logging.env.example` were also
  modified — outside the literal "docs/1.5.0 + README + CHANGELOG" list but squarely within
  the docs-sweep intent (the env example still described the literal `<run>` folder and the
  Windows reserved-character caveat). Consistent and correct; noted for the record.
- `docs/1.5.0/terminal/README.md:5` says the terminal thread behavior dates to "1.3.0" and
  command threads to "1.5.0" — plausible per earlier steps; not independently re-verified
  against git history (low risk, descriptive only).

## Verification evidence produced by this reviewer

All greps/diffs listed above were run by the reviewer in this session; no implementer
evidence was reused. No build was run (docs-only step, no code changes — consistent with
the implementer's note).

## Re-review requirement

Yes — one focused re-review of the two corrected sentences is sufficient; all other
verification already passed.

---

## Re-review (round 2) — 2026-12-15

Verdict: **APPROVED**. Both round-1 blocking findings are resolved and verified
against `docs/1.5.0/components/TerminalProgress.md` (Nested sessions section,
lines 129–166) and the code.

### Verified fixes

1. `docs/1.5.0/terminal/README.md:241-244` now reads: "…(`complete()`,
   `completeInterrupted()`, or `completeFailed()`). Sessions may nest: a start
   while other sessions are live attaches to the innermost non-final session as
   a child, and the stack renders as flat strict rows root→leaf inside the same
   footer block (see `../components/TerminalProgress.md#nested-sessions`)." —
   matches the doc contract and code.
2. `docs/1.5.0/integration/README.md:233-236` now reads: "Live sessions form a
   nestable stack — a start while other sessions are live attaches to the
   innermost non-final session as a child and the rows render root→leaf — so
   layer sessions may overlap, though the `core-bootstrap` session always
   completes before terminal startup and never nests under later work." —
   correct nested-session wording; the retained `core-bootstrap`
   sequential-completion caveat is accurate (bootstrap finalizes before
   terminal startup, so it never actually nests).

### Code evidence (re-verified by reviewer)

- `core/src/main/java/io/github/dp3510/core/tools/progress/TerminalProgressController.java`:
  `startProgressInternal` lines 339–366 — when `parentProgress == null` the
  implicit parent is `fetchInnermostSessionUnsafe()` (lines 427–439: deepest
  session by `depth` among non-final sessions), matching "innermost non-final
  session"; sessions are stored in start order which doubles as root→leaf
  (line 22 comment, `SESSIONS.add` at line 366).
- `core/src/main/java/io/github/dp3510/core/tools/progress/TerminalProgressDisplayController.java`:
  `MAX_VISIBLE_PROGRESS_ROWS = 8` (line 28), lines collected "in root->leaf
  order" and rendered as one footer block (lines 22, 41, 251, 290–295) —
  matches "flat strict rows root→leaf inside the same footer block".
- `docs/1.5.0/components/TerminalProgress.md:80-86, 129-166` confirms the same
  contract (innermost non-final implicit parent, root→leaf stacked rows in one
  footer block, 8-row display cap).

### Stale-claim sweep (docs/1.5.0)

Reviewer re-ran greps for single-session/exclusivity phrasing
(`single/one live session`, `only one`, `already active`, `reject`,
`exclusive`, `concurrent` progress claims). Remaining hits are either
intentional (`terminal/README.md:192` "Only one input-consuming command" —
about terminal input commands, not progress sessions; unrelated and correct)
or non-exclusive descriptive phrasing ("a progress session is active",
`architecture/README.md:181`; "the live progress row", `usage/terminal.md`) —
presence statements, not exclusivity claims; no stale contract remains.
`known-issues.md:69-72` correctly documents nested sessions.

Round-1 verdict CHANGES_REQUESTED is superseded by this APPROVED re-review.
