# EXECUTION_MODULE_PERMIT_WAIT_ENABLED

## Name

`EXECUTION_MODULE_PERMIT_WAIT_ENABLED`

## Type

**Boolean** — `true` / `false` (parsed via `LxEnvironmentInt.parseBoolean()`).

## Category

Execution engine configuration (`ExecutionModule`) — behavior toggle.

## Required when

Optional.

## Default

`false` — **unbounded permit wait** (historical behavior preserved).

## Purpose

Opt-in switch for the bounded permit-acquisition wait in
`ExecutionWorkerPoolModule.acquirePermitUnits`. When `false` (default), a
caller that cannot obtain a permit parks in the wait loop indefinitely —
interrupted only by pool shutdown, thread interrupt, or the owner
cancellation token's `worker-pool-acquire-permit` checkpoint. When `true`,
each acquisition is additionally bounded by
[`EXECUTION_MODULE_PERMIT_WAIT_MILLIS`](EXECUTION_MODULE_PERMIT_WAIT_MILLIS.md):
once the elapsed wait exceeds the bound, the acquisition fails with a
`WARNING` `ProcessingResult` instead of parking forever.

The bound is checked once per wait slice (50 ms) **after** the cancellation
checkpoint, so token cancellation and shutdown/interrupt keep their
existing prompt-exit semantics inside bounded mode. An unbounded wait does
not imply unbounded resource consumption: waiters are already bounded by
`EXECUTION_MODULE_QUEUE_CAPACITY` (submitted tasks), the pool ceiling
(`EXECUTION_MODULE_MAX_CONCURRENCY`) and `EXECUTION_MODULE_MAX_WORKLOADS`
(admitted runs).

The bound also applies to the worker-internal acquisition in
`runSubmittedTask`: a timed-out task permit acquisition is treated like any
other permit failure — the task still runs without a held permit and its own
cancellation checkpoints produce the terminal outcome.

## Example

```bash
export EXECUTION_MODULE_PERMIT_WAIT_ENABLED=true
export EXECUTION_MODULE_PERMIT_WAIT_MILLIS=30000
```

## Used by

| Class | Method |
|-------|--------|
| `ExecutionModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parseBoolean()` |
| `ExecutionWorkerPoolModule` | constructor — resolves the flag once per pool |

## Stored in

`ExecutionModule.EXECUTION_MODULE_PERMIT_WAIT_ENABLED`

## Related variables

- [EXECUTION_MODULE_PERMIT_WAIT_MILLIS.md](EXECUTION_MODULE_PERMIT_WAIT_MILLIS.md) — the wait bound itself (meaningful only when this switch is `true`)
- [EXECUTION_MODULE_MAX_CONCURRENCY.md](EXECUTION_MODULE_MAX_CONCURRENCY.md) — the ceiling that makes acquisitions wait in the first place
- [EXECUTION_MODULE_QUEUE_CAPACITY.md](EXECUTION_MODULE_QUEUE_CAPACITY.md) — the submission-side bound that keeps waiters finite even in unbounded mode

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-18
