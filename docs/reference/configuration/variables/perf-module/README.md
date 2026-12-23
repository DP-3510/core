# Performance tuning variables (`PERF_*`)

One file per environment variable consumed by `PerformanceTuningModuleBuilder` — the
app-level performance-tuning surface (`PerformanceTuningModule` in
`io.github.dp3510.core.modules`, consumed by the `io.github.dp3510.core.modules.perf` engine).
All 37
variables are optional; missing or empty values fall back to the documented defaults.

The canonical index with types, defaults, and cross-variable validation gates is the
["Performance tuning configuration" section of ../README.md](../README.md); this page
is the directory-level map of the same files.

## Module selection

| Variable | File |
|----------|------|
| `PERF_MODULE_IS_CUSTOM` | [PERF_MODULE_IS_CUSTOM.md](PERF_MODULE_IS_CUSTOM.md) |

## CPU / worker ceilings

| Variable | File |
|----------|------|
| `PERF_MAX_REAL_CORES` | [PERF_MAX_REAL_CORES.md](PERF_MAX_REAL_CORES.md) |
| `PERF_RESERVED_CORES` | [PERF_RESERVED_CORES.md](PERF_RESERVED_CORES.md) |
| `PERF_MAX_WORKER_THREADS` | [PERF_MAX_WORKER_THREADS.md](PERF_MAX_WORKER_THREADS.md) |
| `PERF_DEFAULT_WORKER_PRIORITY` | [PERF_DEFAULT_WORKER_PRIORITY.md](PERF_DEFAULT_WORKER_PRIORITY.md) |

## Memory thresholds & pressure

| Variable | File |
|----------|------|
| `PERF_HEAP_WARNING_PERCENT` | [PERF_HEAP_WARNING_PERCENT.md](PERF_HEAP_WARNING_PERCENT.md) |
| `PERF_HEAP_CRITICAL_PERCENT` | [PERF_HEAP_CRITICAL_PERCENT.md](PERF_HEAP_CRITICAL_PERCENT.md) |
| `PERF_NON_HEAP_WARNING_BYTES` | [PERF_NON_HEAP_WARNING_BYTES.md](PERF_NON_HEAP_WARNING_BYTES.md) |
| `PERF_DIRECT_MEMORY_WARNING_BYTES` | [PERF_DIRECT_MEMORY_WARNING_BYTES.md](PERF_DIRECT_MEMORY_WARNING_BYTES.md) |
| `PERF_MEMORY_PRESSURE_CHECK_INTERVAL_MS` | [PERF_MEMORY_PRESSURE_CHECK_INTERVAL_MS.md](PERF_MEMORY_PRESSURE_CHECK_INTERVAL_MS.md) |
| `PERF_ALLOCATION_RATE_WARNING_BYTES_PER_SEC` | [PERF_ALLOCATION_RATE_WARNING_BYTES_PER_SEC.md](PERF_ALLOCATION_RATE_WARNING_BYTES_PER_SEC.md) |

## Cleanup policy

| Variable | File |
|----------|------|
| `PERF_CLEANUP_AFTER_BATCH` | [PERF_CLEANUP_AFTER_BATCH.md](PERF_CLEANUP_AFTER_BATCH.md) |
| `PERF_CLEANUP_AFTER_TASK` | [PERF_CLEANUP_AFTER_TASK.md](PERF_CLEANUP_AFTER_TASK.md) |
| `PERF_CLEANUP_AFTER_CYCLE` | [PERF_CLEANUP_AFTER_CYCLE.md](PERF_CLEANUP_AFTER_CYCLE.md) |
| `PERF_CLEANUP_HEAP_PERCENT_THRESHOLD` | [PERF_CLEANUP_HEAP_PERCENT_THRESHOLD.md](PERF_CLEANUP_HEAP_PERCENT_THRESHOLD.md) |
| `PERF_EXPLICIT_GC_ENABLED` | [PERF_EXPLICIT_GC_ENABLED.md](PERF_EXPLICIT_GC_ENABLED.md) |
| `PERF_TEMP_RESOURCE_SWEEP_ENABLED` | [PERF_TEMP_RESOURCE_SWEEP_ENABLED.md](PERF_TEMP_RESOURCE_SWEEP_ENABLED.md) |

## GC policy

| Variable | File |
|----------|------|
| `PERF_GC_MONITOR_ENABLED` | [PERF_GC_MONITOR_ENABLED.md](PERF_GC_MONITOR_ENABLED.md) |
| `PERF_GC_NOTIFICATION_ENABLED` | [PERF_GC_NOTIFICATION_ENABLED.md](PERF_GC_NOTIFICATION_ENABLED.md) |
| `PERF_GC_AUTO_REQUEST_ENABLED` | [PERF_GC_AUTO_REQUEST_ENABLED.md](PERF_GC_AUTO_REQUEST_ENABLED.md) |
| `PERF_GC_AUTO_REQUEST_HEAP_PERCENT` | [PERF_GC_AUTO_REQUEST_HEAP_PERCENT.md](PERF_GC_AUTO_REQUEST_HEAP_PERCENT.md) |
| `PERF_GC_REQUEST_COOLDOWN_MS` | [PERF_GC_REQUEST_COOLDOWN_MS.md](PERF_GC_REQUEST_COOLDOWN_MS.md) |
| `PERF_GC_REQUEST_MAX_PER_WINDOW` | [PERF_GC_REQUEST_MAX_PER_WINDOW.md](PERF_GC_REQUEST_MAX_PER_WINDOW.md) |
| `PERF_GC_PAUSE_WARNING_MS` | [PERF_GC_PAUSE_WARNING_MS.md](PERF_GC_PAUSE_WARNING_MS.md) |

## Adaptive policy engine

| Variable | File |
|----------|------|
| `PERF_ADAPTIVE_ENABLED` | [PERF_ADAPTIVE_ENABLED.md](PERF_ADAPTIVE_ENABLED.md) |
| `PERF_ADAPTIVE_CHECK_INTERVAL_MS` | [PERF_ADAPTIVE_CHECK_INTERVAL_MS.md](PERF_ADAPTIVE_CHECK_INTERVAL_MS.md) |
| `PERF_ADAPTIVE_HEAP_HIGH_PERCENT` | [PERF_ADAPTIVE_HEAP_HIGH_PERCENT.md](PERF_ADAPTIVE_HEAP_HIGH_PERCENT.md) |
| `PERF_ADAPTIVE_HEAP_LOW_PERCENT` | [PERF_ADAPTIVE_HEAP_LOW_PERCENT.md](PERF_ADAPTIVE_HEAP_LOW_PERCENT.md) |
| `PERF_ADAPTIVE_MAX_STEP_PERCENT` | [PERF_ADAPTIVE_MAX_STEP_PERCENT.md](PERF_ADAPTIVE_MAX_STEP_PERCENT.md) |
| `PERF_ADAPTIVE_COOLDOWN_MS` | [PERF_ADAPTIVE_COOLDOWN_MS.md](PERF_ADAPTIVE_COOLDOWN_MS.md) |
| `PERF_ADAPTIVE_STABILIZATION_SAMPLES` | [PERF_ADAPTIVE_STABILIZATION_SAMPLES.md](PERF_ADAPTIVE_STABILIZATION_SAMPLES.md) |
| `PERF_ADAPTIVE_MAX_SCHEDULING_DELAY_MILLIS` | [PERF_ADAPTIVE_MAX_SCHEDULING_DELAY_MILLIS.md](PERF_ADAPTIVE_MAX_SCHEDULING_DELAY_MILLIS.md) |

## Monitoring / metrics persistence

| Variable | File |
|----------|------|
| `PERF_MONITOR_INTERVAL_MS` | [PERF_MONITOR_INTERVAL_MS.md](PERF_MONITOR_INTERVAL_MS.md) |
| `PERF_METRICS_HISTORY_WINDOW` | [PERF_METRICS_HISTORY_WINDOW.md](PERF_METRICS_HISTORY_WINDOW.md) |
| `PERF_WORKLOAD_METRICS_ENABLED` | [PERF_WORKLOAD_METRICS_ENABLED.md](PERF_WORKLOAD_METRICS_ENABLED.md) |
| `PERF_WORKLOAD_METRICS_FILE_LOG_ENABLED` | [PERF_WORKLOAD_METRICS_FILE_LOG_ENABLED.md](PERF_WORKLOAD_METRICS_FILE_LOG_ENABLED.md) |
| `PERF_WORKLOAD_METRICS_FILE_LOG_INTERVAL_MS` | [PERF_WORKLOAD_METRICS_FILE_LOG_INTERVAL_MS.md](PERF_WORKLOAD_METRICS_FILE_LOG_INTERVAL_MS.md) |

## Related surfaces

- [core/performance/README.md](../../../../core/performance/README.md) — the feature
  documentation set that consumes these values (policies, memory/GC, adaptive
  engine, metrics), including
  [core/performance/configuration.md](../../../../core/performance/configuration.md), the grouped env-var
  narrative with validation gates.
- [core/performance/workload-profiles.md](../../../../core/performance/workload-profiles.md)
  documents the **per-workload runtime** configuration plane
  (`WorkloadPerformanceProfile`), which is programmatic and does not use env vars.
- The sibling directory [performance/](../performance/) holds the two
  `PERFORMANCE_MODULE_*` stats-log variables of the `tools/performance` monitor —
  a different module; see [README.md](../README.md) "Performance configuration".

**Last verified:** 2.0.0 — 2026-12-23
