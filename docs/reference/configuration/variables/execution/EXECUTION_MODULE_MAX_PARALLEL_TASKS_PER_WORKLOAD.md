# EXECUTION_MODULE_MAX_PARALLEL_TASKS_PER_WORKLOAD

## Name

`EXECUTION_MODULE_MAX_PARALLEL_TASKS_PER_WORKLOAD`

## Type

**Integer**.

## Category

Execution engine configuration (`ExecutionModule`) — safety ceiling.

## Required when

Optional.

## Default

`4`

## Purpose

Per-workload fan-out ceiling: the maximum number of a single workload's task
runs that may execute in parallel. One input of the composed concurrency
formula — a workload asking for more parallel tasks is clamped to this value
(and the other ceilings) at resolution time.

## Example

```bash
export EXECUTION_MODULE_MAX_PARALLEL_TASKS_PER_WORKLOAD=8
```

## Used by

| Class | Method |
|-------|--------|
| `ExecutionModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parseInt()` |
| `ExecutionProfileResolverModule` | composed-ceiling clamp during profile resolution |

## Stored in

`ExecutionModule.EXECUTION_MODULE_MAX_PARALLEL_TASKS_PER_WORKLOAD`

## Related variables

- [EXECUTION_MODULE_MAX_CONCURRENCY.md](EXECUTION_MODULE_MAX_CONCURRENCY.md) — global worker ceiling
- [core/execution/configuration.md](../../../../core/execution/configuration.md#composed-concurrency-ceiling) — the full formula

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
