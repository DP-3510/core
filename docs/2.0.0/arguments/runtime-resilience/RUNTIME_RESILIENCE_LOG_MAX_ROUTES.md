# RUNTIME_RESILIENCE_LOG_MAX_ROUTES

## Name

`RUNTIME_RESILIENCE_LOG_MAX_ROUTES`

## Type

**Integer** — missing or empty values fall back to the default.

## Category

Runtime resilience configuration (`RuntimeResilienceConfigurationsModule`, env prefix `RUNTIME_RESILIENCE_`).

## Required when

Optional.

## Default

`32`

## Purpose

Hard cap on the number of concurrently registered log routes (`LxLogRouterInt.registerRoute`). Per-route sub-queues make route residency `O(MAX_ROUTES × RUNTIME_RESILIENCE_LOG_ROUTE_QUEUE_CAPACITY)`; the cap keeps that bound declared instead of growing with unbounded registrations. Registrations beyond the cap are rejected with an error `ProcessingResult`, counted (`routeSinkFailures`) and throttled-reported through the stream-failure channel. Re-registering an existing route key replaces the binding and never counts against the cap. Must be >= 1.

Consumers resolve the value lazily through `ModuleManager.getRuntimeResilienceConfigurations()` at registration time — live-reloadable; an absent module reproduces the documented default exactly.

## Example

```bash
export RUNTIME_RESILIENCE_LOG_MAX_ROUTES=32
```

## Used by

| Class | Method |
|-------|--------|
| `AsyncLogRouteDispatcher` | `registerRoute()` — enforces the cap before installing a route record |
| `RuntimeResilienceConfigurationsModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parse*()` |

## Stored in

`RuntimeResilienceConfigurationsModule.RUNTIME_RESILIENCE_LOG_MAX_ROUTES`

## Related variables

- [RUNTIME_RESILIENCE_LOG_ROUTE_ASYNC_ENABLED.md](RUNTIME_RESILIENCE_LOG_ROUTE_ASYNC_ENABLED.md)
- [RUNTIME_RESILIENCE_LOG_ROUTE_QUEUE_CAPACITY.md](RUNTIME_RESILIENCE_LOG_ROUTE_QUEUE_CAPACITY.md)

**Last verified:** 2.0.0 — 2026-12-23
