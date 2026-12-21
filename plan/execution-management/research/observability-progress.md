# Research Report — core observability surfaces for the new execution framework

Repo root: `/home/main/Projects/Repositories/own/sdks/core` — sources under `core/src/main/java/io/github/dp3510/core`. Note: `TerminalProgressSupport` does **not** exist in this repo; the progress API surface is `TerminalProgressController` + `TerminalProgressRunner` + `TerminalProgressCommandAdapter` (docs call the module "terminal progress"). Also note the repo has a live `orch/` mailbox (`orch/README.md` builder protocol, `inbox/T-0001` nested-bars DONE, `inbox/T-0002` lock audit DONE).

---

## 1. Progress system — current public API (post nested-bars)

### Obtaining the controller
`ModuleManager` owns the process-wide controller as a typed module (`main/ModuleManager.java:411-437`):

```java
ModuleManager.initTerminalProgressController();                  // idempotent
LxTerminalProgressControllerInt c = ModuleManager.getTerminalProgressController();
ModuleManager.setTerminalProgressController(custom);             // replaceable
```

### `LxTerminalProgressControllerInt` — `interfaces/LxTerminalProgressControllerInt.java:9-53`

```java
ProcessingResult<LxTerminalProgressInt> startProgress(String progressName);                                        // PERCENT mode
ProcessingResult<LxTerminalProgressInt> startProgress(String progressName, String progressDescription);
ProcessingResult<LxTerminalProgressInt> startProgress(String progressName, String progressDescription,
                                                    LxTerminalProgressInt parentProgress);                       // explicit parent
ProcessingResult<LxTerminalProgressInt> startStepProgress(String progressName, long totalSteps);                   // STEPS mode
ProcessingResult<LxTerminalProgressInt> startStepProgress(String progressName, long totalSteps, String progressDescription);
ProcessingResult<LxTerminalProgressInt> startStepProgress(String progressName, long totalSteps,
                                                        String progressDescription, LxTerminalProgressInt parentProgress);
boolean hasActiveProgress();
TerminalProgressState fetchActiveState();        // innermost (deepest) non-final session, else null
List<TerminalProgressState> fetchActiveStates(); // full stack, root->leaf order
```

### Nesting semantics (`tools/progress/TerminalProgressController.java`)
- Registry `SESSIONS` kept in start order = root→leaf stack order (`:21-25`); final sessions purged lazily (`:456-463`).
- **Implicit parent**: when `parentProgress == null`, the new session attaches to the *innermost* live session (`fetchInnermostSessionUnsafe`, `:341-345`, `:429-440`). A second `startProgress` no longer fails — it nests.
- **Explicit parent**: must be a live session owned by the same controller; foreign/finalized parents rejected with `WARNING` (`:346-351`).
- Children can outlive finalized parents; no depth cap in the model, no interruption cascade (each session finalizes itself).
- All sessions of one controller share one `TerminalProgressDisplayController` (`:30`, `:396-403`), which renders all bars as a single stacked `TerminalFooterBlock`, capped at `MAX_VISIBLE_PROGRESS_ROWS = 8` with a `… +N more` collapse row (`TerminalProgressDisplayController.java:28`, `:286-313`).

### `LxTerminalProgressInt` — `interfaces/LxTerminalProgressInt.java:8-37` (impl `tools/progress/TerminalProgress.java`)

```java
ProcessingResult<TerminalProgressState> updatePercent(int percent);          // PERCENT only
ProcessingResult<TerminalProgressState> updateSteps(long completedSteps);    // STEPS only
ProcessingResult<TerminalProgressState> advanceStep();
ProcessingResult<TerminalProgressState> advanceSteps(long steps);
ProcessingResult<TerminalProgressState> advanceSkippedSteps(long steps);     // skipped counts toward total
ProcessingResult<TerminalProgressState> markInterrupted();                   // sticky flag, dominates finalization
ProcessingResult<TerminalProgressState> complete();
ProcessingResult<TerminalProgressState> completeInterrupted();
ProcessingResult<TerminalProgressState> completeFailed();
TerminalProgressState fetchState();                                          // volatile immutable snapshot
```

`TerminalProgress` also implements `LxTerminalProgressContextualCompletionInt` (`interfaces/...:9-22`) adding `complete/completeInterrupted/completeFailed(TerminalProgressFinalMessageContext)` — custom message prefixes (`TerminalProgressFinalMessageContext.java:6-28`, used by `CoreBootstrapProgressController.java:19-23`).

`TerminalProgressState` is immutable: id, name, `TerminalProgressMode` (PERCENT/STEPS), percent, completed/skipped/total steps, `TerminalProgressStatus` (RUNNING/COMPLETED/INTERRUPTED/FAILED), interrupted flag, updateSequence, nanoTime timestamps, description. `isFinal()` = status != RUNNING.

**Callers must finalize exactly once** (`complete*`). Direct session users own cooperative interruption; the framework does not auto-finalize (docs `TerminalProgress.md:114-115`).

### Composition helpers
- `TerminalProgressRunner` (`tools/progress/TerminalProgressRunner.java:64-111`) — synchronous: `processing(name, totalSteps[, description], LxTerminalProgressTaskInt)`. Task interface: `ProcessingResult<Boolean> processing(LxTerminalProgressInt progress)` (`interfaces/LxTerminalProgressTaskInt.java:7-12`). Finalizes as INTERRUPTED (thread interrupted or `markInterrupted`) > FAILED (task result not success) > COMPLETED (`:129-156`).
- `TerminalProgressCommandAdapter` (`terminal/tools/TerminalProgressCommandAdapter.java:13`) — implements `LxInterruptibleCommandInt`; ctor `(progressName, controller, task)` (percent) or `(progressName, totalSteps, controller, task)` (steps). Runs the task on a worker thread `terminal-progress-task-<name>`, supports `$ interrupt` via `interrupt()` (`:232-251`), rejects overlapping runs (`:114-125`). Register directly as a `$` command.

---

## 2. Logging pipeline

### `ProcessingResult<T>` — `tools/debugging/ProcessingResult.java`
- Constructing one **prints a log line** as a side effect (`:84-88` → `tryOutPut`/`tryOutPutWithStackTrace`).
- Factories: `success(...)` (`:106-139`), `successWithDataOutput` (`:126-139`), `successWithoutOutput` (`:144-150` — quiet, for bulk loops), `error(...)`/`errorWithDataOutput`/`errorWithoutOutput` (`:153-214`). `error(LogStatus, msg, Throwable)` attaches `ExceptionDiagnostics.build(throwable)` stack trace (`:169-175`, `:217-219`).
- `LogStatus` enum: `INFO, MESSAGE, SECURITY, WARNING, ERROR, EXCEPTION` (`:26-33`); each mapped to a colored `[STATUS]` prefix (`:221-230`) and per-status console enable flags in `DebuggingConfigurations` (`:240-251`) plus file enable flags in `FileLoggingConfigurations` (`:279-293`).
- Line format: `[yyyy-MM-dd] [HH:mm:ss.SSS]\t[STATUS]  \tmessage` (`:232-238`), with `TOGGLE_TIME_HOURS` offset. ERROR/EXCEPTION/SECURITY go to stderr (`:309`).
- **Thread-safety / context**: fully thread-agnostic — no thread context, no MDC, no per-thread capture. Any thread constructing a `ProcessingResult` emits a line immediately and globally.

### `LogOutput` — `tools/debugging/LogOutput.java`
- `Sink` interface: `print(output, errorStream)` + `print(output, errorStream, logStatus)` default (`:9-22`).
- Single global `OUTPUT_LOCK` (`:24`) serializes every console+file write (`print(...)` `:159-188`). `printCommandOutput(String)` writes raw to `System.out` under the same lock (`:144-150`) — used by `Output.printSection/printTable/print`.
- Sinks: `SINK` (console, `ConsoleLogSink`) and optional `FILE_SINK` (`:40-41`); `setFileSink/clearFileSink` (`:60-71`). File-sink failures never recurse — they go to `printStreamFailure` (`:73-108`), a daemon reporter thread `log-output-stream-failure-reporter` draining a `ConcurrentLinkedQueue`, so failure reports hold no application lock.

### `FileLogSink` — `tools/debugging/FileLogSink.java`
- Implements `LogOutput.Sink`, own `synchronized(this)` monitor (`:58`, `:71`). Strips ANSI (`ANSI_COLOR_PATTERN` `:21`, `:212-216`).
- Modes: `ALL_IN_ONE` (one file, default `core.log`), `PER_TYPE` (`info.log`, `message.log`, …), `MIXED` (both) — `fetchFileNames` `:169-190`. ERROR/EXCEPTION/SECURITY flush immediately; others flush every 10 lines (`:22`, `:103-105`, `:126-138`).
- Deferred failure reporting via `LogOutput.printStreamFailure` after releasing the monitor (`:218-247`).

### `FileLoggingController` — `tools/debugging/FileLoggingController.java`
- `startWithResult()` (`:92-135`): creates `<base>/current-run/` (unique `current-run-N` on collision), recovers interrupted runs, installs `FileLogSink` via `LogOutput.setFileSink`, registers `ACTIVE_CONTROLLER` + JVM shutdown hook `file-logging-shutdown-hook` (`:362-376`).
- Optionally starts `TerminalSessionCaptureController` when `FILE_LOGGING_TERMINAL_CAPTURE` (`:118-126`).
- `stopInternal()` (`:390-413`): stops capture first, then clears file sink, then renames `current-run` → `yyyy.MM.dd-NN` (or `!yyyy.MM.dd-NN` for interrupted recovery).
- Public API for session entries: `recordTerminalSessionInput(input, inputKind)` (`:47-60`) and `recordTerminalSessionEntry(entry)` (`:62-77`) — best-effort no-ops when capture inactive. Module stored via `ModuleManager.getFileLoggingController()`.

### `TerminalSessionCaptureController` — `tools/debugging/TerminalSessionCaptureController.java`
- Wraps `System.out`/`System.err` with `SessionCapturePrintStream` (`:197-205`): every byte is forwarded downstream AND appended ANSI/C0-sanitized to `terminal-session.log` in the run dir. So **all console output of any thread** lands in the session file automatically — no per-thread capture needed.
- `CAPTURE_LOCK` (`:39`) guards writer state; the T-0002 audit removed all `ProcessingResult` construction from inside the lock — every method computes under `CAPTURE_LOCK`, releases, then logs (`:179-184`, `:250-256`, etc.).
- `recordUserInput(input, kind)` writes `[user-input:kind] ...` entries (`:324-363`); `recordSessionEntry(entry)` writes arbitrary lines (`:365-403`) — this is the hook `PerformanceMonitor` uses for `[perf-stats]` session entries.
- `captureDirectWrite` / `captureDirectWriteQuietly` (`:420-473`): hot-path static hooks for raw terminal writes that bypass `System.out` (footer/progress frames); quiet variant returns boolean without constructing a `ProcessingResult` because callers hold console-side locks.

---

## 3. Terminal commands

### Registration
- `Terminal` ctor runs `CommandSetter.setBuildInCommands(this)` (`terminal/Terminal.java:64-65`).
- `CommandSetter` (`setters/CommandSetter.java`): `terminal.placeCommand("$ name", new XCommand())` — `putIfAbsent` (`Terminal.java:106-112`); `replaceCommand` overwrites (`:114-120`); `removeCommand` (`:122-128`). Names normalized to lowercase (`:335-346`).
- Status commands all implement `LxNonInteractiveCommandInt` (single `void processing()`); shape: build `LinkedHashMap<String,Object>` section rows → `Output.printSection("Title", rows)` (see `MainStatusCommand.java:14-52`, `AdditionalModulesStatsCommand.java:14-55`, `PerfStatsCommand.printStatsSection` `:58-101`). `$ help` table in `HelpCommand.java:12-88` (upper layers override via `replaceCommand("$ help", ...)`).

### Dispatch & threading (`terminal/TerminalCommandController.java`)
- `Terminal.invokeCommand` → `COMMAND_CONTROLLER.startCommand` spawns a **new thread per command** named `terminal-command-<name>` (`:104-123`).
- `LxNonInteractiveCommandInt` commands run on their own thread but are NOT tracked as the "active input command" and don't take input (`:97-120`). Interactive commands are exclusive (one active; `$ interrupt` works via `interruptActiveCommand` `:144-173` — thread interrupt + optional `LxInterruptibleCommandInt.interrupt()` hook).
- Interactive command input flows through `CommandInputStream` + `ModuleManager.setScanner(...)` (`:113-119`).

### Adding `$ execution-stats`
Requires only: a `LxNonInteractiveCommandInt` class emitting `Output.printSection`/`printTable` rows from a metrics source (e.g. an additional module from `ModuleManager.getAdditionalModules("execution-registry")`), plus `terminal.placeCommand("$ execution-stats", new ExecutionStatsCommand())` in the L2 layer's `LxCommandSetter` — core `CommandSetter` need not change. Help text appears if the layer replaces `$ help` or adds its own help entry.

---

## 4. Existing metrics/stats surfaces

- `PerformanceMonitor` (`tools/performance/PerformanceMonitor.java`) — `LxPerformanceMonitorInt`, toggled by `$ prf-stats` (`PerfStatsCommand.java:19-56`). A daemon `perf-monitor-refresh` scheduler ticks every `REFRESH_INTERVAL_MS = 1000` (`:26`, `:108-113`): captures `PerformanceMetrics` (MXBeans — `PerformanceMetrics.capture()` `:109`), builds a `TerminalFooterLine` via `PerformanceLineBuilder`, renders it into a dedicated **metrics row** above the progress block via `consoleController.renderMetricsLine(line, METRICS_OWNER)` (`:163`), and throttled-mirrors the plain text into the file log (as INFO `ProcessingResult`, gated by `PERF_STATS_LOG_ENABLED`/`PERF_STATS_LOG_INTERVAL_MS` — `PerformanceConfigurations.java:8-9`, defaults true/60 s) and into `terminal-session.log` as `[perf-stats] <ts> <line>` via `FileLoggingController.recordTerminalSessionEntry` (`:173-227`).
- `ConsoleController` lease model (`terminal/tools/ConsoleController.java:25-32`): static `FOOTER_LEASE_LOCK` with `ACTIVE_FOOTER_OWNER` (progress block) and `ACTIVE_METRICS_OWNER` (metrics row) — separate single-owner leases; dead owners auto-reclaimed (`:333-347`). `LxTerminalLeaseOwnerInt` exposes `isLeaseOwnerAlive()` (PerformanceMonitor `:64-65`).
- Stats commands read straight from `ModuleManager` modules / MXBeans — no shared metrics registry exists.
- Log audit surface: `tools/debugging/audit/*` (`LogFileReader`, `LogLineParser`, `LogAuditStatistics`, `LogAuditVisitorInt`) behind `$ log-audit` — parses run-dir log files back into `LogEntry` objects; a metrics line file could reuse this pattern.
- `docs/1.5.0/components/PerformanceMonitor.md` documents the metrics-row + stats-file contract.

---

## 5. Concurrency model — can background threads emit progress and logs?

**Yes**, with documented constraints:

| Lock | Guards | Held by |
|---|---|---|
| `LogOutput.OUTPUT_LOCK` (static) | console sink + file sink writes | `LogOutput.java:24`, `:147`, `:173` |
| `FileLogSink` monitor | file writers map | `FileLogSink.java:58`, `:71` |
| `TerminalSessionCaptureController.CAPTURE_LOCK` | session writer + stream install | `:39`, `:189`, `:261`… |
| `TerminalProgressController.CONTROLLER_LOCK` | session registry | `TerminalProgressController.java:17`, `:336` |
| `TerminalProgress.STATE_LOCK` / `RENDER_LOCK` | per-session state / render op | `TerminalProgress.java:23-24` |
| `TerminalProgressDisplayController.DISPLAY_LOCK` | composite block map + push | `TerminalProgressDisplayController.java:33`, `:193`, `:257` |
| `ConsoleController` monitor + static `FOOTER_LEASE_LOCK` | stream writes, footer/metrics lease | `ConsoleController.java:25`, `:265`, `:330-331` |
| `TerminalCommandController.COMMAND_LOCK` | active-command bookkeeping | `TerminalCommandController.java:18` |

Rules established by the T-0002 audit (`orch/inbox/T-0002.md`, `orch/outbox/R-0002.md`):
- **Never construct a `ProcessingResult` while holding `CAPTURE_LOCK`, `WRITE_LOCK`, `INSTALL_LOCK`, the sink monitor, or the console controller lock** — result construction re-enters `OUTPUT_LOCK` → capture stream → `CAPTURE_LOCK` = ABBA deadlock. Compute under the lock, release, then log. In-lock failure reporting goes through `LogOutput.printStreamFailure` (queued daemon reporter).
- Non-terminal threads emitting `ProcessingResult`s are safe: `OUTPUT_LOCK` serializes writes; the console `ConsoleOutputStream` erase/write/redraw-footer protocol (`ConsoleController.writeChunk` `:257-293`) keeps progress rows intact under interleaved logs from any thread.
- Progress bars from worker threads are safe: state updates take `STATE_LOCK`, renders funnel through the shared `DISPLAY_LOCK` composite; frames can come from any thread. Sessions started from different threads nest under whatever is innermost at that moment (display order = start order, docs `TerminalProgress.md:136-140`).
- Progress sessions are **not thread-confined**: a worker may start a child session while the command thread's parent runs — this is exactly the `TerminalProgressCommandAdapter` pattern (command thread starts session, worker thread advances it).

---

## 6. Gaps — what the execution framework still needs

1. **No metrics registry.** There is no general-purpose per-workload counter/timer/histogram module. `PerformanceMonitor` is a singleton VM-stats ticker (MXBeans) with a single metrics footer row — it cannot show per-execution metrics. A new `ExecutionMetricsRegistry` module (registered via `ModuleManager.addAdditionalModule("execution-metrics", …)` or `addModule(ExecutionMetricsRegistry.class, …)`) is needed; stats commands would read it like `AdditionalModulesStatsCommand` reads the module map.
2. **No generic "metrics row" producer interface.** `ConsoleController.renderMetricsLine(line, owner)` accepts any `TerminalFooterLine`, so a second live-metrics row is technically renderable, but the lease is single-owner — an execution-metrics row would compete with `PerformanceMonitor` for `ACTIVE_METRICS_OWNER`. Either reuse the perf row convention or extend the console to a metrics block (analogous to how `TerminalFooterBlock` generalized the footer line).
3. **No progress-per-action wiring convention for non-command workers.** `TerminalProgressRunner`/`TerminalProgressCommandAdapter` cover synchronous runs and `$` commands, but an execution engine with an internal queue/scheduler needs its own adapter that (a) starts a parent session per workload and (b) passes the `LxTerminalProgressInt` parent handle into per-action `startProgress(name, desc, parent)` / `startStepProgress(...)` calls. Implicit nesting works but is start-order-dependent — explicit parent handles should be propagated.
4. **No named-file sink API.** `FileLogSink` writes only per-status files (`info.log`…) or one `core.log`. Execution metrics exported to a dedicated `execution-metrics.log` would need either a new `LogOutput.Sink` chained via `setFileSink` (only ONE file sink slot exists — a composite sink wrapper would be required) or the `recordTerminalSessionEntry`/`ProcessingResult`-as-metrics-line pattern `PerformanceMonitor` uses.
5. **No structured-metric log type.** `LogStatus` is fixed (6 values); metric lines today travel as `INFO` `ProcessingResult`s or `recordSessionEntry` strings. A metrics stream has no first-class channel; expect either a new status (enum change touches `ProcessingResult.isOutPutEnabled`, `FileLogSink.isEnabled`, both configs) or reuse of the perf-stats "line as INFO" convention.
6. **No execution-stats data source.** `$ execution-stats` needs the registry from (1); there is no existing hook reporting per-action durations/throughput — `TerminalProgressState` snapshots (`fetchActiveStates()`) give live progress but finalized sessions are purged, so historical stats must be recorded by the framework itself (e.g. on `complete*`, which returns the final state with elapsed nanos — the natural capture point).
7. **Interrupt propagation to executions.** `$ interrupt` only reaches the active interactive command via `LxInterruptibleCommandInt`; background executors outside the command thread have no interrupt hook — the framework needs its own `interrupt()` wiring (mirroring `TerminalProgressCommandAdapter.interrupt` `:232-251`: `markInterrupted()` + `Thread.interrupt()`).

### Evidence map (quick reference)
- Progress API: `tools/progress/TerminalProgressController.java`, `TerminalProgress.java`, `TerminalProgressDisplayController.java`, `NestedTerminalProgressSessionRenderer.java`, `TerminalProgressRunner.java`, `terminal/tools/TerminalProgressCommandAdapter.java`; interfaces `LxTerminalProgress{Controller,Task,Renderer,RendererResolver,BlockRenderer,ContextualCompletion}Int`; docs `docs/1.5.0/components/TerminalProgress.md`.
- Logging: `tools/debugging/{LogOutput,ProcessingResult,FileLogSink,FileLoggingController,TerminalSessionCaptureController,ConsoleLogSink}.java`, `tools/debugging/audit/*`, configs `DebuggingConfigurations`, `FileLoggingConfigurations`.
- Commands: `terminal/Terminal.java`, `terminal/TerminalCommandController.java`, `setters/CommandSetter.java`, `terminal/available_commands/**`, interfaces `LxCommandInt`, `LxNonInteractiveCommandInt`, `LxInterruptibleCommandInt`, `LxCommandControllerInt`.
- Metrics: `tools/performance/{PerformanceMonitor,PerformanceMetrics,PerformanceLineBuilder}.java`, `configs/PerformanceConfigurations.java`, `terminal/tools/ConsoleController.java` (metrics lease), `interfaces/{LxPerformanceMonitorInt,LxTerminalLeaseOwnerInt}.java`.
- Module registry: `main/ModuleManager.java` (`TYPED_MODULES`/`ADDITIONAL_MODULES`, `:27-28`, `:190-332`).

Nothing was written; all findings are read-only.
