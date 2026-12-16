# Performance tuning

Core's perf-module (`io.github.dp3510.core.modules.perf`) tunes runtime performance
beyond what the `tools/performance` monitor displays: memory-pressure tracking, GC
policy gating, an adaptive engine that retunes workload concurrency, and headless
workload-metrics persistence. Everything is configured through optional
`PERF_*` environment variables; per-workload runtime overrides ride on
`WorkloadPerformanceProfile`.

This page is the entry point — the full reference lives in the
[core/performance/](../core/performance/) section.

## Minimal setup

No configuration is required: all `PERF_*` variables are optional and fall back to
documented defaults. A typical tuned environment looks like:

```bash
# CPU ceilings — cap worker fan-out to real cores minus reserved headroom
export PERF_MAX_REAL_CORES=8
export PERF_RESERVED_CORES=1
export PERF_MAX_WORKER_THREADS=0        # 0 = derive from the ceilings above

# Memory pressure — warn at 75%, act critically at 90% of heap
export PERF_HEAP_WARNING_PERCENT=75
export PERF_HEAP_CRITICAL_PERCENT=90

# GC policy — monitor on, auto-request off until you trust the gates
export PERF_GC_MONITOR_ENABLED=true
export PERF_GC_AUTO_REQUEST_ENABLED=false

# Adaptive engine — opt-in; retunes CONCURRENCY and BATCH_SIZE only
export PERF_ADAPTIVE_ENABLED=false
```

Every variable — type, default, valid range, and the builder validation gates — is
enumerated in [core/performance/configuration.md](../core/performance/configuration.md) and
one-per-file under [reference/configuration/variables/perf-module/](../reference/configuration/variables/perf-module/).

## Per-workload overrides

App-level env vars set the ceilings; individual workloads can tighten them at runtime
through `WorkloadPerformanceProfile` (task > workload > defaults > ceilings
resolution). See
[core/performance/workload-profiles.md](../core/performance/workload-profiles.md) and the
[workload-profile example](../core/performance/examples/workload-profile.md).

## Operating it

- **GC on demand** — `$ gc` issues an unconditional GC request regardless of policy
  gates; see [core/performance/gc-control.md](../core/performance/gc-control.md).
- **Stats display** — `$ prf-stats` prints the perf-module stats sections; see
  [core/performance/metrics-and-persistence.md](../core/performance/metrics-and-persistence.md).
- **Memory pressure & cleanup** — see
  [core/performance/memory-management.md](../core/performance/memory-management.md).
- **Adaptive policy** — see
  [core/performance/adaptive-policy.md](../core/performance/adaptive-policy.md).

## Not the same as the monitor

`tools/performance`'s `PerformanceMonitorModule` (live metrics row, `$ prf-stats` VM
snapshot, `PERFORMANCE_MODULE_*` stats-log vars) is a separate, display-only
surface. Its contract is [core/performance/PerformanceMonitorModule.md](../core/performance/PerformanceMonitorModule.md);
its two env vars live under [reference/configuration/variables/performance/](../reference/configuration/variables/performance/).
The perf-module does not depend on it and vice versa.
**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
