# Performance monitor

`io.github.dp3510.core.tools.performance` — live btop-style JVM metrics rendered as a
single-row terminal footer (since `2.0.0-beta-01-SNAPSHOT`).

The package has three parts: `PerformanceMetrics` captures an immutable
`java.lang.management` MXBean snapshot, `PerformanceLineBuilderModule` renders it as a
width-aware `TerminalFooterLine`, and `PerformanceMonitorModule` refreshes the row once per
second through the `ConsoleControllerModule` metrics-line slot.

## Metrics snapshot

`PerformanceMetrics.capture()` returns an immutable snapshot with public final fields:

| Group | Fields |
|-------|--------|
| Heap | `HEAP_USED_BYTES`, `HEAP_COMMITTED_BYTES`, `HEAP_MAX_BYTES`, `HEAP_USED_PERCENT` |
| Non-heap | `NON_HEAP_USED_BYTES`, `NON_HEAP_COMMITTED_BYTES`, `DIRECT_BUFFER_USED_BYTES`, `ALLOCATION_RATE_BYTES_PER_SEC` |
| Garbage collection | `GC_COLLECTION_COUNT`, `GC_COLLECTION_TIME_MS` (summed over all collectors) |
| Threads | `THREAD_COUNT`, `DAEMON_THREAD_COUNT`, `PEAK_THREAD_COUNT` |
| Runtime | `UPTIME_MS`, `START_TIME_MS`, `VM_NAME` |
| System | `SYSTEM_LOAD_AVERAGE`, `AVAILABLE_PROCESSORS`, `PROCESS_CPU_LOAD`, `SYSTEM_CPU_LOAD`, `PROCESS_RSS_BYTES` |

`CAPTURED_AT` records the capture timestamp. `PROCESS_CPU_LOAD` and `SYSTEM_CPU_LOAD` are
read through `com.sun.management.OperatingSystemMXBean`; when the JVM does not expose them
they stay `-1.0` and render as `n/a`. `PROCESS_RSS_BYTES` is the committed virtual memory
size from the same `com.sun.management` bean (the closest portable proxy to process RSS);
it stays `-1` and renders as `n/a` on JVMs that do not provide it.

## The metrics line

`PerformanceLineBuilderModule.build(metrics, terminalWidth)` returns
`ProcessingResult<TerminalFooterLine>` — compact space-bracketed segments padded to the detected
terminal width:

```text
perf [cpu 3.2%] [sys 11.4%] [load 0.75] [heap 112M/2.0G] [nonheap 88M] [alloc 4.2M/s] [direct 12M] [rss 1.8G] [gc 12/340ms] [thr 24] [up 00:12:03] [OpenJDK 64-Bit Server VM]
```

The `cpu`, `sys`, `load` (system load average divided by available processors), and `heap`
segments are load-colored: green below `0.50`, yellow below `0.80`, red at `0.80` and above
(`PerformanceLineBuilderModule.LOAD_GREEN_LIMIT` / `LOAD_RED_LIMIT`). Unavailable loads render
`n/a` uncolored. Truncation runs per segment against a visible-cell budget, so a cut
colored segment never leaves a dangling ANSI sequence; the row is padded to the full
terminal width like the progress line.

## Monitor lifecycle

`PerformanceMonitorModule` implements `io.github.dp3510.core.interfaces.performance.LxPerformanceMonitorInt`:

| Method | Behavior |
|--------|----------|
| `start()` | starts the monitor: resolves the console controller through `ModuleManager.fetchTerminal().fetchConsoleController()`, fails with `WARNING` when no interactive console is installed, and refuses a double-start the same way |
| `stop()` | stops the refresh daemon, releases the metrics lease, and clears the row; fails with `WARNING` when the monitor is not active |
| `isActive()` | reports the current run state |

While active, a daemon `ScheduledExecutorService` (thread `perf-monitor-refresh`) ticks
every `PerformanceMonitorModule.REFRESH_INTERVAL_MS` (1000 ms): capture a snapshot -> build the
line -> `renderMetricsLine` on the console controller. Each tick re-checks
`fetchConsoleStreamsInstalled()` and self-stops — releasing the lease — when the console
streams are uninstalled or rendering fails. An active monitor is also stopped by
`ShutdownControllerModule.shutdown(...)` before file logging finishes and the shutdown handler runs.

## Periodic file-log stats

Each successful tick also offers the freshly built metrics line to
`writeStatsFileEntry`, which persists it into the file log on a slower cadence:

- the first entry is written on activation — `lastStatsFileWriteAtMs` resets to `0` in
  `start()` — and after that at most once per `PERFORMANCE_MODULE_STATS_LOG_INTERVAL_MS` while the
  monitor stays active;
- the emitted text is the trimmed plain (uncolored) footer line, so the file entry needs
  no extra ANSI stripping;
- the entry is emitted as a normal `ProcessingResult` line —
  `ProcessingResult.success(LogStatus.INFO, statsFileLine, true)` — so the file record carries the
  standard `[yyyy-MM-dd] [HH:mm:ss.SSS] [INFO]` log prefix like every other log entry. The entry
  follows the standard `INFO` toggles: console output under `DEBUGGING_MODULE_INFO_OUT_PUT`, and file output under
  file logging being enabled plus `FILE_LOGGING_INFO_OUT_PUT`; with both disabled the write is a
  no-op.

The cadence comes from `PerformanceModule` — built from the environment by
`PerformanceModuleBuilder`, held as the typed `ModuleManager` module
`PERFORMANCE_MODULE`, and falling back to safe defaults when the module is absent:

| Variable | Default | Meaning |
|----------|---------|---------|
| `PERFORMANCE_MODULE_STATS_LOG_ENABLED` | `true` | enables the periodic file-log stats entries |
| `PERFORMANCE_MODULE_STATS_LOG_INTERVAL_MS` | `60000` | minimum milliseconds between entries; must be `> 0` when logging is enabled |

See [reference/configuration/variables/performance/](../../reference/configuration/variables/performance/) for the full variable
contracts.

## ModuleManager access

```java
ModuleManager.initPerformanceMonitor();                  // idempotent
LxPerformanceMonitorInt monitor = ModuleManager.getPerformanceMonitor();
ModuleManager.setPerformanceMonitor(customMonitor);      // replaceable for tests/hosts
```

## Terminal command

```text
$ prf-stats
```

In enhanced terminal mode the command toggles the monitor: the first call starts it
(`Performance monitor was enabled.`), the second stops it (`Performance monitor was
disabled.`). Without an installed interactive console
(simple/non-TTY mode, or no terminal at all) the command prints a one-shot
`Output.printSection("Performance", ...)` snapshot grouped as Memory / Garbage collection /
Threads / Runtime / System instead of toggling anything. `$ all-stats` includes the same
one-shot section, and `$ help` lists `[$ prf-stats]` in the Status group.

## Footer position

The metrics row occupies the `ConsoleControllerModule` metrics-line slot under its own owner
lease, independent of the progress session lease. It is composed **above** the progress
row, which sits above the `> ` input row; the whole block is erased and redrawn
atomically, so the metrics row never breaks typed input and can appear and disappear while
a progress session is running. See [ConsoleControllerModule](../terminal/ConsoleControllerModule.md) and
[Terminal progress](../terminal/TerminalProgress.md).

## Limitations

- The live row exists only in enhanced terminal mode; simple/non-TTY mode offers the
  one-shot section instead.
- One metrics row per console; the monitor holds the lease, so a second `start()`
  call is refused while active.
- Metrics are instantaneous MXBean reads; no history is kept in memory. The only
  persistence is the periodic file-log stats entry described above.
- `PROCESS_CPU_LOAD` / `SYSTEM_CPU_LOAD` depend on the `com.sun.management` MXBean and can
  be `-1.0` (`n/a`) on JVMs that do not provide them.
- The refresh thread is a daemon; it never keeps the JVM alive and stops with the console.

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
