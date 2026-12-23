# Multi-task execution, lifecycle, and cancellation

## Lifecycle states

Every workload run and every task run carries a `LifecycleControllerInt` state
machine (`execution/models/ExecutionLifecycleState`). States:

```text
REGISTERED → READY → RUNNING → COMPLETED
                │        ├→ STOP_REQUESTED → STOPPING → STOPPED
                │        ├→ FAILED
                │        └→ ABANDONED
                └→ (validation failure) → FAILED

FAILED is reachable from every non-terminal state: REGISTERED, READY,
RUNNING, STOP_REQUESTED, and STOPPING may all transition to FAILED.
ABANDONED is reachable by a DIRECT edge from every pre-terminal state
(REGISTERED, READY, RUNNING, STOP_REQUESTED, STOPPING) — force-finalize paths
go straight to it — and ABANDONED is itself terminal.
```

| State | Meaning |
|-------|---------|
| `REGISTERED` | workload definition stored; never run yet |
| `READY` | run accepted; tasks fetched, profiles resolved, contexts built |
| `RUNNING` | task runs dispatched to the worker pool |
| `STOP_REQUESTED` | cancellation requested; in-flight checkpoints not yet drained |
| `STOPPING` | quiesce in progress — no new batches/tasks accepted, workers draining |
| `STOPPED` | workers released permits, progress sessions finalized, data released — **terminal** |
| `COMPLETED` | all task runs terminal with success — **terminal** |
| `FAILED` | terminal failure (validation, dispatch, or aggregated task failure) — **terminal** |
| `ABANDONED` | declared terminal while the worker may still run — force-finalize paths only (abandon watchdog, shutdown drain exceeded, registered dispatch escape); never means physical termination — **terminal** |

Transitions are enforced by an explicit allowed-transition table
(`LifecycleControllerModule.transition`); illegal transitions return
`ProcessingResult.error` naming `[from] -> [to]`. Listeners are notified after
the transition lock is released and must not block or throw.

`fetchWorkloadStates()`/`fetchWorkloadStateMap()` return immutable
`WorkloadStateSnapshot`s (`runId`, `state`, `reason`, timestamps,
`cancelRequestedAtNanos`, `cancelAcknowledgedAtNanos`,
`lastCheckpointLocation`); `isTerminal()` covers `COMPLETED`, `STOPPED`,
`FAILED`, `ABANDONED`. These snapshots — driven by the validated transition
table — are the authoritative lifecycle view; the engine-internal run models
no longer keep a divergent `state` mirror (`getState()` derives from the bound
lifecycle controller since ki-12 / D6 — see
[operations/known-issues.md](../../operations/known-issues.md)).

## Cancellation model

Cancellation is **cooperative**. Tokens form a hierarchy — one workload token
per run, one child token per task run:

```text
global root token (ExecutionCancellationTokenModule)
  └── workload token            (LxWorkloadContextInt.getCancellationToken())
        └── task token          (LxExecutionContextInt.getTaskCancellationToken())
```

- A child observes its own cancellation **plus every ancestor's** — the parent
  chain is walked at check time, so global cancellation cascades to all
  descendants automatically.
- Cancelling a **task** token stops only that task; cancelling the
  **workload** token stops all its tasks; cancelling the **global root**
  (via `requestGlobalShutdown` or `IS_APP_ACTIVE` deactivation) stops everything.
- `checkpoint(location)` is the hot-path poll: pure boolean, no allocation or
  logging, safe inside per-batch/per-cycle loops. The engine's actual checkpoint
  locations are: **before/after each task run** (`before-task-run`,
  `after-task-run`), **inside worker-pool permit-acquisition waits**
  (`worker-pool-acquire-permit`), and the **cycle-controller set** —
  `before-cycle-N`, `after-cycle-N`, `before-data-reload-cycle-N`,
  `after-data-reload-cycle-N`, `cycle-interval-<taskRunId>-<N>` (re-checked on
  every ≤ 100 ms sleep slice), and `before-cycle-finalize`. Batch generation and
  distribution are consumer/strategy-driven and carry no engine checkpoints —
  consumer batch loops should poll `checkpoint()` themselves.
- `requestCancellation(reason, interruptThreads=true)` additionally calls
  `Thread.interrupt()` on tracked threads — escalation for long ops stuck in
  I/O. Interrupt is never the primary mechanism; cooperative polling is.
  Engine task-run worker threads register on their task cancellation token
  for the duration of `processTask`/`processCycle` execution, so the
  single-arg `requestCancellation(reason)` and the shutdown escalation phase
  genuinely interrupt in-flight engine work. Tokens that are not the
  engine's concrete `ExecutionCancellationToken` (foreign
  `LxCancellationTokenInt` implementations) stay untracked — they remain
  cooperative-only.
- `awaitCheckpoint(timeoutMillis)` parks a long operation until the next
  checkpoint, cancellation, or timeout — use it instead of `Thread.sleep` inside
  blocking consumer calls.

Consumers obtain tokens only through the contexts — never construct or look
them up. The global root token is available via
`ModuleManager.getExecutionCancellationToken()` for engine-level use.

### Requested vs acknowledged cancellation

The snapshot stamps make the requested/acknowledged split observable (b-06):
`cancelRequestedAtNanos > 0` means a cooperative cancel was requested
(lifecycle `STOP_REQUESTED`); `cancelAcknowledgedAtNanos > 0` means the
engine observed the token at a checkpoint/poll — the first observation hops
the lifecycle `STOP_REQUESTED → STOPPING` (`cancel-acknowledged`) through
`LifecycleControllerInt.recordCancellationObservation` (default no-op for
foreign controllers). `0` with a request stamp means "still cancelling, or a
foreign `LxCancellationTokenInt` the engine cannot observe" — cooperative-only
by contract: interrupt escalation cannot reach untracked workers, the engine
logs one WARNING per run, and
`execution.cancellation.escalation.degraded` counts the degradation.
`lastCheckpointLocation` names the last observed checkpoint location
(`null` when none ran).

## `IS_APP_ACTIVE` propagation

`MAIN_MODULE_IS_APP_ACTIVE` remains the single source of truth.
`AppActivityControllerModule` (`ModuleManager.getAppActivity()`,
`LxAppActivityInt`) adds the listener registry and two notification paths:

- **Prompt path** — `$ stop`/`$ activate`-style commands call
  `requestDeactivation(reason)`/`requestActivation()` which notify subscribers
  synchronously.
- **Watchdog path** — a daemon `app-activity-watchdog` thread polls the flag
  every `EXECUTION_MODULE_ACTIVITY_WATCH_INTERVAL_MS` (default 250 ms, min 50)
  to catch direct flag writes by legacy/consumer code.

`ExecutionManagerModule` subscribes internally: on deactivation it requests
cancellation on every active workload token (`interruptThreads=true`
escalation for stragglers). Consumers can subscribe their own
`LxAppActivityListenerInt` — `onAppActivityChanged` must not block (set flags /
cancel tokens only).

## Cancellation entry points

| API | Scope | Semantics |
|-----|-------|-----------|
| `LxExecutionManagerInt.requestWorkloadCancellation(workloadRunId, reason)` | one run | accepts a workload **run id** or a workload id; propagates to the workload token and all task tokens; gated by `EXECUTION_MODULE_CANCELLATION_ENABLED` (when `false`, local cancels are rejected — global shutdown still works); reports that cancellation was *requested* — the opt-in [abandon watchdog](#abandon-watchdog-opt-in) finalizes unresponsive runs asynchronously |
| `LxWorkloadContextInt.requestWorkloadTermination(reason)` | one run, from inside workload code | cooperative stop of remaining tasks; requires non-empty reason; delegates to the manager |
| `LxExecutionCycleInt.requestEarlyTermination(reason)` | one cycle loop | ends the loop after the current cycle with outcome `TERMINATED` |
| `LxExecutionManagerInt.requestGlobalShutdown(drainTimeoutMillis)` | everything | idempotent drain: `STOP_REQUESTED` on all active runs → cooperative token cancel → bounded wait → interrupt escalation → worker-pool shutdown; never hangs past drain + escalation budget |
| `IS_APP_ACTIVE` deactivation | everything | same global drain via the app-activity subscription |

Task-level cancellation from inside `processTask`/`processCycle`: call
`context.getTaskCancellationToken().requestCancellation(reason)` or simply stop
returning success — the engine checkpoints between every unit of work.

## Abandon watchdog (opt-in)

Cancellation is cooperative, and hard-killing a stuck task is provably
impossible: `Thread.stop` is forbidden, executor isolation cannot kill a
running thread, and foreign `LxCancellationTokenInt` implementations cannot be
tracked at all. For operators who need a bound anyway,
`EXECUTION_MODULE_CANCELLATION_ABANDON_TIMEOUT_MS` (default `0` = **disabled**)
enables a bounded **abandon**:

- Every cooperative cancel entry point — `requestWorkloadCancellation`, the
  global-shutdown and `IS_APP_ACTIVE` deactivation waves, `FAIL_FAST` sibling
  cancels, and workload-initiated termination — stamps the run's first cancel
  time. `requestWorkloadCancellation` keeps its contract: it reports that
  cancellation was *requested*; abandon is asynchronous.
- When the opt-in timeout is `> 0`, the first timed cancellation lazily
  creates ONE daemon thread (`execution-abandon-watchdog`, never pinned to
  JVM exit) that polls active runs every 100 ms. It allocates nothing on the
  hot path and stops on global shutdown.
- For each run whose cancel age exceeds the timeout and which is not yet
  finalized, the watchdog first escalates
  `workloadToken.requestCancellation(reason, interruptThreads=true)` once,
  waits a short grace (250 ms), then calls the **same** `forceFinalizeRun`
  used by shutdown — the run reaches a terminal `ABANDONED` outcome with
  reason `cancellation-abandoned` and exactly one `onWorkloadFinished`.
- Exactly-once is preserved by the shared CAS claims: the zombie worker's
  late completion loses `trySetTerminalOutcome`,
  `tryClaimTerminalNotification` and `tryClaimFinishedNotification`, so it
  emits **no** post-finalize events.

Residual hazards of an abandoned run (opt-in only): the zombie keeps its pool
worker thread and permit until it exits — the effective concurrency ceiling is
reduced while it lives, but the held permit units are now accounted by the
`execution.permits.leaked.units` gauge (self-heals when the zombie releases)
and `execution.permits.leaked.total` (monotonic); shared-data strategies
(`SharedMutableDataStrategyModule`) may observe writes after the run is
declared dead; progress sessions and metrics are already finalized. A
permanently-blocked worker is **observe-only forever** — core never kills
threads; the operator surface is `LxExecutionManagerInt.fetchAbandonedRuns()`
(bounded by `EXECUTION_MODULE_ABANDONED_RUNS_MAX`, default `1024`, `-1` =
unbounded opt-in, `0` = disabled) plus the `$ exe-stats` "Abandoned audit" and
"Cancellation" rows. With the default `0` none of this exists — no watchdog
thread is created and behavior is identical to the cooperative-only model.
See [operations/known-issues.md](../../operations/known-issues.md) for the remaining documented
limitations.

## Drain and shutdown behavior

- `requestGlobalShutdown(drainTimeoutMillis)` transitions every active run
  `RUNNING → STOP_REQUESTED → STOPPING`, cancels tokens **without** interrupt
  first (cooperative drain), awaits termination, escalates
  `interruptThreads=true` for stragglers — engine task-run worker threads are
  tracked, so the escalation really does interrupt them — then shuts the
  worker pool (`shutdown` → `awaitTermination` → `shutdownNow`). Idempotent —
  safe to call twice; shutdown never hangs past the budget, and the abandon
  watchdog is stopped up front because shutdown owns its own bounded
  escalation + force-finalize. Tasks that ignore interrupts are unaffected by
  the cooperative phases: cancellation stays cooperative and there is no
  thread isolation for unresponsive task code — the opt-in
  [abandon watchdog](#abandon-watchdog-opt-in) is the only bounded escape and
  it applies outside shutdown (see
  [operations/known-issues.md](../../operations/known-issues.md)).
- Shutdown finalization notifies **exactly once at workload level**:
  `forceFinalizeRun` records the forced `ABANDONED`/`shutdown-drain-exceeded`
  outcome on every still-open task slot through the atomic first-wins
  terminal-outcome claim, then emits the single `onWorkloadFinished` —
  shutdown-drained runs DO produce a workload-level terminal event. The same
  up-front claim covers every task slot's terminal notification, so a
  straggler worker that completes after force-finalize delivers **no**
  `onTaskRunFinished` — no post-finalize task events escape. Runs rejected
  at admission unwind through `discardUnadmittedRun` with a synthesized
  `FAILED` result (a registered run escaping dispatch is instead
  force-finalized to `ABANDONED`), so every built run reaches exactly one
  `onWorkloadFinished`. Exactly-once holds, but the delivered result may
  differ: both the force-finalize notify and a straggler `fireWorkloadFinished`
  race on the same `WorkloadRun.tryClaimFinishedNotification` CAS, so a
  straggler completing concurrently can win and deliver the
  honestly-aggregated result (e.g. `COMPLETED`/`CANCELLED`) instead of the
  synthesized `ABANDONED`/`shutdown-drain-exceeded` outcome (see
  [operations/known-issues.md](../../operations/known-issues.md) for the remaining documented
  limitations).
- `LxExecutionManagerInt.awaitTermination(timeoutMillis)` blocks until every
  active run is terminal or the timeout elapses.
- The resolved per-workload `shutdownTimeoutMillis` (clamped by
  `EXECUTION_MODULE_SHUTDOWN_DRAIN_MS`) is the per-workload drain budget used
  by `runWorkloadSync`.
- `ShutdownControllerModule.shutdown(int)` invokes
  `requestGlobalShutdown(EXECUTION_MODULE_SHUTDOWN_DRAIN_MS)` as its first
  step — execution drains before performance monitor and file logging stop.
  The sequence continues with the registry-driven **teardown walk**
  (`TeardownWalkModule` stops every registered `LxTeardownInt`/`LxStoppableInt`
  — APP before CORE_INFRA, `teardownOrder()` ascending, LIFO within a class,
  EXTERNAL audit-only), then the **registry freeze** (Area-3 slot: mutations
  denied, reads live), then performance monitor stop, perf-module stop,
  file-logging stop, and the shutdown handler — each in its own failure
  isolation, so
  a failing step can never skip the remaining cleanup or JVM exit; a
  `WARNING`-level step result is expected-but-unusual and does not count as
  a failure. Additionally, the first `runWorkload` registers an
  `execution-shutdown-hook`
  JVM shutdown hook that force-finalizes any straggler task progress sessions
  when the JVM exits mid-run.
- All engine worker threads are **daemon** threads
  (`execution-worker-<poolId>-<n>`) — they can never pin JVM exit.

## Abandoned runs and leaked permits

`ABANDONED` is the terminal vocabulary for **force-finalized** runs — the
abandon watchdog's `cancellation-abandoned`, shutdown drain exceeded
(`shutdown-drain-exceeded`), and a registered `runWorkload` dispatch escape —
meaning "declared terminal while the worker may still be executing". It is
never a claim of physical termination, and it replaced `FAILED` for these
paths (see [guides/migration.md](../../guides/migration.md) and
[operations/known-issues.md](../../operations/known-issues.md)).

Exactly-once is preserved across finalization: the shared CAS claims
(`trySetTerminalOutcome`, `tryClaimTerminalNotification`,
`tryClaimFinishedNotification`) mean a zombie worker's late completion cannot
re-fire `onTaskRunFinished`/`onWorkloadFinished` or mutate the finalized
outcome — it only feeds the abandoned-run audit below.

Observability (b-05/b-06) — a permanently-blocked worker is **observe-only
forever**; core never kills threads:

- `LxExecutionManagerInt.fetchAbandonedRuns()` — a **default** method
  returning an empty success list, so foreign implementations keep compiling;
  `ExecutionManagerModule` overrides it with the bounded `AbandonedRunRecord`
  audit: abandon reason and timestamps, declared open worker-bound task slots,
  an uncapped late-arrival counter plus a bounded
  `MAX_LATE_OUTCOMES_PER_RUN = 16` forensic sample, and
  `isWorkerObservedComplete()`. Retention is bounded by
  `EXECUTION_MODULE_ABANDONED_RUNS_MAX` (default `1024`; `0` disables
  retention, `-1` is an explicit unbounded-residency opt-in; overflow evicts
  oldest-by-`abandonedAtNanos`, FIFO).
- Leaked-permit accounting on the worker pool: gauges
  `execution.permits.leaked.units` (held permit units of `ABANDONED` owners —
  **self-heals** when the zombie finishes and releases) and
  `execution.permits.leaked.total` (monotonic), exposed via
  `getLeakedPermitUnits()`/`getTrackedAbandonedOwnerCount()` and the `$ exe-stats`
  "Abandoned audit"/"Cancellation" rows — see
  [observability.md](observability.md).
- Foreign `LxCancellationTokenInt` workers can never be interrupt-escalated;
  the engine logs one WARNING per run and counts
  `execution.cancellation.escalation.degraded` (see
  [Cancellation model](#cancellation-model)).

## Failure policies

`EXECUTION_MODULE_FAILURE_POLICY` sets the global default
(`ExecutionFailurePolicy`):

| Policy | Behavior |
|--------|----------|
| `FAIL_FAST` | first failed task run cancels siblings; workload ends `FAILED` |
| `CONTINUE_INDEPENDENT` | failed task run marked `FAILED`, siblings continue; workload completes with partial-failure counts |
| `RETRY_ONCE` | each failed task run retried exactly once with a short interruptible backoff (250 ms, 50 ms slices); cancellation is never retried |

Aggregate outcome is reported through `WorkloadRunResult`
(`outcome`, `totalTasks`, `completedTasks`, `failedTasks`, `cancelledTasks`,
`itemsProcessed`, `errorMessage`) — see
[contracts.md](contracts.md#listener--lxexecutionlistenerint).

**Last verified:** 2.0.0 — 2026-12-23
