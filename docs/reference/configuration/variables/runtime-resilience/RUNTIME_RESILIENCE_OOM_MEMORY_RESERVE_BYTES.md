# RUNTIME_RESILIENCE_OOM_MEMORY_RESERVE_BYTES

## Name

`RUNTIME_RESILIENCE_OOM_MEMORY_RESERVE_BYTES`

## Type

**Bytes** — missing or empty values fall back to the default.

## Category

Runtime resilience configuration (`RuntimeResilienceConfigurationsModule`, env prefix `RUNTIME_RESILIENCE_`).

## Required when

Optional.

## Default

`4194304` (4 MiB)

## Purpose

Size in bytes of the emergency memory reserve preallocated for the bounded OOM report path. Parsed via `LxEnvironmentInt.parseBytes` — plain integers are bytes, and the decimal suffixes KB/MB/GB are accepted. Must be >= 0. `0` disables the reserve.

`MemoryReserveModule.initialize()` commits the `byte[]` ONCE during core bootstrap — right after the basic modules are built and before file logging, additional modules, secret loading, HTTP clients and the perf daemons — while the heap is still healthy. On the first caught `OutOfMemoryError`, `RuntimeDegradedModeModule.reportOutOfMemory` calls `MemoryReserveModule.releaseForEmergency()` after the degraded-state latch and before any reporting allocation, so the emergency report runs with reclaimed heap headroom. The reserve is also released during bootstrap rollback and controller teardown. A failed allocation (including `OutOfMemoryError` during the allocation itself, or a size exceeding the maximum `byte[]` capacity) logs an error and continues WITHOUT a reserve — degraded-but-running, never failed bootstrap. A configured size above 25% of `Runtime.maxMemory()` logs a one-time misconfiguration warning but is still allocated.

**Reload:** NOT reloadable at runtime — the array is committed once at bootstrap, so changing this variable requires a process restart (an `$ env-edit` + `$ rb-modules` rebuild does NOT resize a live reserve). `$ res-stats` prints the configured size plus held/released state and marks the effective value "committed at bootstrap — restart required to change".

## Example

```bash
export RUNTIME_RESILIENCE_OOM_MEMORY_RESERVE_BYTES=4MB
```

## Used by

| Class | Method |
|-------|--------|
| `RuntimeResilienceConfigurationsModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parse*()` |
| `MemoryReserveModule.initialize()` | resolves the value once at core bootstrap via `ModuleManager.getRuntimeResilienceConfigurations()` and commits the reserve |
| `RuntimeDegradedModeModule.reportOutOfMemory` | releases the held reserve on first OOM detection before the emergency report |
| `RuntimeDegradedModeControllerModule.stop` | releases any still-held reserve during teardown |

## Stored in

`RuntimeResilienceConfigurationsModule.RUNTIME_RESILIENCE_OOM_MEMORY_RESERVE_BYTES`

## Related variables

- [RUNTIME_RESILIENCE_ADMISSION_DEFER_TIMEOUT_MS.md](RUNTIME_RESILIENCE_ADMISSION_DEFER_TIMEOUT_MS.md)
- [RUNTIME_RESILIENCE_LOG_ENQUEUE_TIMEOUT_MS.md](RUNTIME_RESILIENCE_LOG_ENQUEUE_TIMEOUT_MS.md)

**Last verified:** 2.0.0 — 2026-12-23
