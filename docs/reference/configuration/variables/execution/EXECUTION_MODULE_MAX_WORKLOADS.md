# EXECUTION_MODULE_MAX_WORKLOADS

## Name

`EXECUTION_MODULE_MAX_WORKLOADS`

## Type

**Integer** — any value is accepted; `<= 0` means unlimited.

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
workloads. The same `<= 0` = unlimited semantics apply to the env path:
`ExecutionModuleBuilder` accepts any integer, so
`EXECUTION_MODULE_MAX_WORKLOADS=0` (or a negative value) expresses
unlimited through the environment as well as programmatically.

## Example

```bash
export EXECUTION_MODULE_MAX_WORKLOADS=16
```

## Used by

| Class | Method |
|-------|--------|
| `ExecutionModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parseInt()`; accepts any integer (`<= 0` = unlimited), rejects only non-numeric values |
| `ExecutionManagerModule` | `runWorkload` — advisory fast-path check plus the atomic in-flight reservation that enforces the ceiling (`<= 0` bypasses it entirely) |

## Stored in

`ExecutionModule.EXECUTION_MODULE_MAX_WORKLOADS`

## Related variables

- [EXECUTION_MODULE_MAX_CONCURRENCY.md](EXECUTION_MODULE_MAX_CONCURRENCY.md) — worker ceiling

**Last verified:** 2.0.1 — 2026-12-23
