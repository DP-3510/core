# EXECUTION_MODULE_PERMIT_WAIT_MILLIS

## Name

`EXECUTION_MODULE_PERMIT_WAIT_MILLIS`

## Type

**Long** — must be greater than or equal to `0`.

## Category

Execution engine configuration (`ExecutionModule`) — behavior toggle.

## Required when

Optional.

## Default

`30000`

## Purpose

Upper bound, in milliseconds, on a single permit-acquisition wait in
`ExecutionWorkerPoolModule.acquirePermitUnits`. The value is **only
meaningful when
[`EXECUTION_MODULE_PERMIT_WAIT_ENABLED`](EXECUTION_MODULE_PERMIT_WAIT_ENABLED.md)
is `true`** — with the switch off the wait loop is unbounded regardless of
this value (the historical behavior).

When bounded mode is enabled, the deadline is anchored when the acquisition
starts and checked once per wait slice (50 ms) after the owner token's
`worker-pool-acquire-permit` checkpoint. On expiry the acquisition returns a
`WARNING` `ProcessingResult` (`"Permit acquisition timed out ..."`); no
permit units are consumed, so the ceiling stays intact for later
acquirers. Overshoot beyond the bound is bounded by one wait slice.
Cancellation (`LxCancellationTokenInt`), thread interrupt and pool shutdown
retain their existing prompt WARNING exits — the deadline never masks them.

`0` is legal and makes every contended acquisition fail on the first
deadline check (at most one 50 ms wait slice); negative values are rejected
by the builder.

## Example

```bash
export EXECUTION_MODULE_PERMIT_WAIT_ENABLED=true
export EXECUTION_MODULE_PERMIT_WAIT_MILLIS=30000
```

## Used by

| Class | Method |
|-------|--------|
| `ExecutionModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parseLong()` |
| `ExecutionWorkerPoolModule` | `acquirePermitUnits` — deadline check inside the wait loop |

## Stored in

`ExecutionModule.EXECUTION_MODULE_PERMIT_WAIT_MILLIS`

## Related variables

- [EXECUTION_MODULE_PERMIT_WAIT_ENABLED.md](EXECUTION_MODULE_PERMIT_WAIT_ENABLED.md) — the mode switch this bound applies to
- [EXECUTION_MODULE_SHUTDOWN_DRAIN_MS.md](EXECUTION_MODULE_SHUTDOWN_DRAIN_MS.md) — the separate drain budget for `requestGlobalShutdown`

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-18
