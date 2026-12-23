# RUNTIME_RESILIENCE_LOG_QUEUE_CAPACITY

## Name

`RUNTIME_RESILIENCE_LOG_QUEUE_CAPACITY`

## Type

**Integer** — missing or empty values fall back to the default.

## Category

Runtime resilience configuration (`RuntimeResilienceConfigurationsModule`, env prefix `RUNTIME_RESILIENCE_`).

## Required when

Optional.

## Default

`8192`

## Purpose

Bounded queue capacity of `AsyncFileLogSinkModule` — the ordered asynchronous wrapper around the file log sink. The sink is constructed by `FileLoggingControllerModule.start()`, which runs after the configurations module is available, so the knob is resolved once at construction; it is NOT live-reloadable (the queue is allocated once — change requires a file-logging restart). Must be >= 1. Overflow is handled per category by the `LxLogOverflowPolicyInt` contract: CORE audit entries get the bounded `RUNTIME_RESILIENCE_LOG_ENQUEUE_TIMEOUT_MS` wait then a counted drop; routine entries evict the oldest non-CORE entry then take a bounded offer.

An absent configurations module reproduces the documented default exactly.

## Example

```bash
export RUNTIME_RESILIENCE_LOG_QUEUE_CAPACITY=8192
```

## Used by

| Class | Method |
|-------|--------|
| `AsyncFileLogSinkModule` | default constructor — resolves the capacity at sink construction |
| `RuntimeResilienceConfigurationsModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parse*()` |

## Stored in

`RuntimeResilienceConfigurationsModule.RUNTIME_RESILIENCE_LOG_QUEUE_CAPACITY`

## Related variables

- [RUNTIME_RESILIENCE_LOG_ENQUEUE_TIMEOUT_MS.md](RUNTIME_RESILIENCE_LOG_ENQUEUE_TIMEOUT_MS.md)
- [RUNTIME_RESILIENCE_LOG_ROUTE_QUEUE_CAPACITY.md](RUNTIME_RESILIENCE_LOG_ROUTE_QUEUE_CAPACITY.md)

**Last verified:** 2.0.0 — 2026-12-23
