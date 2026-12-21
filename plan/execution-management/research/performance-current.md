# Research — `core` performance surface & perf-module context

Repo: `/home/main/Projects/Repositories/own/sdks/core` — package `io.github.dp3510.core` under `core/src/main/java`.

> **Plan docs:** the `plan/` directories named in the request (`performance-tracker`, `perf-time-gc`, `perf-stats-file-log`, `perf-stats-session-file`, `core-audit`, `core-optimization`) **do not exist in this repo's working tree** — there is no `plan/` folder anywhere under `sdks/core` (verified via `**/PLAN.md` and `**/*.md` globs). The authoritative record of what was built is instead `docs/1.5.0/components/PerformanceMonitor.md` plus the code itself. Plan docs that *do* exist for perf-adjacent work live in sibling repos (`apps/feature-engine/plan/low-ram-batch-processing`, `apps/quant-research-engine/plan/{dataset-memory-optimization,optimization-memory-budget,ram-retention-sweep,qre-bounded-loading}`) — outside the mandate's scope but likely the consumers of a future perf-module.

NOTE (orchestrator correction): the plan/ directories DO exist — the researcher likely lacked glob access to plan/. Verified by orchestrator: plan/performance-tracker, plan/perf-time-gc, plan/perf-stats-file-log, plan/perf-stats-session-file, plan/core-audit, plan/core-optimization all exist. Their contents should be mined during planning for prior decisions and open follow-ups.

## 1. Existing performance code

### `tools/performance/PerformanceMonitor.java`
Implements `LxPerformanceMonitorInt` + `LxTerminalLeaseOwnerInt` (line 23). A **live btop-style single-row terminal footer**, not a metrics aggregator.

- `REFRESH_INTERVAL_MS = 1000` (line 26), daemon thread `perf-monitor-refresh` via single-thread `ScheduledExecutorService` (lines 273–285).
- `processing()` (92–121): resolves `ConsoleController` via `ModuleManager.fetchTerminal().fetchConsoleController()`; refuses start without installed interactive console streams (`WARNING`) or when already active.
- `stop()` (124–135) → `stopMonitorInternal()` (247–271): shuts scheduler, `releaseMetricsLease(METRICS_OWNER)`.
- `refreshTick()` (138–171): each second — `PerformanceMetrics.capture()` → `LINE_BUILDER.processing(metrics, terminalWidth)` → `writeStatsFileEntry(...)` → `consoleController.renderMetricsLine(...)`. Self-stops on console uninstall/render failure.
- `writeStatsFileEntry` (173–206): throttled by `PERF_STATS_LOG_ENABLED` / `PERF_STATS_LOG_INTERVAL_MS`; emits the stats line as `ProcessingResult.success(LogStatus.INFO, statsFileLine, true)` → lands in the file log via the normal log pipeline.
- `writeSessionFileEntry` (211–227): mirrors the line into the terminal session file via `FileLoggingController.recordTerminalSessionEntry("[perf-stats] <ts> <line>")` — best-effort, silent when no capture session.

### `tools/performance/PerformanceMetrics.java`
Immutable MXBean snapshot; `public static PerformanceMetrics capture()` (109). Fields (18–42):
- Heap: `HEAP_USED/COMMITTED/MAX_BYTES`, `HEAP_USED_PERCENT` — `MemoryMXBean` (48–56)
- Non-heap: `NON_HEAP_USED/COMMITTED_BYTES` (58–59)
- GC: `GC_COLLECTION_COUNT`, `GC_COLLECTION_TIME_MS` summed over all `GarbageCollectorMXBean`s (61–78)
- Threads: `THREAD_COUNT`, `DAEMON_THREAD_COUNT`, `PEAK_THREAD_COUNT` (80–83)
- Runtime: `UPTIME_MS`, `START_TIME_MS`, `VM_NAME` (85–88)
- System: `SYSTEM_LOAD_AVERAGE`, `AVAILABLE_PROCESSORS`, `PROCESS_CPU_LOAD`, `SYSTEM_CPU_LOAD` via `com.sun.management.OperatingSystemMXBean`, sanitized to `-1.0` when unavailable (90–105, 114–121)

**No** direct-memory (BufferPoolMXBean) capture, no per-pool memory breakdown, no allocation-rate/delta tracking, no history — instantaneous reads only.

### `tools/performance/PerformanceLineBuilder.java`
`processing(metrics, terminalWidth)` → `ProcessingResult<TerminalFooterLine>` (50–76). Segments: `perf [cpu %] [sys %] [load x] [heap used/max] [nonheap] [gc n/ms] [thr n] [up hh:mm:ss] [VM name]` (79–109). Load colors: green <0.50, yellow <0.80, red ≥0.80 (`LOAD_GREEN_LIMIT`/`LOAD_RED_LIMIT`, 15–16, `resolveLoadColor` 111–124). Width-aware truncation + ANSI-safe segment clipping (136–163).

### `interfaces/LxPerformanceMonitorInt.java`
Tiny contract — `processing()` → `ProcessingResult<LxPerformanceMonitorInt>`, `stop()` → `ProcessingResult<Boolean>`, `isActive()`. No metric-query or policy hooks.

### `configs/PerformanceConfigurations.java`
Two fields only: `PERF_STATS_LOG_ENABLED` (default `true`), `PERF_STATS_LOG_INTERVAL_MS` (default `60000`), plus `ARE_SET`.

## 2. GC/memory usage today

- `PerformanceMetrics` is the only MXBean user (see above).
- `terminal/available_commands/main/GcCommand.java` — `$ gc` command: `System.gc()` (line 24), 75 ms settle sleep, then prints before/after heap + GC counters via `Output.printSection` (31–46).
- `Runtime.getRuntime()` used only for shutdown hooks (`ConsoleController.java:193,903`, `FileLoggingController.java:375`). **No** `freeMemory`/`totalMemory`, no `MemoryPoolMXBean`, `BufferPoolMXBean`, `ThreadMXBean` allocation/CPU-time APIs, `ManagementFactory` listeners/`GarbageCollectionNotificationInfo` anywhere.

## 3. How stats reach the operator

- **Terminal commands** registered in `setters/CommandSetter.java`: `$ gc` (26), `$ prf-stats` (60), `$ all-stats` (35) which embeds `PerfStatsCommand.printStatsSection()` (`AllStatusCommand.java:22`).
- `PerfStatsCommand` (`status/PerfStatsCommand.java`): toggles the live monitor when interactive console is installed (26–51); otherwise prints a one-shot `Output.printSection("Performance", ...)` grouped Memory / GC / Threads / Runtime / System (58–102).
- **File log**: throttle-gated `LogStatus.INFO` `ProcessingResult` line per `PERF_STATS_LOG_INTERVAL_MS` (PerformanceMonitor:188–199).
- **Terminal session file**: `[perf-stats]` prefixed mirror entries via `FileLoggingController.recordTerminalSessionEntry` (FileLoggingController.java:62–77).

## 4. Module wiring

- `ModuleManager` typed-module registry (`main/ModuleManager.java`): default `PerformanceConfigurations` seeded in static block (line 35); getters/setters at 121–123, 157–160.
- `LxPerformanceMonitorInt` module slot: `getPerformanceMonitor()` (440), `setPerformanceMonitor(...)` (444), `initPerformanceMonitor()` — idempotent, constructs `new PerformanceMonitor()` (452–466). **Created lazily** — only `PerfStatsCommand` calls `initPerformanceMonitor()` (PerfStatsCommand.java:26); `CoreStarter` never inits it.
- `PerformanceConfigurations` built by `builders/env/configurations/PerformanceConfigurationsBuilder.java` inside `ModuleBuilderController.buildBasicConfigModules` (ModuleBuilderController.java:70–76), invoked by `CoreStarter.processing()` (CoreStarter.java:71).
- `ShutdownController.shutdown` stops the monitor before file logging (`lifecycle/ShutdownController.java:43–45`).

## 5. Env-var configuration pattern

`PerformanceConfigurationsBuilder` uses `Environment.parseBoolean/parseLong` (not raw `Parse.toX`): `PERF_STATS_LOG_ENABLED` default `true`, `PERF_STATS_LOG_INTERVAL_MS` default `60000` (lines 38–39); validator requires interval >0 when enabled (25–35). Docs: `docs/1.5.0/arguments/performance/{PERF_STATS_LOG_ENABLED,PERF_STATS_LOG_INTERVAL_MS}.md`. This is the template for adding perf-policy env vars.

## 6. Gaps vs the perf-module spec

| Spec need | Status today |
|---|---|
| Memory manager (policies, cleanup points) | ❌ none — only passive metric capture; `System.gc()` exposed only via interactive `$ gc` |
| Direct-memory monitoring | ❌ no `BufferPoolMXBean` usage |
| Allocation pressure / rate tracking | ❌ no deltas kept; snapshots are instantaneous, no history |
| Per-pool heap breakdown (eden/old/metaspace) | ❌ only aggregate heap/non-heap |
| GC control policies (auto-GC on thresholds) | ❌ GC count/time read-only; no `GcNotification` listener, no thresholds |
| Adaptive batch/concurrency policies | ❌ nothing adjusts anything at runtime; monitor is display-only |
| Execution metrics (durations, element counts, throughput per workload) | ❌ none — no timing/counter registry; `PerformanceMetrics` has no workload dimension |
| Thread-pool utilization | ⚠️ only raw thread counts; no executor/pool-level utilization |
| Metric history / query API | ❌ `LxPerformanceMonitorInt` exposes only start/stop/isActive; consumers can't read current metrics from the module (they must call `PerformanceMetrics.capture()` themselves) |
| Policy/configuration surface | ⚠️ `PerformanceConfigurations` has only the 2 log-throttling vars; no policy objects, no `Int` contracts for memory/GC/adaptive modules |
| Headless operation | ⚠️ monitor refuses to run without interactive console (`PerformanceMonitor.java:96–97`); file-log stats are therefore also tied to TTY mode — a perf-module must not inherit this coupling |

### Reusable pieces
- `PerformanceMetrics.capture()` + `PerformanceLineBuilder` are a clean snapshot/formatter pair to build on (extend metrics rather than replace).
- `ConsoleController` metrics-line lease slot (`LxTerminalLeaseOwnerInt`) is the established pattern for a second live footer row if needed.
- `ModuleManager` typed-module + `...ConfigurationsBuilder` + `processing()`/`stop()` `ProcessingResult` contract is the exact module shape a perf-module should follow (also: `PERF_*` env var naming convention).

### Notes for the parent agent
- I could not run `git` (no exec tool) — if those `plan/*` docs existed historically, check `git log --all -- plan/` or sibling worktrees to recover them.
- Tests exist: `tools/performance/{PerformanceMonitor,PerformanceMetrics,PerformanceLineBuilder}Test.java`.
- The plan-first pipeline rule applies if this turns into implementation.
