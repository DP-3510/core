# RUNTIME_RESILIENCE_LOG_ROUTE_QUEUE_CAPACITY

## Name

`RUNTIME_RESILIENCE_LOG_ROUTE_QUEUE_CAPACITY`

## Type

**Integer** — missing or empty values fall back to the default.

## Category

Runtime resilience configuration (`RuntimeResilienceConfigurationsModule`, env prefix `RUNTIME_RESILIENCE_`).

## Required when

Optional.

## Default

`1024`

## Purpose

Per-route sub-queue bound inside `AsyncLogRouteDispatcher`. Each registered route owns one bounded `LinkedBlockingQueue` drained round-robin by the single shared writer thread, preserving per-sink FIFO; overflow applies the per-category `LxLogOverflowPolicyInt` (routine evict-oldest + bounded offer, counted drops). Must be >= 1. Total route residency is declared as `O(RUNTIME_RESILIENCE_LOG_MAX_ROUTES × this value)` queued entries plus `O(1)` writer thread.

Consumers resolve the value lazily through `ModuleManager.getRuntimeResilienceConfigurations()` when a route record is created — live-reloadable for subsequently registered routes; an absent module reproduces the documented default exactly.

## Example

```bash
export RUNTIME_RESILIENCE_LOG_ROUTE_QUEUE_CAPACITY=1024
```

## Used by

| Class | Method |
|-------|--------|
| `AsyncLogRouteDispatcher.RouteRecord` | constructor — sizes the per-route queue |
| `RuntimeResilienceConfigurationsModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parse*()` |

## Stored in

`RuntimeResilienceConfigurationsModule.RUNTIME_RESILIENCE_LOG_ROUTE_QUEUE_CAPACITY`

## Related variables

- [RUNTIME_RESILIENCE_LOG_MAX_ROUTES.md](RUNTIME_RESILIENCE_LOG_MAX_ROUTES.md)
- [RUNTIME_RESILIENCE_LOG_QUEUE_CAPACITY.md](RUNTIME_RESILIENCE_LOG_QUEUE_CAPACITY.md)

**Last verified:** 2.0.0 — 2026-12-23
