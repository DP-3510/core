# Execution observability

The engine produces four observability surfaces automatically — consumers get
them by implementing the contracts; no extra wiring is required.

## Progress bars

- One workload-level progress session per run; one **nested** task session per
  task run; cycle loops and data preparation get their own nested bars.
- Task sessions are created with the **explicit** workload session as parent —
  nesting never depends on the implicit "innermost session" heuristic (worker
  threads have no ambient session).
- Progress sessions are **nullable** through the contexts
  (`getWorkloadProgress()`/`getTaskProgress()` — see the
  [null contract](contracts.md#contexts--the-only-objects-consumers-receive)).
  Always null-check.
- Per-cycle progress adapts to the loop shape: bounded `maxCycles` → STEPS bar;
  unbounded with a duration budget → PERCENT of elapsed-vs-`maxDurationMillis`;
  truly unbounded → STEPS sliding window of 100 (internal constant, not an env
  var). Per-cycle bar updates are throttled (~250 ms) so hot loops never flood.
- Sessions finalize **exactly once**: `complete` on success,
  `completeFailed` on failure, `completeInterrupted` on cancellation —
  including shutdown stragglers.

## Per-task logs and perf files

When file logging with task logs is enabled, every task run produces a file
pair under the active date-session's `tasks/` directory:

```text
<slug>.log          # lifecycle markers + outcome record + attributed task log lines
<slug>.perf.log     # engine-owned key=value records (event=task-started/task-finished,
                    #   outcome, durationNanos, itemsProcessed, ids)
```

Emission contract (engine side): `taskStarted` when the task run is built (same
point its progress bar is created), `taskFinished` exactly once on the single
terminal funnel — normal completion, dispatch failure, cancellation, and
shutdown-interrupted stragglers alike. Marker grammar, gating
(`FILE_LOGGING_ENABLED` + `FILE_LOGGING_TASK_LOGS_ENABLED` + active controller),
rotation, and audit interplay are documented in
[logging/TaskLogging.md](../logging/TaskLogging.md) and
[logging/per-task-logs.md](../logging/per-task-logs.md).

## Metrics registry

`ExecutionMetricsRegistryModule` implements `LxExecutionMetricsInt` and records
per-scope series keyed `workloadRunId[/taskRunId]`: lifecycle counters, element
counts, task durations (total/count/last/EWMA), worker gauges, windowed rates,
and GC-correlation hints (temporal only — never attribution). Outcome counters
count force-finalized runs under `*.abandoned`, never `*.failed`. Leaked-permit
accounting (b-05/b-06): `execution.permits.leaked.units` is a gauge of permit
units still held by owners declared `ABANDONED` — it self-heals as zombie
workers finish and release — and `execution.permits.leaked.total` is the
monotonic total; `execution.cancellation.escalation.degraded` counts runs
whose interrupt escalation could not reach foreign `LxCancellationTokenInt`
workers (one WARNING per run). Gated by
`EXECUTION_MODULE_METRICS_ENABLED`; a throttled INFO file line is written every
`EXECUTION_MODULE_METRICS_LOG_INTERVAL_MS` (`0` = off).

Consumers add their own named metrics through
`context.getMetrics().incrementCounter/recordDurationNanos/setGauge`
(quiet-path — see [contracts.md](contracts.md#metrics-handle--lxexecutionmetricsint)).

Per-workload runtime performance profiles
(`LxWorkloadPerformanceProfileInt` — batch/concurrency/priority hints, memory
budget, expected elements per cycle, metric labels) are registered on the perf
plane via `LxPerfMetricsInt.registerWorkloadProfile`; see the
[performance module docs](../performance/README.md) (PERF-11).

## Terminal surfaces

Two non-interactive `$` commands expose live engine state:

| Command | Shows |
|---------|-------|
| `$ exe-stats` | metrics registry state, worker-pool readings (incl. `LEAKED_PERMIT_UNITS`/`ABANDONED_OWNERS` and the adaptive-delay counters `ADAPTIVE_DELAYED_TASKS`/`ADAPTIVE_DELAY_NANOS` — tasks that parked for an applied `SCHEDULING_DELAY` directive and their summed wall-clock nanos; `MISSING` when no engine pool is registered), deduplicated engine totals, the "Abandoned audit" rows (`RUNS`, `DECLARED_OPEN_SLOTS`, `LATE_OUTCOMES_OBSERVED`, `WORKER_OBSERVED_COMPLETE`, `OLDEST_ABANDON_AGE_MS`), the "Cancellation" requested/acknowledged/unacknowledged split, the "Execution configuration" rows (`EXECUTION_MODULE_ARE_SET`, `EXECUTION_MODULE_BATCH_QUEUE_CAPACITY`, `EXECUTION_MODULE_BATCH_OFFER_TIMEOUT_MS`, `EXECUTION_MODULE_ABANDONED_RUNS_MAX`, `EXECUTION_MODULE_PRIORITY_AGING_STEP_MILLIS` — the worker-queue starvation aging step latched at pool construction), per-scope metrics-series table (max 25 rows) |
| `$ exe-status` | live manager/pool readings plus `fetchWorkloadStates()` run table sorted by run id (max 50 rows) |

Both also feed `$ all-stats`-style aggregations. Command naming follows
[reference/conventions/command-naming.md](../../reference/conventions/command-naming.md).

## Run results and listeners

The consumer-facing completion channel is `LxExecutionListenerInt`
(`onTaskRunFinished(TaskRunResult)` / `onWorkloadFinished(WorkloadRunResult)` —
exactly once per run, outside engine locks, exceptions isolated). Register via
`LxExecutionManagerInt.addRunListener(targetId, listener)` where `targetId` is an
active workload **run id** or a registered **workload id** (applies to every run
of that workload).

For live state without a listener, `fetchWorkloadStates()`/`fetchWorkloadStateMap()`
return immutable `WorkloadStateSnapshot`s (including the cancel
requested/acknowledged stamps) and `awaitTermination(timeoutMillis)` blocks
until all active runs are terminal. `fetchAbandonedRuns()` — a **default**
method returning an empty success list on foreign implementations — exposes
the bounded `AbandonedRunRecord` audit of force-finalized (`ABANDONED`) runs:
abandon reason and timestamps, declared open worker-bound slots, an uncapped
late-arrival count plus a bounded `MAX_LATE_OUTCOMES_PER_RUN = 16` forensic
sample, and `isWorkerObservedComplete()`. Retention is bounded by
`EXECUTION_MODULE_ABANDONED_RUNS_MAX` (default `1024`; `0` disables, `-1` is an
explicit unbounded-residency opt-in, overflow evicts oldest-by-`abandonedAtNanos`
FIFO). Permanently-blocked workers stay observe-only forever — core never kills
threads; this audit plus the leaked-permit gauges is the operator surface.

Engine-side logs follow the standard `ProcessingResult` rules: lifecycle
transitions at INFO, milestones at MESSAGE, clamps and ignored wishes at INFO,
expected-but-unusual conditions (unsupported strategy downgrade, skipped
per-cycle reload on shared data) at WARNING. Hot paths (per-batch, per-cycle,
per-permit-attempt) use `...WithoutOutput` variants — they never flood logs.

**Last verified:** 2.0.0 — 2026-12-23
