# RUNTIME_RESILIENCE_LOG_ENQUEUE_TIMEOUT_MS

## Name

`RUNTIME_RESILIENCE_LOG_ENQUEUE_TIMEOUT_MS`

## Type

**Long** — missing or empty values fall back to the default.

## Category

Runtime resilience configuration (`RuntimeResilienceConfigurationsModule`, env prefix `RUNTIME_RESILIENCE_`).

## Required when

Optional.

## Default

`250`

## Purpose

Bounded wait in milliseconds for a log-queue enqueue before the route overflow policy engages. Must be >= 0; `0` means fail-fast (a single non-blocking offer). Consumed by lifecycle-hardening c-04: `AsyncFileLogSinkModule` applies it to CORE-category entries (bounded wait, then a counted drop) and as the final bounded offer of the routine evict-oldest policy; `AsyncLogRouteDispatcher` applies it per route enqueue. Read live at every enqueue through `ModuleManager.getRuntimeResilienceConfigurations()` — a configurations-module rebuild reloads it without a sink restart.

Consumers resolve the value lazily through `ModuleManager.getRuntimeResilienceConfigurations()`;
an absent module reproduces the documented default exactly. An `$ env-edit` takes effect after
`$ rb-modules` rebuilds the module — no process restart is required.

## Example

```bash
export RUNTIME_RESILIENCE_LOG_ENQUEUE_TIMEOUT_MS=250
```

## Used by

| Class | Method |
|-------|--------|
| `RuntimeResilienceConfigurationsModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parse*()` |
| `AsyncFileLogSinkModule` | `enqueue()` — bounded offer timeout per entry |
| `AsyncLogRouteDispatcher` | `dispatchAll()` — bounded offer timeout per route entry |

## Stored in

`RuntimeResilienceConfigurationsModule.RUNTIME_RESILIENCE_LOG_ENQUEUE_TIMEOUT_MS`

## Related variables

- [RUNTIME_RESILIENCE_LOG_SATURATION_REPORT_INTERVAL_MS.md](RUNTIME_RESILIENCE_LOG_SATURATION_REPORT_INTERVAL_MS.md)
- [RUNTIME_RESILIENCE_ADMISSION_DEFER_TIMEOUT_MS.md](RUNTIME_RESILIENCE_ADMISSION_DEFER_TIMEOUT_MS.md)

**Last verified:** 2.0.0 — 2026-12-23
