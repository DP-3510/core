# EXECUTION_MODULE_SHUTDOWN_DRAIN_MS

## Name

`EXECUTION_MODULE_SHUTDOWN_DRAIN_MS`

## Type

**Long** — must be greater than or equal to `0`.

## Category

Execution engine configuration (`ExecutionModule`) — bound.

## Required when

Optional.

## Default

`5000`

## Purpose

Global drain budget in milliseconds. Used as the default drain timeout for
`requestGlobalShutdown` (also invoked by `ShutdownControllerModule` on JVM
shutdown) and as the clamp ceiling for per-workload
`shutdownTimeoutMillis` resolution. `0` disables waiting — shutdown escalates
to interrupts immediately.

## Example

```bash
export EXECUTION_MODULE_SHUTDOWN_DRAIN_MS=10000
```

## Used by

| Class | Method |
|-------|--------|
| `ExecutionModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parseLong()` |
| `ShutdownControllerModule` | `shutdown(int)` — drain-first step budget |
| `ExecutionProfileResolverModule` | clamps resolved `shutdownTimeoutMillis` |

## Stored in

`ExecutionModule.EXECUTION_MODULE_SHUTDOWN_DRAIN_MS`

## Related variables

- [core/execution/multi-task-and-cancellation.md](../../../../core/execution/multi-task-and-cancellation.md#drain-and-shutdown-behavior) — drain semantics

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
