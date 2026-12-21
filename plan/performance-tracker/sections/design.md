# Design — live performance metrics row

## Architecture

Three new pieces plus two small extensions of the existing footer machinery.

### 1. `tools/performance/PerformanceMetrics` (new)

Immutable snapshot, mirrors `CoreRuntimeStatus.capture()`. Public `final`
UPPER_SNAKE fields populated in a private constructor; `public static
PerformanceMetrics capture()` reads `java.lang.management` MXBeans:

- `MemoryMXBean`: heap used/committed/max bytes, heap used percent,
  non-heap used/committed bytes.
- `GarbageCollectorMXBean[]`: total collection count and time (ms).
- `ThreadMXBean`: thread count, daemon count, peak count.
- `RuntimeMXBean`: uptime ms, start time ms, VM name.
- `OperatingSystemMXBean`: system load average, available processors; if
  `instanceof com.sun.management.OperatingSystemMXBean`, process CPU load
  and total CPU load (guarded — falls back to `-1.0` when unavailable).
- `CAPTURED_AT` (`ZonedDateTime`).

Plain JDK API, no new dependency.

### 2. `tools/performance/PerformanceLineBuilder` (new)

Mirrors `tools/progress/TerminalProgressLineBuilder.java`: builds a
`TerminalFooterLine` (colored + plain variant, visible width, allocated
width) from a `PerformanceMetrics` snapshot, truncated to terminal width.
Compact one-row shape, e.g.:

```
perf [cpu 12.4%] [heap 342M/2.0G] [nonheap 61M] [gc 7/140ms] [thr 24] [up 01:23:45]
```

Load-dependent coloring (user decision, 2026-12-13): every metric with a
meaningful load ratio is colored by proximity to its limit — the same
ANSI constants as `TerminalProgressLineBuilder`
(`GREEN \u001B[32m`, `YELLOW \u001B[33m`, `RED \u001B[31m`, `RESET`):

- ratio `< 0.50` → green; `>= 0.50` and `< 0.80` → yellow;
  `>= 0.80` → red.
- Colored metrics: heap used/max (`HEAP_USED_PERCENT`), process CPU load,
  system CPU load, system load average (`SYSTEM_LOAD_AVERAGE /
  AVAILABLE_PROCESSORS`).
- Non-ratio fields (`nonheap`, `gc`, `thr`, `up`, `VM name`) stay
  uncolored; `-1.0`/unavailable loads render as `n/a` uncolored
  (reviewer note from `reviews/review-perf-01.md`).
- The plain-text variant contains no ANSI — the same value text uncolored.

### 3. `tools/performance/PerformanceMonitor` (new)

Controller modeled on `TerminalProgressController` / module pattern:

- Implements a new `interfaces/LxPerformanceMonitorInt` so the
  `ModuleManager` field mirrors `LxTerminalProgressControllerInt`
  (`main/ModuleManager.java:404-435`).
- `processing()`/start: validates console availability, spawns a
  single-thread `ScheduledExecutorService` (daemon, name
  `perf-monitor-refresh`, anonymous `Runnable`/`ThreadFactory` — no
  lambdas), refreshes at a fixed interval (default
  `REFRESH_INTERVAL_MS = 1000`), builds the line via
  `PerformanceLineBuilder`, renders through
  `ConsoleController.renderMetricsLine(line, OWNER)`.
- Each tick guards on `consoleController.fetchConsoleStreamsInstalled()`;
  when it returns false (console restored / terminal not interactive) the
  monitor stops itself instead of emitting ANSI into a cooked console.
- `stop()`: releases the metrics slot (`releaseMetricsLease`), shuts down
  the scheduler, logs `ProcessingResult` MESSAGE.
- `isActive()` accessor.
- Stored in `ModuleManager` as a typed module
  `LxPerformanceMonitorInt PERFORMANCE_MONITOR` with
  `getPerformanceMonitor()` / `setPerformanceMonitor()` /
  `initPerformanceMonitor()` mirroring `TERMINAL_PROGRESS_CONTROLLER`
  (`main/ModuleManager.java:404-435`).

### 4. `ConsoleController` metrics layer (extension)

Parallel to the existing single footer-line state:

- New fields `metricsLineColoredText` + `metricsLineActive`, new static
  owner `ACTIVE_METRICS_OWNER` plus `UNSCOPED_METRICS_OWNER` (the
  resolveOwner fallback for the metrics slot), guarded by the existing
  `FOOTER_LEASE_LOCK`. Independent owner so progress sessions never steal
  the metrics row.
- New API: `renderMetricsLine(TerminalFooterLine, Object owner)`,
  `commitMetricsLine(Object owner)`, `releaseMetricsLease(Object owner)`,
  `fetchMetricsLineActive()`, `fetchMetricsLineColoredText()` — same
  contract shape as `renderFooterLine`/`commitFooterLine`/
  `releaseFooterLease` (`terminal/tools/ConsoleController.java:229-396`).
- `renderMetricsLine`/`commitMetricsLine` return a `WARNING`
  `ProcessingResult` when `fetchConsoleStreamsInstalled()` is false —
  the metrics row is never written into a cooked (non-raw) console.
  Precedent: `TerminalProgressRendererResolver.java:30`,
  `ClearCommand.java:16-24`.
- `restoreConsole()` clears the metrics slot and owner alongside
  `footerLineColoredText = null` (`ConsoleController.java:166-171`).

### 5. `TerminalInputStream` two-row footer (extension)

Five precise touch points (all in
`terminal/tools/TerminalInputStream.java`):

1. New boolean `metricsLineDrawn` alongside `footerLineDrawn`.
2. `fetchFooterBlockDrawn()` (`:120-124`): return
   `inputLineDrawn || footerLineDrawn || metricsLineDrawn`.
3. `eraseFooterUnsafe()` (`:518-542`):
   - early return when none of the three flags is set; clear
     `metricsLineDrawn` with the other flags;
   - when the input line is drawn:
     `rowsAboveCursor = inputCursorRow + drawnFooterRowCount`
     (`drawnFooterRowCount` = 0..2, i.e. metrics + progress);
   - when only footer rows are drawn (no input), the cursor rests on the
     LAST footer row, so
     `rowsAboveCursor = drawnFooterRowCount - 1`.
4. `redrawFooterUnsafe()` (`:544-557`): draw metrics line first when
   `fetchMetricsLineActive() && fetchMetricsLineColoredText() != null`
   (set `cursorAtLineStart = false`), then the progress line when
   `fetchFooterLineActive() && fetchFooterLineColoredText() != null` —
   `\n` between every drawn row — then prompt+buffer.
5. `startLineSessionUnsafe()` (`:231-249`) and `drawInputLine()` (`:509`):
   every `footerLineDrawn` branch becomes
   `footerLineDrawn || metricsLineDrawn` so a drawn metrics row forces an
   erase before the input line is repositioned (prevents a duplicated or
   stuck metrics row).

### 6. `PerfStatsCommand` (new)

`terminal/available_commands/status/PerfStatsCommand.java`,
`implements LxNonInteractiveCommandInt`:

- Interactive console installed → toggle `PerformanceMonitor`:
  inactive → start + MESSAGE "Performance monitor was enabled.";
  active → stop + MESSAGE "Performance monitor was disabled."
- No interactive console (simple mode) → one-shot
  `Output.printSection("Performance", rows)` built from
  `PerformanceMetrics.capture()` — same data, no live row.
- The one-shot path is a SEPARATE public method
  `printStatsSection()` on `PerfStatsCommand`; `AllStatusCommand` calls
  `new PerfStatsCommand().printStatsSection()` directly — never
  `processing()`, otherwise `$ all-stats` would toggle the monitor.
- Registered in `CommandSetter.setStatusCommands` as `$ perf-stats` with
  hidden alias `$ prf-stats`; added to `AllStatusCommand` as a one-shot
  section; added to the hardcoded status list in `HelpCommand`
  (`HelpCommand.java:18-49`) as `[$ perf-stats]` —
  "toggles the live performance metrics row."

## Ordering of the footer block (interactive)

```
<application output / stream logs>
perf [..] [..] [..]           <- metrics row (top)
<[####....] 38%>              <- progress row (existing, optional)
> <editable input>            <- input row (bottom)
```

## Lifecycle

- `PerformanceMonitor` is created lazily via
  `ModuleManager.initPerformanceMonitor()` the first time `$ perf-stats`
  runs (or at core startup alongside the terminal — TBD at review; lazy is
  the default).
- `$ perf-stats` toggles; `restoreConsole()` already nulls footer state —
  the metrics slot must be cleared there too (same place as
  `footerLineColoredText = null`, `ConsoleController.java:151-152`).
- `$ interrupt`/`$ stop` do not need special handling: the metrics row is
  independent of progress lease ownership.
