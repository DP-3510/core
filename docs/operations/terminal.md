# Terminal usage

## Command line syntax

The terminal prompt is `> `. Pressing Enter submits one logical command line; the line
editor (enhanced console mode) provides cursor movement, history recall and `Tab`
completion — see [Line editing](#line-editing) below.

A leading `$` is an optional cosmetic sigil, not a requirement: `help`, `$ help` and
`$help` all invoke the same command. Command names are bare lowercase kebab-case
(`[a-z0-9][a-z0-9-]*`); `placeCommand`/`replaceCommand` normalize a single leading `$`
before validating, so registrations such as `"$ var-get"` and lookups such as
`"var"` resolve identically. Command and argument matching is case-insensitive.

Input is tokenized on whitespace runs — there is **no quoting or escaping**. Arguments
bind to the command's declared argument specs in these forms:

```text
$ var-get --name MY_VAR        # long flag + separate value
$ var-get --name=MY_VAR        # long flag + inline value
$ var-get MY_VAR               # bare token fills a positional spec in declaration order
$ var-set MY_VAR new-value    # multiple positionals bind in declaration order
```

Commands may also declare short aliases per argument (`-n value`, `-n=value`); none of
the core built-ins declare aliases today, but the form is part of the grammar.
Unknown flags, missing values, positional overflow and missing required arguments are
rejected with a parse error before dispatch.

### Meta flags

Four meta flags are recognized on every command line, in any position of a segment
(before the name, between arguments, or at the end):

| Flag | Effect |
| --- | --- |
| `-y` | Pre-approves the segment — the approval prompt is skipped entirely. |
| `--help` | Prints the command's full documentation inline and skips dispatch (and approval) for that segment. Only `--help` exists — there is no `-h`. |
| `--opt` | Prints a short argument summary — the `=== <name> ===` header plus a two-column `Argument`/`Description` table (declared aliases folded into the argument cell as `name (aliases: -n) [required] [positional]`) with no long description, examples or notes — and skips dispatch (and approval) for that segment. Only `--opt` exists — there is no `-o`. |
| `--change-args` | Patches supplied arguments before dispatch; consumes the following tokens as `--arg value` / `--arg=value` / `-a value` pairs (validated against the command's declared args) and never self-approves. |

Two limitations to know:

- A meta-flag token cannot be used as a **space-separated** argument value —
  `var-set --value -y` extracts `-y` as the approval flag instead of a value. Use the
  inline form (`--value=-y`) when a value literally equals a meta-flag token.
- The `--` end-of-flags separator is **not** supported. A positional value that begins
  with `-` cannot be passed on the command line; run the command bare and let its
  interactive prompt ask for the value instead.

A SHOW_HELP meta flag (`--help`, `--opt`) suppresses argument-validation errors for
that segment: `help --bogus`-style input still prints the documentation rather than a
parse error.

## Command chains

Multiple commands can be chained on one line with the whitespace-separated atomic
tokens `&&` and `&&*`:

```text
$ clear && gc
$ rb-modules &&* term-stats
```

- `&&` runs the next segment **only if the previous command reported success**
  (its `ProcessingResult` data was `true`); a failed, declined or interrupted
  predecessor skips every following `&&` segment.
- `&&*` always runs the next segment regardless of the predecessor's outcome.
- Both operators are sequential — segments run one at a time on a dedicated chain
  thread; nothing runs in parallel.
- The operators must be standalone tokens: `cmd1&&cmd2` is a single token and fails
  validation. Write `cmd1 && cmd2`.
- Each segment is parsed, approved and dispatched independently — a bad segment does
  not prevent `&&*` successors from running.
- Chains are capped at `TERMINAL_MAX_CHAIN_SEGMENTS` segments (default 16) and
  `TERMINAL_MAX_SEGMENT_TOKENS` tokens per segment (default 64).
- **Programmatic/degraded execution:** `TerminalChainExecutorModule.execute(chain)`
  called without collected approvals (the null-approvals path) never prompts — a
  segment dispatches only when it was already marked approved or carries an empty
  argument map; every other segment is marked NOT-RUN and `&&` gating treats it as
  not-successful. Interactive `$`-line chains always collect approvals up front, so
  this only affects consumers driving the executor API directly.

## Line continuation

End a line with a trailing `\` and press Enter to continue on the next line; the
backslash and newline are removed and editing continues under the same `> ` prompt.

```text
$ var-set --name MY_VAR \
> --value s3cr3t
```

- In enhanced mode the `\` must be the **last character** of the buffer — a `\`
  followed by a space is a literal backslash, and a mid-line `\` is an ordinary
  character.
- Joining removes the backslash-newline **without adding a space**
  (`loa\`⏎`d-data` becomes `load-data`). Keep `\` at a whitespace boundary
  (`... --name MY_VAR \`) for predictable results — and note that simple mode joins
  fragments with a space instead, so a mid-token continuation can produce different
  tokenization there.
- When the accumulated line ends in a bare `&&` or `&&*` operator, one space is
  inserted automatically so the next fragment cannot glue onto the operator.
- In simple mode (no line editor) the input loop performs the same join: any
  submitted line ending in `\` (trailing whitespace tolerated) accumulates until a
  line without it arrives.

## Approval flow

Commands that declare arguments require approval **only when arguments are actually
supplied** on the command line:

- `var` (bare) needs no approval — the command prompts interactively for the
  variable name, and interactive prompting is itself user consent.
- `var MY_VAR` supplies an argument, so the approval prompt appears unless `-y`
  was given.
- `-y` anywhere in the segment (`$ -y var MY_VAR`, `var MY_VAR -y`) skips the
  prompt for that segment.
- A segment that resolves to a SHOW_HELP meta flag (`--help`, `--opt`) or a rejected
  meta-flag outcome is never prompted.
- `--change-args` on the command line with **zero** patch pairs is inert: it
  continues unchanged and no approval is triggered by the flag itself. At the
  approval prompt a bare `--change-args` answer is **rejected** — at least one
  `--arg value` / `--arg=value` / `-a value` pair is required.

When approval is required the prompt renders the command name, an arguments table
(values of args declared `sensitive` are masked as `***`) and
`Approve [y/N/--change-args ...]?`. Answers:

| Answer | Effect |
| --- | --- |
| `y` / `yes` | Approve and dispatch. |
| `n` / `no` / `q` / empty | Decline — the segment does not run; `&&*` successors still do. |
| `--change-args --arg value ...` | Patch the supplied arguments (same pair syntax as the command line, re-validated against the declared args), then re-render and re-prompt. A successful edit never approves by itself. |
| anything else | Counts as an invalid attempt; after `TERMINAL_APPROVAL_MAX_ATTEMPTS` (default 3) invalid answers the invocation is declined. Closed input (EOF) declines immediately. |

`-y` is **not** a valid answer at the prompt — it belongs on the command line.
Approval answers are never stored in line history, and sensitive values inside
`--change-args` answers are masked before they reach the session log.

## Interactive commands and the input slot

Some commands read interactive input (pickers, prompts). Only **one** interactive
command may hold the input slot at a time:

- While an interactive command is active, every line **not** starting with `$` is
  delivered to it verbatim as an answer — it is never parsed as a command, so prompt
  answers can contain anything, including text that looks like a command.
- A `$`-prefixed line bypasses the guard and still dispatches as a command — this is
  the escape hatch (e.g. `$ interrupt` while a command waits for input). While the
  slot is held, bare command names are unreachable: they are consumed as answers.
- Interactive answers and approval answers are excluded from line history.
- The `fetchInteractiveInput()` interface default is `false` (since the 2.0.0
  BC break): commands that read stdin **must** override it to `true` to occupy the
  single interactive slot; commands that never read stdin inherit the safe default.

## Line editing

Enhanced console mode (a real TTY) provides a character editor:

- `←`/`→` move the cursor, `Home`/`End` jump to line bounds, `Delete` removes the
  character under the cursor, `Backspace` deletes before it.
- `Ctrl+A` / `Ctrl+E` move to start/end, `Ctrl+U` clears before the cursor,
  `Ctrl+C` clears the whole line.
- `↑`/`↓` recall history (see below).
- `Tab` completes the current token (see below).
- Modified arrow keys are recognized through the xterm `ESC[1;<mod><A-D>`
  parameterization (any modifier value): modified `←`/`→` move word-wise
  (readline `M-b`/`M-f` semantics), modified `↑` jumps to the oldest history
  entry, modified `↓` exits history browsing to the current line, and
  modified `Home`/`End` keep their plain bounds. Modified `Delete`
  (`ESC[3;<mod>~`) erases word-wise forward. Other modified-key
  combinations (e.g. modified `Tab`, F-keys) are consumed and ignored —
  they never reach the line buffer as literal characters.

### History

Every non-empty logical line is stored **as typed** — bare commands, `$`-prefixed
aliases and `&&`/`&&*` chains alike — except consecutive duplicates and lines
submitted while an interactive command or an approval prompt is active. `↑`/`↓`
recall entries newest-first; the buffer cap is `TERMINAL_HISTORY_MAX_SIZE`
(default 100). History is in-memory for the session; the session capture file
already persists submitted input verbatim.

### Tab completion

`Tab` completes the token under the cursor:

- At command position (start of line, or right after `&&`/`&&*`) it completes
  registered command names, showing each command's short description.
- After a resolvable command name it completes that command's declared argument
  flags (`--name` plus any declared aliases) and the registered meta-flag tokens.
- Argument **values** are never completed.
- Matching ignores a leading `$` sigil and letter case. When candidates share a
  common prefix longer than the typed token the token is extended; a unique exact
  match appends a trailing space; otherwise up to `TERMINAL_COMPLETION_MAX_ROWS`
  candidate rows (default 8) are listed above the input row with a `… +N more`
  overflow line, bounded internally by `TERMINAL_COMPLETION_MAX_CANDIDATES`
  (default 64).

## Simple mode

When no interactive console is available (piped stdin, `System.console() == null`)
the terminal falls back to a plain `Scanner` reader: commands, chains, `\`
continuation and the approval flow all work identically, but the line editor is
absent — no `Tab` completion, no history recall, no cursor editing and no
per-fragment continuation echo. Approval prompts still render and read plain input.

## Configuration

All terminal knobs are `TERMINAL_*` variables resolved at
startup (all-or-nothing; invalid values fail configuration):

| Var var | Default | Controls |
| --- | --- | --- |
| `TERMINAL_HISTORY_MAX_SIZE` | 100 | Line-history cap. |
| `TERMINAL_COMPLETION_MAX_ROWS` | 8 | Candidate rows shown per `Tab` list. |
| `TERMINAL_COMPLETION_MAX_CANDIDATES` | 64 | Internal bound on completion candidates. |
| `TERMINAL_ESCAPE_SEQUENCE_TIMEOUT_MS` | 100 | Grace window for split escape sequences (arrows, `Tab`-adjacent keys). |
| `TERMINAL_MAX_CHAIN_SEGMENTS` | 16 | Maximum `&&`/`&&*` segments per line. |
| `TERMINAL_MAX_SEGMENT_TOKENS` | 64 | Maximum tokens per chain segment. |
| `TERMINAL_APPROVAL_MAX_ATTEMPTS` | 3 | Invalid approval answers before decline. |
| `TERMINAL_CHAIN_SEGMENT_TIMEOUT_MS` | 300000 | Per-segment completion wait inside a chain. |
| `TERMINAL_COMMAND_TRACKER_MAX_ENTRIES` | 64 | Bound on the invocation tracking map. |
| `TERMINAL_MAX_CONCURRENT_COMMANDS` | 32 | Process-wide cap on in-flight command + `&&`-chain threads (fail-fast permit gate). |
| `TERMINAL_WIDTH_WATCH_ENABLED` | false | Opt-in `TerminalWidthWatcherModule` resize daemon (`stty size` probe → `refreshTerminalWidth()`). |
| `TERMINAL_WIDTH_WATCH_POLL_INTERVAL_MS` | 2000 | Watcher probe cadence (ms; `>= 100`). |
| `TERMINAL_OUTPUT_STYLING_ENABLED` | true | Master toggle for layer-colored `===` section/table titles. |
| `TERMINAL_OUTPUT_LAYER_STYLES` | `core=cyan` | Per-layer `layer=style` CSV for title styling. |
| `TERMINAL_OUTPUT_UNCLAIMED_STYLE` | `gray` | Fallback style for layers no rule claims. |

The existing `TERMINAL_PROGRESS_*` knobs (progress bar geometry, blink period) are
unchanged and reported alongside these.

```text
$ term-stats
```

prints every effective `TERMINAL_*` value — the fifteen module knobs above plus all
`TERMINAL_PROGRESS_*` values — with module registration state and `ARE_SET` flags,
so var-resolved values can be told apart from built-in defaults. The concurrency
cap is the one knob the gate (`TerminalConcurrencyGateModule`) also re-reads live
per dispatch, so an `$ var-set` reaches it without a module rebuild.

## Interruption

```text
$ interrupt
```

Interrupts the active input-consuming/exclusive command thread and returns the
terminal to command input. Java interruption is cooperative: command loops must
check interruption or handle `InterruptedException`. `$ interrupt` also works while
an interactive command holds the input slot, because the `$` prefix bypasses the
interactive-input guard.

## Asynchronous execution

Terminal commands run through `TerminalCommandControllerModule` on separate command
threads; chained segments run sequentially on a dedicated chain thread. The input
loop remains available while command output is being produced — new input is read
and queued normally while a command executes.

## Command types

- `LxCommandInt` — the terminal command contract:
  `processing(TerminalCommandInvocation) → ProcessingResult<Boolean>`; the boolean
  data is the truthful success signal that gates `&&` successors.
  `fetchInteractiveInput()` (default `false`; interactive commands opt in with `true`) declares whether the command may read
  the single interactive input slot; `fetchCommandDocs()` declares the name, group,
  description, argument specs and examples used by `$ help`, `--help` and `Tab`
  completion.
- `LxTerminalMetaFlagInt` — meta-flag contract (`-y`, `--help`, `--opt`,
  `--change-args` are the built-ins; upper layers can register their own via
  `placeMetaFlag`).
- `LxCommandControllerInt` — replaceable command scheduling/controlling boundary.

The former `LxNonInteractiveCommandInt` and `LxInterruptibleCommandInt` marker
interfaces were removed: non-interactive behavior is now
`fetchInteractiveInput() == false`, and interruption is the standard cooperative
`Thread.interrupt()` path.

## Programmatic invocation

```java
terminal.invokeCommand(
    new TerminalCommandInvocation(
        "my-invocation", "rtm-stats",
        java.util.Map.of(), true, "rtm-stats"));
terminal.interruptActiveCommand();
```

`invokeCommand(TerminalCommandInvocation)` is a **trusted programmatic bypass**: it
dispatches the invocation exactly as given — it never parses a command line and
never runs the approval flow. Approval gates only typed input routed through the
terminal input loop. `TerminalCommandInvocation.EMPTY` serves no-arg callers such as
the legacy `execute()` bridge.

`invokeCommand` is asynchronous and is the intended foundation for future
REST/control-plane command invocation.

## Help

```text
$ help            # registry-driven listing grouped into type sections
$ help var    # full documentation of one command
$ var-get --help  # same rendering via the --help meta flag
```

The listing enumerates every registered command — including commands registered by
upper layers — split into logical type sections: every `*-stats` command is
consolidated into ONE Statistics table whose `Layer` column names the layer the
command comes from (`core`, `gpu-sdk`, `ui-sdk` or the owning app), and all other
commands group under their declared docs group. Section order is Main →
Statistics → Status → Modules & secrets management → Application, then any
upper-layer sections alphabetically; rows stay alphabetical inside a section.

## Progress output

Core provides a reusable terminal progress module (`io.github.dp3510.core.tools.progress`) that renders a
strict fixed-width `NAME [bar] PCT% ETA DESC` line for long-running work. Two ready-made compositions cover the common
cases:

- `TerminalProgressRunnerModule` (`tools.progress`) for synchronous compositions: it starts a step-based session
  through `ModuleManager.getTerminalProgressController()`, runs an `LxProgressTaskInt`, and
  finalizes exactly once — interrupted work finalizes red as `INTERRUPTED`, failed work as `FAILED`,
  successful work as `COMPLETED`.
- `TerminalProgressCommandAdapter` (`terminal.tools`) for `$` commands: register the adapter itself as the
  command and `$ interrupt` produces the correct red interrupted final state without changing the
  interruption mechanics.

In enhanced terminal mode the recomposed console footer holds the `> ` input row, the live progress
row above it, and an optional performance metrics row above the progress row; pre-terminal bootstrap
frames are best-effort transient output; simple/non-TTY mode shows no live
frames — on completion the final bar is printed directly to standard output as a single colored line
while the `ProcessingResult` message carries only the stats. File logs always strip ANSI colors, and when
file logging is enabled the session mirror records console output and submitted input — see
[core/logging/FileLogging.md](../core/logging/FileLogging.md) and
[core/terminal/TerminalProgress.md](../core/terminal/TerminalProgress.md) for the authoritative capture
contract and the full progress contract, renderer selection, state model, and limitations. Legacy
commands gain no progress automatically.

The metrics row is toggled by `$ prf-stats`: in enhanced mode the command
starts or stops a `PerformanceMonitorModule` that refreshes the row once per second, and in simple/non-TTY
mode it prints a one-shot `Output.printSection` performance snapshot instead — see
[core/performance/PerformanceMonitorModule.md](../core/performance/PerformanceMonitorModule.md).

## Output isolation

`Output.printSection` and `Output.print` use the synchronized console boundary shared with operational logs. One formatted output block cannot be interrupted in the middle by a log line.

The raw-mode console stream that protects typed input is platform-dependent; simple mode does not
provide the same input redraw isolation. See [platform support](platform-support.md).

**Last verified:** 2.1.0-SNAPSHOT — 2027-01-01
