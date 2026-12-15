# Performance tuning

Core's perf-module (`io.github.dp3510.core.modules.perf`) tunes runtime performance
beyond what the `tools/performance` monitor displays: memory-pressure tracking, GC
policy gating, an adaptive engine that retunes workload concurrency, and headless
workload-metrics persistence. Everything is configured through optional
`PERF_*` environment variables; per-workload runtime overrides ride on
`WorkloadPerformanceProfile`.

This page is the entry point — the full reference lives in the
[performance/](../performance/) section.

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
enumerated in [../performance/configuration.md](../performance/configuration.md) and
one-per-file under [../arguments/perf-module/](../arguments/perf-module/).

## Per-workload overrides

App-level env vars set the ceilings; individual workloads can tighten them at runtime
through `WorkloadPerformanceProfile` (task > workload > defaults > ceilings
resolution). See
[../performance/workload-profiles.md](../performance/workload-profiles.md) and the
[workload-profile example](../performance/examples/workload-profile.md).

## Operating it

- **GC on demand** — `$ gc` issues an unconditional GC request regardless of policy
  gates; see [../performance/gc-control.md](../performance/gc-control.md).
- **Stats display** — `$ prf-stats` prints the perf-module stats sections; see
  [../performance/metrics-and-persistence.md](../performance/metrics-and-persistence.md).
- **Memory pressure & cleanup** — see
  [../performance/memory-management.md](../performance/memory-management.md).
- **Adaptive policy** — see
  [../performance/adaptive-policy.md](../performance/adaptive-policy.md).

## Not the same as the monitor

`tools/performance`'s `PerformanceMonitorModule` (live metrics row, `$ prf-stats` VM
snapshot, `PERFORMANCE_MODULE_*` stats-log vars) is a separate, display-only
surface. Its contract is [../components/PerformanceMonitorModule.md](../components/PerformanceMonitorModule.md);
its two env vars live under [../arguments/performance/](../arguments/performance/).
The perf-module does not depend on it and vice versa.
