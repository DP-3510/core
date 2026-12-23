# EXECUTION_MODULE_QUEUE_CAPACITY

## Name

`EXECUTION_MODULE_QUEUE_CAPACITY`

## Type

**Integer** — must be greater than or equal to `1`.

## Category

Execution engine configuration (`ExecutionModule`) — resource bound.

## Required when

Optional.

## Default

`1024`

## Purpose

Bound of the worker pool's work queue. `submit` on a full queue returns an
error result — callers apply their own backpressure (batch distributors block
on permits instead of queueing unboundedly).

## Example

```bash
export EXECUTION_MODULE_QUEUE_CAPACITY=4096
```

## Used by

| Class | Method |
|-------|--------|
| `ExecutionModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parseInt()` |
| `ExecutionWorkerPoolModule` | bounded `PriorityAwareWorkerQueue` construction (shared capacity across all priority lanes) |

## Stored in

`ExecutionModule.EXECUTION_MODULE_QUEUE_CAPACITY`

**Last verified:** 2.0.0 — 2026-12-23
