# terminal-rework — Bash-like terminal and command contract rework

- Slug: `terminal-rework`
- Created: 2026-12-22
- Last updated: 2026-12-22
- STATUS: IN_REVIEW
- Work type: `dev` → purpose branch `main-dev`

## Goal and one-sentence outcome

Rework core's terminal into a bash-like command line (line continuation, `&&`/`&&*` chaining, `-y` approval gate, `--change-args`, `--help`, history, tab completion) backed by a new breaking `LxCommandInt` contract where commands declare `LinkedHashMap<String,String>` args plus docs, plus a small non-breaking progress-bar fix (synced blink across nested bars, triple default length).

## Confirmed scope (from user intake, 2026-12-22)

- `LxCommandInt` rework (BREAKING): each command exposes one `LinkedHashMap<String,String>` of arg name → raw string value, plus a docs structure feeding `--help`. Type map dropped — terminal is a pure filter/encoder; commands interpret string values themselves.
- `--help` is native to the standard command contract; `$ help` (core built-in, `$` prefix reserved for core commands) lists all registered commands + short descriptions; `<cmd> --help` shows full arg docs/examples/explanations. No `--MAN`.
- Meta flags: `-` single-dash short (`-y`), `--` long (`--change-args`, `--help`). Extensible via additional interfaces; upper layers can register their own.
- Approval: every command WITH declared args requires `-y` or interactive approval — no exceptions, per-invocation even inside chains. Commands without declared args skip approval; interactive prompting itself counts as consent.
- `--change-args`: at the approval prompt, args can be patched; after editing the command still waits — `-y`/approval still required to execute.
- Chains: `&&` = run next only on success; `&&*` = run next regardless. Approval behavior unchanged per command.
- Terminal input: bash-style `\` continuation (editor-level in raw mode + loop-level accumulation for simple mode); no quoting; `$`-prefix kept as cosmetic alias — canonical registry keys are bare names; dedicated command threads kept; interruption folded into the fundamental command int (breaking `LxInterruptibleCommandInt`/`LxNonInteractiveCommandInt` merge).
- History: `↑`/`↓` recall (already exists in raw-mode editor; extended to bare/chained lines + env-capped).
- Tab completion (Kali-style): no args typed → propose args/flags; partial text → complete/list. Rendered through the existing footer erase/redraw machinery.
- Progress bar fix (NON-BREAKING): sync blink phase across nested progress bars via shared blink clock; triple default bar length (interpreted as tripling the width-budget defaults — flagged for critic veto, see progress-bar-fix.md A-prog-1).

## Explicit non-goals

- No quoting/escaping support in the command line.
- No `||`, `;`, `|` chain operators (only `&&` and `&&*`).
- No `--MAN` command.
- Downstream L1/L2 consumer migration is OUT OF SCOPE for this initiative (descoped by user 2026-12-22; consumer inventory remains in research/ for future per-repo initiatives).

## Current-state constraints (evidence in research/)

- `LxCommandInt` today: `void processing()` + default `execute()` bridge; dispatch is name-only — no argument passing exists (`research/core-terminal-inventory.md` §2.1-2.4).
- Input: `TerminalInputStreamModule` already implements raw-mode char editing + history (cap 100, `$`-lines only); Tab byte currently dropped (`research/prior-art-and-external.md` §2.1).
- 28 built-in commands (not 27); 3 truly interactive via `ModuleManager.getScanner()`; `LoadNetworkSecretsCommand` misclassified interactive (`research/core-terminal-inventory.md` §2.4).
- Blink is per-session daemon thread → nested bars drift (`research/core-terminal-inventory.md` §2.6).
- Consumer blast radius: QRE ~49 impls/39 interactive files, feature-engine (sole `LxInterruptibleCommandInt` consumer), core-test-layer, infra-plane, SDK, MDC, RTMDC; two divergent legacy lines (`research/ecosystem-consumers.md`).
- Working branch: `main-dev` (checked out, clean tree).

## Conventions that implementation must follow

- DP-3510 style: `ProcessingResult` at boundaries, no escaping exceptions, secrets in `char[]`/masked, immutable snapshots of approved args, every tunable env-configurable via configurations module + stats command + reload, progress bars for long actions, polymorphic `...Int` contracts, no lambdas/streams/var in production.
- Protocol §3 invariants: approved arg maps snapshotted immutably; secret-typed args masked in approval echo/help/session capture.
- All changes on `main-dev`; commits only at approved publication stage; push to `main-dev` pre-approved by user for this initiative's completion.
- Docs gate `tools/docs/check-docs.sh` must stay green; "Last verified" footers accurate.

## Proposed structure (detailed in sections/)

- `interfaces/commands/` — reworked `LxCommandInt`, `TerminalCommandInvocation`, `TerminalCommandDocs`, `TerminalCommandArgSpec`, meta-flag contract; marker interfaces deleted.
- `interfaces/terminal/` — `LxTerminalInt`/`LxCommandControllerInt` signature updates, `fetchCommandNames()`, meta-flag registry methods.
- `terminal/engine/` (new package) — parser/tokenizer, meta-flag controller, approval controller, chain executor.
- `terminal/tools/` — `TerminalInputStreamModule` extensions (tab, continuation, history), `TerminalCompletionProviderModule`, `CommandDocsFormatterModule`.
- `modules/` + `builders/env/modules/` — `TerminalConfigurationsModule` + builder + `$ term-stats`.
- `terminal/available_commands/` — all 28 built-ins rewritten; `CommandSetterModule` updated.
- `tools/progress/` — shared blink clock; width-budget defaults tripled.

See `sections/`: command-contract.md, command-line-engine.md, terminal-loop.md, line-editor.md, builtin-commands.md, progress-bar-fix.md, verification-publication-docs.md, engine-open-questions.md.

## Ecosystem integration plan

BREAKING for all upper layers: every `LxCommandInt` implementation, `placeCommand`/`replaceCommand` caller, interactive-input consumer, and marker-interface `instanceof` test must migrate. `$`-alias normalization keeps existing `placeCommand("$ name")` call sites compiling. Core lands on `main-dev`; consumer migration is descoped from this initiative (user directive 2026-12-22) — it becomes separate per-repo initiatives later if/when requested.

## Data contracts

- `TerminalCommandInvocation`: command name + ordered `LinkedHashMap<String,String>` args + meta-flag results.
- `TerminalCommandArgSpec`/`TerminalCommandDocs`: per-arg spec (incl. `sensitive`) and docs metadata (incl. `group`) feeding `--help`, `$ help`, completion.
- Approval state: immutable snapshot of parsed args at approval time; `--change-args` produces a new snapshot.
- History: bounded in-memory (env cap), logical lines only.
- Remote-config/report: not relevant.

## Deployment plan

Not relevant — library change; consumers pick it up via Maven version bump in their own repos.

## Control and operational surface

- `$ help` — registry-driven grouped command list; `<cmd> --help` — full per-command docs.
- `-y`, `--change-args`, `--help` meta flags (extensible via `LxTerminalMetaFlagInt` + `placeMetaFlag`).
- `&&`, `&&*` chain operators; `\` continuation; ↑/↓ history; Tab completion.
- New env knobs (all via `TerminalConfigurationsModule` + `$ term-stats` + reload; authoritative list in terminal-loop.md §5): editor — `TERMINAL_HISTORY_MAX_SIZE`, `TERMINAL_COMPLETION_MAX_ROWS`, `TERMINAL_COMPLETION_MAX_CANDIDATES`, `TERMINAL_ESCAPE_SEQUENCE_TIMEOUT_MS`; engine — `TERMINAL_MAX_CHAIN_SEGMENTS`, `TERMINAL_MAX_SEGMENT_TOKENS`, `TERMINAL_APPROVAL_MAX_ATTEMPTS`, `TERMINAL_CHAIN_SEGMENT_TIMEOUT_MS`, `TERMINAL_COMMAND_TRACKER_MAX_ENTRIES`; progress width defaults tripled (existing `TERMINAL_PROGRESS_*` knobs).

## Step decomposition

Full step schema in sections/*.md. Summary (33 steps):

| Group | Steps | Stage |
|---|---|---|
| Command contract | contract-01, 02, 04 (03 merged→test-01) | implementation/tests |
| Config module | config-01 | implementation |
| Command-line engine | engine-01, 02, 03, 04a, 04b, 05 | implementation/tests |
| Terminal loop | loop-01, loop-06 | implementation/docs |
| Line editor | editor-02..06 | implementation/docs |
| Built-in commands | cmd-01..05 | implementation |
| Progress bar fix | prog-01..03 | implementation/tests |
| Verification | test-01..05 | tests |
| Docs | docs-01..02 | docs |
| Publication | pub-01 | publication |

Dependency spine: contract-01→02→04→config-01→engine-01→02→03→04a→04b→engine-05→{loop-01, cmd-*}→{editor-*, prog-*, test-*, docs-*}→pub-01. Exact depends_on per step in sections.

## Verification plan

- `mvn -B -ntp -f core/pom.xml clean verify` (CI parity), focused `mvn -f core/pom.xml test -Dtest=<Class>` during steps.
- Docs gate: `bash tools/docs/check-docs.sh`.
- New tests required per protocol: every public contract method, rejection branches, approval/chain/parser edge cases, blink-sync concurrency, env-knob parsing/reload; rewritten tests for all touched existing suites (inventory in verification-publication-docs.md).

## Publication plan

- Purpose branch: `main-dev` (work type `dev`); push to `main-dev` pre-approved by user on completion.
- Commits split by concern: contract → config/engine → loop/editor → built-ins → progress fix → tests → docs/expl.
- Consumer-repo migration initiatives follow as separate plan trees.

## Open questions

- A-prog-1: "triple default length" = tripling width-budget defaults (DEFAULT_WIDTH 80→240, MAX_LINE_WIDTH 120→360) — critic veto path in progress-bar-fix.md.
- Q1: `processing()` returns `ProcessingResult<Boolean>` (truthful `&&` gate) vs void — planner-A choice, critic review.
- Q2: lookup-first routing (bare command names) vs mandatory `$` — planner-A choice.
- Q9: approvals collected up-front per chain vs lazily — planner-A choice.
- Q-editor/Q-cmd residuals in engine-open-questions.md.
- ~~Whether session-capture sanitizer masks arg VALUES for sensitive args~~ — RESOLVED in critic round 3: `maskedLine()`/`maskedSegment` cover `"command"` kind; approval controller masks `sensitive=true` values inside `"approval-answer"` lines (C2r3-F1/C4r3-F1).
- Accepted limitation: no `--` end-of-flags separator — positional values starting with `-` use interactive fallback (C4r3-F4).
