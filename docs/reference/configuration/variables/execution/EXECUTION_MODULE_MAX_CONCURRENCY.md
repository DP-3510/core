# EXECUTION_MODULE_MAX_CONCURRENCY

## Name

`EXECUTION_MODULE_MAX_CONCURRENCY`

## Type

**Integer** — must be greater than or equal to `1`.

## Category

Execution engine configuration (`ExecutionModule`) — safety ceiling.

## Required when

Optional.

## Default

`Runtime.getRuntime().availableProcessors()` — resolved in the builder.

## Purpose

Global ceiling on concurrently granted execution permits. It is one input of
the composed concurrency formula — the effective per-task concurrency is the
minimum of the task request, workload request, this ceiling,
`EXECUTION_MODULE_MAX_PARALLEL_TASKS_PER_WORKLOAD`, the perf-module worker
ceiling, and the hardware bound. Workloads can never exceed it.

## Example

```bash
export EXECUTION_MODULE_MAX_CONCURRENCY=8
```

## Used by

| Class | Method |
|-------|--------|
| `ExecutionModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parseInt()` |
| `ExecutionProfileResolverModule` | composed-ceiling clamp during profile resolution |
| `ExecutionWorkerPoolModule` | permit-gate sizing |

## Stored in

`ExecutionModule.EXECUTION_MODULE_MAX_CONCURRENCY`

## Related variables

- [EXECUTION_MODULE_MAX_PARALLEL_TASKS_PER_WORKLOAD.md](EXECUTION_MODULE_MAX_PARALLEL_TASKS_PER_WORKLOAD.md) — per-workload fan-out ceiling
- [core/execution/configuration.md](../../../../core/execution/configuration.md#composed-concurrency-ceiling) — the full formula

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
