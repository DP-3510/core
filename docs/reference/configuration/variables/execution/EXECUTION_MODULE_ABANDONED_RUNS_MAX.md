# EXECUTION_MODULE_ABANDONED_RUNS_MAX

## Name

`EXECUTION_MODULE_ABANDONED_RUNS_MAX`

## Type

**Integer** — must be greater than or equal to `-1`.

## Category

Execution engine configuration (`ExecutionModule`) — audit/observability bound.

## Required when

Optional.

## Default

`1024`.

## Purpose

Bound of the **abandoned-run audit registry** (lifecycle-hardening b-05): the
`ConcurrentHashMap<String, AbandonedRunRecord>` inside
`ExecutionManagerModule` that keeps force-finalized (`ABANDONED`) runs
observable after they leave `activeRuns`. Semantics:

- `> 0` — hard cap. On overflow the **oldest** record by `abandonedAtNanos`
  is evicted first (FIFO); the `O(cap)` min-scan runs **only** on an overflow
  insert, never on reads or non-overflow inserts, and the check+evict+put
  section is serialized so the bound holds under concurrent force-finalizes.
- `0` — registry **disabled**: no `AbandonedRunRecord` is retained at all.
  `fetchAbandonedRuns()` returns an empty list and `fetchWorkloadStates()` no
  longer appends `ABANDONED` snapshots after `activeRuns.remove` — abandoned
  runs become invisible to both surfaces (the run itself is still finalized
  and exactly-once notified).
- `-1` — **unlimited**: an explicit operator-accepted **unbounded residency**
  choice (the `EXECUTION_MODULE_MAX_CYCLES` `-1` convention). Every
  force-finalized run is retained for the JVM lifetime; choose it only when
  the abandon rate is known to be bounded by the workload itself.

Each retained record costs `O(1 + MAX_LATE_OUTCOMES_PER_RUN)` entries —
`MAX_LATE_OUTCOMES_PER_RUN` is the fixed `16` forensic sample bound per run
(uncapped `lateArrivalCount` stays a single counter, never a list), so total
residency is `O(ABANDONED_RUNS_MAX × 17)` worst case. Records are **live**:
a zombie worker's late task outcomes keep appending (bounded sample +
uncapped counter) after the record was fetched.

The value is read from the registered `ExecutionModule` on every abandoned-run
insert (`ExecutionManagerModule.putAbandonedRunBounded` →
`fetchExecutionModule()`), so it tracks the latched module field — an
`$ env-edit` takes effect only after a `$ rb-modules` rebuild, like every
sibling `EXECUTION_MODULE_*` field.

## Example

```bash
export EXECUTION_MODULE_ABANDONED_RUNS_MAX=256
```

## Used by

| Class | Method |
|-------|--------|
| `ExecutionModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parseInt()`; rejects values `< -1` |
| `ExecutionManagerModule` | `putAbandonedRunBounded` / `registerAbandonedRunQuietly` — bounded insert; `fetchAbandonedRuns` / `fetchWorkloadStates` — bounded reads |
| `ExecutionStatsCommand` | `$ exe-stats` — "Execution configuration" row `EXECUTION_MODULE_ABANDONED_RUNS_MAX` and the "Abandoned audit" rows (`RUNS`, `DECLARED_OPEN_SLOTS`, `LATE_OUTCOMES_OBSERVED`, `WORKER_OBSERVED_COMPLETE`, `OLDEST_ABANDON_AGE_MS`) |

## Stored in

`ExecutionModule.EXECUTION_MODULE_ABANDONED_RUNS_MAX`

## Related variables

- [EXECUTION_MODULE_CANCELLATION_ABANDON_TIMEOUT_MS.md](EXECUTION_MODULE_CANCELLATION_ABANDON_TIMEOUT_MS.md) — opt-in watchdog that produces most `ABANDONED` runs
- [EXECUTION_MODULE_SHUTDOWN_DRAIN_MS.md](EXECUTION_MODULE_SHUTDOWN_DRAIN_MS.md) — drain budget whose exceedance also force-finalizes runs as `ABANDONED`
- [../../../../core/execution/multi-task-and-cancellation.md](../../../../core/execution/multi-task-and-cancellation.md#abandoned-runs-and-leaked-permits) — abandoned-run semantics and the leaked-permit gauge
- [../../../../core/execution/observability.md](../../../../core/execution/observability.md) — `$ exe-stats` abandoned-audit rows

**Last verified:** 2.0.0 — 2026-12-23
