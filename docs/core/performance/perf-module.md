# Performance module (perf-module)

The perf-module is the core performance-policy plane: it owns **policies**
(memory pressure, cleanup, GC requests, adaptive adjustments, metrics
collection) while the execution engine owns **orchestration** (workloads,
tasks, worker pools). The execution engine never calls `System.gc()`, never
reads MXBeans for decisions, and never computes thresholds — it calls the
`Lx*Int` contracts below. The perf plane is replaceable: a custom
`ModuleManager.replaceModule`/`addModule` implementation can substitute any
engine without touching the Core contracts.

It is distinct from two neighbours that are easy to confuse:

| Name | Role |
|------|------|
| `PerformanceTuningModule` (`modules/PerformanceTuningModule.java`) | App-level perf **configuration** POJO — all `PERF_*` variables, immutable, `ARE_SET` flag. Built by `PerformanceTuningModuleBuilder`. |
| `PerformanceModule` (`modules/PerformanceModule.java`, REN-01 mapping of the old `PerformanceConfigurations`) | Display-layer stats-log config only — `PERFORMANCE_MODULE_STATS_LOG_*` variables; see [reference/configuration/variables/performance/](../../reference/configuration/variables/performance/). |
| `PerformanceMonitorModule` (`tools/performance/`) | Interactive footer renderer — the **display** layer; reads snapshots, never collects policy. See [PerformanceMonitorModule.md](PerformanceMonitorModule.md). |

## Module layout

All runtime engines live under `core/modules/perf/` and implement role
contracts from the `core/interfaces/` role subpackages:

| Module | Contract | Responsibility |
|--------|----------|----------------|
| `PerfCoordinatorModule` | `LxPerfModuleInt` | Umbrella lifecycle owner — starts/stops the four engines in dependency order |
| `PerfMetricsRegistryModule` | `LxPerfMetricsInt` | Headless metrics collector: JVM sampling, bounded history, per-workload metric series |
| `MemoryManagerModule` | `LxMemoryManagementInt` | MXBean capture, allocation rate, pressure state machine, scope registry, temp-resource registry, cleanup pipeline |
| `GcControllerModule` | `LxGcMonitoringInt` | GC counters, notification listener, rolling GC stats, explicit-GC request policy |
| `AdaptivePolicyEngineModule` | `LxAdaptivePolicyInt` | Metric-driven bounded adjustment directives for all five targets (default OFF); pushes to the execution-plane `AdaptiveDirectiveApplierModule` — see [adaptive-policy.md](adaptive-policy.md) |
| `PerformanceConstraintsModule` | `LxPerformanceConstraintsInt` | Live read of the app-level perf ceilings for the execution resolver and worker pool |
| `PerfMetricsFacade` / `NullPerfMetrics` | — | Engine-facing reporting facade; degrades to no-ops when the perf plane is absent |

`PerfCoordinatorModule.start()` resolves engines live from the `ModuleManager`
typed-module slots in dependency order — **metrics → memory → GC → adaptive** —
and `stop()` walks the started list in reverse. Each engine is started only
when its config gate is enabled; disabled engines never spawn threads.
`start()` is re-entrant so engines registered later by assembly steps are
picked up on the next call. Engines implement `LxStartableInt`/`LxStoppableInt`
to participate; an engine without them is skipped with a warning.

Daemon scheduler threads (all `daemon=true`, single-threaded scheduled
executors):

| Thread name | Module | Cadence |
|-------------|--------|---------|
| `perf-metrics-registry` | `PerfMetricsRegistryModule` | `PERF_MONITOR_INTERVAL_MS` (default 1000 ms) |
| `perf-memory-manager` | `MemoryManagerModule` | `PERF_MEMORY_PRESSURE_CHECK_INTERVAL_MS` (default 5000 ms) |
| `perf-gc-controller` | `GcControllerModule` | stats tick; GC notifications are event-driven |
| `perf-adaptive-engine` | `AdaptivePolicyEngineModule` | `PERF_ADAPTIVE_CHECK_INTERVAL_MS` (default 10000 ms) |

The GC notification listener is **not** a scheduler thread — MXBean
notifications arrive on the MXBean server thread and append to a bounded ring
buffer under a short lock.

## Contract surface

| Contract | Role | Consumers |
|----------|------|-----------|
| `LxPerformanceConstraintsInt` | Live perf ceilings: `getMaxWorkerThreads()`, `getMaxRealCores()`, `getReservedCores()`, `getDefaultWorkerPriority()` (`0` = unlimited for the first three), `getAdaptiveMaxSchedulingDelayMillis()` (`<= 0` = unconstrained → consumer built-in cap; additive `default` method, backed by `PERF_ADAPTIVE_MAX_SCHEDULING_DELAY_MILLIS` re-read live per call) | EXE-05 resolver, EXE-07 worker pool (`acquirePermit` tighten-only mid-run), adaptive engine, adaptive-directive applier |
| `LxMemoryManagementInt` | Memory samples, pressure state, scope begin/end, `requestCleanup(CleanupPoint, scopeId)`, temp-resource registry | execution engine, adaptive engine, stats commands |
| `LxGcMonitoringInt` | `fetchGcStatsSnapshot()`, `evaluateGcRequest(GcRequestContext)`, explicit-GC-disabled flag | memory cleanup pipeline, adaptive engine, `$ prf-stats` |
| `LxAdaptivePolicyInt` | `fetchActiveDirectives(scopeId)` pull + `registerDirectiveConsumer` push (at most one consumer) | push → `AdaptiveDirectiveApplierModule` (execution plane, sole consumer — see [adaptive-policy.md](adaptive-policy.md)); pull → `$ prf-stats` diagnostics |
| `LxPerfMetricsInt` | Workload/task metric recording + snapshot queries | execution engine reports via `PerfMetricsFacade`, stats commands read |
| `LxWorkloadPerformanceProfileInt` | Per-workload runtime performance hints | execution resolver composes, perf-module interprets — see [workload-profiles.md](workload-profiles.md) |

## Composed clamp (Core orchestrates, perf supplies ceilings)

For every limit-type perf value the effective setting is the strictest of
three planes — no plane can raise another's ceiling:

```text
effective = min( executionCeiling, perfCeiling, workloadRequest )
```

Concretely: `min(EXECUTION_MODULE_MAX_CONCURRENCY,
PERF_MAX_WORKER_THREADS, profile.requestedConcurrency)` and the equivalent
for cores (`PERF_MAX_REAL_CORES` minus `PERF_RESERVED_CORES`). Non-positive
inputs mean "unconstrained" and normalize to `MAX_VALUE` before the `min`
(`WorkloadPerformanceProfile.applyComposedClamp`).

**Enforcement point is the execution resolver** (`ExecutionProfileResolverModule`,
EXE-05) — it re-clamps at apply time. perf-module's role is only to *serve*
the ceilings through `LxPerformanceConstraintsInt`; the worker pool
re-reads them at `acquirePermit` so a lowered ceiling takes effect
immediately while a raised ceiling never exceeds the workload-start value
until the next resolution cycle. Boolean safety switches always win
unconditionally.

## Lifecycle and headless operation

- Assembly happens in `ModuleBuilderControllerModule.assemblePerfModuleWithResult`
  after config build, before the STARTED milestone; the coordinator is
  registered as the `LxPerfModuleInt` typed module and stopped by
  `ShutdownControllerModule` before file logging.
- The metrics collector is **headless by design**: it never touches console
  APIs, takes no metrics-row lease, and keeps running while the app is
  stopped-but-alive for diagnostics. Display (`$ prf-stats`, footer) is
  optional and independent — see
  [metrics-and-persistence.md](metrics-and-persistence.md#display-integration).
- All periodic work emits progress/nested terminal progress sessions where
  observable, per the global progress rule; high-frequency metric recording
  uses quiet `ProcessingResult` paths (`successWithoutOutput`) so per-element
  calls never spam the log.

## Pages in this section

| Page | Covers |
|------|--------|
| [configuration.md](configuration.md) | Every `PERF_*` variable: type, default, valid range, validation, per-var doc links |
| [memory-management.md](memory-management.md) | MXBean capture, pressure state machine, scope + temp-resource registries, cleanup points |
| [gc-control.md](gc-control.md) | GC monitoring, notifications, stats snapshot, explicit-GC request policy, `$ gc` |
| [adaptive-policy.md](adaptive-policy.md) | Hysteresis band, stabilization, cooldown, directives, oscillation freeze |
| [metrics-and-persistence.md](metrics-and-persistence.md) | Headless collector, workload series, file/session persistence, display integration |
| [workload-profiles.md](workload-profiles.md) | `WorkloadPerformanceProfile` fields, resolution order, per-workload runtime config |
| [examples/](examples/) | Copy-paste variables and workload-profile examples |

Per-variable reference pages live under
[reference/configuration/variables/perf-module/](../../reference/configuration/variables/perf-module/) (indexed from
[reference/configuration/variables/README.md](../../reference/configuration/variables/README.md)); this section explains how
the variables interact, it does not repeat the per-var tables.

**Last verified:** 2.0.0 — 2026-12-30
