# Review — docs-02 (env-argument docs + migration.md BC-break + expl update)

- Step: docs-02 — stage: docs — review round: 1 — date: 2026-12-22
- Verdict: **CHANGES_REQUESTED**

## Evidence inspected

- Spec: `plan/terminal-rework/sections/verification-publication-docs.md` docs-02
  (touches + acceptance); implementer notes in `STATUS.md` (docs-02 agent notes).
- New files: `docs/2.0.0/arguments/terminal/` (README + 9 knob pages) and
  `docs/reference/configuration/variables/terminal/` (README + 9 knob pages) —
  20 new files total (assignment said 22; actual count is 20, 10 per tree).
- Changed files (docs-02 subset of the working tree): both `arguments/README.md`
  + `variables/README.md` index pages, both `reference/configuration/README.md`
  consolidated table, `TERMINAL_PROGRESS_{DEFAULT_WIDTH,MAX_LINE_WIDTH,BLINK_PERIOD_MS}`
  pages in both trees + progress READMEs, `docs/2.0.0/migration.md` +
  `docs/guides/migration.md` (§11 + §5.2/§6/§7/§8/§10 touch-ups),
  `docs/{2.0.0,guides}/usage|progress-and-messages.md`,
  `docs/guides/examples/consumer-bootstrap.md`,
  `docs/core/output-and-progress-conventions.md`,
  `docs/core/module-dependency-graphs.md`, `expl/README.md`,
  `expl/downstream/integration-expectations.md`,
  `FILE_LOGGING_TERMINAL_CAPTURE` pages (arguments + variables trees) and
  `FileLogging.md` component pages (both trees).
- Verification re-run by reviewer: `bash tools/docs/check-docs.sh` → **EXIT 0**
  (markdownlint 599 files / 0 issues; check-links OK — the docs-01 r2 flagged
  `expl/downstream/integration-expectations.md:132-133` links now resolve as
  `../../docs/guides/migration.md` + `../../docs/operations/terminal.md`, both
  targets exist; check-mermaid OK 22 blocks; check-freshness OK 319 files,
  0 warnings).
- Code cross-checks (all reviewer-produced greps/reads):
  - `TerminalConfigurationsModule.java:30-38` defaults = 100/8/64/100/16/64/3/
    300000/64 — matches every knob page `## Default` in BOTH trees and both
    index tables.
  - `TerminalProgressLineBuilderModule.java:22,31` — `DEFAULT_TERMINAL_WIDTH=240`,
    `MAX_LINE_WIDTH=360`; blink clock = `TerminalProgressBlinkClockModule`
    (single daemon `"terminal-progress-blink-clock"`, per-tick phase flip) —
    BLINK_PERIOD_MS pages describe it accurately.
  - Lazy resolution verified in code: `ModuleManager.getModule(
    TerminalConfigurationsModule.class)` inside `resolve*()` methods of
    `TerminalInputStreamModule`, `TerminalCompletionProviderModule`,
    `TerminalCommandLineParserModule`, `TerminalApprovalControllerModule`,
    `TerminalChainExecutorModule`, `TerminalCommandControllerModule` — matches
    the "lazy resolver / absent-module default" notes on every knob page.
  - `>= 1` validation + all-or-nothing parse confirmed via
    `TerminalConfigurationsModuleBuilder` (config-01, previously approved).
  - migration.md §11 verified against code: `LxCommandInt.fetchInteractiveInput()`
    default `true` (`LxCommandInt.java:107`); marker interfaces deleted (git
    status `D` on both); `invokeCommand(TerminalCommandInvocation)` /
    `startCommand(invocation, command)` / `awaitCommandCompletion` /
    `fetchCommandNames()` all present on `LxTerminalInt`/`LxCommandControllerInt`;
    undeclared-arg REJECT = parser errors "Unknown argument"/"Unexpected
    argument" (`TerminalCommandLineParserModule.java:469,499`);
    `--change-args`-zero-args inert and `help <cmd>` approval follow from the
    engine-03 R1 trigger (prompt iff `fetchArguments()` non-empty && !approved)
    — meta flags stripped pre-validation, so bare `cmd --change-args` has empty
    args → no prompt; `$ help gc` has supplied args → prompt. Accurate.
  - Timeout→`&&`-gate claim verified: `TerminalChainExecutorModule.java:472-479`
    maps timeout/evicted/untracked to `SegmentResult.FAILED`.
  - FileLogging capture kinds `command`/`command-answer`/`invalid`/
    `approval-answer` match `TerminalModule.java:65-72` constants and
    `TerminalApprovalControllerModule` capture seam; docs text matches.
- Footers: all touched evergreen pages carry `**Last verified:**
  2.0.0-beta-01-SNAPSHOT — 2026-12-22` EXCEPT one (see F1). `docs/2.0.0/**`
  frozen tree carries no footers (convention confirmed: `check-freshness.py`
  `FROZEN_DIR_RE` exempts `docs/\d*/`; grep confirms zero `Last verified` in the
  touched 2.0.0 files). `expl/**` is outside `DOCS_PREFIX` — no footer required,
  consistent with all existing expl pages.

## Findings (blocking)

### F1 — Stale `Last verified` footer on a docs-02-touched evergreen page

`docs/core/output-and-progress-conventions.md` — docs-02 changed substantive
content (the per-session 500 ms blink driver description replaced with the
shared `TerminalProgressBlinkClockModule` clock, diff hunk @@ -140,11 +140,14 @@)
but the footer still reads `**Last verified:** 2.0.0-beta-01-SNAPSHOT —
2026-12-17`. Protocol §5 docs-gate discipline: touched pages carry an accurate
`Last verified` footer; the review checklist for this step requires evergreen
footers at 2026-12-22. Every other docs-02-touched evergreen page was bumped to
2026-12-22 — this one was missed. Fix: update the footer date to 2026-12-22.
(check-freshness does not catch this — it enforces presence/staleness
thresholds, not edit-date sync — so the gate stays green either way; the defect
is footer accuracy, not gate failure.)

## Non-blocking observations

- N1 — `docs/2.0.0/migration.md:294` (pre-existing, NOT introduced by docs-02):
  `` `TERMINAL_PROGRESS_*` (8 vars under ``arguments/perf-module/`/progress/`) ``
  contains a malformed inline-code span and a stale path (actual dir is
  `arguments/progress/`). Adjacent line 295 (docs-02's new `TERMINAL_*` bullet)
  is correct. Out of docs-02's declared scope; worth an opportunistic fix in a
  later docs pass.
- N2 — Capture-kind nuance: `TerminalModule.java:754-758` captures `\`
  continuation fragments verbatim under kind `"command"`, while the new docs
  describe `command` as "the masked logical line". The submitted logical line
  IS masked (`chain.maskedLine()` at :827); fragments are an intermediate
  capture. Doc wording is not wrong for submitted lines but does not mention
  fragment capture — acceptable precision level, noted for completeness.
- N3 — `tools/docs/list-md-files.sh` (`grep -v '^plan/'`) is modified in the
  working tree but is NOT a docs-02 touch — it is the orchestrator-adjudicated
  docs-gate lint-debt fix recorded in STATUS.md ("Orchestrator adjudications
  2026-10-22 session"). Verified the change is exactly the adjudicated one and
  is required for check-docs.sh to pass (plan/** carries ~2080 pre-existing
  markdownlint violations). Not counted against docs-02.
- N4 — `expl/consumer-maven/**` required no changes: verified it contains no
  `LxCommandInt` implementations or `invokeCommand`/`placeCommand` call sites
  (only `TerminalProgressExample` using the unchanged progress-runner API).
  Touch satisfied vacuously.
- N5 — env.example files deliberately untouched: adjudicated ACCEPTABLE.
  `expl/environment/file-logging.env.example` and
  `docker/java-21/core-env/progress*.env.example` set explicit custom values
  (`IS_CUSTOM=true`); comments say unset vars fall back to "the builder
  default documented in docs/2.0.0/arguments/progress/" without restating
  numeric defaults, so no stale-default claim exists in them.
- N6 — Deviations adjudicated ACCEPTABLE: `docs/reference/configuration/README.md`
  (consolidated index — leaving it stale would contradict the new terminal/
  section and the 240/360 defaults; same-concern) and `docs/core/logging/
  FileLogging.md` + `docs/2.0.0/components/FileLogging.md` (capture-kind text —
  squarely inside the "file-logging capture docs if kinds changed" touch).

## Deviations adjudication summary

- `reference/configuration/README.md` + FileLogging pages outside literal
  touches → ACCEPTABLE (same concern; prevents self-contradicting docs).
- `env.example` files untouched → ACCEPTABLE (explicit overrides, no stale
  defaults documented).
- `tools/docs/list-md-files.sh` → orchestrator-adjudicated, not docs-02 scope.

## Re-review

Required after F1 fix — focused pass on the footer line only; everything else
verified clean.

---

# Review — docs-02 — ROUND 2 (focused re-review of F1 fix)

- Step: docs-02 — stage: docs — review round: 2 — date: 2026-12-22
- Verdict: **APPROVED**

## Evidence inspected (reviewer-produced)

- (a) Footer fix: `docs/core/output-and-progress-conventions.md:199` now reads
  `**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-22` — exact required value.
  `git diff` of the file shows ONLY the previously-reviewed content hunk
  (`@@ -140,11 +140,14 @@`, shared blink-clock description — identical to what
  round 1 inspected) plus the footer line change `2026-12-17 → 2026-12-22`.
  Nothing else changed in the file.
- (b) Stale-footer audit across docs-02-touched evergreen files (reviewer
  re-grep, not just implementer claim): every docs-02-touched evergreen page
  carries `2026-12-22` —
  `docs/reference/configuration/variables/terminal/` (README + all 9 knob
  pages), `variables/progress/{README,TERMINAL_PROGRESS_{DEFAULT_WIDTH,
  MAX_LINE_WIDTH,BLINK_PERIOD_MS}}`, `variables/file-logging/
  FILE_LOGGING_TERMINAL_CAPTURE.md`, `docs/reference/configuration/README.md`,
  `docs/reference/configuration/variables/README.md`,
  `docs/guides/{migration,progress-and-messages}.md`,
  `docs/guides/examples/consumer-bootstrap.md`,
  `docs/core/{output-and-progress-conventions,module-dependency-graphs,
  logging/FileLogging}.md`, `docs/core/environment-and-module-builders.md`.
  Frozen `docs/2.0.0/**` pages carry no footers (convention confirmed in r1);
  `expl/**` requires none. The repo-wide `grep -v 2026-12-22` sweep shows older
  dates only on pages NOT touched by docs-02 (owned by other steps).
- (c) Nothing else changed: `git status --porcelain` docs/expl subset unchanged
  in scope; the only delta attributable to this fix round is the single footer
  line verified above. Implementer claim of `check-docs.sh` EXIT 0 reused
  (footer-only change cannot affect gates; r1 reviewer already reproduced
  EXIT 0 on the identical tree minus one date string).

## Findings

None. F1 resolved; no new findings.

## Non-blocking observations

Carried forward from round 1 (N1–N6) — all non-blocking, none require action
for this step.

## Re-review

Not required — focused pass complete, all acceptance criteria satisfied.
