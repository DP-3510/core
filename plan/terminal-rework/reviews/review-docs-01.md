# Review — docs-01 (terminal docs rewrite), round 1

- Step: docs-01 (stage: docs)
- Reviewer round: 1 — date: 2026-12-22
- Verdict: **CHANGES_REQUESTED**

## Evidence inspected

- Spec: `plan/terminal-rework/sections/verification-publication-docs.md` docs-01
  schema + touches + acceptance; `STATUS.md` docs-01 implementer notes
  (lines ~3109-3160).
- Actual diff: `git status`/`git diff` over `docs/` + `expl/` — 36 modified doc
  files, zero `expl/` changes, zero docs-02-scope files (`arguments/`,
  `migration.md` ×2, `progress-and-messages` ×2, `module-dependency-graphs.md`,
  `output-and-progress-conventions.md`, file-logging capture docs) untouched.
- Spot-checked load-bearing claims against landed code:
  - `interfaces/commands/LxCommandInt.java` (full read) vs
    `docs/api/interfaces/commands.md` — signature, default `fetchInteractiveInput()
    ==true`, `interrupt()` hook, `fetchCommandDocs()`, removed-marker note: ALL
    ACCURATE.
  - `interfaces/commands/LxCommandControllerInt.java` + `LxTerminalInt.java`
    (full reads) vs `docs/api/interfaces/{commands,terminal}.md` —
    `startCommand(invocation, command)`, `awaitCommandCompletion` retention
    lifecycle, single-awaiter, `"programmatic"` non-blocking, kebab/`$`-sigil
    normalization, `placeMetaFlag`/`fetchMetaFlags`/`fetchCommandNames`: ALL
    ACCURATE.
  - `terminal/TerminalModule.java:742-888` routing (interactive guard BEFORE
    parse, maskedLine capture, approveChain→execute, continuation fragment
    accumulation) vs `docs/architecture/README.md` terminal-model paragraph and
    `docs/{2.0.0,core}/terminal/README.md` routing section: ACCURATE — the
    terminal READMEs correctly scope `The terminal command [<name>] does not
    exist.` to the programmatic `invokeCommand` path (`TerminalModule.java:397`).
  - `terminal/engine/TerminalCommandLineParserModule.java:850-884`
    (`prepareLogicalLine`: `\\\s+`→single space) +
    `terminal/tools/TerminalInputStreamModule.java:726-812`
    (`commitContinuationFragment` deletes `\`, no space; `&&`/`&&*` space-pad)
    + `TerminalModule.java:861-888` (simple-mode space join) vs known-issues
    continuation bullet — INACCURATE (finding F2).
  - `terminal/engine/TerminalChainExecutorModule.java:408-425` (unknown segment
    → `command is not registered`) vs terminal-session.md unknown-command
    claim — INACCURATE (finding F1).
  - `modules/TerminalConfigurationsModule.java:17-38` — all 9 `TERMINAL_*`
    knobs + defaults in `docs/core/environment-and-module-builders.md` match
    field-by-field (100/8/64/100/16/64/3/300000/64).
  - `modules/ProgressModule.java:33,36` + `TerminalProgressLineBuilderModule`
    `:30-32,273` — widths 240/360, `MIN_LINE_WIDTH` 71,
    `WRAP_SAFETY_MARGIN` 1; `docs/core/terminal/TerminalProgress.md` formula
    `min(max(terminalWidth-1,71),360)` verified exact.
  - `terminal/tools/ConsoleControllerModule.java:67,86` — 80-col fallback
    claim in known-issues + ConsoleControllerModule.md verified.
  - `setters/CommandSetterModule.java` — 29 `placeCommand` registrations;
    `docs/testing/guarantees-registry.md` 28→29 + "29 dedicated command tests"
    verified (29 `*CommandTest.java` under `available_commands/`).
  - `terminal/invocation/TerminalCommandInvocation.java` — 5-arg convenience
    ctor exists; getting-started §7 `invokeCommand(new TerminalCommandInvocation(
    "ping-1","ping",Map.of(),true,"ping"))` compiles conceptually.
  - New API names all exist: `TerminalCommandInvocation`, `TerminalCommandDocs`,
    `TerminalCommandArgSpec`, `LxTerminalMetaFlagInt`,
    `TerminalApprovalControllerModule`, `TerminalChainExecutorModule`,
    `TerminalCommandLineParserModule`, `TerminalCompletionProviderModule`,
    `TerminalConfigurationsModule`, `TerminalMetaFlagControllerModule`,
    `CommandDocsFormatterModule`.
- Footers: all 21 touched evergreen pages carry
  `Last verified: … — 2026-12-22`; zero `Last verified` footers in touched
  `docs/2.0.0/` files (frozen-tree convention).
- `bash tools/docs/check-docs.sh` — RE-RUN by reviewer: markdownlint 0/579,
  links OK, mermaid OK 22, freshness OK 309 — `docs checks: OK`, EXIT 0.
- Boundaries: `docs/2.0.0/usage/terminal.md` + `docs/operations/terminal.md`
  are modified in the tree but are loop-06-owned (already APPROVED r1); docs-01
  notes state they were not touched by this step — no docs-02 scope files
  modified.

## Findings (blocking)

### F1 — `docs/operations/examples/terminal-session.md` §6 misattributes the unknown-command message (typed-input path)

The rewritten §6 twice states that an unknown typed command reports
``The terminal command [<name>] does not exist.`` — once as "Input that is
not a command … prints `The terminal command [<name>] does not exist.`" and
again as "An unknown command reports `The terminal command [<name>] does not
exist.`"

Actual landed behavior for typed input:
- unroutable first segment → `Input must start with a registered command name.`
  (`TerminalModule.java:821`; empty → `Input is empty.` at `:781`);
- unknown LATER chain segment → `chain segment [i/n] <name> failed: command is
  not registered.` (`TerminalChainExecutorModule.java:421-424`);
- `The terminal command [<name>] does not exist.` exists ONLY on the
  programmatic `invokeCommand(TerminalCommandInvocation)` path
  (`TerminalModule.java:397`).

The sibling docs-01 pages got this right — both `docs/{2.0.0,core}/terminal/README.md`
correctly scope the message to `invokeCommand`. Fix: rewrite the two bullets to
describe the real typed-input messages (and may keep the `does not exist`
message scoped to programmatic dispatch, as the READMEs do).

### F2 — `docs/operations/known-issues.md` continuation bullet states a wrong rule and a mode-dependent example as universal

Bullet: "a `\` continuation only joins at a whitespace boundary (`loa\`⏎`d-data`
→ `load-data`)".

Landed reality (verified):
- Enhanced mode: `\` must be the LAST buffer char (not a "whitespace
  boundary" requirement — `TerminalInputStreamModule.java:728-732`); joining
  deletes `\`+newline with NO space, so `loa\`⏎`d-data` → `load-data` is TRUE
  here — but so is any other mid-token join.
- Simple mode: loop-level accumulation joins fragments WITH a space and the
  parser collapses `\ `→` ` (`TerminalModule.java:871-888`,
  `TerminalCommandLineParserModule.java:862-864`), so `loa\`⏎`d-data` →
  `loa d-data`, NOT `load-data`.

The authoritative page `docs/operations/terminal.md` §"Line continuation"
(loop-06, already approved) states all of this correctly, including the
simple-mode caveat. Fix the bullet to match (e.g. "in enhanced mode `\`
deletes itself and joins with no space — keep it at a whitespace boundary for
predictable results; simple mode joins fragments with a space").

## Non-blocking observations

- N1 `docs/guides/integration/interfaces.md` (~line 50): the pseudo-signature
  sketch shows `interrupt()` default as `return /* success */ null;` — the real
  default returns `ProcessingResult.success(LogStatus.INFO, …, true)`
  (`LxCommandInt.java:83-86`). Sketch-only, but `null` contradicts the
  never-null contract; suggest `/* default: success */` or the real body.
- N2 `docs/guides/examples/consumer-bootstrap.md` §5: the taught pattern calls
  `ProcessingResult.error(…)` and then `return ProcessingResult.error(…)` —
  `ProcessingResult` emits on construction, so the example double-logs the
  error. Return the first result instead. (Same pattern check:
  `docs/api/interfaces/commands.md` usage block returns directly — clean.)
- N3 Orientation audit heuristic: doc claims 387 public types
  (105+34+147+5+96); a raw anchored-declaration sweep of `core/src/main/java`
  finds 392 files with exactly one public top-level type. The implementer
  disclosed the heuristic and the sum is internally consistent — acceptable —
  but the 5-type delta is unexplained (possibly files added by parallel steps
  after the sweep, or category-boundary differences). Recommend a recount note
  or method footnote; not worth blocking.
- N4 Stale `LxCommandInt` row survives in `docs/guides/migration.md:228` and
  `docs/2.0.0/migration.md:227` ("`void processing()` kept for terminal
  dispatch") — docs-02 scope per spec; flagging so the docs-02 implementer
  does not miss it (docs-02 acceptance already mandates the BC-break section).
- N5 Judgment calls adjudicated ACCEPTABLE: (a) orientation-audit heuristic —
  disclosed, sums verified; (b) `invokeCommand` documented as
  `TerminalCommandInvocation`-only — verified, no String overload exists
  (`LxTerminalInt.java:118`); (c) `term-stats` scope `global` — consistent with
  `$ all-stats`/`$ main-stats` precedent in the same table; (d)
  known-issues summarizes + links to the authoritative page — sound approach,
  though F2 shows the summary itself needs the fix.

## Verification evidence produced by this reviewer

- `bash tools/docs/check-docs.sh` → EXIT 0 (reproduced implementer's claim).
- Footer sweep over all touched files (scripted grep) — all evergreen pages
  2026-12-22, no 2.0.0 footers.
- `git status --short docs/ expl/` — boundary check (no docs-02 files, no expl).
- Direct reads/greps listed above; every spot-checked claim traced to
  file:line in landed code.

## Re-review requirement

Focused re-review of F1 + F2 fixes only (both are single-paragraph doc edits);
no other changes expected. N1/N2 may be folded into the same fix pass.

---

# Round-2 focused re-review — docs-01

- Step: docs-01 (stage: docs) — Reviewer round: 2 — date: 2026-12-22
- Verdict: **APPROVED**

## Scope

Verify ONLY the round-1 fixes (F1, F2 blocking; N1/N2 nits) by direct
inspection of the 5 touched doc files; no other changes expected.

## Evidence inspected (all verified against landed code)

- **F1 — `docs/operations/examples/terminal-session.md` §6 (lines 188-203):
  FIXED.** The two incorrect bullets are gone. New text states:
  unroutable/unregistered whole-line input → `Input must start with a
  registered command name.` (empty trimmed → `Input is empty.`); mid-chain
  unregistered segment → `chain segment [i/n] <name> failed: command is not
  registered.`; `The terminal command [<name>] does not exist.` explicitly
  scoped to the programmatic `invokeCommand` path.
  Code verification (corrected path `core/src/main/java/io/github/dp3510/core/terminal/`):
  - `TerminalModule.java:~815-822` — prints `Input is empty.` /
    `Input must start with a registered command name.` on the typed path.
  - `TerminalChainExecutorModule.java:~421-424` — prints
    `chain segment [i/n] <name> failed: command is not registered.`
  - `TerminalModule.java:~397` — `The terminal command [<name>] does not
    exist.` exists only in the `invokeCommand` dispatch.
  All three claims now match code exactly.
- **F2 — `docs/operations/known-issues.md:75-79` AND
  `docs/2.0.0/known-issues.md:75-79`: FIXED.** Both trees now read: enhanced
  mode requires `\` as last buffer char, joins mid-token with NO space
  (`loa\`⏎`d-data` → `load-data`); simple mode joins fragments WITH a space
  (`loa d-data`); keep `\` at a whitespace boundary. This matches the
  authoritative `docs/operations/terminal.md` §"Line continuation"
  (loop-06, already approved) wording and the verified mechanics
  (`TerminalInputStreamModule` deletes `\`+newline; `TerminalModule.java`
  simple-mode space join; parser collapses `\ `→` `).
- **N1 — `docs/guides/integration/interfaces.md:~50`: RESOLVED.** Pseudo-code
  now reads `public default ProcessingResult<Boolean> interrupt() { /* default
  success */ }` with a `// default: no-op success ProcessingResult<Boolean>`
  comment — no longer shows `return null`; consistent with the real default
  `LxCommandInt.java:83-86`.
- **N2 — `docs/guides/examples/consumer-bootstrap.md` §5: RESOLVED.** The
  `feed == null` branch is now `return ProcessingResult.error(LogStatus.WARNING,
  "The feed module is not registered.");` — returns the error result directly;
  the double-emit (bare `ProcessingResult.error(...)` + `return
  ProcessingResult.error(...)`) is gone. Catch blocks likewise return directly.
- **Footers:** all touched evergreen pages still carry
  `**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-22`
  (terminal-session.md, operations/known-issues.md, guides/integration/
  interfaces.md, guides/examples/consumer-bootstrap.md); `docs/2.0.0/
  known-issues.md` correctly has no footer (frozen-tree convention).

## Verification evidence produced by this reviewer (round 2)

- Direct reads/greps of the 5 touched files + `git diff` on the two nit files.
- `sed`/`grep` against `TerminalModule.java`, `TerminalChainExecutorModule.java`
  (io.github.dp3510.core.terminal path) — line claims re-verified.
- `bash tools/docs/check-docs.sh` re-run by reviewer → **EXIT 1**, but the
  failure is NOT in docs-01 scope: 2 broken internal links in
  `expl/downstream/integration-expectations.md:132-133`
  (`../docs/guides/migration.md`, `../docs/operations/terminal.md` — should be
  `../../docs/...` from `expl/downstream/`). That file carries uncommitted
  working-tree modifications (`git status: M`) introduced AFTER round-1
  (docs-01 round-1 recorded zero expl/ changes); markdownlint itself reports
  0 issues / 599 files. FLAGGED to orchestrator: whichever step owns the
  in-flight `expl/` edits must fix the two `../`→`../../` links before the
  docs gate can go green. docs-01's own touched files are clean.

## Findings

None blocking. Round-1 F1/F2 verified fixed; N1/N2 verified resolved; footers
intact; no scope creep observed in the touched files.

## Re-review requirement

None — step approved. The `expl/downstream/integration-expectations.md`
broken-link failure belongs to a parallel step's uncommitted work and must be
resolved by that step's owner (orchestrator to route).
