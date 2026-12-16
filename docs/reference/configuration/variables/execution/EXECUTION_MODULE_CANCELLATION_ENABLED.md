# EXECUTION_MODULE_CANCELLATION_ENABLED

## Name

`EXECUTION_MODULE_CANCELLATION_ENABLED`

## Type

**Boolean** — `true`/`false`.

## Category

Execution engine configuration (`ExecutionModule`) — global safety override.

## Required when

Optional.

## Default

`true`

## Purpose

Global kill-switch for **local** cancellation: when `false`,
`requestWorkloadCancellation` and per-workload token cancellations are rejected.
It does **not** disable global safety — `requestGlobalShutdown` and
`IS_APP_ACTIVE` deactivation still cancel every run. In resolution it acts as an
unconditional override: any workload requesting `cancellationEnabled=true` is
denied when this is `false`.

## Example

```bash
export EXECUTION_MODULE_CANCELLATION_ENABLED=false
```

## Used by

| Class | Method |
|-------|--------|
| `ExecutionModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parseBoolean()` |
| `ExecutionManagerModule` | `requestWorkloadCancellation` gate |
| `ExecutionProfileResolverModule` | unconditional override of resolved `cancellationEnabled` |

## Stored in

`ExecutionModule.EXECUTION_MODULE_CANCELLATION_ENABLED`

## Related variables

- [core/execution/multi-task-and-cancellation.md](../../../../core/execution/multi-task-and-cancellation.md) — cancellation model

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
