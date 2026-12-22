# Section — line editor extensions (`TerminalInputStreamModule`)

Author: planner-B (line editor / built-in commands / progress fix / verification).
Status: DRAFT for critic loop.
Evidence: `research/core-terminal-inventory.md` §2.2, §2.5, §2.6, §4;
`research/prior-art-and-external.md` Part A.1-3, Part B.1,4, §3, §4;
`research/ecosystem-consumers.md` §4.6 (keep-alive interplay);
direct reads of `terminal/tools/TerminalInputStreamModule.java` (762 lines),
`terminal/tools/ConsoleControllerModule.java`, `terminal/TerminalModule.java:249-493`,
`terminal/TerminalCommandControllerModule.java`, `setters/CommandSetterModule.java`,
`interfaces/terminal/LxTerminalInt.java`, `registry/RegistryModule.java:1035`.
Seam contract with planner-A: **the editor emits ONE logical line per submit**;
`\`-continuation is handled INSIDE the editor by deferring submit; tab completion
and history live in the editor; the Scanner layer (`TerminalModule.processing`)
is unchanged at the byte boundary.

## 1. Current-state recap (what exists vs what is added)

`TerminalInputStreamModule` (`core/src/main/java/io/github/dp3510/core/terminal/tools/TerminalInputStreamModule.java`)
already is a char-at-a-time line editor under the `CONSOLE_CONTROLLER` monitor:

- Enter (`\n`/`\r` + `\n` dedup via `skipNextLineFeed`, `:301-314`), ESC `[`
  sequences (`processEscapeSequence` `:351-383`: ↑/↓ history, ←/→/Home/End/Delete),
  Ctrl-A/C/E/U, backspace 8/127, printable 32-126, UTF-8 multibyte
  (`readMultiByteChar` `:393-411`).
- `HISTORY` (`ArrayList`, cap `HISTORY_MAX_SIZE = 100` magic constant `:17`),
  ↑/↓ recall via `loadHistoryEntry` `:487-513`; only `$`-prefixed lines stored,
  consecutive-duplicate suppression `:531-536`.
- Footer geometry: `metricsLineDrawn` + `progressRowsDrawn` + `inputLineDrawn`
  tracked as booleans/counters (`:31-37`); erase = `\r` + `ESC[<n>A` + `ESC[J`
  (`appendEraseSequenceUnsafe` `:586-610`); redraw composes metrics → progress
  (block or single footer line) → prompt+BUFFER (`appendRedrawSequenceUnsafe`
  `:639-696`, `appendPromptAndBufferUnsafe` `:698-713`); every keystroke repaint
  is one batched write (`drawInputLine` `:555-569`).
- Byte 9 (TAB) currently falls through `processKey` (`:333` requires >=32) and
  is silently dropped. **TAB is the only missing key.**

Everything below is additive to this class plus two small collaborator types.

## 2. Design decisions

### 2.1 Tab-completion seam (decision)

New contract `io.github.dp3510.core.interfaces.terminal.LxTerminalCompletionProviderInt`
(interfaces package — it is a polymorphic `...Int` seam, protocol §6):

```java
public interface LxTerminalCompletionProviderInt {
    /**
     * @param linePrefix the BUFFER content BEFORE the cursor (logical line so far)
     * @param cursorOffset chars between line start and cursor
     * @return immutable candidate set; never null, never throws
     */
    ProcessingResult<TerminalCompletionResult> fetchCandidates(
        String linePrefix, int cursorOffset);
}
```

`TerminalCompletionResult` (new immutable DTO, package
`io.github.dp3510.core.terminal.invocation` alongside the contract DTOs — or
`terminal.completion`; planner-A owns `terminal.invocation`, coordinate):
`List<TerminalCompletionCandidate> candidates` (ordered, bounded),
`TerminalCompletionContext context` (enum `COMMAND_NAME`, `ARGUMENT`,
`CHAIN_COMMAND`, `NONE`). `TerminalCompletionCandidate`: `String insertText`
(what TAB inserts, e.g. `env-var`, `--name`, `-y`), `String displayText`
(optional right-column description), `boolean appendSpace` (command names and
value-taking flags get a trailing space).

**Provider implementation**: `TerminalCompletionProviderModule`
(`terminal/tools/` — plain module, `new`-constructed, no DI). It is wired by
`TerminalModule.start()`: after the console controller/input stream is obtained
(`TerminalModule.java:254-267`), call
`inputStream.setCompletionProvider(new TerminalCompletionProviderModule(this))`
when `inputStream instanceof TerminalInputStreamModule`. The editor exposes a
`setCompletionProvider(LxTerminalCompletionProviderInt)` setter (nullable → TAB
is a no-op, preserving test/simple constructions). ConsoleControllerModule
constructs the stream at `:76`; no ctor change needed — setter injection keeps
`ConsoleControllerModule` untouched.

**Registry enumeration requirement (contract gap — RESOLVED by planner-A):**
the provider needs ALL registered command names + their `fetchCommandDocs()`.
`LxTerminalInt` gains `List<String> fetchCommandNames()` — owned by planner-A
step **loop-01** (terminal-loop.md §4/§8), immutable sorted snapshot of bare
normalized names, implemented via `COMMAND_REGISTRY.getRegisteredKeys()`
(`RegistryModule.java:1035`) + `fetchCommand` per key. This same seam feeds
the registry-driven `$ help` (builtin-commands.md §4). Until loop-01 lands,
the provider returns `NONE` context.

**Candidate sources** (all already declared by the new contract — no new
per-command API):

| Context | Trigger (text before cursor) | Candidates |
|---|---|---|
| `COMMAND_NAME` | first token, no whitespace yet, or right after `&&`/`&&*` + space | all `fetchCommandNames()` prefix-matched on the partial token |
| `ARGUMENT` | whitespace seen after a resolvable command name | that command's `fetchCommandDocs().args` → each arg's long flag `--<name>` + declared aliases (`-n`) + positional arg names as `--<name>` hints; PLUS registered meta-flag tokens (`-y`, `--help`, `--change-args`) |
| `NONE` | unresolvable command name, or cursor inside token 0 with no match | empty |

The provider does its own lightweight whitespace tokenization of `linePrefix`
(mirroring the engine grammar in `sections/command-line-engine.md` §2 —
`&&*` checked before `&&`, atomic whitespace-separated tokens). It must NOT
call the parser (engine-01) to avoid a tools→engine dependency; duplication is
~30 lines and both are pinned by tests. Meta flags come from
`terminal.fetchMetaFlags()` → `LxTerminalMetaFlagInt.fetchMetaFlagTokens()`
(contract-02). Arg VALUES are never completed (commands interpret raw strings;
documented limitation).

### 2.2 TAB behavior in `processKey` (decision)

Add branch `else if (inputByte == 9) { handleTabCompletion(); }` before the
printable range (`:333`). All state lives in new fields:

- `List<String> completionCandidates` + `String completionTokenPrefix` +
  `boolean completionListVisible` — the currently displayed candidate set.

Algorithm (`handleTabCompletion`, runs inside the existing
`synchronized (CONSOLE_CONTROLLER)` block like every other key):

1. Compute context via provider on `BUFFER.substring(0, cursorPosition)`.
2. Candidates = provider result filtered by prefix-match against the current
   (partial) token — the token being completed is the text from the last
   whitespace boundary to `cursorPosition`.
3. **Unique/extension case**: if ≥1 candidate and the longest common prefix of
   `insertText`s is longer than the current token → replace the current token
   with that prefix (insert/delete at cursor via existing buffer primitives),
   `completionListVisible=false`, redraw via `drawInputLine()`.
4. **Exact-single case**: exactly one candidate whose `insertText` equals the
   token → insert `insertText` + (`appendSpace`? `' '` : '') at cursor.
5. **Ambiguous case**: multiple candidates with no common-prefix extension →
   set `completionListVisible=true`, store candidates, redraw (candidate rows
   appear — §2.3). A second TAB while the list is visible and the buffer is
   unchanged re-renders (no-op refresh); ANY buffer/cursor mutation clears
   `completionListVisible`.
6. Empty candidates → no-op (do not clear an already-visible list? DECISION:
   clear it — stale candidates are worse than none; document).

Cursor position: completion operates at `cursorPosition`; text after the cursor
is preserved (insert at cursor, not append). Completion is only computed when
`lineActive` (a line session is open) — TAB before the first prompt draw is a
no-op.

### 2.3 Candidate rendering through the footer machinery (decision — the
geometry risk from research §4)

Transient candidate rows are drawn as **extra footer rows owned by the editor**,
composed by the SAME erase/redraw batch as metrics/progress/input — never a
second writer, never `System.out.print` (that would bypass
`ConsoleOutputStream`'s erase/redraw gate, `ConsoleControllerModule.writeChunk
:257-293`).

Concretely:

- New field `int completionRowsDrawn` alongside `progressRowsDrawn`
  (`:34`). Footer row count becomes `metrics(0|1) + progressRowsDrawn +
  completionRowsDrawn + input(0|1)`.
- `hasDrawnFooterRowUnsafe()` (`:571-573`) gains `|| this.completionRowsDrawn > 0`.
- **`fetchFooterBlockDrawn()` (`:131-135`) must include completion rows** — it
  currently reports `inputLineDrawn || progressRowsDrawn > 0 ||
  metricsLineDrawn`; add `|| this.completionRowsDrawn > 0` so external
  footer-state probes (ConsoleControllerModule redraw decisions) see the
  transient rows too.
- `appendEraseSequenceUnsafe` (`:586-610`): `drawnFooterRowCount` adds
  `completionRowsDrawn` — this is the ONLY geometry change; the
  `rowsAboveCursor` math (`:595-604`) then stays correct automatically because
  it already derives from the drawn-row count.
- `markFooterRowsErasedUnsafe()` (`:612-617`) resets `completionRowsDrawn = 0`.
- `appendRedrawSequenceUnsafe` (`:639-656`): after `appendProgressRowsUnsafe`
  and BEFORE the input row (`lineActive` block), call new
  `appendCompletionRowsUnsafe(redrawSequence)` which — when
  `completionListVisible` — appends `\n`-separated candidate rows and sets
  `completionRowsDrawn`. Rows are built as plain strings (no `TerminalFooterLine`
  needed — that type is for the progress/metrics renderer contract; the editor
  writes raw via `writeRawSequenceUnsafe`). Each row:
  `AnsiText.truncate(candidate.displayText-or-insertText, width)` left column +
  optional dim/right description, truncated to `CONSOLE_CONTROLLER.
  fetchTerminalWidth() - 1` via `AnsiText` helpers (`AnsiText.java` —
  `truncate`/`padRight`/`fetchVisibleLength` already ANSI-aware). Row cap:
  `TERMINAL_COMPLETION_MAX_ROWS` (default 8); overflow renders a final
  `"… +N more"` row (same convention as
  `TerminalProgressDisplayControllerModule:31,289-360`). Candidate count cap:
  `TERMINAL_COMPLETION_MAX_CANDIDATES` (default 64) enforced provider-side.
- Ordering invariant: **metrics → progress → completion → input**. Completion
  rows sit directly above the input row so they read as "belonging" to the
  prompt (bash/readline lists below the prompt; above-the-input is our footer
  equivalent — documented deviation, forced by the footer-above-cursor layout).
- Clearing: `completionListVisible=false` on any of: buffer mutation
  (insert/backspace/delete/clear/home/end/cursor-move that changes token
  context — simplest: ANY `drawInputLine()` trigger except the TAB render
  itself), submit, history recall, `
` continuation commit. Because every repaint erases `completionRowsDrawn`
rows first, stale rows cannot survive a redraw — the flag only gates whether
NEW rows are emitted.

**Nested-bars interaction**: progress `TerminalFooterBlock`s push through
`setFooterBlock` (`:198-204`) and are counted in `progressRowsDrawn`; completion
rows are a separate counter so a live 8-row progress block + 8 completion rows
+ metrics + input = up to 18 footer rows — bounded, and `appendEraseSequenceUnsafe`
cursor-up math handles arbitrary counts. `TERMINAL_PROGRESS_MAX_VISIBLE_ROWS=8`
cap is unaffected. Residual risk: terminals shorter than ~20 rows will scroll;
accepted (same as today's deep nesting) — noted for critics.

### 2.4 `\` line continuation inside the editor (decision)

**BUFFER always holds the LOGICAL line.** On Enter (`processKey` `:309-314`),
before `submitLine()`:

```
if (BUFFER.length() > 0 && BUFFER.charAt(BUFFER.length()-1) == '\\') {
    commitContinuationFragment();   // does NOT submit, does NOT touch pendingLine/history
    return false;                    // keep reading keys
}
submitLine();
```

Rule: continuation triggers ONLY when `\` is the LAST char of BUFFER (trailing
whitespace after `\` = literal, matching bash where `\ ` escapes the space).
No quoting exists, so `\` has no other meaning — a mid-line `\` is an ordinary
character and passes through to the parser (engine tolerates `\`+whitespace as
a joiner for simple-mode/pasted input, engine-01 §2.2).

`commitContinuationFragment()` (new private method, mirrors `submitLine`'s
output composition `:515-553` minus pendingLine/history):

1. `BUFFER.deleteCharAt(BUFFER.length()-1)` — removes the `\`. This is EXACTLY
   bash semantics: `\<newline>` deletion ≡ deleting `\` and adding nothing;
   `a\`+`b`→`ab`, `a \`+`b`→`a b` — verified against readline behavior
   (prior-art Part B.1).
2. Echo the committed fragment for scrollback: `echoPrompt + fragment + "\n"`
   where `fragment = BUFFER.substring(committedEchoLength)` computed BEFORE
   the delete (so it includes the `\`), `echoPrompt =
   CONSOLE_CONTROLLER.fetchInputPrompt()` for the first fragment and
   `fetchContinuationPrompt()` (NEW ConsoleControllerMethod, default `"> "` —
   same glyph as primary, bash PS2 parity; distinct method so hosts can
   customize later) for subsequent ones.
3. `committedEchoLength = BUFFER.length()` (post-delete).
4. `continuationActive = true`; `historyPosition = -1`;
   `completionListVisible = false`.
5. Erase footer (`appendEraseSequenceUnsafe` + `markFooterRowsErasedUnsafe`),
   write echo, `appendRedrawSequenceUnsafe` + write — one batched write like
   `submitLine` does (`:519-552`). `lineActive`/`promptDrawn` stay true so the
   next `appendPromptAndBufferUnsafe` re-renders prompt+accumulated BUFFER.

New fields: `boolean continuationActive`, `int committedEchoLength`.

`submitLine()` changes:

- `String line = BUFFER.toString()` — already the logical line (joins were
  flattened at continuation time; `\` chars never survive into BUFFER except
  literal mid-line ones, which are correct).
- Echo: if `committedEchoLength > 0` (or `continuationActive`), emit
  `continuationPrompt + BUFFER.substring(committedEchoLength) + "\n"` instead
  of `prompt + line` — earlier fragments were already echoed at each
  continuation commit, so scrollback shows one physical line per fragment
  (bash-faithful). Otherwise unchanged `prompt + line`.
- History (§2.5) stores `line` — the logical line.
- `pendingLine = (line + "\n").getBytes(UTF_8)` — ONE logical line per submit
  (the Scanner seam contract).
- Reset `continuationActive=false`, `committedEchoLength=0`.

**Mutation bookkeeping**: every BUFFER-mutating op (`insertChars`, `backspace`,
`deleteAtCursor`, `clearLine`, `clearLineBeforeCursor`, `loadHistoryEntry`)
sets `committedEchoLength = Math.min(committedEchoLength, BUFFER.length())`
afterward — echo bookkeeping is cosmetic-only (scrollback is immutable anyway);
the LOGICAL line is always correct because BUFFER is the single source of
truth. `clearLine`/`loadHistoryEntry` also reset `continuationActive=false`
(new logical line starts fresh — matches bash where history recall replaces
the whole multi-line buffer).

**Chain spanning**: `cmd1 &&\`<newline>`cmd2` works naturally — the `\` is
lexical, the joined logical line contains `&&`, engine-01 parses the chain.
Confirmed open question from prior-art §4 resolved: continuation is purely
lexical, chains MAY span lines.

### 2.5 History rework (decision)

- **Cap → env knob**: `HISTORY_MAX_SIZE` constant deleted; cap resolved lazily
  per mutation via `ModuleManager.getModule(TerminalConfigurationsModule.class)`
  → `TERMINAL_HISTORY_MAX_SIZE` (default 100, >=1). Same lazy-resolution
  pattern as `TerminalProgressModule.resolveBlinkPeriodMillis()`
  (`TerminalProgressModule.java:577-589`) and
  `TerminalProgressLineBuilderModule.resolve*` (`:37-119`) — absent module
  reproduces the old default exactly. The module + builder + stats surface are
  owned by planner-A step `config-01` (§3).
- **What is stored**: EVERY submitted logical line whose `trim()` is non-empty,
  EXCEPT lines that are not command invocations. Two suppression paths:
  (a) **interactive-command answers** — lines submitted while an interactive
    command holds the input slot are command ANSWERS, not commands (bash
    analogy: `read` answers aren't history). Mechanism: editor holds a
    `java.util.function.BooleanSupplier interactiveInputActive` (set via
    `setInteractiveInputActiveSupplier` by **editor-04 — SOLE owner of this
    wiring**; `TerminalModule.start()` supplies
    `() -> COMMAND_CONTROLLER.hasActiveInputCommand()`; null → false).
    loop-01 does NOT wire it (orchestrator ruling C3-B3).
    Race-free: the slot is occupied BEFORE the command's first `nextLine()`
    read.
  (b) **approval-prompt answers** — engine-03's approval sub-loop reads
    answers through the same editor/scanner boundary
    (command-line-engine.md §4.3), so `y`/`n`/`--change-args …` replies WOULD
    hit `submitLine`. Mechanism: editor ALSO exposes
    `setHistorySuppressed(boolean)` — the flag mechanism is owned by
    editor-04 (sole wiring owner per ruling C3-B3); the approval controller
    (engine-03) only CALLS the setter for the duration of each approval
    prompt (terminal-loop.md §1.5 proposed the same flag independently —
    convergent design, adopt it).
- **`$`-prefix rule dropped**: bare commands and chained lines are stored
  (the registry now accepts bare names — command-contract §1.1). `$`-prefixed
  input still works (alias) and stores the line AS TYPED.
- **Dedup**: keep consecutive-duplicate suppression (`:531` rule) — recall of
  `gc gc gc` is never useful. Non-consecutive duplicates ARE stored (bash
  behavior).
- **Chained lines**: stored as ONE entry (the logical line incl. `&&`/`&&*`)
  — re-submitting replays the whole chain, which is the useful recall unit.
- **Continuation**: only the final submit records; fragments are never
  separate entries.
- **Persistence**: in-memory only (per process/session). The terminal-session
  capture file already persists every submitted line verbatim
  (`TerminalModule.java:446-458` → `FileLoggingControllerModule.
  recordTerminalSessionInput`); a second history file would duplicate it
  (prior-art §4 OQ — resolved: in-memory bounded + env knob).
- `loadHistoryEntry` unchanged except it also resets
  `continuationActive`/`committedEchoLength`/`completionListVisible` (§2.4).

### 2.6 Simple-mode (no raw console) — documented gap

When `System.console() == null` or raw-mode (`stty -icanon -echo`) fails,
`ConsoleControllerModule` is absent → `TerminalModule.start()` wraps the plain
stream in `InterruptibleInputStreamModule` (`TerminalModule.java:272-277`) and
the Scanner consumes cooked-mode lines. In this mode:

- NO char editor exists → NO tab completion, NO ↑/↓ history, NO `\`
  continuation echo, NO cursor editing. Same precedent as today ("simple mode
  does not provide the same input redraw isolation", prior-art §3.7).
- The parser (engine-01) still tolerates `\`+whitespace joiners, AND —
  orchestrator ruling — **loop-01 (planner-A) accumulates simple-mode lines
  ending in a trailing `\` at the loop level** before dispatch, so
  continuation parity holds in BOTH modes. The editor-level deferral in §2.4
  remains the raw-mode path (it prevents the physical fragment from ever
  reaching the Scanner); in simple mode there is no editor, so the loop does
  the join instead. The two paths converge on the same logical-line contract
  (one submitted line = one logical command). No editor work needed here.
- Interactive commands (`fetchInteractiveInput()==true`) are unaffected —
  they read the shared `ModuleManager.getScanner()` over
  `CommandInputStreamModule` in both modes.

### 2.7 Escape-sequence `available()` fragility — mitigation (decision: cheap fix included)

`processEscapeSequence` (`:351-383`), `skipSequenceTail` (`:385-391`) and
`readMultiByteChar` (`:399-408`) gate every follow-up byte on
`INPUT_STREAM.available()`. `InterruptibleInputStreamModule.available()`
reflects only bytes already pumped into the 8192-byte ring — a slow terminal or
split paste can deliver `ESC` and `[` in separate reads, after which the
sequence is mis-parsed (ESC swallowed, `[` leaks as a literal or vice versa).
Research §4 flags this; TAB completion adds a second multi-byte surface only
in that ESC handling is shared — TAB itself is single-byte.

**Cheap mitigation (in scope, editor-05)**: replace the `available()` gates
with bounded blocking reads + the existing `pushedBackByte` pushback
(`:39,232-235`):

- `processEscapeSequence`: after ESC, blocking-`read()` the second byte; if it
  is not `[`, push it back via `pushedBackByte` and return (lone ESC = no-op,
  same as today). After `[`, blocking-read the third byte and dispatch on it
  (covers `ESC [ 1 ~`-style tails via `skipSequenceTail`, which likewise
  switches to blocking reads terminated by `~` or a non-`[0-9;` byte pushed
  back).
- `readMultiByteChar`: blocking-read continuation bytes while they match
  `10xxxxxx`; first non-match byte → `pushedBackByte`.
- Residual risk: a TRUE lone ESC (user presses Escape alone) now blocks the
  editor until the next keystroke, which is then pushed back — behavior is
  identical to today from the user's perspective (ESC does nothing either
  way); the only difference is the read waits instead of dropping. Documented
  trade-off; alternative (timed poll) rejected — `InterruptibleInputStreamModule`
  has no timed-read API and adding one is out of scope.
- Concurrency: unchanged — all of this already runs inside
  `synchronized (CONSOLE_CONTROLLER)`; blocking inside the monitor is
  acceptable because the pump thread (not the console lock) does the actual
  stdin read, and `writeCommandInput`/footer pushes from command threads do
  not need the input byte stream. VERIFY: `ConsoleControllerModule` footer
  pushes take the same monitor — a blocked editor read would stall footer
  updates while waiting for a byte. Hmm — this IS a real concern: today
  `available()` never blocks, so the monitor is never held waiting on stdin.
  With blocking reads, a lone ESC holds `CONSOLE_CONTROLLER` until the next
  keypress, freezing progress-bar redraws meanwhile. **Decision revision**:
  keep `available()` fast-path, and only when `available() < needed` do a
  SINGLE bounded wait: poll `available()` in ~10 ms slices up to
  `TERMINAL_ESCAPE_SEQUENCE_TIMEOUT_MS` (new knob, default 100 ms) via
  `Thread.sleep` INSIDE the monitor — still holds the lock but bounded;
  better: do the wait OUTSIDE? The whole `processKey` runs under the lock;
  restructuring is risky. Bounded 100 ms stall on a rare lone-ESC is
  acceptable and documented; progress bars resume after. Alternatively
  simplest-safe: keep `available()` semantics but ADD the bounded poll —
  sequences slower than 100 ms still drop (same as today), fast split reads
  now work. This is the recommended implementation; critic can veto.

## 3. Env knobs consumed (protocol §7 — module owned by planner-A `config-01`)

| Env var | Default | Consumer |
|---|---|---|
| `TERMINAL_HISTORY_MAX_SIZE` | 100 | editor HISTORY cap (editor-04) |
| `TERMINAL_COMPLETION_MAX_ROWS` | 8 | candidate row cap (editor-02) |
| `TERMINAL_COMPLETION_MAX_CANDIDATES` | 64 | provider-side candidate bound (editor-02) |
| `TERMINAL_ESCAPE_SEQUENCE_TIMEOUT_MS` | 100 | bounded escape-read grace (editor-05) |

**Ownership (orchestrator ruling, FINAL):** `config-01` (planner-A,
terminal-loop.md) owns `TerminalConfigurationsModule` +
`TerminalConfigurationsModuleBuilder` + registration in
`ModuleBuilderControllerModule.createModuleBuildEntries` (`:342-359`) + the
`$ term-stats` command + reload path — and declares ALL new `TERMINAL_*`
knobs upfront: the four editor knobs above plus ALL FIVE engine knobs
(`TERMINAL_MAX_CHAIN_SEGMENTS`, `TERMINAL_MAX_SEGMENT_TOKENS`,
`TERMINAL_APPROVAL_MAX_ATTEMPTS`, `TERMINAL_CHAIN_SEGMENT_TIMEOUT_MS`,
`TERMINAL_COMMAND_TRACKER_MAX_ENTRIES`) — 9 knobs total, authoritative list
in `terminal-loop.md` §5 config-01 table. This section CONSUMES the module via
`ModuleManager.getModule(TerminalConfigurationsModule.class)` with the same
lazy-resolution pattern as `TerminalProgressModule.resolveBlinkPeriodMillis()`
(`TerminalProgressModule.java:577-589`) — absent module reproduces each knob's
default exactly. Editor steps MUST NOT recreate the module/builder/command.

## 4. Steps

(editor-01 REMOVED — `TerminalConfigurationsModule` + builder + `term-stats`
are owned by planner-A step `config-01` per orchestrator ruling; editor steps
consume the module, ids editor-02..06 kept stable.)

### Step editor-02 — Tab completion: provider seam + editor TAB + candidate rows
- id: editor-02
- stage: implementation
- title: LxTerminalCompletionProviderInt, TerminalCompletionProviderModule, TAB handling, transient candidate rows
- goal: §2.1-2.3 implemented — provider contract + DTOs, provider impl (command names via `fetchCommandNames()` — CONTRACT DEPENDENCY, arg/meta-flag candidates via `fetchCommandDocs()`/`fetchMetaFlags()`), `processKey` TAB branch, `completionRowsDrawn` footer geometry, row cap + `… +N more`.
- depends_on: [contract-01, contract-02, config-01, loop-01]
- touches: [interfaces/terminal/LxTerminalCompletionProviderInt.java (new), terminal/invocation/TerminalCompletionResult.java + TerminalCompletionCandidate.java + TerminalCompletionContext.java (new), terminal/tools/TerminalCompletionProviderModule.java (new), terminal/tools/TerminalInputStreamModule.java, terminal/TerminalModule.java (provider wiring in start() only), terminal/tools/ConsoleControllerModule.java (NO change expected — setter on stream only)]
- inputs: [sections/line-editor.md §2.1-2.3, sections/command-contract.md §1.4-1.5, sections/command-line-engine.md §2 (grammar mirror)]
- outputs: [completion seam + provider + editor TAB/completion-row support]
- acceptance:
  - TAB with empty first token lists all registered command names; partial `he`+TAB completes `help`+space; `env-var `+TAB lists `--name`-style arg flags + `-y`/`--help`/`--change-args`; `cmd1 && `+TAB returns to command-name context.
  - Candidate rows compose with live progress block + metrics row without corrupting erase geometry — diff must cover `hasDrawnFooterRowUnsafe`, `appendEraseSequenceUnsafe` row count, `appendRedrawSequenceUnsafe` ordering AND `fetchFooterBlockDrawn()` (§2.3).
  - Provider returns bounded results (caps honored).
  - GATE RULE (ruling C3-B2): mvn compile/test CANNOT pass between contract-01 and the command rewrites — acceptance is INSPECTION-based (code review + targeted reasoning); ALL mvn gates consolidate at test-05.
- size: one class group (1 interface + 3 DTOs + 1 provider + editor diff)
- NOTE: requires `LxTerminalInt.fetchCommandNames()` — owned by planner-A step loop-01 (RESOLVED, see §2.1); if absent at implementation time, escalate (do not invent a parallel registry read — `getRegistryStore()` is documented dangerous-use, `TerminalModule.java:94-101`).

### Step editor-03 — `\` continuation in the editor
- id: editor-03
- stage: implementation
- title: Trailing-backslash continuation: deferred submit, fragment echo, logical-line BUFFER/history
- goal: §2.4 — `commitContinuationFragment`, `continuationActive`/`committedEchoLength` fields, `fetchContinuationPrompt()` on ConsoleControllerModule, submitLine echo/history/pendingLine changes, mutation bookkeeping.
- depends_on: [config-01, editor-02] (SERIALIZED — editor-02/03/04/05 all edit TerminalInputStreamModule.java; ruling C3-B3 requires strict ordering to avoid merge conflicts: editor-02 → editor-03 → editor-04 → editor-05)
- touches: [terminal/tools/TerminalInputStreamModule.java, terminal/tools/ConsoleControllerModule.java (fetchContinuationPrompt only)]
- inputs: [sections/line-editor.md §2.4]
- outputs: [continuation support in editor]
- acceptance:
  - `foo\`+Enter+`bar`+Enter submits ONE logical line `foobar` to pendingLine; `a \`+`b` submits `a b`; scrollback shows per-fragment echoes.
  - `cmd1 &&\`+`cmd2` produces a chain-parseable logical line.
  - History stores the logical line once; fragments never recorded.
  - GATE RULE: inspection-based acceptance only until test-05 (no green-mvn requirement).
- size: one concern (one editor feature)

### Step editor-04 — History rework: env cap + storage rules + interactive suppression
- id: editor-04
- stage: implementation
- title: HISTORY cap via TerminalConfigurationsModule, bare/chained line storage, interactive-answer suppression
- goal: §2.5 — delete `HISTORY_MAX_SIZE`, lazy cap resolution via config-01's TerminalConfigurationsModule, store all non-empty logical lines when `interactiveInputActive` supplier is false OR `historySuppressed` is set, consecutive-dedup kept. **SOLE OWNER of the editor-side wiring** (ruling C3-B3): `setInteractiveInputActiveSupplier`/`setHistorySuppressed` mechanism + `TerminalModule.start()` supplier wiring (`() -> COMMAND_CONTROLLER.hasActiveInputCommand()`); loop-01 does NOT wire these — engine-03's approval controller only CALLS `setHistorySuppressed` at prompt time.
- depends_on: [config-01, editor-03] (serialized after editor-03; editor-03 already serializes after editor-02 — full chain editor-02→03→04→05 per ruling C3-B3)
- touches: [terminal/tools/TerminalInputStreamModule.java, terminal/TerminalModule.java (supplier wiring only)]
- inputs: [sections/line-editor.md §2.5]
- outputs: [reworked history]
- acceptance:
  - Cap honors `TERMINAL_HISTORY_MAX_SIZE` env (module absent → 100).
  - Bare `gc`, `$ gc`, `env-var FOO && env` each stored once as typed; consecutive duplicates suppressed; interactive-command answers AND approval-prompt answers NOT stored (verified via controller-active + suppression-flag simulation in test — test authored in test-02, runs at test-05).
- size: one concern

### Step editor-05 — Escape-sequence robustness (bounded-wait mitigation)
- id: editor-05
- stage: implementation
- title: Replace `available()` gates with bounded poll + pushback in escape/UTF-8 parsing
- goal: §2.7 — `TERMINAL_ESCAPE_SEQUENCE_TIMEOUT_MS` bounded grace inside the monitor; `pushedBackByte` pushback for non-matching bytes; lone-ESC documented no-op.
- depends_on: [editor-03, editor-04] (SERIALIZED — same file TerminalInputStreamModule.java; ruling C3-B3: must run after BOTH prior editor steps to avoid serialization conflicts)
- touches: [terminal/tools/TerminalInputStreamModule.java]
- inputs: [sections/line-editor.md §2.7, research/prior-art-and-external.md §4 risk 1]
- outputs: [hardened escape parsing]
- acceptance:
  - Split `ESC`+`[`+`A` across separate pump deliveries still triggers history-up (test with chunked InputStream).
  - Lone ESC followed by `x` inserts `x` and swallows ESC (no literal `[A` garbage).
  - Monitor hold bounded by timeout; no new threads/locks.
- size: one concern

### Step editor-06 — Simple-mode documentation + loop-seam note
- id: editor-06
- stage: docs
- title: Document simple-mode input gaps and the trailing-`\` loop-accumulation seam
- goal: §2.6 written into `docs/2.0.0/terminal/README.md` + `docs/core/terminal/README.md` input-mode section; simple-mode continuation parity confirmed via loop-01 (Q-editor-1 resolved).
- depends_on: [editor-03, loop-01]
- touches: [docs/2.0.0/terminal/README.md, docs/core/terminal/README.md (mirror)]
- inputs: [sections/line-editor.md §2.6]
- outputs: [docs delta]
- acceptance: `bash tools/docs/check-docs.sh` green; footers updated.
- size: one docs concern

## 5. Open questions / assumptions (editor)

- **Q-editor-1 RESOLVED (orchestrator ruling)**: simple-mode `\` continuation
  is handled at loop level by loop-01 (accumulates trailing-`\` lines);
  editor-level deferral (§2.4) is the raw-mode path. No gap remains.
- **Q-editor-2 RESOLVED**: `LxTerminalInt.fetchCommandNames()` is owned by
  loop-01 (planner-A) — see §2.1.
- **Assumption A-editor-1**: candidate rows ABOVE the input row (footer layout forces this; readline lists below prompt). Critic veto possible — alternative is below-input scrolling which breaks the footer-above-cursor invariant; rejected.
- **Assumption A-editor-2**: TAB completes arg FLAGS (`--name`, aliases) and meta flags, never arg VALUES. Value completion (e.g. env-var names) is a possible follow-up, out of scope.
- **Assumption A-editor-3**: `fetchContinuationPrompt()` defaults to `"> "` (PS2 parity); no new env knob for prompt text (YAGNI;ConsoleControllerModule prompt is already hardcoded `INPUT_PROMPT="> "` at TerminalModule.java:27 / ConsoleControllerModule.java:20).
- **Risk R-editor-1**: footer row count grows to ~18 with maxed completion+progress+metrics — bounded, documented; no hard cap added (progress cap already exists; completion cap added).
- **Risk R-editor-2**: blocking-read rejection — see §2.7 decision revision; bounded poll chosen over true blocking to avoid stalling footer redraws under `CONSOLE_CONTROLLER`.
