# Metrics collection, persistence and display

The perf-module separates **collection** from **display**: a headless
collector always samples, and the interactive console renders optionally.
This lifts the old "no always-on stats daemon" non-goal deliberately — the
collector is config-gated and console-free.

| Component | Role |
|-----------|------|
| `PerfMetricsRegistryModule` (`modules/perf/`, contract `LxPerfMetricsInt`) | Headless collector: interval sampler, bounded `PerfSample` history, `WorkloadMetricSeries` store. Started only when `PERF_WORKLOAD_METRICS_ENABLED=true` (default ON). Daemon thread `perf-metrics-registry`, cadence `PERF_MONITOR_INTERVAL_MS` (default 1000 ms — same cadence as the interactive footer). |
| `PerfMetricsPersistenceModule` (`modules/perf/`) | Throttled file/session writer owned by the registry — shares its lifecycle and sampler ticks, has no scheduler of its own. |
| `PerfMetricsFacade` / `NullPerfMetrics` (`modules/perf/`) | Engine-facing reporting facade — one call surface for all §2.4 events; degrades to `NullPerfMetrics` no-ops when the perf plane is absent. |
| `PerformanceMonitorModule` + `PerfStatsCommand` (`tools/performance/`, `terminal/`) | Display layer — footer renderer and `$ prf-stats`; reads snapshots, never collects policy. |

## JVM sample (`PerfSample`)

Each tick appends an immutable `PerfSample`
(`modules/perf/models/PerfSample.java`) to a bounded history of
`PERF_METRICS_HISTORY_WINDOW` entries (default 300). Fields:

- heap used/committed/max %, non-heap, **direct-buffer** used
  (`BufferPoolMXBean`), per-pool breakdown, **allocation rate** B/s
  (ΔThreadMXBean), allocated total;
- GC collection count/time with **window deltas**, average/max pause,
  recent-event count;
- thread count, process/system CPU load, **process RSS** (committed
  virtual memory size via `com.sun.management.OperatingSystemMXBean`,
  `-1` on non-HotSpot JVMs), uptime;
- memory-pressure state (`NORMAL`/`WARNING`/`CRITICAL`), active adaptive
  directive count — pulled live from the sibling engines each tick; a
  missing engine degrades that group to `-1`/`null`.

Queries: `fetchLatestSample()`, `fetchSampleHistory()` (module-class, used
by display/persistence).

## Workload metric series

`Map<scopeKey, WorkloadMetricSeries>` where `scopeKey =
workloadId[/taskId]` (`modules/perf/WorkloadMetricSeries.java`). Recording is
**quiet-path** — `successWithoutOutput` internally, never a logging
`ProcessingResult` per element; summaries emit on scope close / interval
flush.

Per series:

- **Lifecycle counters**: phase counts, outcome-keyed counts
  (completed/failed/interrupted…), elements processed, in-flight tasks;
- **Timers**: per-task duration total/count, last duration, EWMA average;
- **Gauges**: active/allocated/peak workers, current batch size;
- **Rates** (per rolling window): elements/sec, tasks/min, windowed MB/s
  under the canonical `bytes.processed` counter;
- **Named metrics**: arbitrary counters/timers/gauges via
  `recordNamedCounter/recordNamedTimer/recordNamedGauge` — canonical keys
  live on `PerfMetricsFacade` (`bytes.processed`, `cleanup.actions`,
  `temp.resources.swept`, `temp.bytes.released`, `gc.events`,
  `pressure.events.*`, timers `cycle.duration.nanos`,
  `queue.wait.nanos`, gauge `batch.size`);
- **Metric labels** from the registered `WorkloadPerformanceProfile`
  (`metricLabels`, `expectedElementsPerCycle`) — see
  [workload-profiles.md](workload-profiles.md);
- **GC correlation**: scopes active inside a GC pause window get
  `lastGcCorrelation` + pause count — temporal hint only, GC events are
  never attributable to a workload as fact.

Snapshot queries: `fetchSeriesSnapshot(scopeKey)`,
`fetchAllSeriesSnapshots()` → `WorkloadMetricSnapshot`.

**Retention:** `closeScope` evicts the series from the registry after
`recordScopeClosed` has persisted the final scope-summary snapshot — per-task
scope keys are unique per run, so keeping closed series would grow the map
without bound. Consequences:

- closed scopes are **non-queryable** — `fetchSeriesSnapshot` /
  `fetchAllSeriesSnapshots` report not-found for them (previously a closed
  series stayed queryable until unregistered);
- the scope-summary record is still appended to the task's `.perf.log`
  through `recordScopeClosed` **before** eviction — persisted data is
  unaffected;
- only *this* series instance is removed (`remove(key, series)`), so a late
  record that already recreated the key keeps its fresh open series;
- workload-level data is unaffected — workload scopes record their own
  counters and close on their own `workloadRunId` key.

## Engine-facing facade (PERF-10)

`PerfMetricsFacade` is the single call surface the execution engine uses
(`ExecutionTaskLogSupport` holds the static instance): task lifecycle
(`recordTaskStarted/Finished/Lifecycle`), `recordElements`,
`recordWorkerAllocation`, `closeScope`, `beginScope`/`endScope` (memory
attribution), `requestCleanup`, `sweepTempResources`,
`fetchActiveDirectives`/`registerAdaptiveDirectiveConsumer` (adaptive), and
the named-metric recorders. When no `LxPerfMetricsInt` engine is registered
or active, every call resolves to `NullPerfMetrics.INSTANCE` — quiet
success no-ops, so apps without the perf plane are unaffected.

## Persistence (PERF-08)

`PerfMetricsPersistenceModule` flushes on every registry sampler tick,
throttled by `PERF_WORKLOAD_METRICS_FILE_LOG_INTERVAL_MS` (default 60000 ms)
and fully gated by `PERF_WORKLOAD_METRICS_FILE_LOG_ENABLED` — disabled
config produces **zero writes**. Each flush emits, per line:

1. one INFO `ProcessingResult` → lands in `info.log`/`core.log` per the
   existing `FileLogSinkModule` level modes;
2. one session-capture mirror via
   `FileLoggingControllerModule.recordTerminalSessionEntry` with a
   `[perf-metrics]`/`[perf-workload]` prefix + timestamp.

Line formats are `key=value` records:

- `[perf-metrics] heapUsedMB=… heapPct=… directUsedMB=… allocRateMBps=…
  gcCount=… gcAvgPauseMs=… processRssMB=… pressure=… directives=…
  uptimeMs=…` — one JVM
  sample line per flush;
- `[perf-workload] scope=… workload=… task=… tasks=… inFlight=… elements=…
  avgTaskMs=… tasksPerMin=… elementsPerSec=… workers=active/allocated…
  allocMB=… closed=…` — one line per workload series.

Per-task aggregation rides the LOG-04 task-log registry: closing a task
scope (`scopeKey` contains `/`) appends one
`event=scope-summary key=value` record through
`TaskLogSessionControllerModule.recordTaskPerformance` — the **same** writer
registry the engine's `.perf.log` emission uses, so no second writer per
task exists and `FILE_LOGGING_TASK_LOGS_ENABLED` gating is inherited. The
dedicated `perf-metrics.log` file was resolved as **not implemented**: the
single `LogOutputModule` file-sink slot is owned by `FileLogSinkModule` and the
session mirror covers the session-tree requirement.

Unavailable readings render as `-1` per the `PerfSample`/
`WorkloadMetricSnapshot` convention.

## Display integration

Display stays interactive-only and degrades gracefully:

- **`$ prf-stats`** (`PerfStatsCommand`, registered in
  `CommandSetterModule`): with an interactive console it toggles the live
  footer (`PerformanceMonitorModule`); without one — or via
  `AllStatusCommand` — it prints a one-shot stats section. PERF-09 extended
  it with a **"Perf module"** section (metrics-registry state + latest
  `PerfSample` rows: memory pressure, direct buffer, allocation rate,
  process RSS, per-pool/buffer-pool breakdowns, GC window stats, active directive count,
  history size; GC-monitoring rows from `fetchGcStatsSnapshot()`; adaptive
  rows listing up to 10 active directives) and a **"Workload metrics"**
  table (scope, task, elements, in-flight, workers, tasks done, avg/last
  task ms, elements/sec, tasks/min, GC-correlated pauses, OPEN/CLOSED —
  capped at 25 rows; closed scopes are evicted on close, so the table
  effectively lists open scopes only). Missing or inactive engines render
  `MISSING`/
  `INACTIVE`/`UNAVAILABLE` rows instead of failing.
- The same command also prints a **"Performance tuning (effective)"**
  section: every `PERF_*` value of the registered
  `PerformanceTuningModule` as explicit rows (including
  `PERF_ADAPTIVE_MAX_SCHEDULING_DELAY_MILLIS`), falling back to fresh
  defaults when no tuning module is registered — the §7 effective-knob
  dump. The values are build-time latches: an env edit appears here only
  after a `$ rb-modules` rebuild.
- **Footer**: `PerformanceLineBuilderModule` gained `[alloc …]`,
  `[direct …]` and `[rss …]` segments fed by `PerformanceMetrics` (which
  now captures direct-buffer used, allocation rate and process RSS);
  width-aware `~` truncation is unchanged. The footer refresh stays at
  1000 ms.
- **`$ gc`**: unconditional operator `System.gc()` with before/after heap
  report — bypasses the GC request policy entirely (see
  [gc-control.md](gc-control.md)).
- **`PERFORMANCE_MODULE_STATS_LOG_*`**: the display-layer periodic
  file-log persistence of the stats line belongs to `PerformanceModule`,
  not the perf-module — see
  [reference/configuration/variables/performance/](../../reference/configuration/variables/performance/).

**Last verified:** 2.0.0 — 2026-12-23
