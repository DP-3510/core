# EXECUTION_MODULE_FAILURE_POLICY

## Name

`EXECUTION_MODULE_FAILURE_POLICY`

## Type

**String** — one of `FAIL_FAST`, `CONTINUE_INDEPENDENT`, `RETRY_ONCE`
(case-insensitive, stored as the enum ordinal).

## Category

Execution engine configuration (`ExecutionModule`) — behavior default.

## Required when

Optional.

## Default

`FAIL_FAST`

## Purpose

Global default failure-recovery policy for workload runs:

| Value | Behavior |
|-------|----------|
| `FAIL_FAST` | first failed task run cancels its siblings; workload ends `FAILED` |
| `CONTINUE_INDEPENDENT` | failed task run marked `FAILED`, siblings keep running; workload completes with partial-failure counts |
| `RETRY_ONCE` | each failed task run retried exactly once with a short interruptible backoff; cancellation is never retried |

## Example

```bash
export EXECUTION_MODULE_FAILURE_POLICY=CONTINUE_INDEPENDENT
```

## Used by

| Class | Method |
|-------|--------|
| `ExecutionModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parseString()`, resolved via `ExecutionFailurePolicy.valueOf` |
| `ExecutionManagerModule` / `ExecutionTaskProcessorAdapter` | failure-policy matrix and bounded retry |

## Stored in

`ExecutionModule.EXECUTION_MODULE_FAILURE_POLICY` (ordinal of `ExecutionFailurePolicy`)

## Related variables

- [core/execution/batch-and-data-strategies.md](../../../../core/execution/batch-and-data-strategies.md#failure-policies--executionfailurepolicy) — policy details

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
