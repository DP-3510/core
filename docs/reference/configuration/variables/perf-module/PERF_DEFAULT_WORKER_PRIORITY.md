# PERF_DEFAULT_WORKER_PRIORITY

## Name

`PERF_DEFAULT_WORKER_PRIORITY`

## Type

**Int** — missing or empty values fall back to the default.

## Category

Performance tuning configuration (`PerformanceTuningModule`, env prefix `PERF_`).

## Required when

Optional.

## Default

`0`

## Purpose

Base scheduling priority hint for performance-managed workers. JVM thread priorities are advisory only. `0` means no explicit priority — workers inherit the JVM default.

## Example

```bash
export PERF_DEFAULT_WORKER_PRIORITY=0
```

## Used by

| Class | Method |
|-------|--------|
| `PerformanceTuningModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parse*()` |

## Stored in

`PerformanceTuningModule.PERF_DEFAULT_WORKER_PRIORITY`

## Related variables

- [PERF_MAX_REAL_CORES.md](PERF_MAX_REAL_CORES.md)
- [PERF_RESERVED_CORES.md](PERF_RESERVED_CORES.md)
- [PERF_MAX_WORKER_THREADS.md](PERF_MAX_WORKER_THREADS.md)
- [PERF_DEFAULT_WORKER_PRIORITY.md](PERF_DEFAULT_WORKER_PRIORITY.md)

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
