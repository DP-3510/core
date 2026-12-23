# RUNTIME_RESILIENCE_LOG_ROUTE_ASYNC_ENABLED

## Name

`RUNTIME_RESILIENCE_LOG_ROUTE_ASYNC_ENABLED`

## Type

**Boolean** — missing or empty values fall back to the default.

## Category

Runtime resilience configuration (`RuntimeResilienceConfigurationsModule`, env prefix `RUNTIME_RESILIENCE_`).

## Required when

Optional.

## Default

`true`

## Purpose

Routes user-registered log sinks (`LxLogRouterInt.registerRoute`) through `AsyncLogRouteDispatcher` — one shared daemon writer plus per-route bounded sub-queues — off `OUTPUT_LOCK`, so a blocking route sink can never stall the logging lock or `route()`. When `false`, route sinks are invoked synchronously, still off `OUTPUT_LOCK` (the documented BC/debug escape hatch with the weaker non-blocking contract).

Consumers resolve the value lazily through `ModuleManager.getRuntimeResilienceConfigurations()` per dispatch — live-reloadable; an absent module reproduces the documented default exactly.

## Example

```bash
export RUNTIME_RESILIENCE_LOG_ROUTE_ASYNC_ENABLED=false
```

## Used by

| Class | Method |
|-------|--------|
| `AsyncLogRouteDispatcher` | `dispatchAll()` — selects async enqueue vs synchronous `sink.print` per event |
| `RuntimeResilienceConfigurationsModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parse*()` |

## Stored in

`RuntimeResilienceConfigurationsModule.RUNTIME_RESILIENCE_LOG_ROUTE_ASYNC_ENABLED`

## Related variables

- [RUNTIME_RESILIENCE_LOG_MAX_ROUTES.md](RUNTIME_RESILIENCE_LOG_MAX_ROUTES.md)
- [RUNTIME_RESILIENCE_LOG_ROUTE_QUEUE_CAPACITY.md](RUNTIME_RESILIENCE_LOG_ROUTE_QUEUE_CAPACITY.md)
- [RUNTIME_RESILIENCE_CONSOLE_ASYNC_ENABLED.md](RUNTIME_RESILIENCE_CONSOLE_ASYNC_ENABLED.md)

**Last verified:** 2.0.0 — 2026-12-23
