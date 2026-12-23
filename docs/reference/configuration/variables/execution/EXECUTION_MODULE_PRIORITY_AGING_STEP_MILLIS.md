# EXECUTION_MODULE_PRIORITY_AGING_STEP_MILLIS

## Name

`EXECUTION_MODULE_PRIORITY_AGING_STEP_MILLIS`

## Type

**Long** — must be greater than `0`.

## Category

Execution engine configuration (`ExecutionModule`) — worker-queue scheduling.

## Required when

Optional.

## Default

`500`

## Purpose

Worker-queue starvation aging step in milliseconds, latched into
`PriorityAwareWorkerQueue` at pool construction. A queued task's effective
priority level rises by `+1` per step of queue wait
(`min(10, baseLevel + waitedNanos / step)`), so a level-1 entry is promoted
to effective 10 after 9 steps — the starvation bound is ≈ `9 × step`
(~4.5 s at the default). Very small values nearly erase priority ordering;
very large values defeat the bound's purpose (no upper validation, like
other ms knobs). Takes effect on worker-pool rebuild or **restart** —
`$ rb-modules` rebuilds the `ExecutionModule` POJO but does not recreate
the pool. See
[core/execution/ExecutionWorkerPoolModule.md](../../../../core/execution/ExecutionWorkerPoolModule.md).

## Example

```bash
export EXECUTION_MODULE_PRIORITY_AGING_STEP_MILLIS=250
```

## Used by

| Class | Method |
|-------|--------|
| `ExecutionModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parseLong()` |
| `ExecutionWorkerPoolModule` | `PriorityAwareWorkerQueue` construction (ms → nanos latch) |

## Stored in

`ExecutionModule.EXECUTION_MODULE_PRIORITY_AGING_STEP_MILLIS`

## Related variables

- [EXECUTION_MODULE_QUEUE_CAPACITY.md](EXECUTION_MODULE_QUEUE_CAPACITY.md)
- [EXECUTION_MODULE_MAX_CONCURRENCY.md](EXECUTION_MODULE_MAX_CONCURRENCY.md)
- [EXECUTION_MODULE_PERMIT_WAIT_MILLIS.md](EXECUTION_MODULE_PERMIT_WAIT_MILLIS.md)

**Last verified:** 2.0.0 — 2026-12-23
