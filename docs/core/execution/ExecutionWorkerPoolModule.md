# ExecutionWorkerPoolModule

`io.github.dp3510.core.execution.ExecutionWorkerPoolModule` — bounded worker pool for task runs.
Implements the `WorkerPoolInt` SPI (`execution/spi/`). `ModuleManager.getExecutionWorkerPool()` was removed in 2.0.0 (dangerous-use
internal wiring surface); consumers reach the pool through
`ModuleManager.getModule(WorkerPoolInt.class)` or `LxExecutionManagerInt`,
and `initWorkerPool()` remains the engine wiring path.

## Contract highlights

- `acquirePermit(...)` / `releasePermit(...)` — `ExecutionPermitInt` permits bound concurrency;
  acquisition re-reads live perf-module ceilings (tighten-only) at permit time.
- `submit(...)` — queues a runnable; queue capacity comes from
  `EXECUTION_MODULE_QUEUE_CAPACITY`.
- `getActiveWorkerCount()`, `getQueuedCount()`, `isShutdown()`, `shutdown(...)`.
- `registerOwnerToken` / `unregisterOwnerToken` — ownership tracking used by drain/shutdown.

Worker threads are daemon threads. Permit acquisition emits the
`worker-pool-acquire-permit` cancellation checkpoint. The wait is unbounded by
default; `EXECUTION_MODULE_PERMIT_WAIT_ENABLED=true` bounds it by
`EXECUTION_MODULE_PERMIT_WAIT_MILLIS` (expiry → WARNING result, no permit
units consumed) while cancellation/shutdown/interrupt keep their prompt exits.

Sizing inputs: `EXECUTION_MODULE_MAX_CONCURRENCY` (global ceiling),
`EXECUTION_MODULE_MAX_PARALLEL_TASKS_PER_WORKLOAD` (per-workload fan-out), and the composed
concurrency formula — see [configuration.md](configuration.md).

## adaptive-policy-targets (s3/s5) — priority queue, delay preamble, live ceilings

- **`PriorityAwareWorkerQueue`** replaces the old `LinkedBlockingQueue`:
  10 FIFO lanes on the Thread priority scale (1..10, higher = picked up
  sooner; default lane 5 = NORM) sharing ONE capacity bound, so the
  `EXECUTION_MODULE_QUEUE_CAPACITY` residency bound and the atomic
  accept-or-reject contract are preserved exactly. Dequeue scans lane
  heads only (FIFO within a lane) and picks the max *effective* level —
  `min(10, baseLevel + waitedNanos / agingStepNanos)` — ties broken by
  lowest offer sequence. A level-1 entry reaches effective 10 after 9
  aging steps (~4.5 s at the default
  `EXECUTION_MODULE_PRIORITY_AGING_STEP_MILLIS=500`) and thereafter
  competes by sequence only: **no unbounded starvation path**. With all
  entries on one level the queue is pure FIFO — identical to the previous
  behavior. This is queue ordering only — never JVM `Thread.setPriority`,
  never permit-grant ordering.
- **Stamped-at-enqueue priority**: the level is resolved ONCE at
  `submit()` — an explicit `ExecutionTask.priorityHint` (> 0, additive
  ctor arg, forward seam: no producer sets it yet) wins over the adaptive
  `WORKER_PRIORITY` directive read via `LxAdaptiveRuntimeStateInt`;
  `<= 0`/absent directive → default lane 5; everything clamps to 1..10.
  Already-queued entries keep their stamped level — directive changes
  affect only subsequently submitted tasks.
- **Scheduling-delay preamble (s5)**: `runSubmittedTask` calls
  `applyAdaptiveSchedulingDelay` as its first statement — post-dequeue,
  pre-permit. A positive `getSchedulingDelayMillis()` parks the worker
  thread in ≤ 50 ms slices (`PERMIT_WAIT_SLICE_MILLIS`) until the
  snapshot deadline; the value is read once per task at dequeue (a
  mid-delay directive change neither extends nor shortens the in-flight
  park). Delayed tasks hold **no permit units**. Cancel/shutdown-aware:
  the owner token's checkpoint/`awaitCheckpoint` give interruptible parks;
  cancel or shutdown exits the delay early and the task still runs
  (exactly-once terminal semantics preserved); owners without a token park
  via `Thread.sleep` slices. Fail-open: any exception → task runs
  undelayed. Disarmed (`<= 0`/absent module) costs ~3 volatile/CHM reads
  and adds zero latency.
- **Live concurrency ceiling (s1)**: `resolveLiveCeiling()` additionally
  `min()`s `getConcurrencyCeiling()` against the pool/perf caps on every
  permit attempt — tighten-only for held permits (never revoked); RELAX
  directives can raise the bound back toward the static ceilings.
- **Counters** (`$ exe-stats` pool rows): `ADAPTIVE_DELAYED_TASKS` counts
  tasks that actually parked; `ADAPTIVE_DELAY_NANOS` sums their wall-clock
  delay nanos. Absent pool/foreign `WorkerPoolInt` → `MISSING`.

## lifecycle-hardening (Areas 4-5)

- Implements `LxTeardownInt` (`TeardownOwnership.CORE_INFRA`, `teardownOrder() = 0` —
  the default band; LIFO tie-break stops late-registered producers first). `stop()`
  delegates to `shutdown(EXECUTION_MODULE_SHUTDOWN_DRAIN_MS)`; idempotent per the
  `LxStoppableInt` contract.
- **Leaked-permit accounting (b-05):** permit units still held by owners declared
  `ABANDONED` are tracked and exposed as the
  `execution.permits.leaked.units` gauge (self-heals when the zombie worker finally
  releases) and `execution.permits.leaked.total` (monotonic), plus
  `getLeakedPermitUnits()`/`getTrackedAbandonedOwnerCount()` — surfaced on `$ exe-stats`
  as the pool rows `LEAKED_PERMIT_UNITS`/`ABANDONED_OWNERS`. A permanently-blocked
  worker is observe-only forever — core never kills threads; this accounting plus
  `LxExecutionManagerInt.fetchAbandonedRuns()` is the operator surface.

**Last verified:** 2.0.0 — 2026-12-23
