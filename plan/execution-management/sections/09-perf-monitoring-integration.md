# Section 09 — perf-module → observability integration

How perf-module feeds metrics into the observability layer: metric sources, per-workload/task registry, display/file/session integration, execution-engine metrics, and the headless-operation decision. Depends on sections 07–08 (PERF-01..06), on REN-01/REN-02/FND-07 for post-rename module naming and `tools/performance` orientation, on LOG-02/LOG-04 for the session tree and `tasks/` dirs, and on EXE-11/EXE-12 for execution-engine reporting points.

## 1. Metrics architecture decision

Today `PerformanceMetrics.capture()` is an instantaneous MXBean snapshot with **no history, no deltas, no direct-memory, no allocation rate** (research/performance-current.md §1, §6 gap table) and `PerformanceMonitor` couples collection to the interactive console: `processing()` refuses without console streams (`PerformanceMonitor.java:96-97`), so file/session stats only exist while a TTY monitor runs — the recorded non-goal "no always-on stats daemon" (research/prior-initiatives.md perf-stats-file-log).

**Decision: separate collection from display.**

- **Collector** = perf-module's `PerfMetricsRegistryModule` (`LxPerfMetricsInt`), a headless daemon sampling at `PERF_MONITOR_INTERVAL_MS` (default 1000 ms — same cadence as today's footer). It owns: JVM metrics sampling (extending `PerformanceMetrics` fields with deltas), workload/task metric aggregation, GC correlation. It NEVER touches console APIs.
- **Display** = existing `PerformanceMonitor`/`PerformanceLineBuilder`/`LxPerformanceMonitorInt` stay the *rendering* layer, refactored to read from the registry instead of calling `capture()` directly (or keep `capture()` for the footer and let the registry hold the history — **[open question]**, see §6).
- **Persistence** = throttled file/session entries reuse the existing proven plumbing: `LogOutput.print` INFO-line pattern (`PerformanceMonitor.writeStatsFileEntry`, `:173-206`) and `FileLoggingControllerModule.recordTerminalSessionEntry` (post-FND-06a name; `:211-227`, `[perf-stats]` prefix precedent). Per-workload perf files use the same "line-as-record" convention — **no new `LogStatus`** (adding one touches `ProcessingResult.isOutPutEnabled`, `FileLogSink.isEnabled`, both configs — avoid unless justified; **[open question]**).

This lifts the old non-goal deliberately: the collector is always-on-capable (config-gated), display stays interactive-only. Metrics collection lifecycle is therefore: **start with perf-module `processing()`, stop with module `stop()`/ShutdownController** — independent of `$ prf-stats` toggling.

## 2. Metric sources

### 2.1 JVM/system source (extends `PerformanceMetrics`)

Keep `PerformanceMetrics` immutable-snapshot role for the footer. Add a sibling snapshot `PerfSample` (**[open naming]**) captured by the registry each interval:

- existing fields: heap used/committed/max %, non-heap, GC count/time, threads, uptime, system/process CPU;
- **new**: per-pool heap breakdown (eden/old/metaspace/code-cache via `MemoryPoolMXBean`), direct-buffer used (`BufferPoolMXBean` — unused today), allocation rate B/s (ΔThreadMXBean), GC pause max/avg in window, memory-pressure state, active adaptive directives count.

`PerformanceLineBuilder` gains optional segments (width-aware truncation already exists, `PerformanceLineBuilder.java:136-163`) — e.g. `[alloc MB/s] [direct MB]`; footer stays one row; overflow handled by existing `~` truncation.

### 2.2 Workload/task metrics registry

`PerfMetricsRegistryModule` maintains `Map<scopeKey, WorkloadMetricSeries>` where `scopeKey = workloadId[/taskId]`:

- **Counters**: tasks started/completed/failed/interrupted, elements processed, bytes processed, cleanup actions, temp resources swept.
- **Timers**: per-task duration (nanos), per-cycle duration, queue/wait time; cumulative + last-window + EWMA-average. Capture point: execution engine calls `LxPerfMetricsInt.recordTaskCompleted(scopeKey, durationNanos, elements, outcome)` etc. (**depends_on EXE-11** for call sites).
- **Gauges**: current batch size, effective concurrency, in-flight tasks, worker-thread utilization (active workers / allocated workers).
- **Rates**: derived per window — tasks/min, elements/sec, MB/s.
- **GC correlation**: on each GC notification (GcController ring), mark scopes active in the pause window; expose `lastGcCorrelation(scopeKey)` as *hint* data (§2.4 of section 08 honesty rule).

Recording API is high-frequency-safe: `recordX` uses `ProcessingResult.successWithoutOutput`-style quiet paths internally — **never construct logging `ProcessingResult`s per element**; aggregate and emit summaries on scope close / interval flush (observability research §6.1, processing-result `WithoutOutput` factories).

### 2.3 Per-workload persistence

- Per-workload perf summary lines (throttled by `PERF_WORKLOAD_METRICS_FILE_LOG_INTERVAL_MS`) emitted as INFO `ProcessingResult`s → land in `info.log`/`core.log` per existing `FileLogSink` modes.
- Optional dedicated file `perf-metrics.log` inside the session dir: implemented as a small dedicated `LogOutput.Sink` composite wrapper (only ONE file-sink slot exists — research/observability-progress.md §6.4) OR via `recordSessionEntry`-style session file lines under a `perf/` subdir of the new session layout (depends on **LOG-02** two-level tree). **[open question]**: exact file/dir naming once session layout lands.
- Per-task perf file (user addendum: "task's performance consumption logged to its own file") maps naturally to `tasks/<taskId>/perf.log` in the new session tree (**LOG-02** creates `tasks/`; **LOG-04** `TaskLogSessionController` owns per-task writers — PERF-08 consumes that registry rather than opening its own files) — recording hook = task lifecycle events from EXE-11.

### 2.4 Execution-engine metrics (what the engine must report)

Minimum event set perf-module needs from the engine (**depends_on EXE-11 `ExecutionManagerModule` orchestration + EXE-12 `ExecutionMetricsRegistryModule`** — PERF-10 is the facade/consumer side; EXE-12 remains the engine-owned registry impl):

| Event | Contract method (proposed) | Used for |
|---|---|---|
| task start/end + outcome | `recordTaskLifecycle(scopeKey, phase, outcome)` | counters, durations, failure rates |
| elements processed | `recordElements(scopeKey, count)` | throughput, batch-size signals |
| worker allocation change | `recordWorkerAllocation(scopeKey, allocated, active)` | utilization gauge |
| scope begin/end (memory) | `beginScope/endScope` on `LxMemoryManagementInt` | per-task allocation attribution |
| cleanup request | `requestCleanup(CleanupPoint, scopeId)` | cleanup report metrics |
| workload registration | register `WorkloadPerformanceProfile` | metric labels, profile-driven baselines |

If the engine lands without these hooks, PERF-10 still provides the registry + facade contracts and a no-op-tolerant adapter; wiring into EXE-11 call sites is coordinated at integration review (LOG-06 already depends on PERF-10 — facade signature must stay stable).

## 3. Display integration

- `$ prf-stats` (`PerfStatsCommand`; post-REN-04 command name per command-naming table — `[ASSUMPTION]`) keeps toggling the interactive footer; its `printStatsSection()` gains perf-module sections: memory-pressure state, direct-buffer usage, per-pool breakdown, GC stats (counts/pauses/frequency), adaptive directive count, top workload series.
- New/extended stats command for per-workload table: candidate `$ prf-workloads` or fold into `$ prf-stats` output — **[open question]**, naming must follow the command-naming convention table (user item 18; strict-output-commands vocabulary: `-stats` snapshot vs `-status` live; REN-04/section-14 own final names).
- Metrics-row lease conflict: `ConsoleController` has ONE `ACTIVE_METRICS_OWNER` lease (research/observability-progress.md §6.2). perf-module does NOT take a second row by default; if a second live row is wanted later, extend console to a metrics block (analogous to `TerminalFooterBlock`) — out of scope unless required.
- `PerformanceMonitor` refactor: inject metric source (`LxPerfMetricsInt.fetchSnapshot()` or keep `PerformanceMetrics.capture()`) so display works headless-created or not at all — display remains optional; collector never depends on it.

## 4. Headless operation (explicit requirement)

- `PerfMetricsRegistryModule` runs with zero console dependency: no `ConsoleController` fetch, no lease, no `TerminalFooterLine`. Its only outputs are: in-memory series, throttled file/session records, metric events.
- `PerformanceMonitor` (post-FND-07 orientation, likely `PerformanceMonitorModule`) keeps its console guard (`:96-97`) — correct for display; must not be reused as the collector.
- Daemon threads are `daemon=true` so headless/batch apps don't block JVM exit; `ShutdownController` stops the registry before `FileLoggingController` stop (same ordering as perf monitor today, `ShutdownController.java:43-49`).
- `$ interrupt`/IS_APP_ACTIVE: collector continues during app-stop for diagnostics (§4 of section 08) — confirm with orchestrator (**[open question]**).

## 5. Steps (this section)

### Step PERF-07 — PerfMetricsRegistryModule core (JVM metrics + series store)
- id: PERF-07
- stage: implementation
- title: Headless metrics collector: sampling, history window, series registry
- goal: `LxPerfMetricsInt` impl (`PerfMetricsRegistryModule`): interval sampler producing `PerfSample` (extended MXBean snapshot incl. BufferPool/per-pool/allocation-rate — reuses PERF-04a capture layer where possible), bounded history (`PERF_METRICS_HISTORY_WINDOW`), `WorkloadMetricSeries` map with counters/timers/gauges/rates, quiet recording API.
- depends_on: [PERF-02, PERF-03, PERF-04a]   // contracts, coordinator registration, MXBean capture layer
- touches: `modules/perf/` metrics registry + sample model
- inputs: section 09 §1–2; research/performance-current.md §1, §6; research/observability-progress.md §6.1
- outputs: PerfMetricsRegistryModule, PerfSample, WorkloadMetricSeries, snapshot query API, unit tests (synthetic samples → rate/window math)
- acceptance:
  - runs headless (no console interaction; test instantiates without Terminal)
  - history bounded; rates computed over window; recording API never logs per-call
  - `mvn -B -ntp -f core/pom.xml clean verify` green
- size: one module boundary

### Step PERF-08 — perf persistence: file + session entries + per-workload summaries
- id: PERF-08
- stage: implementation
- title: Throttled metric persistence and per-workload/per-task perf files
- goal: Wire registry flush → file log (throttled INFO lines) and session entries (`[perf-stats]` precedent); per-workload summary emission; optional `perf-metrics.log` sink decision implemented.
- depends_on: [PERF-07, PERF-01, LOG-02, LOG-04]   // registry, persistence env vars, session tree + tasks/ dirs + TaskLogSessionController
- touches: `modules/perf/` persistence component, `tools/debugging/` sink composite (only if dedicated `perf-metrics.log` chosen — OQ), `TaskLogSessionController` perf-file hook (coordinate with LOG-04 owner — additive API only, no ownership transfer)
- inputs: section 09 §2.3; research/performance-current.md §3 (`writeStatsFileEntry`/`writeSessionFileEntry`); research/observability-progress.md §2, §6.4; sections/10–11 session layout
- outputs: persistence component, env-gated file outputs, tests with `TestSupport.installCaptureSink`
- acceptance:
  - throttled lines appear in file sink and session capture at configured interval; disabled config → zero writes
  - per-workload summary line contains scope key, tasks, elements, duration avg, allocation MB
  - per-task `perf.log` entries land under `tasks/<taskId>/` via the LOG-04 registry (no second writer per task)
  - no `ProcessingResult` constructed inside `CAPTURE_LOCK`/sink monitors (T-0002 rule)
  - `mvn -B -ntp -f core/pom.xml clean verify` green
- size: one concern (persistence) — may split file-sink vs session-entry if needed

### Step PERF-09 — display integration: PerformanceMonitor/PerfStatsCommand read from registry
- id: PERF-09
- stage: implementation
- title: Extend stats display with perf-module sections and workload table
- goal: `PerformanceMetrics`/`PerformanceLineBuilder` extended (direct mem, alloc rate, per-pool optional segment); `PerfStatsCommand.printStatsSection` adds memory-pressure/GC/adaptive/per-workload sections; monitor reads registry snapshot.
- depends_on: [PERF-07, FND-07]   // registry + post-rename tools/performance orientation
- touches: `tools/performance/` post-FND-07 paths (`PerformanceMetrics`, `PerformanceLineBuilder`, `PerformanceMonitorModule`), `terminal/available_commands/` post-REN-04 `PerfStatsCommand` path (+ possible new command per §3 open question)
- inputs: section 09 §3; research/performance-current.md §1, §3; research/observability-progress.md §3–4
- outputs: extended metrics/builder/monitor, extended stats sections, tests mirroring existing `tools/performance/*Test.java`
- acceptance:
  - footer renders new segments width-safely; existing tests updated/green
  - `$ prf-stats` one-shot section shows perf-module state when module active, graceful MISSING rows when not
  - headless `printStatsSection` path unaffected by console absence
  - `mvn -B -ntp -f core/pom.xml clean verify` green
- size: one display-surface concern

### Step PERF-10 — execution-engine metric hook contracts (adapter)
- id: PERF-10
- stage: implementation
- title: Engine-facing reporting facade + no-op tolerance
- goal: Thin adapter the execution engine calls (`LxPerfMetricsInt` convenience methods + scope helpers); documents required call sites; provides `NullPerfMetrics` no-op impl for apps without perf-module.
- depends_on: [PERF-02, PERF-07, EXE-11, EXE-12]   // contracts, registry, engine orchestration + engine metrics registry (facade/consumer side)
- touches: `interfaces/` or `modules/perf/` facade, docs
- inputs: section 09 §2.4 event table; EXE-11/EXE-12 interfaces (stable contract — LOG-06 depends on this step's output)
- outputs: facade contract + `NullPerfMetrics` no-op impl, integration notes for EXE-11/EXE-12 implementers
- acceptance:
  - engine can record all §2.4 events through one facade; absent module → no-op success results
  - facade signature frozen for LOG-06 consumption; contract documented for EXE-11/EXE-12 implementers
  - `mvn -B -ntp -f core/pom.xml clean verify` green
- size: one contract group

### Step PERF-11 — perf-module feature docs
- id: PERF-11
- stage: docs
- title: perf-module feature documentation under docs/2.0.0/performance/
- goal: Detailed perf-module docs per user addendum: every `PERF_*` env var with types/defaults/ranges, module architecture, per-workload profiles, cleanup points, GC policy, adaptive directives, metrics/observability integration, usage examples.
- depends_on: [PERF-09, PERF-10]   // all PERF implementation steps DONE (PERF-01..08 implied via chain); pairs with DOC-05
- touches: `docs/2.0.0/performance/` **feature pages only** — `perf-module.md` (architecture+policies+examples), per-domain pages (`perf-module-config.md` env enumeration, `perf-module-memory-gc.md`, `perf-module-adaptive.md`, `perf-module-metrics.md`); does NOT create the `performance/` index/README scaffold or arguments/ placement — **DOC-05 owns scaffolding/index/placement** (critic B6 boundary: PERF-11 = content, DOC-05 = structure)
- inputs: sections 07–09 final behavior; DP-3510 docs conventions from prior initiatives
- outputs: perf-module feature doc pages under `docs/2.0.0/performance/`
- acceptance:
  - every §3 (section 07) env var documented with default + valid range + example
  - architecture section explains Core-orchestrates/perf-policies split, composed-clamp formula, and module replaceability
  - no overlap with DOC-05 touches: index/README/arguments-tree placement left to DOC-05
  - `mvn -B -ntp -f core/pom.xml clean verify` unaffected (docs-only)
- size: one docs concern
