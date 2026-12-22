# Section — TerminalModule rework (input loop, routing, built-ins, lifecycle)

Author: planner-A. Status: DRAFT for critic loop.
Evidence: `research/core-terminal-inventory.md` §2.2/§2.6-2.8,
`research/prior-art-and-external.md` §2.1-2.4/§3,
`research/ecosystem-consumers.md` §3 (consumer call sites),
`terminal/TerminalModule.java` (full read), `terminal/tools/TerminalInputStreamModule.java`,
`setters/CommandSetterModule.java`, `terminal/available_commands/main/HelpCommand.java`.

## 1. Input loop design

### 1.1 What stays

- **Scanner boundary preserved** (prior-art §B.4 recommendation, adopted):
  `TerminalInputStreamModule` remains the single keystroke consumer; it emits
  ONE logical line per submit into `pendingLine`, consumed by
  `terminalScanner.nextLine()` in `TerminalModule.processing()`
  (`TerminalModule.java:280,409-433`). The rework changes what happens AFTER
  `nextLine()` returns, not how bytes become lines.
- **`InterruptibleInputStreamModule` pump contract**: exactly one stdin consumer
  ever (`SHARED_STATES`, inventory §2.5). The new loop rides the same stream —
  no second reader is introduced.
- **stop()/stopAndWait()/ensureNonDaemon()/start() lifecycle**: unchanged
  mechanics — `stop()` closes `terminalInputStream` to wake the blocked read
  (`:314-338`), interrupts the thread, `start()` re-`reopen()`s the
  `TerminalInputStreamModule` (`:272-277`). Keep-alive invariants
  (`TerminalKeepAliveModule`, `isNormalTerminalSessionEstablished` gate at
  `:303-304`) untouched.
- **500 ms startup sleep + `"Terminal enabled."` banner + `setWaitingForCommand`
  gating** (`:387-400,411-414`): kept; the prompt string stays `"> "`
  (`INPUT_PROMPT`, `:27`) — bash-like secondary prompt for continuations is a
  planner-B editor concern (see §1.3 seam).

### 1.2 Editor seam — coordinate with planner-B (line editor)

The line-editor section owner (planner-B) implements inside
`TerminalInputStreamModule`:

- **Tab completion** (byte 9 currently dropped at `processKey:293-349`).
- **`\` continuation**: on Enter with a trailing `\`, the editor does NOT
  submit — it appends the line + continuation marker to an internal logical
  buffer and keeps editing (secondary prompt `"> "`→`"… "` or bash `>`;
  DECISION: reuse `"> "` with a `"\n> "`-style continuation echo is planner-B's
  call — flag as seam, not decided here). Only a non-continued Enter calls
  `submitLine()`.
- **History recall**: existing `HISTORY`/`loadHistoryEntry` (`:487-536`)
  already does ↑/↓; planner-B extends the capture filter (§1.4).

**My side of the seam**: the parser ALSO strips `\`+whitespace
(command-line-engine.md §2.2) so simple-mode/pasted continuations still work.
The editor must store the LOGICAL (joined) line in history and echo — never
the physical fragments — and must not emit intermediate submits. Contract
between us: **one `submitLine()` = one complete logical command line, with
`\`-continuations and (if planner-B chooses) `&&`-chains already joined.**

**Loop-level continuation (orchestrator ruling 5 / Q-editor-1 RESOLVED)**:
`processTerminalInput` additionally accumulates any submitted line ending in
a trailing `\` (trimmed-end check) into a pending-continuation buffer and only
routes to the parser when a line does NOT end with `\`. In raw mode this is a
no-op (the editor never submits a trailing-`\` line — it defers instead), so
the two mechanisms compose safely; in simple mode (no char editor) it gives
continuation parity for free. Joined fragments are re-joined by the parser's
`\`+whitespace tolerance. History/capture: the logical joined line is what
gets captured as `"command"` and stored in history — fragments are never
separate entries (editor already guarantees this in raw mode; the loop
accumulator must likewise only capture/record the FINAL joined line —
DECISION: capture happens per submitted physical line today; for
continuation fragments in simple mode, capture each fragment as `"command"`
verbatim AND the joined line? — RESOLVED: capture each submitted line as
typed (verbatim audit trail), the parser sees only the joined logical line;
kind stays `"command"` for all fragments. Simple, honest, no new kinds.)

### 1.3 `$` prefix decision (consistent with command-contract.md §1.1)

**DECISION: `$` becomes an optional cosmetic sigil.** The parser strips one
leading `$` from the command token; registry keys are bare names
(`"$ help"` ≡ `"help"`). Rationale (command-contract §1.1): 4 repos
`replaceCommand("$ help")`, ~75 consumer `placeCommand("$ …")` calls — bare
keys + alias normalization is the only scheme preserving all of them.
"Reserved for core built-ins" is a documented naming convention (core keeps
its historical names; apps use bare kebab), not a mechanical namespace.
`$ help` output lists bare names (bash-like); optionally shows `$ `-prefixed
display aliases — DECISION: show bare names only, since `$` is cosmetic.
HelpCommand's hardcoded `[$ name]` table (`HelpCommand.java:22-64`) is
REPLACED by registry-driven GROUP-AWARE listing (cmd-01, builtin-commands.md
§4) so upper-layer `placeCommand`
registrations appear automatically — this also fixes the latent defect where
consumer commands were invisible in `$ help`.

### 1.4 Routing of non-command input — preserved, refined

Today (`processTerminalInput:436-479`): `$`-prefix → command; else if
`hasActiveInputCommand()` → `writeCommandInput`; else `invalid`.

New routing — EXPLICIT ORDER (per command-line-engine.md §6 + orchestrator
rulings R1/R4; critic C1r2-N1: the interactive guard MUST precede
parse/validation so prompt answers that would fail parsing — unknown flag,
token-cap overflow, or text matching a command name — are never eaten as
`invalid` and can never hijack dispatch):

0. **Continuation accumulation first**: if the submitted line ends with a
   trailing `\`, append to the pending-continuation buffer and return
   (captured as `"command"` per §1.2 ruling-5 note). Otherwise prepend any
   pending buffer, clear it, and continue with the joined logical line.
   NOTE: a pending continuation implies the line is command-path input —
   but the interactive guard (step 1) still runs first on the JOINED line;
   an interactive command's prompt answer containing a trailing `\` is an
   accepted edge (documented: continuation accumulation precedes the guard
   because fragments are physical lines, not logical commands).
1. **INTERACTIVE GUARD — runs BEFORE parse/validation/dispatch**
   (ruling R4 CONSERVATIVE): if `COMMAND_CONTROLLER.hasActiveInputCommand()`
   is true AND the line is NOT `$`-prefixed → `writeCommandInput(rawLine)`
   and return — today's exact behavior, so QRE/MDC/feature-engine prompt
   answers are never hijacked regardless of whether they would parse as a
   command, fail validation, or match a registered name. The line is
   captured by the existing `"command-answer"` path, NOT re-parsed.
   A `$`-prefixed line bypasses the guard (escape hatch — preserves today's
   `$ interrupt` while an interactive command runs). Lines that are part
   of an active approval prompt are consumed inside the approval loop on
   the terminal thread and never reach `processTerminalInput`.
2. **Session capture kind decision** for lines reaching the command path
   (mirroring must happen for every line regardless of route — keep the
   `FileLoggingControllerModule.recordTerminalSessionInput` call,
   `:456-458`; interactive-routed lines keep their existing capture).
3. `TerminalCommandLineParserModule.parse(joinedLine)` → `ProcessingResult
   <TerminalCommandChain>`. Parse/validation failure → print error, capture
   `"invalid"`, done. (At this point NO interactive command is active —
   step 1 already routed those lines away — so lookup-first dispatch below
   cannot starve an interactive command.)
4. Command path: chain non-empty AND `fetchCommand(firstSegment.commandName)
   != null` → per-segment meta extraction already done by parser;
   `--help` segments print docs inline; remaining segments go through
   `TerminalApprovalControllerModule` — **approval applies to SUPPLIED
   non-meta args only (ruling R1): a bare invocation of an arg-bearing
   command needs no approval; supplied args DO trigger it; interactive
   commands (`fetchInteractiveInput()==true`, default true per R5) with no
   supplied args skip approval because interactive prompting is itself user
   consent** — then `TerminalChainExecutorModule.execute(chain)` on its
   dedicated thread, captured as `"command"` with `chain.maskedLine()`
   (C2r2-2).
5. Else → `"Input must start with a command name..."` message updated
   (no more `[$]` hint); empty line → `"Input is empty."` (keep).

**Known starvation/bypass notes (critic C4-F6 — document, don't fix)**:
(a) while an interactive command holds the slot, bare command lines are
unreachable (they feed the command) — `$`-prefix is the escape hatch;
(b) `invokeCommand(TerminalCommandInvocation)` is a TRUSTED programmatic
bypass — it skips approval entirely (callers are code, not typed input);
documented in javadoc + migration notes. No deadlock: approval runs on the
terminal thread before dispatch and never holds `COMMAND_LOCK`.

**Session capture kinds** (`recordTerminalSessionInput` accepts free-form
kind strings — `FileLoggingControllerModule.java:54-67`,
`TerminalSessionCaptureControllerModule.java:325-347` writes
`[user-input:<kind>]`):

| Kind | When | Content |
|---|---|---|
| `"command"` | every parsed command chain line | **MASKED** — `chain.maskedLine()` for command-kind lines (rulings R2 + C2r2-2): the FULL logical line re-rendered from every segment's `maskedSegment` joined by gate tokens, so `sensitive=true` arg VALUES in ANY segment are replaced by mask token BEFORE `recordTerminalSessionInput`; non-command/unparseable lines keep verbatim capture |
| `"approval-answer"` | NEW — every approval-prompt reply (y/n/--change-args…) | verbatim EXCEPT `sensitive=true` arg values inside `--change-args` patches — masked by the approval controller before capture (C2r3-F1/C4r3-F1; the earlier "no raw arg values" claim was wrong) |
| `"command-answer"` | unchanged — interactive command input lines | verbatim (pre-existing behavior; interactive prompts may still capture secret answers — documented pre-existing gap, flagged for follow-up) |
| `"invalid"` | unchanged — unparseable/unroutable input | verbatim |

**Masking hook point (ruling R2 — exact)**:
`TerminalSessionCaptureControllerModule.sanitizeCapturedText`
(`:666-682`) strips ONLY ANSI/C0 control sequences — it does NOT mask
secrets, so masking CANNOT live there without changing its contract for all
callers. The hook is in `TerminalModule.processTerminalInput` (loop-01):
after successful parse, command-kind lines are captured as the chain's
`maskedLine()` rendering (every segment's `maskedSegment` joined by gate
tokens — sensitive values → `***` in ALL segments, C2r2-2), NOT the raw
line.
Continuation fragments in simple mode (§1.2) are captured per-fragment
verbatim as `"command"` BEFORE parse — DECISION: fragments cannot contain
resolved sensitive args yet (they're partial lines), and masking a partial
line is impossible; the JOINED line is what gets masked on dispatch. A
secret split across a `\`-continuation could leak via fragment capture —
accepted edge (documented; secrets-in-args is already discouraged and
`env-edit` prompts interactively for the value anyway).

Approval answers are captured by the approval controller via an injected
capture callback (it must NOT reach `ModuleManager.getFileLoggingControllerModule()`
directly — keep it testable; TerminalModule wires the callback).

### 1.5 History policy (decision — combined suppression contract, ruling 6)

`TerminalInputStreamModule.HISTORY` (`:17,531-536`) currently records only
`$`-prefixed lines, dedup vs last entry, cap 100 magic constant.

**DECISION**: record every non-empty submitted LOGICAL line that is not
pure whitespace (command chains included — one entry per logical line).
Dedup-vs-last kept. Cap becomes env knob `TERMINAL_HISTORY_MAX_SIZE`
default 100 (replaces `HISTORY_MAX_SIZE`; owned by config-01). Persistence:
in-memory only — session capture file already persists all input verbatim
(prior-art §4 OQ recommendation adopted; no duplicate history file).

**Suppression — TWO complementary mechanisms, both kept (ruling 6)**:
(a) editor-side `interactiveInputActive` BooleanSupplier
    (`TerminalModule.start()` wires `() -> COMMAND_CONTROLLER.
    hasActiveInputCommand()`) — interactive-command ANSWERS are not history
    (line-editor.md §2.5a);
(b) editor-side `setHistorySuppressed(boolean)` held by the approval
    controller for the duration of each approval prompt — `y`/`n`/
    `--change-args …` replies are not history (line-editor.md §2.5b =
    terminal-loop §1.5 original proposal; convergent, both adopted).
The editor implements both flags (planner-B/editor-04); the approval
controller (engine-03) drives (b) — RESOLVED wiring (C4r3-F2): engine-03
exposes an approval-active state flag; editor-04's `TerminalModule.start()`
supplier wiring reads that flag at RUNTIME (via the controller module, no
compile-time dep — a direct engine-03→editor-04 depends_on would cycle
through loop-01). Contract:
**a submitted line is stored in history iff non-empty AND neither flag is
set AND it is not a consecutive duplicate.**

### 1.6 Simple-mode fallback

`ConsoleControllerModule.processing()` fails or `System.console()==null` →
`InterruptibleInputStreamModule` + `Scanner` (`start():260-277` unchanged).
Parser/approval/executor are mode-agnostic. Simple mode loses: line editing,
history recall, tab completion, editor-level `\` continuation ECHO — but
NOT continuation itself: the loop-level trailing-`\` accumulation (§1.2
ruling 5) gives simple mode join semantics identical to raw mode. Approval
prompts still work (plain `System.out` + `nextLine`). Documented in docs
(loop-06 / editor-06).

### 1.7 ModuleManager seams — decisions

- `getScanner()/setScanner()` (`ModuleManager.java:668-704`): **KEEP
  unchanged** — ~45 consumer call sites; interactive commands keep reading
  via the per-command `Scanner` installed at
  `TerminalCommandControllerModule.java:122-123`. Approval prompts do NOT use
  this scanner (they read on the terminal thread).
- `ModuleBuilderControllerModule.java:255-258` `new Scanner(System.in)`
  fallback: **KEEP** — only fires when no terminal scanner exists; document
  that it conflicts with raw mode if terminal starts later (pre-existing
  quirk, not introduced by this rework).
- `getTerminal()/initTerminal()/setTerminal()` (`:1115-1151`): unchanged.
- `getRegistryStore()` dangerous-use seam (`TerminalModule.java:101`):
  javadoc updated to mention meta-flag registry shares normalization rules.

## 2. `processTerminalInput` rework sketch (for implementer)

```java
private void processTerminalInput(String input) {
    // 1. continuation accumulation (trailing-\ buffer) — §1.2/§1.4 step 0
    // 2. INTERACTIVE GUARD FIRST (C1r2-N1): hasActiveInputCommand() && !line.startsWith("$")
    //    → writeCommandInput + return (BEFORE any parse — answers can never be eaten/invalid)
    // 3. capture kind resolution for command-path lines
    //    (command | approval-answer | invalid) — approval answers never reach here
    // 4. parse via TerminalCommandLineParserModule → ProcessingResult<TerminalCommandChain>
    // 5. route: command-chain | invalid (no interactive command active at this point)
    // 6. command path: for each segment → --help print | approval (if SUPPLIED non-meta args && !-y;
    //    interactive prompts are themselves consent — rulings R1/R5)
    //    → collect approved invocations → TerminalChainExecutorModule.execute;
    //    session capture uses chain.maskedLine() (C2r2-2)
}
```

`invokeCommand(String)` on `LxTerminalInt` is replaced by
`invokeCommand(TerminalCommandInvocation)` (command-contract §1.6); the
terminal-thread path uses the executor directly, `invokeCommand` remains for
programmatic single-command dispatch (used by `InterruptCommand`-style flows
and tests).

## 3. Built-in commands rewrite — OWNED BY planner-B (cmd-01..05)

Per orchestrator rulings 1+3, ALL 28 built-in rewrites + `CommandSetterModule`
registration + registry-driven group-aware `$ help` + `$ term-stats` are
specified in `sections/builtin-commands.md` (steps cmd-01..05). My earlier
"all arg-driven" decision is REVERSED — the adopted rule (ruling 1 /
builtin-commands §3):

- Every command implements the same `LxCommandInt`; declared args AND
  interactive prompts may coexist (arg-or-prompt hybrid).
- `fetchInteractiveInput()` (DEFAULT TRUE per ruling R5) decides
  stdin-slot eligibility; interactive prompting is itself user consent →
  approval gate applies to SUPPLIED args only (ruling R1).
- `log-audit`, `env-var`, `env-edit` KEEP interactive pickers/prompts;
  `env-var FOO`/`env-edit NAME VAL` also work arg-driven; `ld-ntw-sec`
  becomes `fetchInteractiveInput()=false` (latent misclassification fix).
- `$ help` is registry-driven with GROUP-AWARE tables via
  `TerminalCommandDocs.group` (ruling 2 / contract-04) — groups
  Main → Status → Modules & secrets management → Application, alphabetical
  within group; `help <cmd>` reuses the `CommandDocsFormatterModule`.
- `placeCommand("$ name", …)` call sites stay textually identical
  (normalization strips `$`); cmd-05 adds `$ term-stats`.

This section keeps only the LOOP-side obligations: routing (§1.4), capture
kinds (§1.4), approval trigger rule (§1.4 step 3), and lifecycle invariants
(§6). No loop step rewrites command classes.

## 4. `LxTerminalInt` additions — OWNED BY contract-04

`List<String> fetchCommandNames()` (immutable sorted snapshot) is formally
specified in command-contract.md §1.6/contract-04 — needed by registry-driven
`$ help` AND tab completion (line-editor §2.1). `TerminalModule` implements
it via `COMMAND_REGISTRY.getRegisteredKeys()` (`RegistryModule.java:1035`)
+ normalization. No separate loop-section work; loop-01's `TerminalModule`
diff hosts the implementation (contract-04 coordinates the touch).

## 5. Env knobs — OWNED BY config-01 (ruling 4)

ONE `TerminalConfigurationsModule` + `TerminalConfigurationsModuleBuilder` +
`ModuleBuildEntry` + `$ term-stats` (`TerminalStatsCommand`) covers ALL new
`TERMINAL_*` knobs, owned by step **config-01** (below, moved early per
ruling):

| Env var | Default | Consumer |
|---|---|---|
| `TERMINAL_HISTORY_MAX_SIZE` | 100 | editor HISTORY cap (editor-04) |
| `TERMINAL_COMPLETION_MAX_ROWS` | 8 | candidate rows (editor-02) |
| `TERMINAL_COMPLETION_MAX_CANDIDATES` | 64 | provider bound (editor-02) |
| `TERMINAL_ESCAPE_SEQUENCE_TIMEOUT_MS` | 100 | escape-read grace (editor-05) |
| `TERMINAL_MAX_CHAIN_SEGMENTS` | 16 | engine chain cap (engine-01) |
| `TERMINAL_MAX_SEGMENT_TOKENS` | 64 | engine token cap (engine-01) |
| `TERMINAL_APPROVAL_MAX_ATTEMPTS` | 3 | approval controller (engine-03) |
| `TERMINAL_CHAIN_SEGMENT_TIMEOUT_MS` | 300000 | per-segment `awaitCommandCompletion` timeout → `&&` failure (ruling R3) |
| `TERMINAL_COMMAND_TRACKER_MAX_ENTRIES` | 64 | bounded invocationId→Thread dispatch map cap (ruling R3) |

**Authoritative count: 9 new `TERMINAL_*` knobs** (4 editor + 5 engine).
Existing `TERMINAL_PROGRESS_*` knobs stay in `ProgressModule` — config-01's
`term-stats` prints them too but does not redeclare them.

Consumers resolve lazily via `ModuleManager.getModule(
TerminalConfigurationsModule.class)` with absent-module defaults (the
`TerminalProgressModule.resolveBlinkPeriodMillis` pattern). Protocol §7
(module + stats + reload) satisfied by config-01; reload-path verification
is test-03 (planner-B).

## 6. Lifecycle invariants checklist (acceptance anchors)

- `start()` on live thread → "already running" success (`:251-252`) — keep.
- `stop()` wakes blocked `nextLine` via stream close — keep; the new loop
  must still block in `scanner.hasNextLine()/nextLine()` (no polling) so the
  close-wakeup contract holds.
- `stopAndWait(timeoutMs)` join semantics — keep.
- `ensureNonDaemon()` pre-start flip — keep; daemon flag read in `start()`.
- `setNormalTerminalSessionEstablished(true)` only for real non-daemon
  sessions, not keep-alive-engaged (`:303-304`) — keep.
- `reopen()` on `TerminalInputStreamModule` per session (`:272-273`) — keep;
  chain executor/approval controller hold NO stream references across
  sessions (they're per-dispatch objects or re-resolve via ModuleManager).
- `ConsoleControllerModule` footer lease / `setWaitingForCommand` — the
  approval prompt and chain execution must keep `waitingForCommand=true`
  semantics consistent (input row active while approval pending); completion
  candidates (planner-B) compose via `TerminalFooterBlock`.

## 7. DP-3510 style conformance

- `processTerminalInput` stays void + try/catch → `ProcessingResult.error` —
  same convention as today.
- Routing decisions are pure functions where possible (parser result →
  route enum) for testability.
- Every skip path counted: unknown command, declined approval, `&&`-gated
  skip, invalid input — each prints/logs a reason (protocol §8).
- No new threads beyond: chain executor daemon (per chain) + existing
  command threads. Approval runs on terminal thread (no extra thread).

## 8. Steps

> Step ownership after orchestrator rulings 1-6: built-in command rewrites +
> setter + registry-driven `$ help` + `term-stats` command CONTENT belong to
> planner-B (cmd-01..05); config module dedupe assigned here as `config-01`;
> loop-02/03/04/05 DELETED. Remaining loop steps: config-01, loop-01, loop-06.

### Step config-01 — TerminalConfigurationsModule + builder + term-stats (ALL new TERMINAL_* knobs)
- id: config-01
- stage: implementation
- title: Single terminal env-configurations module covering editor + engine knobs, stats command, ModuleBuildEntry
- goal: protocol §7 compliance — `TerminalConfigurationsModule` (`io.github.dp3510.core.modules`, `implements LxConfigurableInt`) with ALL 9 knobs as `public final int` fields + `ARE_SET` flag + two ctors mirroring `ProgressModule.java:30-63`; `TerminalConfigurationsModuleBuilder` (`builders/env/modules/`, `environment.parseInt` + all-or-nothing `ProcessingResult`, defaults per §5 table); `ModuleBuildEntry` `"terminal-configurations-module"` in `ModuleBuilderControllerModule.createModuleBuildEntries` (`:342-359`); NEW `TerminalStatsCommand` (`$ term-stats`, status package) printing EVERY effective `TERMINAL_*` value (config module + `ProgressModule` fields). Moved EARLY per ruling 4 — editor/engine steps consume it.
- depends_on: [contract-01] (critic C3r2-4 — `TerminalStatsCommand` is an
  `LxCommandInt` whose signature contract-01 changes; contract-02/04 not
  needed — no meta-flag/DTO-amendment types consumed)
- touches: [modules/TerminalConfigurationsModule.java (new), builders/env/modules/TerminalConfigurationsModuleBuilder.java (new), builders/ModuleBuilderControllerModule.java (entries list + key constant only), terminal/available_commands/status/TerminalStatsCommand.java (new), setters/CommandSetterModule.java (term-stats registration line ONLY — coordinate: cmd-05 owns the rest of this file; land config-01's line first, cmd-05 verifies all 29)]
- inputs: [sections/terminal-loop.md §5, sections/line-editor.md §3 (knob table), sections/command-line-engine.md §8, modules/ProgressModule.java, builders/env/modules/ProgressModuleBuilder.java]
- outputs: [configurations module, builder, registry entry, TerminalStatsCommand + registration]
- acceptance: (INSPECTION-BASED per ruling R7 — consolidated mvn gates at engine-05/loop-01/test-05)
  - File/signature review: module has all 9 knobs as `public final int` + `ARE_SET` + two ctors mirroring `ProgressModule`; builder all-or-nothing `ProcessingResult`; `ModuleBuildEntry` registered; `TerminalStatsCommand` prints every effective value AND explicitly overrides `fetchInteractiveInput(){return false;}` (default is true per R5 — cmd-05 verifies all built-ins' flags).
  - `ModuleManager.getModule(TerminalConfigurationsModule.class)` resolution path documented; `$ rb-modules` rebuild path exists (runtime verification = test-03, planner-B).
- size: one module boundary (one module + one builder + one command + registration)

### Step loop-01 — TerminalModule routing rework (core of the rework)
- id: loop-01
- stage: implementation
- title: Rework processTerminalInput/start wiring to parser+approval+executor; meta-flag registration; continuation accumulation; lifecycle invariants
- goal: §1.2/§1.4 routing live — trailing-`\` continuation accumulation, CONSERVATIVE routing with the `hasActiveInputCommand()` guard running BEFORE parse/validation (ruling R4 + C1r2-N1 — interactive answers can never be eaten as `invalid` or hijack dispatch), approval trigger on SUPPLIED non-meta args only (ruling R1), masked `chain.maskedLine()` capture for command-kind lines (ruling R2 + C2r2-2 — all segments masked), `TerminalChainExecutorModule.execute` dispatch; `start()` wires parser/meta-flag-controller/approval/executor; registers the 3 core meta flags via `placeMetaFlag` in ctor (engine-02 classes); implements `LxTerminalInt.fetchCommandNames()` (contract-04 interface decl → this impl); session-capture kinds incl. `"approval-answer"`; `invokeCommand(TerminalCommandInvocation)`. NOTE (ruling R8): `setInteractiveInputActiveSupplier`/`setHistorySuppressed` wiring is NOT here — editor-04 (planner-B) is sole owner of those editor seams AND their `TerminalModule.start()` wiring lines; loop-01 must not touch them (touches-overlap on TerminalModule.java is resolved by sequencing: editor-04 lands after loop-01 or folds its 2 wiring lines into loop-01's diff at implementation time — orchestrator relays).
- depends_on: [engine-04b, contract-02, contract-04, config-01]
- ACCEPTANCE NOTE (critic C3r2-1): NO `cmd-05` edge — cmd-05→cmd-01→loop-01 would be a CYCLE. loop-01's `mvn compile`/`test` gates stay INSPECTION-based until the consolidated gates (engine-05/loop-01-via-test-05/test-05); the built-in rewrites are not a hard dependency of the routing rework itself.
- touches: [terminal/TerminalModule.java, interfaces/terminal/LxTerminalInt.java (fetchCommandNames impl side — contract-04 owns interface decl), tools/debugging capture kind strings (no signature change)]
- inputs: [sections/terminal-loop.md §1.2/§1.4/§2, sections/command-line-engine.md §4-6, sections/command-contract.md §1.6]
- outputs: [reworked TerminalModule, fetchCommandNames impl, meta-flag registration]
- acceptance:
  - File/signature review (INSPECTION-BASED — consolidated mvn gates at engine-05/test-05 per R7 + C3r2-1; the module cannot fully compile until cmd-* built-in rewrites land, which are NOT a declared dep):
    - `TerminalModuleTest` rewrite REQUIRED here (single owner per R8) covering: `$`-prefixed command while interactive active (escape hatch), non-`$` line while interactive active routed to `writeCommandInput` BEFORE parse (incl. a line that would FAIL parsing — C1r2-N1), bare command only when no interactive active, chain dispatch, `\`-continuation accumulation (simple-mode path), approval-on-supplied-args-only, masked `chain.maskedLine()` capture (sensitive arg value absent — incl. secret in a LATER chain segment, C2r2-2), invalid input, stop/start/reopen. mvn verification deferred to test-05.
  - stop() still wakes blocked read (test exists or added).
  - `fetchCommandNames()` returns immutable sorted snapshot.
- size: one module boundary (TerminalModule)

### Step loop-06 — User-facing terminal docs (command line, approval, chains, interactive hybrid)
- id: loop-06
- stage: docs
- title: Terminal USER docs — syntax, meta flags, approval flow, chains, continuation, history, completion usage, simple-mode gaps
- goal: user-facing terminal documentation reflecting ACTUAL landed code (protocol: doc describing unlanded behavior is a defect). SCOPE SPLIT per ruling 3: THIS step owns the user-facing pages — `docs/2.0.0/usage/terminal.md`, `docs/operations/terminal.md` — covering: bare/`$` command syntax, `-`/`--` flag conventions, `-y`/`--help`/`--change-args`, `&&`/`&&*` chains, `\` continuation (both modes), approval prompts + arg editing, history/completion usage, interactive arg-or-prompt commands, simple-mode gaps. planner-B owns docs-01 (component/API reference pages incl. `docs/2.0.0/terminal/README.md` + `docs/core/terminal/*` mirrors) and docs-02 (env-argument pages, migration.md BC section, expl) — DO NOT duplicate those files. `docs/operations/examples/terminal-session.md` moved to docs-01 scope (planner-B relay — it was in my earlier draft; single owner = docs-01).
- REQUIRED content notes (critic rulings): (a) approval triggers on SUPPLIED args only — a bare `env-var` needs no approval but prompts interactively; `env-var FOO` requires `-y`/approval (R1); (b) migration note: `fetchInteractiveInput()` defaults TRUE — consumer commands that never read input should override to `false` for concurrency, but default preserves BC; former `LxNonInteractiveCommandInt` implementers MUST override `false` (R5); (c) kebab-name constraint: command names must match `[a-z0-9][a-z0-9-]*` — consumer migration guide must list renames (C1-F5); (d) `$`-prefix is cosmetic alias; (e) approval-vs-active-interactive starvation + `$` escape hatch + trusted `invokeCommand` bypass (C4-F6); (f) `cmd --help`-style supplied args trigger approval — intended (R1); bare `cmd --change-args` with zero supplied args is inert (approval never triggers, flag dropped) (C4r3-F3); (g) `--` end-of-flags separator NOT supported — positional values starting with `-` need interactive fallback (C4r3-F4 accepted limitation).
- depends_on: [loop-01, engine-05, cmd-05, editor-04, editor-05]
  (editor-04/05 edges per critic C3r2-5: these pages document completion,
  history-cap, and suppression features that must have landed first;
  docs-01 needs the SAME edges — planner-B relay)
- touches: [docs/2.0.0/usage/terminal.md, docs/operations/terminal.md]
- inputs: [sections/terminal-loop.md, sections/command-line-engine.md, sections/builtin-commands.md §3, landed code]
- outputs: [updated user docs with accurate Last-verified footers]
- acceptance:
  - `bash tools/docs/check-docs.sh` green (shared gate with docs-01/02 — last writer re-verifies).
  - No doc claims unimplemented behavior; interactive hybrid and approval rules documented accurately.
- size: one docs concern (two user-facing pages)
