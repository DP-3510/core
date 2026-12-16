# Example: environment configuration

A conservative batch-app setup: bounded workers, early memory warnings,
cleanup after each cycle, GC monitoring on, adaptive engine and metrics file
logging on for diagnostics.

```bash
# CPU / worker ceilings — cap the app at 4 real cores, keep 1 for the OS,
# and never exceed 8 perf-managed worker threads.
export PERF_MAX_REAL_CORES=4
export PERF_RESERVED_CORES=1
export PERF_MAX_WORKER_THREADS=8
export PERF_DEFAULT_WORKER_PRIORITY=5

# Memory pressure — warn early, act before the JVM thrashes.
export PERF_HEAP_WARNING_PERCENT=70
export PERF_HEAP_CRITICAL_PERCENT=85
export PERF_NON_HEAP_WARNING_BYTES=536870912        # 512 MiB
export PERF_DIRECT_MEMORY_WARNING_BYTES=268435456   # 256 MiB
export PERF_MEMORY_PRESSURE_CHECK_INTERVAL_MS=5000
export PERF_ALLOCATION_RATE_WARNING_BYTES_PER_SEC=104857600  # 100 MiB/s

# Cleanup — evaluate after every cycle, sweep temp resources, allow
# policy-driven GC only through the GC-controller verdict.
export PERF_CLEANUP_AFTER_CYCLE=true
export PERF_CLEANUP_HEAP_PERCENT_THRESHOLD=75
export PERF_EXPLICIT_GC_ENABLED=true
export PERF_TEMP_RESOURCE_SWEEP_ENABLED=true

# GC policy — monitor + notifications on; automatic requests allowed but
# rate-limited (cooldown 60 s, max 3 per ~60 s window).
export PERF_GC_MONITOR_ENABLED=true
export PERF_GC_NOTIFICATION_ENABLED=true
export PERF_GC_AUTO_REQUEST_ENABLED=true
export PERF_GC_AUTO_REQUEST_HEAP_PERCENT=80
export PERF_GC_REQUEST_COOLDOWN_MS=60000
export PERF_GC_REQUEST_MAX_PER_WINDOW=3
export PERF_GC_PAUSE_WARNING_MS=500

# Adaptive engine — ON for this example; bounded to ±25 % steps with a
# 30 s cooldown and 3-sample stabilization inside the 60–80 % band.
export PERF_ADAPTIVE_ENABLED=true
export PERF_ADAPTIVE_CHECK_INTERVAL_MS=10000
export PERF_ADAPTIVE_HEAP_LOW_PERCENT=60
export PERF_ADAPTIVE_HEAP_HIGH_PERCENT=80
export PERF_ADAPTIVE_MAX_STEP_PERCENT=25
export PERF_ADAPTIVE_COOLDOWN_MS=30000
export PERF_ADAPTIVE_STABILIZATION_SAMPLES=3

# Metrics — headless collector at 1 s cadence, 5-minute history, throttled
# persistence every 60 s into info.log/core.log + session capture.
export PERF_MONITOR_INTERVAL_MS=1000
export PERF_METRICS_HISTORY_WINDOW=300
export PERF_WORKLOAD_METRICS_ENABLED=true
export PERF_WORKLOAD_METRICS_FILE_LOG_ENABLED=true
export PERF_WORKLOAD_METRICS_FILE_LOG_INTERVAL_MS=60000
```

Validation reminders: `PERF_HEAP_WARNING_PERCENT` must stay below
`PERF_HEAP_CRITICAL_PERCENT`, `PERF_ADAPTIVE_HEAP_LOW_PERCENT` below
`PERF_ADAPTIVE_HEAP_HIGH_PERCENT`, and the interval/cooldown variables must
be `> 0` when their feature is enabled — the builder rejects the config
otherwise. See [configuration.md](../configuration.md) for the full
surface and [reference/configuration/variables/perf-module/](../../../reference/configuration/variables/perf-module/) for
per-variable reference pages.

Minimal "monitoring only" alternative — everything else at defaults:

```bash
export PERF_WORKLOAD_METRICS_ENABLED=true   # default; headless collector on
# PERF_ADAPTIVE_ENABLED stays false; PERF_EXPLICIT_GC_ENABLED stays false.
```

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
