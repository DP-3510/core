# Terminal progress

`io.github.dp3510.core.tools.progress` and `io.github.dp3510.core.terminal.tools` — reusable
terminal progress output for long-running bootstrap steps and terminal commands (since
`1.5.1-beta-01-SNAPSHOT`).

Core bootstrap uses this module to show its startup progress, and upper layers can reuse the same
contracts for their own synchronous compositions or `$`-command work. All ANSI/cursor handling,
footer composition, renderer selection, and final-state emission are owned by core; consumers only
compose the public contracts.

## Visual contract

A progress line looks like:

```text
[####........................................................] 38.46 %
```

The whole line — brackets, `#`/`.` cells, padding, and the `NN.NN %` percent — is padded with
spaces to occupy exactly the detected terminal width, clamped to safe minimums on narrow terminals.
Step-driven sessions display the percent with up to two decimals resolved from the step counters
(for example `38.46 %`); whole percentages keep their plain form. Colors:

- while running, `#` cells and the numeric percent are **yellow**;
- a successful `COMPLETED` final line renders the `#` cells and the numeric percent **green**;
- `INTERRUPTED` and `FAILED` final lines render the `#` cells and the numeric percent **red** —
  failure and interruption share the red visual treatment, while the immutable
  `TerminalProgressStatus` and the final `ProcessingResult` message/log level distinguish them.
  Empty `.` cells and the brackets stay uncolored on every state.

## State model

`TerminalProgressState` is an immutable snapshot: progress id/name, `TerminalProgressMode`
(`PERCENT` or `STEPS`), percent, completed steps, skipped steps, total steps, `TerminalProgressStatus`
(`RUNNING`, `COMPLETED`, `INTERRUPTED`, `FAILED`), an interrupted flag, an update sequence, the session
start timestamp, and an optional progress description. `isFinal()` is true for every non-`RUNNING`
status.

- `PERCENT` mode is driven by `updatePercent(int)`; step counters stay zero.
- `STEPS` mode is driven by `updateSteps(long)`, `advanceStep()`, `advanceSteps(long)`, and
  `advanceSkippedSteps(long)`. Percent is floor-derived from
  `(completedSteps + skippedSteps) * 100 / totalSteps`. Skipped steps count toward scope completion —
  for example intentionally bypassed feature units — without being reported as completed work.
- `markInterrupted()` makes interruption sticky: once set, it dominates later failure or completion
  finalization.
- `complete()`, `completeInterrupted()`, and `completeFailed()` freeze the state and emit exactly
  one final `ProcessingResult<TerminalProgressState>` each. Normal completion forces percent to 100
  and resolves all step units without erasing the recorded skipped count.

Every session update/finalization returns a muted `INFO` `ProcessingResult`; live visual frames
themselves never go through `ProcessingResult`. When terminal session capture is enabled they are
mirrored into the session log described in [File logging](FileLogging.md).

## Controller and module wiring

`ModuleManager` owns the process-wide controller:

```java
ModuleManager.initTerminalProgressController();                 // idempotent, also run by bootstrap
LxTerminalProgressControllerInt controller = ModuleManager.getTerminalProgressController();
ModuleManager.setTerminalProgressController(customController);  // replaceable for tests/hosts
```

`TerminalProgressController` allows **one active live session** per controller; a conflicting start
is rejected. It resolves the renderer once at session creation through
`TerminalProgressRendererResolver`, so renderers are interchangeable modules selected by
environment, not hardcoded branches.

## Starting a session

```java
ProcessingResult<LxTerminalProgressInt> startResult =
    controller.startStepProgress("my-bootstrap", 6);   // or ("my-bootstrap", 6, "Loading datasets")

if (!startResult.getSuccess())
    return;

LxTerminalProgressInt progress = startResult.getData();
progress.advanceStep();
progress.advanceSteps(2);
progress.advanceSkippedSteps(1);   // STEPS mode only
progress.updatePercent(50);        // PERCENT mode only, via startProgress(name)
progress.markInterrupted();        // cooperative interruption signal
ProcessingResult<TerminalProgressState> finalResult = progress.complete();
```

`startProgress(name)` creates a `PERCENT` session; `startStepProgress(name, totalSteps)` creates a
`STEPS` session. Both also have overloads taking an optional `progressDescription`
(`startProgress(name, description)`, `startStepProgress(name, totalSteps, description)`); the original
two-argument/one-argument forms delegate with a `null` description, so existing callers are
unaffected. The description is trimmed and may not contain control characters; `null` and blank
values normalize to no description. `completeInterrupted()` and `completeFailed()` are the other
terminal outcomes. `fetchState()` reads the current immutable state without side effects.

Direct session users are responsible for cooperative interruption and exactly-once finalization;
the terminal command controller itself is unchanged and does not finalize sessions for them.

## Renderers and environments

The resolver picks one renderer per session:

| Renderer | Selected when | Live behavior |
|----------|---------------|---------------|
| `InteractiveTerminalProgressRenderer` | enhanced console installed (TTY raw mode) and width is sufficient | progress row composed into the recomposed console footer **above** the editable input row (and below the optional `$ perf-stats` metrics row — see [PerformanceMonitor](PerformanceMonitor.md)) |
| `PreTerminalProgressRenderer` | a console is attached but the terminal has not started yet (core bootstrap) | transient single line glued to the bottom terminal row through `TransientProgressFooterController`, which wraps `System.out` and `System.err` for the session: app writes erase the footer row first and newline-terminated writes redraw it, so bootstrap logs never corrupt the bar and the bar never corrupts logs |
| `SimpleTerminalProgressRenderer` | no TTY, narrow terminal, detached/CI output, or simple terminal mode | no live frames at all; state is tracked silently |

Important behavior details:

- In enhanced terminal mode the "bottom" position is a **continuously recomposed footer block** —
  progress row plus input row, with an optional performance metrics row (`$ perf-stats`, see
  [PerformanceMonitor](PerformanceMonitor.md)) above the progress row, erased and redrawn atomically
  through `ConsoleController`. It is not a permanently fixed scroll-region row.
- Pre-terminal bootstrap frames are coordinated through the `System.out`/`System.err`
  footer wrapper: every application write on either stream erases the footer row before
  writing and redraws it after a newline, so frames stay on the bottom row without
  interleaving into log text — including `ERROR`/`EXCEPTION`/`SECURITY` lines, which
  `ProcessingResult` routes to `System.err`. Frames bypass the normal file log files; when
  terminal session capture is enabled they are also mirrored into `terminal-session.log`
  (see [File logging](FileLogging.md)). `commit()` restores the original `System.out` and
  `System.err` before the enhanced console installs.
- Simple/non-interactive mode has **final output only** — no live frames.
- While a session runs, an optional description renders as a persistent caption row on its own
  footer line directly above the bar — the bar itself never contains the description and always
  keeps its full width. The caption is emitted once per session, truncated to the terminal width,
  and cleared on every final path. A blank description renders no caption.
- While a session runs, the line may carry an ETA suffix ` · ~00:04:30 left` computed from the
  velocity between the last two progress samples, combined with the since-start average — the
  larger of the two estimates wins, so the ETA never underestimates the long-run pace. The suffix
  is shown only while `RUNNING` and not interrupted, only at percent `> 0` and `< 100`, only when
  at least one second of work is estimated to remain, and only when the whole line still fits the
  terminal width — the suffix never shrinks the bar. Durations always render in strict `HH:MM:SS`
  form. Final lines never carry the suffix.
- Terminal width is read once at session creation; terminal resize during a session is unsupported.
- Renderer failure degrades to state-only/no-op rendering and never fails the owning operation.

## Final output

Finalization removes the transient live frame first, then prints the mandatory final bar line
directly to standard output with `System.out.println` — a single full-width colored line
(`[###...] NN.NN %` padded to the terminal width, completion/interruption/failure colors preserved).
The same line is persisted to file output through `LogOutput.print`, which strips the color
attributes, so file logs always contain the plain-text version even when terminal session capture
is disabled. A companion log message then records the final comment —
`Terminal progress [name] [description] completed in 8m 12s.` /
`... interrupted after 8m 12s.` / `... failed after 8m 12s.` — where the description segment appears
only when one was supplied at start and the duration is the elapsed session time (omitted only when
it cannot be measured). The returned `ProcessingResult<TerminalProgressState>` is constructed
**exactly once**, outside all locks; its message stays stats-only —
`Final state: completed [x], skipped [y], total [z].` — and contains no ANSI sequences. The session
start is likewise logged as `Terminal progress [name] was started.` or
`Terminal progress [name] was started: description.` when a description was supplied.

## Recommended usage patterns

### Synchronous compositions — `TerminalProgressRunner`

For synchronous work such as layer bootstrap (the SDK L1 startup uses this shape), use
`TerminalProgressRunner`, which owns session start, task execution, and exactly-once finalization:

```java
TerminalProgressRunner runner =
    new TerminalProgressRunner(ModuleManager.getTerminalProgressController());

ProcessingResult<Boolean> result = runner.processing("my-bootstrap", 6, new LxTerminalProgressTaskInt() {
    @Override
    public ProcessingResult<Boolean> processing(LxTerminalProgressInt progress) {
        // ... advance steps, return the task result ...
        return ProcessingResult.success(LogStatus.INFO, "Task finished.", true);
    }
});
```

Finalization precedence is exact: sticky interruption or an interrupted thread finalizes as
`INTERRUPTED`; an unsuccessful/exceptional task result finalizes as `FAILED`; otherwise `COMPLETED`.
If session creation itself fails the task is not run and an error is returned.

### Terminal commands — `TerminalProgressCommandAdapter`

For `$` commands that must honor `$ interrupt`, compose the task through
`TerminalProgressCommandAdapter` (in `io.github.dp3510.core.terminal.tools`) and register the adapter
as the command. It implements `LxInterruptibleCommandInt`: it runs the task on a worker thread,
detects interruption through the existing interrupt hook and join path, marks progress interrupted,
and finalizes **before** command cleanup — without changing `$ interrupt` controller mechanics.

```java
Terminal terminal = ModuleManager.getTerminal();
terminal.placeCommand("$ my-command", new TerminalProgressCommandAdapter(
    "my-command",
    4,
    ModuleManager.getTerminalProgressController(),
    new LxTerminalProgressTaskInt() {
        @Override
        public ProcessingResult<Boolean> processing(LxTerminalProgressInt progress) {
            // ... cooperative work; check Thread.currentThread().isInterrupted() ...
            return ProcessingResult.success(LogStatus.INFO, "Done.", true);
        }
    }));
```

A percent-based overload omits `totalSteps` and calls `startProgress` internally. Re-running the same
adapter is supported; overlapping executions of one adapter are rejected. Legacy commands do **not**
gain progress automatically — they must use a session directly with correct finalization discipline
or be composed through the adapter.

### Core bootstrap

`CoreStarter` drives bootstrap progress through `CoreBootstrapProgressController`
(`io.github.dp3510.core.main`), which composes one `STEPS` session named `core-bootstrap` with `13`
canonical units. When `CORE_AUTO_START=false`, the six full-bootstrap units are recorded through one
aggregate `advanceSkippedSteps(6)` call and normal completion still reaches 100%. Bootstrap finishes
and deactivates its session before the optional terminal startup, so core bootstrap and later layer
sessions are always sequential, never nested live footers. Bootstrap progress is observability: it
never fails bootstrap, and `$ interrupt` cannot target it because the terminal starts afterward.

## Limitations

- One active live progress session per progress controller; concurrent live starts are rejected.
- Enhanced-mode positioning is a recomposed footer adjacent to input, not a fixed scroll-region row;
  the block can additionally carry the optional `$ perf-stats` metrics row above the progress row.
- Pre-terminal frames are best-effort transient; writes that bypass `System.out`/`System.err`
  entirely (for example direct file-descriptor output) are not coordinated with the footer.
- Simple/non-interactive mode emits no live frames; only the final `ProcessingResult` line is visible.
- Terminal width is sampled once; resize during a session is unsupported.
- Live frames bypass the normal file log files by design; when terminal session capture is enabled
  they are mirrored into `terminal-session.log` (see [File logging](FileLogging.md)). The final bar
  line always reaches standard output directly and the normal file logs in plain-text form.
- Direct session users must finalize exactly once and handle interruption cooperatively; only
  `TerminalProgressCommandAdapter` and `TerminalProgressRunner` encode that discipline for you.
