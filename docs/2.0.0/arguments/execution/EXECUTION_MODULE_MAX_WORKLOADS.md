# EXECUTION_MODULE_MAX_WORKLOADS

## Name

`EXECUTION_MODULE_MAX_WORKLOADS`

## Type

**Integer** — must be greater than or equal to `1`.

## Category

Execution engine configuration (`ExecutionModule`) — safety ceiling.

## Required when

Optional.

## Default

`8`

## Purpose

Maximum number of simultaneously RUNNING workload runs. `runWorkload` and
`runWorkloadSync` fail with an error once this many runs are in flight;
registration itself is unaffected.

## Example

```bash
export EXECUTION_MODULE_MAX_WORKLOADS=16
```

## Used by

| Class | Method |
|-------|--------|
| `ExecutionModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parseInt()` |
| `ExecutionManagerModule` | `runWorkload` — in-flight ceiling check |

## Stored in

`ExecutionModule.EXECUTION_MODULE_MAX_WORKLOADS`

## Related variables

- [EXECUTION_MODULE_MAX_CONCURRENCY.md](EXECUTION_MODULE_MAX_CONCURRENCY.md) — worker ceiling
