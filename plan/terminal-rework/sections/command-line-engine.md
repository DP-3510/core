# Section — command-line engine (bash-like parsing, meta flags, approval, chains)

Author: planner-A. Status: DRAFT for critic loop.
Evidence: `research/prior-art-and-external.md` Part B (readline/bash semantics,
JLine rejected → hand-rolled), `research/core-terminal-inventory.md` §2.2-2.5
(TerminalModule loop, controller, capture kinds), `sections/command-contract.md`.

## 1. Package and module layout

New package `io.github.dp3510.core.terminal.engine` — pure, testable, no
`System.out`/`System.in` access (output via injected writer or
`ConsoleControllerModule`/`LogOutputModule` like existing commands).

| Class | Role |
|---|---|
| `TerminalCommandLineParserModule` | Logical line → `TerminalCommandChain`. Pure function, no I/O. |
| `TerminalMetaFlagControllerModule` | Registry of `LxTerminalMetaFlagInt`; token scan + `apply` dispatch. |
| `CoreMetaFlags` (or 3 small classes under `engine/metaflags/`) | `-y`, `--help`, `--change-args` built-ins. |
| `TerminalApprovalControllerModule` | Renders parsed invocation, collects `y`/`n`/`--change-args …` answers, produces approved `TerminalCommandInvocation`. |
| `TerminalChainExecutorModule` | Sequential gated dispatch of a `TerminalCommandChain` onto `LxCommandControllerInt`; runs on a dedicated daemon thread. |

`TerminalModule` keeps ownership of: input reading, routing, session capture,
and instantiating/wiring these (they are plain modules, `new`-constructed —
DP-3510 no-DI rule). The engine never reads stdin itself; the approval
controller receives answers through a `TerminalApprovalInputInt`-style seam
(see §4) so simple-mode and raw-mode share one code path.

## 2. Tokenizer / parser spec (`TerminalCommandLineParserModule`)

Input: ONE logical line (the editor already joined `\`-continued physical
lines — see terminal-loop.md; the parser ALSO tolerates stray `\`+whitespace
by treating it as a joiner, so simple-mode pasted input behaves identically).

Grammar (no quoting — confirmed non-goal):

```
logicalLine  := segment ( chainOp segment )*
chainOp      := "&&" | "&&*"            // atomic tokens, whitespace-separated
segment      := [ metaFlags ] commandName argTokens
commandName  := bare word (optional leading "$" stripped)
argTokens    := ( "--name" "="? value | "-a" "="? value | "--" name=value | barePositional )*
```

Rules:

1. **Whitespace split** on space/tab runs; no quoting/escaping (PLAN non-goal).
2. **`\` continuation is purely lexical**: a `\` at end-of-line (or before
   whitespace) joins with the next line. TWO complementary mechanisms
   (orchestrator ruling 5 / Q-editor-1 resolved):
   (a) **Raw mode**: `TerminalInputStreamModule` defers submit on a trailing
   `\` and emits ONE logical line (editor-03) — submitted lines never end in
   `\` in this mode.
   (b) **Simple mode / loop level**: `TerminalModule.processTerminalInput`
   accumulates submitted lines ending with a trailing `\` (trimmed-end check)
   into a pending buffer and only dispatches when a line does NOT end with
   `\` — ~15 lines, gives simple mode (no char editor) continuation parity.
   This accumulation is a no-op in raw mode (editor already joined), so both
   paths coexist safely.
   The parser additionally strips `\`+whitespace so any continuation that
   reaches it (pasted text, simple-mode fragments) yields one logical line.
   A chain MAY span lines: `cmd1 &&\<newline>cmd2` is one
   `TerminalCommandChain`.
3. **`&&` and `&&*` are atomic operators**: scanner checks `&&*` BEFORE `&&`
   (3-char token wins over 2-char prefix). They must be whitespace-separated
   tokens; `cmd1&&cmd2` is NOT a chain (documented; bash would treat `&&`
   glued differently — we deliberately require separation for unambiguous
   parsing without quoting). `&&*` maps to `ChainGate.ALWAYS`, `&&` to
   `ChainGate.ON_SUCCESS`, first segment `ChainGate.FIRST`.
4. **Flag conventions**: `--name value`, `--name=value`, `-n value`,
   `-n=value` where `-n`/`--name` resolve through the command's declared
   `TerminalCommandArgSpec.aliases`. Single `-` long options are NOT special;
   only declared aliases match. Unknown `--x` → parse REJECT with
   "unknown argument" error before approval.
5. **Positional args**: bare tokens (no leading `-`) fill the command's
   declared `positional=true` arg specs in declaration order. Overflow →
   REJECT. Missing `required` args → REJECT before approval with the missing
   names listed (validation is against `fetchCommandDocs().args`).
6. **Meta-flag extraction** happens per segment AFTER tokenization, BEFORE
   arg validation: tokens matching a registered meta flag (`-y`, `--help`,
   `--change-args` + its flag-argument tail) are removed from the arg stream
   and applied via `TerminalMetaFlagControllerModule`. `--help` anywhere in a
   segment → that segment's outcome is SHOW_HELP (docs printed, not executed);
   other segments of the chain still evaluate normally (each segment is
   independent — `help`-ing one command doesn't cancel the chain; document).
7. Result: `ProcessingResult<TerminalCommandChain>`; parse/validation failures
   return ERROR results rendered as `invalid` session input — never throw.

Caps (bounded, env-configured — protocol §8 analog): `TERMINAL_MAX_CHAIN_SEGMENTS`
(default 16) rejects longer chains; arg count per segment capped by a second
constant folded into the same knob family (default 64 tokens/segment).

## 3. Meta-flag extraction detail

`TerminalMetaFlagControllerModule`:

- Holds `List<LxTerminalMetaFlagInt>` seeded with the three core flags;
  `placeMetaFlag`/`fetchMetaFlags` delegate to the terminal registry (single
  source of truth on `TerminalModule`/`LxTerminalInt`).
- `extract(segmentTokens)` → scans left-to-right; on a token equal to a
  registered flag token, consumes it (+ tail args if
  `fetchMetaFlagTakesArguments()`), calls `apply(invocation-so-far, tail,
  context)`; CONTINUE keeps scanning, SHOW_HELP/REJECT short-circuit the
  segment. Applied flags never enter the arg map.
- `-y` sets `approved=true` on the invocation AND records
  `autoApproved=true` (audit). `--change-args` on the command line sets
  `forceEditableApproval=true`.
- Reserved-name enforcement ALSO lives here as defense-in-depth: a command
  name token starting with `-` can never resolve (commands can't be named
  `-foo` — enforced at placeCommand per command-contract §1.1).

## 4. Approval flow (`TerminalApprovalControllerModule`)

Trigger rule (PLAN confirmed + orchestrator rulings R1 + R5): **a segment
requires approval iff its invocation carries ≥1 SUPPLIED non-meta argument —
i.e. args actually present in the parsed map, not merely declared by the
command's docs. A bare invocation of an arg-bearing command (e.g. `env-var`
with no args, which then prompts interactively) needs NO approval;
`help env-var`-style supplied args DO trigger it. `-y` skips the prompt.
Interactive commands (`fetchInteractiveInput()==true`, default true per R5)
with no supplied args skip approval because interactive prompting is itself
user consent (Q-cmd-1 resolved). Declared args and interactive prompts may
coexist (arg-or-prompt hybrid, builtin-commands.md §3). `--help` segments
never reach approval. Docs note required (loop-06): approval is per-invocation
on supplied args.**

Sequence per segment (executed on the TERMINAL thread, synchronously, before
dispatch — see §5 for chain concurrency):

1. Engine renders the parsed invocation: command name + args table
   (`Output.formatTable`-style). **Secret masking (ruling R2 — acceptance
   criterion, not optional)**: args whose `TerminalCommandArgSpec.
   sensitive==true` render their VALUE as a fixed mask token (e.g. `***`);
   the same masking applies to `--change-args` patch echoes and to the
   invocation's `maskedSegment` (contract §1.4). Masking keys off the
   ArgSpec flag — NOT name heuristics — so `env-edit`'s `value` arg is
   covered even though the name isn't secret-looking.
   **Capture-path masking**: `TerminalSessionCaptureControllerModule.
   sanitizeCapturedText` (`:666-682`) strips ONLY ANSI/C0 control sequences —
   it does NOT mask secret values, and pre-existing interactive answers
   (`command-answer` kind) already capture verbatim (documented pre-existing
   gap, out of scope). The NEW masking hook is in `TerminalModule`'s capture
   call site (loop-01): for command-kind lines the module captures
   `invocation.maskedSegment()` instead of the raw line, so sensitive arg
   values never reach the session file. Approval answers (`approval-answer`)
   DO carry raw arg values via `--change-args --arg value` patches (critic
   C2r3-F1/C4r3-F1 — the earlier "no arg values by grammar" claim was WRONG):
   the approval controller holds each segment's `TerminalCommandArgSpec`s, so
   it masks `sensitive=true` values inside the answer line BEFORE it is handed
   to `recordTerminalSessionInput` (same mask token as the echo). Non-sensitive
   patch values capture verbatim. Covered by engine-05 test (secret absent
   from approval-answer capture).
2. Prompt: `Approve [y/N/--change-args ...]?` semantics:
   - `y`/`yes` → approved, dispatch.
   - empty/`n`/`no`/`q` → declined; segment skipped (chain continues per its
     gate — a declined `&&` segment's SUCCESSOR is gated on... DECISION: a
     declined segment counts as NOT-RUN; `&&` successor is skipped because the
     predecessor did not succeed; `&&*` successor still runs. Document.)
   - `--change-args [--arg value | --arg=value | -a value]...` → patches the
     invocation's arg map (same parser rules, re-validated against arg specs),
     re-renders, re-prompts. **After editing, `y`/approval is STILL required —
     `--change-args` never self-approves** (PLAN confirmed scope). Bare
     `--change-args` with no pairs enters "edit mode": subsequent answers are
     treated as patch tokens until an empty line or `done` — DECISION: keep it
     simpler, `--change-args` REQUIRES at least one pair per use; repeated use
     allowed. (Open question Q3.)
   - anything else → re-prompt (max attempts env knob
     `TERMINAL_APPROVAL_MAX_ATTEMPTS`, default 3, then treat as decline).
3. Approval answers are read through the SAME line source as commands (one
   logical line per answer) — in raw mode that is the
   `TerminalInputStreamModule`→Scanner boundary; the approval controller is
   invoked from `TerminalModule.processTerminalInput`'s command branch which
   owns the scanner, so answers are just subsequent `nextLine()` reads inside
   the approval sub-loop. Simple mode identical (Scanner over
   InterruptibleInputStreamModule).
4. **Session capture**: the submitted command line is already captured as
   `"command"`. Approval prompt answers get NEW kind `"approval-answer"`;
   declined/invalid answers that aren't valid approvals → `"invalid"` only if
   they would otherwise be unroutable — DECISION: ALL approval answers are
   captured as `"approval-answer"` — the LINE is captured verbatim EXCEPT
   values of `sensitive=true` args inside `--change-args` patches, which the
   approval controller masks before capture (critic C2r3-F1/C4r3-F1; they are
   user input; audit completeness beats kind purity). `FileLoggingControllerModule.
   recordTerminalSessionInput(input, kind)` already accepts arbitrary kind
   strings (`FileLoggingControllerModule.java:54-67` →
   `TerminalSessionCaptureControllerModule.recordUserInput:325-347` writes
   `[user-input:<kind>]`) — no signature change needed, just new kind values.
   Sensitive patched arg VALUES are masked by the approval controller BEFORE
   the answer line reaches capture (C2r3-F1/C4r3-F1 — `maskedSegment`/
   `maskedLine` cover only command-kind lines and do NOT apply here).
5. **Lock ordering**: approval runs on the terminal thread BEFORE
   `COMMAND_CONTROLLER.startCommand` — it never holds `COMMAND_LOCK`, never
   calls `ProcessingResult`-producing methods inside it (T-0002 rule). The
   prior ABBA deadlock precedent (CHANGELOG :654) is avoided because approval
   does not touch the controller lock at all.

## 5. Chain execution semantics (`TerminalChainExecutorModule`)

**Decision: `&&` and `&&*` are BOTH sequential — each waits for the previous
segment's command thread to complete; `&&` additionally gates on success;
`&&*` ignores the outcome.**

Rationale:

- Bash fidelity: `&&` ≙ bash `&&`, `&&*` ≙ bash `;` (research Part B.1). Both
  wait for completion in bash; `&&*` differs only in not gating.
- The "commands run concurrently" requirement (PLAN scope: dedicated command
  threads kept) is preserved at the DISPATCH layer: every segment still gets
  its own `terminal-command-<name>` thread via `startCommand`; non-interactive
  commands still bypass the single-interactive-slot rule; and concurrency
  across SEPARATE submitted lines is unaffected (the REPL keeps reading while
  commands run — see below).
- Interactive-slot safety: sequential dispatch guarantees at most one
  interactive command is ever requested by a chain — no mid-chain
  "already active" rejections.

**Where the chain runs**: on a dedicated daemon thread
`"terminal-command-chain-<n>"` spawned by `TerminalModule` after approval.
The TERMINAL thread returns to the input loop immediately after approvals are
collected — so `$ interrupt`-style commands and interactive input remain
reachable while a chain executes (preserves today's async dispatch UX and the
keep-alive invariants). **Multiple chains MAY run concurrently** (ruling R3):
each submitted chain gets its own chain thread; two chains can interleave
their segment dispatches. Interactive-slot exclusivity is still governed by
the existing controller rule — if chain A's segment holds the interactive
slot, chain B's interactive segment is REJECTED by `startCommand` (same
error as today, counted/logged, treated as segment failure for `&&`
gating). No deadlock: rejection is immediate, not blocking.

The chain thread:

```
for each segment in order:
    if segment.gate == ON_SUCCESS and previousOutcome != SUCCESS: skip (log "skipped"); continue
    if segment.gate == ALWAYS: dispatch regardless of previousOutcome
    controller.startCommand(invocation, command)   // dedicated thread per command
    // wait on THIS segment's completion via the contract method (ruling R3):
    controller.awaitCommandCompletion(invocation, CHAIN_SEGMENT_TIMEOUT_MS)
    //   - keyed by invocation.fetchInvocationId() (UNIQUE per dispatch —
    //     duplicate command names / concurrent chains never collide)
    //   - bounded map invocationId→Thread (cap TERMINAL_COMMAND_TRACKER_MAX_ENTRIES);
    //     completed entries RETAINED until awaited or cap-evicted (C4r2-N2 —
    //     completion never loses a racing awaiter); single-awaiter per id;
    //     "programmatic"/untracked ids return false immediately (non-blocking)
    //   - the invocationId→ProcessingResult outcome map follows the SAME
    //     cap + retention/eviction rule (C2r2-3)
    //   - timeout/evicted/missing → outcome = FAILURE for && gating
    //     (documented: a hung command fails its && chain rather than
    //     blocking forever; timeout knob via TerminalConfigurationsModule)
    outcome = command result (see below)
```

**Success signal for `&&`**: the command's `processing(invocation)` returns
`ProcessingResult<Boolean>`; the controller captures it per dispatch
(`executeCommand` stores last outcome keyed by invocation). `data==true` →
SUCCESS. Commands that "fail" only via log calls but return success will NOT
gate — documented limitation, same honesty level as today's void contract but
strictly better (exceptions/interruption now gate). Interrupted command →
WARNING result → treated as failure for `&&`.

**Approvals up-front vs lazy**: DECISION — approvals for ALL arg-bearing
segments are collected up-front, in order, on the terminal thread BEFORE the
chain thread starts. Rationale: lazy mid-chain approval would require a
pending-approval state machine routing user input to the chain thread while
the REPL also reads — deadlock/ambiguity risk with `COMMAND_LOCK` ordering and
`hasActiveInputCommand` routing (research §4 risks). Up-front approval is
per-invocation (each segment approved exactly once — satisfies "approval
behavior unchanged per command"), deterministic, and testable. Cost: user may
approve segment N+1 that `&&` later skips — acceptable, documented; `--help`
segments never need approval so `cmd --help && real-cmd` prompts only once.

**Declined/interactive conflicts**: a declined segment is removed from the
chain before dispatch (executor sees a `SKIPPED` marker); `&&*` after a
declined segment still runs ("regardless").

## 6. Interface with TerminalModule / controller / capture

- `TerminalModule.processTerminalInput` (reworked, terminal-loop.md):
  submitted line → `TerminalCommandLineParserModule.parse` →
  `TerminalCommandChain`. NOTE (C1r3 residual): the authoritative ordering is
  terminal-loop.md §1.4's explicit step list — the `hasActiveInputCommand()`
  guard runs BEFORE parse/validation/dispatch; this §6 prose describes only
  the no-active-interactive-command path. Route decision (ruling R4 —
  CONSERVATIVE, resolves
  Q2): **while `hasActiveInputCommand()` is true, non-`$` lines that are not
  part of an active chain/approval flow go to `writeCommandInput` FIRST —
  today's exact behavior. Lookup-first command dispatch applies ONLY when no
  interactive command is active.** A `$`-prefixed line still dispatches as a
  command even while an interactive command runs (preserves today's
  `$ interrupt` escape hatch). When no interactive command is active: chain
  non-empty AND first segment resolves → command path (approvals →
  `TerminalChainExecutorModule.execute(chain)`); else → `invalid` message.
- `TerminalCommandControllerModule` changes: `startCommand(invocation,
  command)` stores invocation→Thread for `awaitCommandCompletion`; interactive
  classification via `command.fetchInteractiveInput()` (default TRUE per
  ruling R5) instead of `instanceof LxNonInteractiveCommandInt`;
  `interruptActiveCommand` calls `command.interrupt()` unconditionally;
  per-command `Scanner` install (`:122-123`) kept for commands with
  `fetchInteractiveInput()==true`; dispatch-outcome map keyed by
  `invocationId` for `awaitCommandCompletion` (ruling R3) — BOTH the
  invocationId→Thread tracking map and the invocationId→ProcessingResult
  outcome map are bounded by `TERMINAL_COMMAND_TRACKER_MAX_ENTRIES` with
  the pinned retention lifecycle (contract §1.7 / C4r2-N2 + C2r2-3:
  completed entries retained until awaited or cap-evicted; single-awaiter;
  `"programmatic"`/untracked ids non-blocking).
- **`TerminalProgressCommandAdapter` migration (ruling R6)**: the adapter
  (`terminal/tools/TerminalProgressCommandAdapter.java`, 309 lines) implements
  the DELETED `LxInterruptibleCommandInt` + void `processing()` — it is an
  unowned compile break assigned to engine-04b. It must be rewritten to
  `processing(TerminalCommandInvocation)→ProcessingResult<Boolean>`,
  `interrupt()` default override (it already has interrupt semantics),
  `fetchInteractiveInput()` per its actual input needs, and its test updated.
- Session capture kinds: `"command"` (chain lines, MASKED via
  `chain.maskedLine()` — NOT verbatim; ruling R2/C2r2-2),
  `"approval-answer"` (NEW), `"command-answer"` (interactive command input,
  unchanged), `"invalid"` (unchanged). Continuation-joined logical lines are
  captured ONCE as the full logical line (the editor emits one line; physical
  fragments are not separately submitted — verify editor doesn't echo-submit
  fragments; terminal-loop.md).

## 7. Simple-mode (non-raw) fallback

`System.console()==null` or raw-mode failure → `InterruptibleInputStreamModule`
+ `Scanner` path (existing `TerminalModule.start():272-277`). The parser,
approval controller, chain executor are ALL mode-agnostic (they consume
logical lines and produce output via `System.out`/`ConsoleControllerModule`
which itself degrades). Lost in simple mode: char editing, ↑/↓ history,
tab completion, `\`-continuation *editor* behavior (parser-level `\` still
joins). Documented gap, same precedent as today's "simple mode does not
provide the same input redraw isolation" (prior-art §3.7).

## 8. Env knobs introduced by this section

| Env var | Default | Purpose |
|---|---|---|
| `TERMINAL_MAX_CHAIN_SEGMENTS` | 16 | chain length cap |
| `TERMINAL_MAX_SEGMENT_TOKENS` | 64 | per-segment token cap |
| `TERMINAL_APPROVAL_MAX_ATTEMPTS` | 3 | invalid approval answers before decline |
| `TERMINAL_CHAIN_SEGMENT_TIMEOUT_MS` | 300000 | per-segment `awaitCommandCompletion` timeout → `&&` failure (ruling R3) |
| `TERMINAL_COMMAND_TRACKER_MAX_ENTRIES` | 64 | bounded invocationId→Thread dispatch map cap (ruling R3) |

**Ownership (orchestrator ruling 4)**: ALL new `TERMINAL_*` knobs — these 5
engine knobs + the 4 editor knobs (`TERMINAL_HISTORY_MAX_SIZE`,
`TERMINAL_COMPLETION_MAX_ROWS`, `TERMINAL_COMPLETION_MAX_CANDIDATES`,
`TERMINAL_ESCAPE_SEQUENCE_TIMEOUT_MS`) — **9 total** — live in ONE
`TerminalConfigurationsModule` + `TerminalConfigurationsModuleBuilder` +
`$ term-stats` owned by step **config-01** (terminal-loop.md). Engine code
consumes them lazily via
`ModuleManager.getModule(TerminalConfigurationsModule.class)` with the
absent-module default pattern (`TerminalProgressModule.resolveBlinkPeriodMillis`,
`:577-589`) — no second module, no duplicated parsing. Protocol §7
configurations-module + stats-command + reload-path requirements are satisfied
by config-01; reload verification is test-03 (planner-B).

## 9. DP-3510 style conformance

- Parser/executor are pure modules returning `ProcessingResult`; the only
  I/O is through `ConsoleControllerModule`/`LogOutputModule`/injected writer.
- Chain executor thread is daemon-configurable like command threads
  (`daemonThreads` ctor flag pattern from `TerminalCommandControllerModule`).
- No `ProcessingResult` construction inside `COMMAND_LOCK` (T-0002).
- Bounded everything: chain length, tokens, approval attempts, candidate
  lists (completion is planner-B but shares the cap).
- Observability: chain dispatch logs one MESSAGE per segment
  (`"chain segment [i/n] <name> dispatched/skipped"`); skipped-due-to-gate
  segments are counted and printed, never silent (protocol §8 skip-counting).

## 10. Steps

### Step engine-01 — Command-line parser module
- id: engine-01
- stage: implementation
- title: TerminalCommandLineParserModule — tokenizer, chain split, meta extraction, validation
- goal: pure parser producing `ProcessingResult<TerminalCommandChain>` per §2-3 grammar; unit-testable without I/O. Consumes the engine `TERMINAL_*` caps via `TerminalConfigurationsModule` (config-01) with absent-module defaults; assigns unique `invocationId` per segment (ruling R3).
- depends_on: [contract-01, contract-02, config-01]
- touches: [terminal/engine/TerminalCommandLineParserModule.java (new), terminal/engine/TerminalMetaFlagControllerModule.java (new)]
- inputs: [sections/command-line-engine.md §2-3, sections/command-contract.md §1.4-1.5, terminal/invocation/* (read-only use of contract DTOs)]
- outputs: [parser + meta-flag controller classes]
- acceptance: (INSPECTION-BASED per ruling R7 — consolidated mvn gates at engine-05/loop-01/test-05)
  - File/signature review: parser emits `ProcessingResult<TerminalCommandChain>` whose `maskedLine()` re-renders ALL segments' `maskedSegment`s joined by gate tokens (C2r2-2); `&&*` checked before `&&`; meta flags stripped pre-validation; caps read via `ModuleManager.getModule(TerminalConfigurationsModule.class)` with defaults.
  - Isolated javac/unit check of the parser permitted where deps allow (pure class, no module compile required).
- size: one class group (parser + meta-flag controller)

### Step engine-02 — Core meta-flag implementations
- id: engine-02
- stage: implementation
- title: `-y`, `--help`, `--change-args` LxTerminalMetaFlagInt implementations + registration
- goal: three built-in meta flags per command-contract §1.5 table + the shared `terminal/tools/CommandDocsFormatterModule` (docs renderer used by BOTH `--help` meta flag and registry-driven `help <cmd>` — builtin-commands.md §4). CLASSES ONLY — registration is NOT here: the three `placeMetaFlag` calls are wired by loop-01 inside `TerminalModule` construction (avoids touches-conflicts with cmd-05's `CommandSetterModule` ownership and keeps one registration site per concern).
- depends_on: [contract-02]
- touches: [terminal/engine/metaflags/* (new), terminal/tools/CommandDocsFormatterModule.java (new — shared, coordinate with cmd-01)]
- inputs: [sections/command-contract.md §1.5, sections/builtin-commands.md §4 (formatter contract), research/prior-art-and-external.md §2.10 (strict output conventions)]
- outputs: [3 meta-flag impls + docs formatter]
- acceptance: (INSPECTION-BASED per ruling R7)
  - File/signature review: three `LxTerminalMetaFlagInt` impls; `--help` path renders via `CommandDocsFormatterModule` using `Output.formatTable`/`AnsiText`; `TerminalMetaFlagOutcome` DTO usage matches contract-02.
  - `CommandDocsFormatterModule` has NO dependency on engine-01 classes (formatter is standalone; coordinate signature with cmd-01).
- size: one class group (3 small flag impls + formatter)

### Step engine-03 — Approval controller
- id: engine-03
- stage: implementation
- title: TerminalApprovalControllerModule — render, prompt, `--change-args` patch loop
- goal: per §4 — arg table rendering with secret redaction (incl. `TerminalCommandArgSpec.sensitive` args per contract-04), `y/n/--change-args` answer loop, re-validation after patch, `approved` invocation output, `"approval-answer"` capture hook WITH sensitive-value masking inside `--change-args` answers (critic C2r3-F1/C4r3-F1). Exposes an `isApprovalActive()`-style state flag the editor's history-suppression supplier reads at runtime (no compile dep on editor-04 — C4r3-F2). Consumes `TERMINAL_APPROVAL_MAX_ATTEMPTS` via `TerminalConfigurationsModule` (config-01).
- depends_on: [engine-01, engine-02, contract-01, contract-04, config-01]
- touches: [terminal/engine/TerminalApprovalControllerModule.java (new)]
- inputs: [sections/command-line-engine.md §4]
- outputs: [approval controller class]
- acceptance: (INSPECTION-BASED per ruling R7; behavioral tests land in engine-05)
  - File/signature review: renders args via `Output.formatTable`; masks `sensitive=true` arg VALUES (ruling R2) in the echo AND in `--change-args` patch echoes; produces `maskedSegment`; masks `sensitive=true` values inside `approval-answer` capture lines before `recordTerminalSessionInput` (C2r3-F1); approval answers injected (no `System.in`/scanner reads inside); exposes approval-active state for history suppression.
  - Trigger rule implemented: approval iff SUPPLIED non-meta args present (ruling R1).
- size: one class (one concern)

### Step engine-04a — Chain executor
- id: engine-04a
- stage: implementation
- title: TerminalChainExecutorModule — sequential gated chain dispatch on dedicated thread
- goal: per §5 — per-chain daemon thread `"terminal-command-chain-<n>"`; `&&`/`&&*` gating on per-segment `ProcessingResult<Boolean>` outcome; `awaitCommandCompletion(invocationId-keyed)` waits; concurrent chains supported; declined/skipped segment semantics; skip reasons logged/counted.
- depends_on: [contract-01, contract-02, engine-03]
- touches: [terminal/engine/TerminalChainExecutorModule.java (new)]
- inputs: [sections/command-line-engine.md §5]
- outputs: [chain executor class]
- acceptance: (INSPECTION-BASED per ruling R7)
  - File/signature review: executor consumes `TerminalCommandChain`; calls `controller.startCommand(invocation, command)` + `awaitCommandCompletion`; timeout→failure mapping; no `COMMAND_LOCK` ProcessingResult construction.
- size: one class (one concern)

### Step engine-04b — Command controller rework + progress-adapter migration
- id: engine-04b
- stage: implementation
- title: TerminalCommandControllerModule new-contract dispatch + TerminalProgressCommandAdapter migration
- goal: per §6 — `startCommand(invocation, command)`; unconditional `interrupt()`; `fetchInteractiveInput()` classification (default true); per-command Scanner install for interactive commands; invocationId-keyed bounded dispatch-tracking map + `awaitCommandCompletion` impl + outcome capture; **`TerminalProgressCommandAdapter` migrated to new contract** (ruling R6 — deleted `LxInterruptibleCommandInt` + void `processing()` were an unowned compile break).
- depends_on: [contract-01, contract-02, engine-04a]
- touches: [terminal/TerminalCommandControllerModule.java, terminal/tools/TerminalProgressCommandAdapter.java, terminal/tools/TerminalProgressCommandAdapterTest.java (rewrite — adapter contract changed, C3r2-6/C1r2-N4), interfaces/commands/LxCommandControllerInt.java (awaitCommandCompletion impl-side signature already declared by contract-02 — coordinate, no duplicate decl)]
- inputs: [sections/command-line-engine.md §5-6, terminal/TerminalProgressCommandAdapter.java, terminal/tools/TerminalProgressCommandAdapterTest.java]
- outputs: [reworked controller, migrated adapter + rewritten adapter test]
- acceptance: (INSPECTION-BASED per ruling R7; `TerminalCommandControllerModuleTest` rewrite is a consolidated gate at loop-01/test-05)
  - File/signature review: no `instanceof LxNonInteractiveCommandInt|LxInterruptibleCommandInt` remains; adapter implements `processing(TerminalCommandInvocation)→ProcessingResult<Boolean>` + `interrupt()` override; BOTH dispatch maps bounded + retention lifecycle per contract §1.7.
  - `TerminalProgressCommandAdapterTest` rewritten against the new contract (it exercised the deleted `LxInterruptibleCommandInt` + void `processing()` — it cannot stay untouched; consolidated mvn gate verifies at engine-05/loop-01).
- size: one module boundary (controller + one adapter migration)

### Step engine-05 — Engine unit tests
- id: engine-05
- stage: tests
- title: Parser/meta-flag/approval/executor test suite
- goal: hermetic JUnit5 coverage of every branch in engine-01..04b — consolidated mvn gate (ruling R7). NOTE: `mvn test` compiles ALL of src/main, so this gate is only reachable once the built-in command rewrites (cmd-01..05, planner-B) also landed — depends_on includes cmd-05 for that reason. `editor-04` edge added per C3r2-5: the approval/history-suppression wiring (`setHistorySuppressed`, `setInteractiveInputActiveSupplier`) that engine-05's suppression tests exercise is created by editor-04 — the mvn gate must not precede it.
- depends_on: [engine-04b, cmd-05, editor-04, test-01]
- touches: [core/src/test/java/io/github/dp3510/core/terminal/engine/* (new), core/src/test/java/io/github/dp3510/core/terminal/TerminalCommandControllerModuleTest.java (rewrite — controller contract changed)]
- inputs: [sections/command-line-engine.md]
- outputs: [test classes]
- acceptance:
  - `mvn -f core/pom.xml test -Dtest='TerminalCommandControllerModuleTest'` green (note: this test file's rewrite is REQUIRED here because engine-04b changed the controller contract — TerminalModuleTest rewrite stays with loop-01).
  - Engine suite green: `mvn -f core/pom.xml test -Dtest='*Parser*,*Approval*,*Chain*,*MetaFlag*'` (surefire `-Dtest` supports comma-separated simple class-name patterns).
  - REQUIRED new coverage (rulings R2/R3/R4 + C2r2-2/C4r2-N2 + C2r3-F1/C4r3-F1/F2): sensitive-arg masking in approval echo + `maskedSegment` + `maskedLine` + `--change-args` echoes AND inside `approval-answer` capture lines (assert secret value absent from the captured answer); approval-active flag suppresses history recording; **chain-level `maskedLine()` — a secret in a LATER segment must not appear in the full masked line (per-segment masking alone is insufficient)**; awaitCommandCompletion retention lifecycle (completed entry awaited AFTER completion still returns true; cap-evicted-before-await → timeout/false; `"programmatic"` id returns immediately); concurrent chains (two chains interleave, duplicate command names don't collide on `awaitCommandCompletion`); interactive-slot rejection of second interactive command; timeout→`&&`-failure mapping; conservative routing (non-`$` line → `writeCommandInput` while interactive command active).
- size: one test class group
