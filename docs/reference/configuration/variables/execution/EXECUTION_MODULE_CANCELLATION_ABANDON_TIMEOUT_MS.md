# EXECUTION_MODULE_CANCELLATION_ABANDON_TIMEOUT_MS

## Name

`EXECUTION_MODULE_CANCELLATION_ABANDON_TIMEOUT_MS`

## Type

**Long** — must be greater than or equal to `0`.

## Category

Execution engine configuration (`ExecutionModule`) — behavior toggle.

## Required when

Optional.

## Default

`0` — **disabled**.

## Purpose

Opt-in abandon deadline for unresponsive cancellations, in milliseconds. Hard-
killing a stuck task is provably impossible (`Thread.stop` is forbidden,
executor isolation cannot kill a running thread, foreign
`LxCancellationTokenInt` implementations are untrackable), so core offers
bounded **abandon** instead: once a workload run has been cooperatively
cancelled for longer than this timeout, the lazily created daemon
`execution-abandon-watchdog` thread escalates `interruptThreads=true`, waits a
short grace (250 ms), then force-finalizes the run through the same
`forceFinalizeRun` path used by shutdown — declaring it terminal `FAILED`
(`cancellation-abandoned`) while the zombie worker keeps running detached.
Exactly-once notification guarantees are preserved: the zombie's late
completion loses every terminal-claim CAS and emits nothing.

The deadline applies to every cooperative cancel entry point: explicit
`requestWorkloadCancellation`, global shutdown and `IS_APP_ACTIVE`
deactivation waves, `FAIL_FAST` sibling cancels, and workload-initiated
termination. `0` disables the watchdog entirely — no thread is created and
behavior is identical to the cooperative-only model. Enabling it changes
run-lifetime guarantees: a run can reach a terminal outcome while its task
threads still execute (the zombie keeps its pool worker and permit until it
exits, shared-data strategies may observe writes after the run is declared
dead, and progress/metrics are already finalized).

## Example

```bash
export EXECUTION_MODULE_CANCELLATION_ABANDON_TIMEOUT_MS=30000
```

## Used by

| Class | Method |
|-------|--------|
| `ExecutionModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parseLong()` |
| `ExecutionManagerModule` | `ensureAbandonWatchdog` / `checkAbandonDeadline` — watchdog lifecycle and escalation |

## Stored in

`ExecutionModule.EXECUTION_MODULE_CANCELLATION_ABANDON_TIMEOUT_MS`

## Related variables

- [EXECUTION_MODULE_CANCELLATION_ENABLED.md](EXECUTION_MODULE_CANCELLATION_ENABLED.md) — local-cancel kill-switch (the abandon watchdog only observes cancels that were actually requested)
- [EXECUTION_MODULE_SHUTDOWN_DRAIN_MS.md](EXECUTION_MODULE_SHUTDOWN_DRAIN_MS.md) — the separate bounded drain used by `requestGlobalShutdown`
- [core/execution/multi-task-and-cancellation.md](../../../../core/execution/multi-task-and-cancellation.md#abandon-watchdog-opt-in) — abandon semantics and zombie-thread hazards

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
