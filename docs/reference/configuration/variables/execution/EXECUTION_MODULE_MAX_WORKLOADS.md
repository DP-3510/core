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

The ceiling is enforced **atomically** at admission: a positive value is a
hard cap — no interleaving can push the in-flight count above it, and an
over-ceiling `runWorkload` call is rejected with the ceiling error. A
non-positive value (`0` or negative) means **unlimited** concurrent
workloads. Note that unlimited is reachable only through a programmatically
constructed `ExecutionModule`: `ExecutionModuleBuilder` rejects env values
below `1`, so the environment cannot express it.

## Example

```bash
export EXECUTION_MODULE_MAX_WORKLOADS=16
```

## Used by

| Class | Method |
|-------|--------|
| `ExecutionModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parseInt()`; rejects values `< 1` |
| `ExecutionManagerModule` | `runWorkload` — advisory fast-path check plus the atomic in-flight reservation that enforces the ceiling (`<= 0` bypasses it entirely) |

## Stored in

`ExecutionModule.EXECUTION_MODULE_MAX_WORKLOADS`

## Related variables

- [EXECUTION_MODULE_MAX_CONCURRENCY.md](EXECUTION_MODULE_MAX_CONCURRENCY.md) — worker ceiling

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
