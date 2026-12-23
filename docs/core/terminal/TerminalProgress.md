# Terminal progress

`io.github.dp3510.core.tools.progress` and `io.github.dp3510.core.terminal.tools` — reusable
terminal progress output for long-running bootstrap steps and terminal commands (since
`2.0.0`), including nested session stacks rendered as stacked bars in a single
footer block.

Core bootstrap uses this module to show its startup progress, and upper layers can reuse the same
contracts for their own synchronous compositions or `$`-command work. All ANSI/cursor handling,
footer composition, renderer selection, and final-state emission are owned by core; consumers only
compose the public contracts.

## Visual contract

Every live and final progress line is ONE strict fixed-width row with single-space-separated
columns:

```text
NAME(24) [BAR(W)] PCT(13)% ETA(9) DESC(D)
```

| Column | Width | Content |
|--------|-------|---------|
| `NAME` | 24 | the progress name, left-aligned and space-padded; truncated to 24 characters with the last character replaced by `~` when longer |
| `BAR` | `W` | `[` + filled `#` cells + empty `.` cells + `]`; the width budget below fixes `W` per terminal width |
| `PCT` | 13 + `%` | the percent with **exactly 9 decimals**, left-padded with spaces to 13 characters and followed by a literal `%` — for example `    0.000000000%`, `   99.123456789%`, `  100.000000000%`. `PERCENT`-mode sessions render their integer percent as `N.000000000%`; `STEPS`-mode sessions resolve the fraction from the step counters at 9-decimal precision |
| `ETA` | 9 | `~HH:MM:SS` when a remaining-time estimate is computable, `~--:--:--` otherwise; hours are capped at 99 (`~99:59:59` maximum) so the column width never grows |
| `DESC` | `D` | the optional progress description, left-aligned and space-padded; truncated to `D` characters with the last character replaced by `~` when longer |

The whole line is padded with spaces to occupy the effective width —
`min(max(terminalWidth - 1, minLineWidth), maxLineWidth)`, which defaults to
`min(max(terminalWidth - 1, 71), 360)` — so columns never shift between frames, between sibling
bars, or between nested bars. The width-budget defaults were tripled in `2.0.0-beta-01`
(fallback terminal width `80 → 240`, max line width `120 → 360`); every value remains
env-overridable through the `TERMINAL_PROGRESS_*` knobs (`TERMINAL_PROGRESS_DEFAULT_WIDTH`,
`TERMINAL_PROGRESS_MIN_LINE_WIDTH`, `TERMINAL_PROGRESS_MAX_LINE_WIDTH`, …) resolved lazily from
`ProgressModule`, and the console width probe's own `stty` fallback stays `80` columns — that
fallback only applies when no TTY width can be read at all.
The description column gets up to `PROGRESS_DESCRIPTION_MAX_LENGTH = 48` characters; whatever width
remains after the fixed 53-column overhead (`NAME` + separators + `PCT%` + `ETA`) and the
`MIN_BAR_WIDTH = 10` bar budget goes to the bar. Overlong names and descriptions are truncated with
a trailing `~` marker. There is no separate caption row: the description lives inside the `DESC`
column of the same strict line.

Colors:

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
mirrored into the session log described in [File logging](../logging/FileLogging.md).

## Controller and module wiring

`ModuleManager` owns the process-wide controller:

```java
ModuleManager.initTerminalProgressController();                 // idempotent, also run by bootstrap
LxProgressControllerInt controller = ModuleManager.getTerminalProgressController();
ModuleManager.setTerminalProgressController(customController);  // replaceable for tests/hosts
```

`TerminalProgressControllerModule` keeps an ordered session registry (start order is ancestor-before-
descendant, i.e. root→leaf) instead of a single active session. A second `start` while sessions
are live no longer fails: it creates a **nested child** session (see [Nested sessions](#nested-sessions)).
The controller resolves the renderer once per session through `TerminalProgressRendererResolverModule`,
so renderers remain interchangeable modules selected by environment, not hardcoded branches; all
sessions of one controller share a single composite display owner that renders them as one stacked
footer block.

`TerminalProgressControllerModule` also implements `LxTeardownInt`
(`CORE_INFRA`, `teardownOrder` `+10`) so the shutdown teardown walk sweeps it:
`stop()` drives every still-open session through the same
`completeInterrupted()` abort path used for interrupted runs — final-frame
render, blink-clock unsubscribe, and the `isFinal` latch all reuse proven code —
then clears the session registry. Per-session failures are isolated and counted
(`WARNING` result naming interrupted/failed counts); the `STOPPED` flag under the
controller lock makes a second call a success no-op, and `stop()` never blocks
indefinitely. Ordering `+10` places the sweep after the execution engine
(manager `-1`, pool `0`) so drain-straggler workers can still emit progress,
and before the terminal surface (`+20`) which renders the final frames.

## Starting a session

```java
ProcessingResult<LxProgressSessionInt> startResult =
    controller.startStepProgress("my-bootstrap", 6);   // or ("my-bootstrap", 6, "Loading datasets")

if (!startResult.getSuccess())
    return;

LxProgressSessionInt progress = startResult.getData();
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

Parent-aware overloads accept an explicit parent session (`null` means "attach to the innermost
live session", the same implicit rule as above):

```java
controller.startProgress("outer-step", "Parsing datasets", parentProgress);
controller.startStepProgress("inner-day", 24, "Day 3", parentProgress);
```

An explicit parent must be a live session owned by the same controller; anything else — a foreign
session, a finalized session, or a handle this controller did not create — is rejected with a
`WARNING` error result.

## Nested sessions

Sessions form a stack, rendered as **stacked bars in one footer block** — each live session keeps
its own bar row, in root→leaf order, inside the same recomposed footer (or the same transient
pre-terminal frame) that a single session used before. A parent stays live and keeps re-rendering
while its children run; there is no suspend/resume and no depth cap in the model.

- **Implicit parent**: a start without an explicit parent attaches to the *innermost* (deepest)
  non-final session, not merely the most recently started one. Sibling starts from different
  threads therefore nest in start order under whatever is deepest at that moment — display order
  is start order, not true concurrency semantics.
- **Explicit parent**: the `parentProgress` overloads above attach under a chosen ancestor, which
  may be shallower than the current innermost session.
- **Row cap**: the display shows at most `TerminalProgressDisplayControllerModule.MAX_VISIBLE_PROGRESS_ROWS`
  (= 8) progress rows. When the stack is deeper, the root-most (earliest) ancestors collapse into a
  leading `… +N more` summary row shown above the remaining leaf-most rows — the innermost bars
  always stay visible; the model still tracks every session — `fetchActiveStates()` returns the
  full stack regardless of the cap. The collapsed summary row is itself a valid strict progress
  line: the `… +N more` text occupies the `NAME` column, the bar is empty, the percent reads
  `0.000000000%`, the ETA reads `~--:--:--`, and the description is empty — so it aligns with
  every other row.
- **Stack query**: `fetchActiveState()` returns the innermost session's state (the one whose bar
  is on top); the new `fetchActiveStates()` returns the full stack as `List<TerminalProgressState>`
  in root→leaf order, empty when nothing is live. `hasActiveProgress()` is true while *any*
  registered session is non-final.
- **Caption policy**: there is no caption row anymore — every session's description renders inside
  the `DESC` column of its own strict line, so ancestor and descendant bars each carry their own
  description. Blank descriptions render an empty `DESC` column.
- **No interruption cascade**: `markInterrupted()`/`completeInterrupted()` affect only the session
  they are called on; `$ interrupt` through `TerminalProgressCommandAdapter` marks its own session
  and does not propagate to ancestors or descendants. A child may also **outlive** its parent —
  completing or interrupting a parent leaves live children registered and rendering until they
  finalize; the registry drops final sessions lazily.
- **Finalization**: each session still commits its own live frame out of the block and prints its
  colored final line to `System.out.println`; application log writes erase and redraw the
  remaining rows exactly as before, so logging keeps working unchanged while bars are nested.
  When the last session finalizes, the composite commits the real footer and releases the
  console/pre-terminal lease — the same lifecycle a single session had.

### Backward compatibility

All existing `startProgress`/`startStepProgress` signatures and every `LxProgressSessionInt`
method keep identical per-session semantics. Two intentional behavioral deltas:

1. A second start while a session is active used to be rejected with a `WARNING` "already active"
   error; it now nests as a child of the innermost session. Callers that relied on the rejection
   (for example `hasActiveProgress()` guards used to *skip* bar creation) will now get real nested
   bars and should drop those guards.
2. `fetchActiveState()` now reports the innermost session rather than the only session; use
   `fetchActiveStates()` when the whole stack is needed.

Degraded modes are unchanged: with no TTY, a narrow terminal, or simple terminal mode the resolver
still yields simple-renderer-backed facades — sessions track state correctly but emit no visible
frames; pre-terminal (`consoleAttached=false` / `System.console()==null`) bootstrap-style sessions
behave exactly as before, with multi-row frames handled by the same footer wrapper.

## Renderers and environments

Each session resolves a per-session renderer facade through the resolver, but all facades of one
controller share a single composite display owner (`TerminalProgressDisplayControllerModule`) that holds
the one real backend renderer and assembles the stacked `TerminalFooterBlock`:

| Renderer | Selected when | Live behavior |
|----------|---------------|---------------|
| `InteractiveTerminalProgressRendererModule` | enhanced console installed (TTY raw mode) and width is sufficient | progress rows composed into the recomposed console footer **above** the editable input row (and below the optional `$ prf-stats` metrics row — see [PerformanceMonitorModule](../performance/PerformanceMonitorModule.md)); nested sessions stack one row each, root→leaf |
| `PreTerminalProgressRendererModule` | a console is attached but the terminal has not started yet (core bootstrap) | transient footer lines glued to the bottom terminal row through `TransientProgressFooterControllerModule`, which wraps `System.out` and `System.err` for the session: app writes erase the footer first and newline-terminated writes redraw it, so bootstrap logs never corrupt the bars and the bars never corrupt logs; nested sessions draw as a multi-row frame |
| `SimpleTerminalProgressRendererModule` | no TTY, narrow terminal, detached/CI output, or simple terminal mode | no live frames at all; state is tracked silently |

Important behavior details:

- In enhanced terminal mode the "bottom" position is a **continuously recomposed footer region**
  anchored at the bottom of the screen — top to bottom: the optional performance metrics row
  (`$ prf-stats`, see [PerformanceMonitorModule](../performance/PerformanceMonitorModule.md)), the
  progress rows (nested sessions stack one row each, root→leaf), the transient TAB-completion rows,
  and the `> ` input row — erased and redrawn atomically through `ConsoleControllerModule`. The row
  order **metrics → progress → completion → input** is a codified invariant of the line editor's
  single composition point, verified by byte-level ordering tests
  (`ConsoleFooterHierarchyTest`); scrollback always stays above the region. It is not a permanently
  fixed scroll-region row.
- Pre-terminal bootstrap frames are coordinated through the `System.out`/`System.err`
  footer wrapper: every application write on either stream erases the footer row before
  writing and redraws it after a newline, so frames stay on the bottom row without
  interleaving into log text — including `ERROR`/`EXCEPTION`/`SECURITY` lines, which
  `ProcessingResult` routes to `System.err`. Frames bypass the normal file log files; when
  terminal session capture is enabled they are also mirrored into `terminal-session.log`
  (see [File logging](../logging/FileLogging.md)). `commit()` restores the original `System.out` and
  `System.err` before the enhanced console installs.
- Simple/non-interactive mode has **final output only** — no live frames.
- The optional description renders inside the `DESC` column of the same strict line — there is no
  separate caption row, and the bar never contains the description text. The description is
  truncated to the column width with a `~` marker when it does not fit. A blank description renders
  an empty `DESC` column. With nested sessions every live session's own `DESC` column shows its own
  description (see [Nested sessions](#nested-sessions)).
- The `ETA` column is always reserved at 9 characters. While a session `RUNNING` and not
  interrupted, it shows `~HH:MM:SS` computed from the velocity between the last two progress
  samples combined with the since-start average — the larger of the two estimates wins, so the ETA
  never underestimates the long-run pace. It reads `~--:--:--` at percent `<= 0` or `>= 100`, when
  under a second of work is estimated to remain, and on every non-`RUNNING` or interrupted line —
  including all final lines, which always emit `~--:--:--`.
- Terminal width is read at console install and can be re-probed on demand via
  `ConsoleControllerModule.refreshTerminalWidth()` / `TerminalInputStreamModule.refreshTerminalWidth()`
  (no SIGWINCH hook — hosts call it after detecting a resize); there is no automatic resize handling.
- Renderer failure degrades to state-only/no-op rendering and never fails the owning operation.

## Final output

Finalization removes the transient live frame first, then prints the mandatory final bar line
directly to standard output with `System.out.println` — a single full-width colored line in the
same strict grammar as the live rows (`NAME(24) [BAR] PCT(13)% ETA(9) DESC(D)` padded to the
effective width, percent fixed at 9 decimals, ETA always `~--:--:--`, completion/interruption/
failure colors preserved).
The same line is persisted to file output through `LogOutputModule.print`, which strips the color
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

## When to use progress vs `MESSAGE`

Anything that *advances* — steps, items, files, retries inside a bounded loop — belongs in a
progress session, not in per-iteration `LogStatus.MESSAGE` lines. `MESSAGE` stays reserved for
one-time milestones (banners, lifecycle transitions, command results). The full decision table,
the five rules, and GOOD/BAD examples are owned by
[guides/progress-and-messages.md](../../guides/progress-and-messages.md).

## Recommended usage patterns

### Synchronous compositions — `TerminalProgressRunnerModule`

For synchronous work such as layer bootstrap (the SDK L1 startup uses this shape), use
`TerminalProgressRunnerModule`, which owns session start, task execution, and exactly-once finalization:

```java
TerminalProgressRunnerModule runner =
    new TerminalProgressRunnerModule(ModuleManager.getTerminalProgressController());

ProcessingResult<Boolean> result = runner.processing("my-bootstrap", 6, new LxProgressTaskInt() {
    @Override
    public ProcessingResult<Boolean> processing(LxProgressSessionInt progress) {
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
as the command. It implements `LxCommandInt`: it runs the task on a daemon worker thread,
detects interruption through the `interrupt()` hook and join path, marks progress interrupted,
and finalizes **before** command cleanup — without changing `$ interrupt` controller mechanics.
`processing(TerminalCommandInvocation)` returns the truthful `ProcessingResult<Boolean>` outcome
(clean completion `data=true`; interruption, task failure and invalid input report `data=false`),
and `fetchInteractiveInput()` explicitly returns `true` so the adapter occupies the
interactive-input slot (the interface default is `false` since the 2.0.0 BC break).

```java
TerminalModule terminal = ModuleManager.getTerminal();
terminal.placeCommand("$ my-command", new TerminalProgressCommandAdapter(
    "my-command",
    4,
    ModuleManager.getTerminalProgressController(),
    new LxProgressTaskInt() {
        @Override
        public ProcessingResult<Boolean> processing(LxProgressSessionInt progress) {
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

`CoreStarterModule` drives bootstrap progress through `CoreBootstrapProgressModule`
(`io.github.dp3510.core.core`), which composes one `STEPS` session named `core-bootstrap` with `14`
canonical units. When `MAIN_MODULE_CORE_AUTO_START=false`, the seven full-bootstrap units are recorded through one
aggregate `advanceSkippedSteps(7)` call and normal completion still reaches 100%. The bootstrap
session finalizes before the optional terminal startup, so it does not nest under later layer
sessions; if another session happens to be live when bootstrap starts, the bootstrap bar nests
under it like any other child. Bootstrap progress is observability: it
never fails bootstrap, and `$ interrupt` cannot target it because the terminal starts afterward.

## Limitations

- Sessions nest without a model-level depth cap; only the display caps visible rows at 8 with a
  `… +N more` summary row, so very deep stacks hide ancestor bars (the sessions still run and
  `fetchActiveStates()` still reports them).
- Enhanced-mode positioning is a recomposed footer adjacent to input, not a fixed scroll-region row;
  the block can additionally carry the optional `$ prf-stats` metrics row above the progress row.
- Pre-terminal frames are best-effort transient; writes that bypass `System.out`/`System.err`
  entirely (for example direct file-descriptor output) are not coordinated with the footer.
- Simple/non-interactive mode emits no live frames; only the final `ProcessingResult` line is visible.
- Terminal width is sampled at install; resizes are picked up only through the on-demand
  `refreshTerminalWidth()` re-probe — there is no automatic SIGWINCH handling.
- Live frames bypass the normal file log files by design; when terminal session capture is enabled
  they are mirrored into `terminal-session.log` (see [File logging](../logging/FileLogging.md)). The final bar
  line always reaches standard output directly and the normal file logs in plain-text form.
- Direct session users must finalize exactly once and handle interruption cooperatively; only
  `TerminalProgressCommandAdapter` and `TerminalProgressRunnerModule` encode that discipline for you.

**Last verified:** 2.0.0 — 2026-12-23
