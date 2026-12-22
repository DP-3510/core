# Critic verdict — COMPLETENESS lens

- Initiative: `terminal-rework`
- Plan version reviewed: PLAN.md + all `sections/*.md` + `research/*.md` as of 2026-12-22 (STATUS: IN_REVIEW, post-orchestrator-rulings revision)
- Lens: does the plan cover everything the user asked for (confirmed intake spec)?
- Verdict: **CHANGES**

## Coverage audit vs confirmed spec

| Spec item | Covered by | Status |
|---|---|---|
| `LxCommandInt` rework: `LinkedHashMap<String,String>` args + docs, type map dropped | contract-01/02/04; command-contract.md §1.2-1.4 | OK |
| `--help` native; `$ help` lists commands+descriptions; `<cmd> --help` full docs/examples | engine-02 meta flags + `CommandDocsFormatterModule`; cmd-01 §4 registry-driven group-aware help; contract-04 `docs.group`/`fetchCommandNames()` | OK |
| `-y` exec immediately | engine-03/§4 (`approved=true`, skips prompt) | OK |
| `--change-args` edit args at approval; `-y`/approval still required after edit | engine §4.2 (`--change-args` never self-approves, re-validates, re-prompts) | OK (grammar simplified — Q3 flagged) |
| Approval required for arg-bearing commands, no exceptions, per-invocation in chains | engine §4 trigger rule + up-front per-segment collection | PARTIAL — see Finding 1 |
| Arg-less commands skip approval | engine §4 (no supplied args → immediate dispatch) | OK |
| Chains `&&` success-gated, `&&*` unconditional; approval unchanged per command | engine §5, engine-04; `ProcessingResult<Boolean>` gate (Q1/Q10) | OK (see Finding 3) |
| Bash-like `\` continuation | editor-03 (raw mode) + loop-01 loop-level accumulation (simple mode, ruling 5) | OK |
| No quoting | engine §2.1 whitespace split | OK |
| `$` for core built-ins | `$`-alias normalization, cosmetic sigil — broadened, see Finding 4 | PARTIAL |
| Dedicated threads kept | chain executor + per-segment `startCommand` threads | OK (see Finding 3) |
| Interruption merged into fundamental command int | `interrupt()` default method; `LxInterruptibleCommandInt`/`LxNonInteractiveCommandInt` deleted (contract-01) | OK |
| History ↑/↓ | editor-04 (env cap, all logical lines, dual suppression) | OK |
| Kali-style tab completion (no args → propose args; typing → complete) | editor-02 provider + ARGUMENT context; acceptance explicitly covers `env-var `+TAB → arg flags | OK |
| Progress bar: synced blink across nested bars + triple default length | prog-01 shared clock; prog-02 width-budget tripling (A-prog-1 veto flag already raised) | OK |

## Assignment checklist results

1. **Spec coverage** — every item has a step with acceptance criteria; gaps are interpretation-level, listed below.
2. **28 built-ins** — all 28 inventoried (builtin-commands.md §1, verified `CommandSetterModule` has exactly 28 `placeCommand` calls) and assigned across cmd-01..05; interactive trio (`log-audit`, `env-var`, `env-edit`) keep `fetchInteractiveInput()`+`getScanner()` hybrid per ruling 1; `ld-ntw-sec` misclassification fix included. `term-stats` = 29th, owned by config-01, verified by cmd-05.
3. **Env knobs §7** — all 7 new `TERMINAL_*` knobs (`HISTORY_MAX_SIZE`, `MAX_CHAIN_SEGMENTS`, `MAX_SEGMENT_TOKENS`, `APPROVAL_MAX_ATTEMPTS`, `COMPLETION_MAX_ROWS`, `COMPLETION_MAX_CANDIDATES`, `ESCAPE_SEQUENCE_TIMEOUT_MS`) declared in config-01 with builder + `term-stats` + reload verification (test-03). Progress changes are default-value changes on existing knobs — no new tunables missed.
4. **Session-capture / keep-alive / stop-start-reopen / simple-mode / non-TTY** — capture kinds incl. new `"approval-answer"` (terminal-loop §1.4); lifecycle invariants §6 + loop-01 acceptance (stop/start/reopen); simple-mode + loop-level `\` accumulation; non-TTY = simple mode path. Covered.
5. **Security invariants** — immutable `TerminalCommandInvocation` snapshot (contract §1.2, data contracts); `argSpec.sensitive` redaction for approval echo + `--help` (contract-04); lock-ordering addressed (engine §4.5: approval on terminal thread before `startCommand`, never inside `COMMAND_LOCK`; §5 avoids lazy mid-chain approval that would race the lock). One gap — Finding 2.
6. **Concurrency** — blink clock spec is solid (single volatile phase, snapshot iteration, no monitor-held callbacks, bounded subscriber map). Chain executor threading covered EXCEPT a real gap — Finding 3.
7. **Research risks** — footer geometry → editor-02 §2.3 `completionRowsDrawn`; escape `available()` fragility → editor-05 bounded-poll mitigation; `ModuleBuilderControllerModule` `new Scanner(System.in)` fallback (`:256`, verified) → explicitly kept + documented (command-contract §1.9, terminal-loop §1.7). All addressed.

## Findings (ordered by severity)

### Finding 1 — MEDIUM: approval-trigger rule diverges from spec wording and leaves a bypass class undocumented

- **Location**: `sections/command-line-engine.md` §4 (lines ~113-119); `sections/builtin-commands.md` §3; `sections/engine-open-questions.md` (no entry).
- **Evidence**: Spec says "approval required for arg-bearing commands (no exceptions …); arg-less commands skip approval." The plan implements "≥1 DECLARED arg **supplied**" as the trigger. Consequence: a command that DECLARES args but is invoked with none skips approval entirely and dispatches immediately. Today this is safe only because every arg-declaring built-in is either interactive (`env-var`, `env-edit`, `log-audit` — prompting = consent) or `help` (read-only). The rule as written creates a latent bypass: any future non-interactive command with all-optional args performs real work with zero approval. This is also recorded as "resolved" (Q-cmd-1) without being listed as an open question for user confirmation, so the user's intent on "arg-bearing" (declared vs supplied) was never explicitly confirmed.
- **Correction required**: (a) add an explicit open question / decision record asking the user to confirm "supplied args" vs "declared args" semantics — if declared-args, every `help`/`env-var` bare invocation would need `-y`, which is likely NOT intended, so supplied-args is probably right but must be confirmed; (b) document the bypass class and add a guard note: non-interactive commands with declared args invoked bare should be reviewed at implementation (today: none exist besides `help`).

### Finding 2 — MEDIUM: secret-value sanitization of session capture is an open question, not an acceptance criterion

- **Location**: `sections/engine-open-questions.md` Q4 (lines ~41-49); `sections/command-line-engine.md` §4.4; engine-03/loop-01/test-* acceptance lists.
- **Evidence**: Protocol §3 invariant — secrets must never appear in logs/audit. The verbatim `"command"` capture (`TerminalModule.java:458` → `sanitizeCapturedText`, `TerminalSessionCaptureControllerModule.java:346-347`) will record `env-edit API_KEY=<value>` typed on the command line, and `"approval-answer"` capture records `--change-args` patches verbatim. Q4 correctly identifies this but leaves it as "verify at implementation." No step's acceptance criteria pin the outcome: engine-03 acceptance covers "secret redaction in rendered args" (approval echo only), loop-01 acceptance does not mention capture, test-02/engine-05 test tables (§2.3) list "approval-answer capture kind" but not value redaction.
- **Correction required**: promote Q4 to a blocking acceptance criterion — add to engine-03 (or loop-01) acceptance: "sensitive arg VALUES (command line + `--change-args` patches + approval answers) are redacted by `sanitizeCapturedText` or an extended sanitizer; verified by test"; add a corresponding row to verification-publication-docs.md §2.3 and name the owning test step.

### Finding 3 — MEDIUM: `awaitCommandCompletion` tracking is underspecified for concurrent chains

- **Location**: `sections/command-line-engine.md` §5 (lines ~200-216), §6 (`:251-253`); `sections/engine-open-questions.md` Q1.
- **Evidence**: The terminal thread returns to the input loop after approvals, so a second submitted line can start a SECOND `TerminalChainExecutorModule` thread while the first chain still runs. Completion tracking is specified as "bounded map name→Thread" keyed by command name/invocation — two concurrent chains dispatching the same command name (or equal invocations) collide: the second `startCommand` overwrites the first's handle, so the first chain's `awaitCommandCompletion` returns the wrong thread's outcome and `&&` gating becomes untruthful. The plan never states whether concurrent chains are permitted, bounded, or serialized.
- **Correction required**: specify (a) whether simultaneous chain executors are allowed — simplest compliant answer: serialize chain execution (one active chain; subsequent command lines queue or reject loudly per §8 skip-counting), or (b) key the completion map by a unique per-dispatch id (not name) and bound it; add the chosen rule + a concurrency test (two overlapping chains, same command name) to engine-05/test acceptance.

### Finding 4 — LOW: `$` semantics broadened beyond spec ("$ for core built-ins")

- **Location**: PLAN.md confirmed scope line 21; command-contract.md §1.1; engine-open-questions.md Q7.
- **Evidence**: Spec reserves `$` for core built-ins; the plan makes `$` a cosmetic alias accepted for ALL commands and bare names canonical for everything — no namespace enforcement. This is a deliberate, well-justified BC decision (~75 consumer `placeCommand("$ …")` call sites, 4 overlay repos) and is flagged as veto point Q7, but it is a real semantic deviation from the literal spec that the user should see at the approval gate.
- **Correction required**: none blocking — ensure Q7 remains visible in PLAN.md Open questions (it is, line 121 area via engine-open-questions reference; recommend PLAN.md explicitly lists the `$`-broadening as a user-confirm item alongside A-prog-1/Q1/Q2/Q9).

### Finding 5 — LOW: `help <cmd>` arg triggers approval — UX consequence worth noting

- **Location**: builtin-commands.md §4-5 (`help` declares optional positional `command`).
- **Evidence**: Under the supplied-args rule, `help env-var` requires `-y`/approval while bare `help` does not. Spec-consistent ("no exceptions"), but read-only help prompting for approval is surprising; if the user intended approval only for state-changing commands this is a mismatch. Covered implicitly by Finding 1's confirmation request — no separate step needed, but worth one line in loop-06 user docs so the behavior is documented, not discovered.

## Open questions / unverified assumptions

- A-prog-1 (triple = width-budget tripling) already carries a critic-veto path — acknowledged, not re-litigated here.
- Q3 (`--change-args` grammar: pair-per-use, no free-edit) may diverge from the user's "edit args" mental model — flagged for user at gate.
- I did not independently re-verify all ~49 QRE impl counts; relied on `research/ecosystem-consumers.md` (spot-checked core-side facts only: 28 `placeCommand` calls, `Scanner(System.in)` at `ModuleBuilderControllerModule.java:256`, `HISTORY_MAX_SIZE=100` at `TerminalInputStreamModule.java:17`, `instanceof` checks at `TerminalCommandControllerModule.java:97,182`, `COMMAND_LOCK` at `:18-257`, capture path at `TerminalSessionCaptureControllerModule.java:346-347` — all confirmed).

## Verdict rationale

Coverage is otherwise strong: all 28 built-ins assigned, all 7 env knobs routed through config-01 with stats+reload, lifecycle/capture/simple-mode paths preserved, all three named research risks have owning steps, and the breaking contract is consistently threaded through every layer. The three MEDIUM findings are precise, small corrections (one confirmation, two spec tightenings) — no restructuring needed. Another critique round IS required after planner revision for Findings 1-3.
