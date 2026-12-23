# RUNTIME_RESILIENCE_CONSOLE_ASYNC_ENABLED

## Name

`RUNTIME_RESILIENCE_CONSOLE_ASYNC_ENABLED`

## Type

**Boolean** — missing or empty values fall back to the default.

## Category

Runtime resilience configuration (`RuntimeResilienceConfigurationsModule`, env prefix `RUNTIME_RESILIENCE_`).

## Required when

Optional.

## Default

`true`

## Purpose

Routes the built-in console sink through `BoundedConsoleLogSinkModule` — a bounded queue drained by a dedicated daemon writer — so a backpressured terminal pipe can never stall `OUTPUT_LOCK`. When `false`, console writes stay synchronous under `OUTPUT_LOCK` (the pre-c-04 behavior, kept as an escape hatch for embedders relying on write ordering). Custom sinks installed via `setSink` always stay synchronous regardless of this toggle.

Consumers resolve the value lazily through `ModuleManager.getRuntimeResilienceConfigurations()` per dispatch — live-reloadable; an absent module reproduces the documented default exactly.

## Example

```bash
export RUNTIME_RESILIENCE_CONSOLE_ASYNC_ENABLED=false
```

## Used by

| Class | Method |
|-------|--------|
| `LogOutputModule` | `dispatchLocked()` — selects the async console channel per line |
| `RuntimeResilienceConfigurationsModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parse*()` |

## Stored in

`RuntimeResilienceConfigurationsModule.RUNTIME_RESILIENCE_CONSOLE_ASYNC_ENABLED`

## Related variables

- [RUNTIME_RESILIENCE_LOG_ROUTE_ASYNC_ENABLED.md](RUNTIME_RESILIENCE_LOG_ROUTE_ASYNC_ENABLED.md)
- [RUNTIME_RESILIENCE_LOG_SATURATION_REPORT_INTERVAL_MS.md](RUNTIME_RESILIENCE_LOG_SATURATION_REPORT_INTERVAL_MS.md)

**Last verified:** 2.0.0 — 2026-12-23
