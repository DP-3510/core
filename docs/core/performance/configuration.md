# Performance tuning configuration

`PerformanceTuningModule` (`core/modules/PerformanceTuningModule.java`) is the
app-level perf configuration POJO. It is built once at bootstrap by
`PerformanceTuningModuleBuilder`
(`builders/env/modules/PerformanceTuningModuleBuilder.java`) from `PERF_*`
environment variables through `LxEnvironmentInt.parseInt/parseLong/parseBoolean`,
and registered on `ModuleManager` via
`getPerformanceTuningModule()/setPerformanceTuningModule()`. The POJO is
immutable: `public final` fields, a no-arg constructor with defaults and
`ARE_SET=false`, and a full constructor with `ARE_SET=true`.

Every variable has a dedicated reference page under
[reference/configuration/variables/perf-module/](../../reference/configuration/variables/perf-module/) (indexed in
[reference/configuration/variables/README.md](../../reference/configuration/variables/README.md)); the tables below link each
variable and add the cross-variable rules that the per-var pages cannot show.

Do not confuse this surface with `PERFORMANCE_MODULE_STATS_LOG_*` — those two
variables belong to `PerformanceModule`, the display-layer stats-log config
([reference/configuration/variables/performance/](../../reference/configuration/variables/performance/)).

## CPU / worker ceilings

Served live through `LxPerformanceConstraintsInt`
(`PerformanceConstraintsModule`) and consumed by the execution resolver's
composed clamp — see [perf-module.md](perf-module.md#composed-clamp-core-orchestrates-perf-supplies-ceilings).

| Env var | Type | Default | Valid range / rule | Doc |
|---------|------|---------|--------------------|-----|
| `PERF_MAX_REAL_CORES` | int | `0` | `>= 0`; `0` = all available cores | [PERF_MAX_REAL_CORES](../../reference/configuration/variables/perf-module/PERF_MAX_REAL_CORES.md) |
| `PERF_RESERVED_CORES` | int | `0` | `>= 0`; effective ceiling = `min(MAX_REAL_CORES, AVAILABLE − RESERVED)` | [PERF_RESERVED_CORES](../../reference/configuration/variables/perf-module/PERF_RESERVED_CORES.md) |
| `PERF_MAX_WORKER_THREADS` | int | `0` | `>= 0`; `0` = unlimited; enforced tighten-only mid-run by the worker pool | [PERF_MAX_WORKER_THREADS](../../reference/configuration/variables/perf-module/PERF_MAX_WORKER_THREADS.md) |
| `PERF_DEFAULT_WORKER_PRIORITY` | int | `0` | JVM thread-priority hint for perf-managed workers (`0` = JVM default) | [PERF_DEFAULT_WORKER_PRIORITY](../../reference/configuration/variables/perf-module/PERF_DEFAULT_WORKER_PRIORITY.md) |

## Memory thresholds & pressure

Consumed by `MemoryManagerModule`'s sampler (`perf-memory-manager` thread,
cadence `PERF_MEMORY_PRESSURE_CHECK_INTERVAL_MS`) and the
`MemoryPressureMachine` — see [memory-management.md](memory-management.md).

| Env var | Type | Default | Valid range / rule | Doc |
|---------|------|---------|--------------------|-----|
| `PERF_HEAP_WARNING_PERCENT` | int | `75` | must be `< PERF_HEAP_CRITICAL_PERCENT` (builder rejects otherwise) | [PERF_HEAP_WARNING_PERCENT](../../reference/configuration/variables/perf-module/PERF_HEAP_WARNING_PERCENT.md) |
| `PERF_HEAP_CRITICAL_PERCENT` | int | `90` | heap % that enters `CRITICAL` pressure and triggers PRESSURE cleanup + adaptive input | [PERF_HEAP_CRITICAL_PERCENT](../../reference/configuration/variables/perf-module/PERF_HEAP_CRITICAL_PERCENT.md) |
| `PERF_NON_HEAP_WARNING_BYTES` | long | `0` | `0` disables the non-heap committed-bytes WARNING input | [PERF_NON_HEAP_WARNING_BYTES](../../reference/configuration/variables/perf-module/PERF_NON_HEAP_WARNING_BYTES.md) |
| `PERF_DIRECT_MEMORY_WARNING_BYTES` | long | `0` | `0` disables the direct-buffer (BufferPoolMXBean) WARNING input | [PERF_DIRECT_MEMORY_WARNING_BYTES](../../reference/configuration/variables/perf-module/PERF_DIRECT_MEMORY_WARNING_BYTES.md) |
| `PERF_MEMORY_PRESSURE_CHECK_INTERVAL_MS` | long | `5000` | must be `> 0` | [PERF_MEMORY_PRESSURE_CHECK_INTERVAL_MS](../../reference/configuration/variables/perf-module/PERF_MEMORY_PRESSURE_CHECK_INTERVAL_MS.md) |
| `PERF_ALLOCATION_RATE_WARNING_BYTES_PER_SEC` | long | `0` | `0` disables the allocation-rate WARNING input and the GC auto-request spike trigger | [PERF_ALLOCATION_RATE_WARNING_BYTES_PER_SEC](../../reference/configuration/variables/perf-module/PERF_ALLOCATION_RATE_WARNING_BYTES_PER_SEC.md) |

## Cleanup policy

Gate `MemoryManagerModule.requestCleanup(CleanupPoint, scopeId)` — see
[memory-management.md](memory-management.md#cleanup-points).

| Env var | Type | Default | Valid range / rule | Doc |
|---------|------|---------|--------------------|-----|
| `PERF_CLEANUP_AFTER_BATCH` | bool | `false` | enables the `AFTER_BATCH` cleanup point | [PERF_CLEANUP_AFTER_BATCH](../../reference/configuration/variables/perf-module/PERF_CLEANUP_AFTER_BATCH.md) |
| `PERF_CLEANUP_AFTER_TASK` | bool | `false` | enables the `AFTER_TASK` cleanup point | [PERF_CLEANUP_AFTER_TASK](../../reference/configuration/variables/perf-module/PERF_CLEANUP_AFTER_TASK.md) |
| `PERF_CLEANUP_AFTER_CYCLE` | bool | `false` | enables the `AFTER_CYCLE` cleanup point | [PERF_CLEANUP_AFTER_CYCLE](../../reference/configuration/variables/perf-module/PERF_CLEANUP_AFTER_CYCLE.md) |
| `PERF_CLEANUP_HEAP_PERCENT_THRESHOLD` | int | `80` | heap % required before `AFTER_*`/`MANUAL` cleanups act; `PRESSURE` bypasses it | [PERF_CLEANUP_HEAP_PERCENT_THRESHOLD](../../reference/configuration/variables/perf-module/PERF_CLEANUP_HEAP_PERCENT_THRESHOLD.md) |
| `PERF_EXPLICIT_GC_ENABLED` | bool | `false` | master permit for policy-driven `System.gc()` inside cleanup; still denied when the JVM runs `-XX:+DisableExplicitGC` | [PERF_EXPLICIT_GC_ENABLED](../../reference/configuration/variables/perf-module/PERF_EXPLICIT_GC_ENABLED.md) |
| `PERF_TEMP_RESOURCE_SWEEP_ENABLED` | bool | `true` | allows the temp-resource sweep action inside cleanup | [PERF_TEMP_RESOURCE_SWEEP_ENABLED](../../reference/configuration/variables/perf-module/PERF_TEMP_RESOURCE_SWEEP_ENABLED.md) |

## GC policy

Consumed by `GcControllerModule` — see [gc-control.md](gc-control.md).

| Env var | Type | Default | Valid range / rule | Doc |
|---------|------|---------|--------------------|-----|
| `PERF_GC_MONITOR_ENABLED` | bool | `true` | coordinator gate: `false` → the GC engine never starts (no threads) | [PERF_GC_MONITOR_ENABLED](../../reference/configuration/variables/perf-module/PERF_GC_MONITOR_ENABLED.md) |
| `PERF_GC_NOTIFICATION_ENABLED` | bool | `true` | `false` → no `GarbageCollectionNotificationInfo` listeners; monitoring continues on MXBean counters only | [PERF_GC_NOTIFICATION_ENABLED](../../reference/configuration/variables/perf-module/PERF_GC_NOTIFICATION_ENABLED.md) |
| `PERF_GC_AUTO_REQUEST_ENABLED` | bool | `false` | permits automatic GC requests; automatic triggers also need `PERF_EXPLICIT_GC_ENABLED=true` | [PERF_GC_AUTO_REQUEST_ENABLED](../../reference/configuration/variables/perf-module/PERF_GC_AUTO_REQUEST_ENABLED.md) |
| `PERF_GC_AUTO_REQUEST_HEAP_PERCENT` | int | `85` | heap % that satisfies the automatic trigger; `<= 0` disables this trigger | [PERF_GC_AUTO_REQUEST_HEAP_PERCENT](../../reference/configuration/variables/perf-module/PERF_GC_AUTO_REQUEST_HEAP_PERCENT.md) |
| `PERF_GC_REQUEST_COOLDOWN_MS` | long | `60000` | must be `> 0` when `PERF_GC_AUTO_REQUEST_ENABLED=true` | [PERF_GC_REQUEST_COOLDOWN_MS](../../reference/configuration/variables/perf-module/PERF_GC_REQUEST_COOLDOWN_MS.md) |
| `PERF_GC_REQUEST_MAX_PER_WINDOW` | int | `3` | max allowed requests per rolling window (`PERF_MONITOR_INTERVAL_MS × 60`, floored at 60 s); `<= 0` disables the window limit | [PERF_GC_REQUEST_MAX_PER_WINDOW](../../reference/configuration/variables/perf-module/PERF_GC_REQUEST_MAX_PER_WINDOW.md) |
| `PERF_GC_PAUSE_WARNING_MS` | long | `0` | `0` disables; warn on GC pauses longer than this | [PERF_GC_PAUSE_WARNING_MS](../../reference/configuration/variables/perf-module/PERF_GC_PAUSE_WARNING_MS.md) |

## Adaptive policy engine

Consumed by `AdaptivePolicyEngineModule` — see
[adaptive-policy.md](adaptive-policy.md). `PERF_ADAPTIVE_ENABLED` is the
coordinator gate and defaults **OFF**.

| Env var | Type | Default | Valid range / rule | Doc |
|---------|------|---------|--------------------|-----|
| `PERF_ADAPTIVE_ENABLED` | bool | `false` | master switch; `false` → engine never starts | [PERF_ADAPTIVE_ENABLED](../../reference/configuration/variables/perf-module/PERF_ADAPTIVE_ENABLED.md) |
| `PERF_ADAPTIVE_CHECK_INTERVAL_MS` | long | `10000` | must be `> 0` when enabled | [PERF_ADAPTIVE_CHECK_INTERVAL_MS](../../reference/configuration/variables/perf-module/PERF_ADAPTIVE_CHECK_INTERVAL_MS.md) |
| `PERF_ADAPTIVE_HEAP_HIGH_PERCENT` | int | `85` | must be `> PERF_ADAPTIVE_HEAP_LOW_PERCENT` | [PERF_ADAPTIVE_HEAP_HIGH_PERCENT](../../reference/configuration/variables/perf-module/PERF_ADAPTIVE_HEAP_HIGH_PERCENT.md) |
| `PERF_ADAPTIVE_HEAP_LOW_PERCENT` | int | `60` | lower bound of the hysteresis band | [PERF_ADAPTIVE_HEAP_LOW_PERCENT](../../reference/configuration/variables/perf-module/PERF_ADAPTIVE_HEAP_LOW_PERCENT.md) |
| `PERF_ADAPTIVE_MAX_STEP_PERCENT` | int | `25` | max single-step adjustment magnitude, % of current value | [PERF_ADAPTIVE_MAX_STEP_PERCENT](../../reference/configuration/variables/perf-module/PERF_ADAPTIVE_MAX_STEP_PERCENT.md) |
| `PERF_ADAPTIVE_COOLDOWN_MS` | long | `30000` | must be `> 0` when enabled; min interval between emissions per target | [PERF_ADAPTIVE_COOLDOWN_MS](../../reference/configuration/variables/perf-module/PERF_ADAPTIVE_COOLDOWN_MS.md) |
| `PERF_ADAPTIVE_STABILIZATION_SAMPLES` | int | `3` | consecutive same-side out-of-band readings required before acting; `< 1` clamps to 1 | [PERF_ADAPTIVE_STABILIZATION_SAMPLES](../../reference/configuration/variables/perf-module/PERF_ADAPTIVE_STABILIZATION_SAMPLES.md) |
| `PERF_ADAPTIVE_MAX_SCHEDULING_DELAY_MILLIS` | long | `30000` | must be `>= 100` (the `SCHEDULING_DELAY` seed) — validated **independently of `PERF_ADAPTIVE_ENABLED`**; upper bound for adaptive delay suggestions (engine emission ceiling) AND the applied clamp (`LxPerformanceConstraintsInt.getAdaptiveMaxSchedulingDelayMillis()`) | [PERF_ADAPTIVE_MAX_SCHEDULING_DELAY_MILLIS](../../reference/configuration/variables/perf-module/PERF_ADAPTIVE_MAX_SCHEDULING_DELAY_MILLIS.md) |

## Monitoring / metrics persistence

Consumed by `PerfMetricsRegistryModule` + `PerfMetricsPersistenceModule` —
see [metrics-and-persistence.md](metrics-and-persistence.md). `PERF_WORKLOAD_METRICS_ENABLED`
is the coordinator gate for the metrics engine (default **ON**); the memory
sampler has no enable flag and always runs.

| Env var | Type | Default | Valid range / rule | Doc |
|---------|------|---------|--------------------|-----|
| `PERF_MONITOR_INTERVAL_MS` | long | `1000` | must be `> 0`; also scales the GC request window (`× 60`, min 60 s) | [PERF_MONITOR_INTERVAL_MS](../../reference/configuration/variables/perf-module/PERF_MONITOR_INTERVAL_MS.md) |
| `PERF_METRICS_HISTORY_WINDOW` | int | `300` | rolling `PerfSample` history retained per metric source | [PERF_METRICS_HISTORY_WINDOW](../../reference/configuration/variables/perf-module/PERF_METRICS_HISTORY_WINDOW.md) |
| `PERF_WORKLOAD_METRICS_ENABLED` | bool | `true` | coordinator gate: `false` → the metrics engine never starts | [PERF_WORKLOAD_METRICS_ENABLED](../../reference/configuration/variables/perf-module/PERF_WORKLOAD_METRICS_ENABLED.md) |
| `PERF_WORKLOAD_METRICS_FILE_LOG_ENABLED` | bool | `false` | `true` → throttled `[perf-metrics]`/`[perf-workload]` lines into file log + session capture; `false` → zero writes | [PERF_WORKLOAD_METRICS_FILE_LOG_ENABLED](../../reference/configuration/variables/perf-module/PERF_WORKLOAD_METRICS_FILE_LOG_ENABLED.md) |
| `PERF_WORKLOAD_METRICS_FILE_LOG_INTERVAL_MS` | long | `60000` | must be `> 0` when file log enabled | [PERF_WORKLOAD_METRICS_FILE_LOG_INTERVAL_MS](../../reference/configuration/variables/perf-module/PERF_WORKLOAD_METRICS_FILE_LOG_INTERVAL_MS.md) |

## Builder validation summary

`PerformanceTuningModuleBuilder` rejects the build (`ProcessingResult.error`)
when:

- `PERF_HEAP_WARNING_PERCENT >= PERF_HEAP_CRITICAL_PERCENT`;
- `PERF_ADAPTIVE_HEAP_LOW_PERCENT >= PERF_ADAPTIVE_HEAP_HIGH_PERCENT`;
- `PERF_MEMORY_PRESSURE_CHECK_INTERVAL_MS <= 0` or `PERF_MONITOR_INTERVAL_MS <= 0`;
- `PERF_ADAPTIVE_ENABLED=true` and either `PERF_ADAPTIVE_CHECK_INTERVAL_MS <= 0`
  or `PERF_ADAPTIVE_COOLDOWN_MS <= 0`;
- `PERF_GC_AUTO_REQUEST_ENABLED=true` and `PERF_GC_REQUEST_COOLDOWN_MS <= 0`;
- `PERF_ADAPTIVE_MAX_SCHEDULING_DELAY_MILLIS < 100` (always — not gated on
  `PERF_ADAPTIVE_ENABLED`);
- `PERF_WORKLOAD_METRICS_FILE_LOG_ENABLED=true` and
  `PERF_WORKLOAD_METRICS_FILE_LOG_INTERVAL_MS <= 0`.

Absent or empty env values fall back to the defaults above — the module is
always usable, and engine modules degrade to `PerformanceTuningModule`
defaults when no tuning module is registered.

**Reload note for `PERF_ADAPTIVE_MAX_SCHEDULING_DELAY_MILLIS`:** the value is
a build-time latch on `PerformanceTuningModule`. The *applied* clamp is hot —
`PerformanceConstraintsModule.getAdaptiveMaxSchedulingDelayMillis()` re-reads
the **registered** tuning module per call, so a `$ rb-modules` rebuild takes
effect on the next directive application/read. The engine's *emission*
ceiling, however, reads the tuning module instance latched at perf-plane
assembly (`AdaptivePolicyEngineModule` is constructed with it), so emitted
`SCHEDULING_DELAY` suggestions keep the old ceiling until the perf plane is
re-assembled (restart). Both directions stay safe: the applier clamp is the
enforcement bound regardless of what the engine emits.

**Last verified:** 2.0.0 — 2026-12-23
