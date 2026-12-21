# Section 05 — Execution engine (ExecutionManager, LifecycleController, CycleController, worker pool, cancellation, shutdown)

Scope owner: planner B. Builds entirely on the contracts of section 04 and the post-rename module world (`XModule` classes implementing `Lx...Int` roles, `interfaces/` package, `ModuleManager` typed registry — planner A's sections 01–03 own the rename itself; all names below are `[ASSUMPTION]` pending that mapping, see OQ-5.x).

Evidence base: `research/execution-lifecycle-current.md` (greenfield engine; `ModuleManager` `TYPED_MODULES` registry `addModule`/`requireModule` at `main/ModuleManager.java:190-239`; `CoreLifecycleState` enum has only startup states `NOT_STARTED/BASIC_STARTED/STARTED/FAILED` — **no stopping states**; `ShutdownController.shutdown` at `lifecycle/ShutdownController.java:40-52` stops perf monitor then file logging then exits — no execution quiesce; `IS_APP_ACTIVE` is a bare volatile bool flipped by `$ start`/`$ stop` commands with **no listener mechanism**; only `ExecutorService` in core is perf-monitor's single-thread scheduler; non-daemon thread + lock-ordering hazards per T-0002), `research/observability-progress.md` (lock inventory §5, never-construct-`ProcessingResult`-under-lock rule, parent-aware progress overloads, `MAX_VISIBLE_PROGRESS_ROWS=8`), `research/configuration-system.md` (result/logging discipline, `successWithoutOutput` for hot paths).

Package `[ASSUMPTION]`: `io.github.dp3510.core.execution` — modules in `execution/`, models in `execution/models/`, tests mirror under `core/src/test/java/io/github/dp3510/core/execution/`.

---

## 5.1 Component map

| Component | Contract | Implementation module | Responsibility |
|---|---|---|---|
| App-activity signal | `LxAppActivityInt` + `LxAppActivityListenerInt` (`interfaces/`) | `AppActivityControllerModule` | IS_APP_ACTIVE listener/propagation mechanism (does not exist today — must be built) |
| Worker pool / scheduler | `WorkerPoolInt`, `ExecutionSchedulerInt` (`execution/spi/`) | `ExecutionWorkerPoolModule`, `ExecutionSchedulerModule` | bounded thread pool, daemon workers, global concurrency permits |
| Cancellation | `LxCancellationTokenInt` (`interfaces/` — consumer-facing via context) | `ExecutionCancellationTokenModule` (+ per-scope tokens) | cooperative cancel propagation, checkpoints, interrupt escalation |
| Lifecycle | `LifecycleControllerInt` (`execution/spi/`) | `LifecycleControllerModule` | per-workload/task/cycle state machine incl. STOP_REQUESTED/STOPPING/STOPPED |
| Cycle control | `CycleControllerInt` (`execution/spi/`) | `CycleControllerModule` | cycle init/iterate/constraints/checkpoints/metrics/finalize |
| Configuration resolution | `ConfigurationResolverInt` (`execution/spi/`) | `ExecutionProfileResolverModule` | deterministic hierarchical resolution (§04 §4.4) |
| Orchestrator | `LxExecutionManagerInt` (`interfaces/` — consumer-facing) | `ExecutionManagerModule` | registration, run orchestration, error recovery, safe termination, metrics wiring |
| Metrics | `LxExecutionMetricsInt` (`interfaces/`) | `ExecutionMetricsRegistryModule` | per-workload/task counters, timers, throughput |

Package rule (round-2): consumer-facing contracts keep `Lx...Int` in `interfaces/`; engine-internal orchestration contracts are `...Int` **without** `Lx` in `execution/spi/` because their signatures reference internal run models (`WorkloadRun`, `TaskRun`, `ExecutionTask` — §04 §4.1/4.3a).

All modules registered in `ModuleManager` typed registry under their interface class keys (`ModuleManager.addModule(LxExecutionManagerInt.class, manager)` pattern — actually keyed by the contract type consumers query, e.g. `requireModule(LxExecutionManagerInt.class)`); consumers fetch via `ModuleManager.requireModule(...)`. `[ASSUMPTION]` exact registry keys follow planner A's post-rename register scheme.

## 5.2 AppActivityControllerModule — the missing IS_APP_ACTIVE propagation

**Problem**: `MainConfigurations.IS_APP_ACTIVE` is a `public volatile boolean` flipped directly by `$ start`/`$ stop` (`StartCommand.java:18`, `StopCommand.java:18` per research). Nothing notifies subscribers; `ProcessingController` polls it every 100/500 ms. The execution engine needs prompt, listener-based propagation (requirement: "global via IS_APP_ACTIVE + local per workload/task").

**Design**:

- `LxAppActivityInt` (interface):
  ```java
  boolean isAppActive();
  ProcessingResult<String> subscribe(LxAppActivityListenerInt listener);   // returns subscription id
  ProcessingResult<Boolean> unsubscribe(String subscriptionId);
  ProcessingResult<Boolean> requestDeactivation(String reason);             // programmatic stop (used by $ stop path)
  ProcessingResult<Boolean> requestActivation();
  ```
- `LxAppActivityListenerInt`: `void onAppActivityChanged(boolean active, String reason)` — listener contract kept minimal; implementations must not block (they set flags / cancel tokens).
- `AppActivityControllerModule implements LxAppActivityInt` (+ `LxExecutableInt`-style lifecycle roles per rename):
  - Holds `CopyOnWriteArrayList`-free `ConcurrentHashMap<String, ListenerEntry>` of subscribers (DP-3510 style prefers `ConcurrentHashMap`; iteration via indexed loop over `toArray` snapshot to avoid CME — no streams).
  - `isAppActive()` delegates to `ModuleManager.getMainModule().IS_APP_ACTIVE` (post-rename accessor per REN-02/REN-03 — `IS_APP_ACTIVE` lives on `MainModule`) — **single source of truth remains the flag**; the controller adds notification, not a second state.
  - Two propagation paths (both implemented):
    1. **Command path (prompt)**: `$ start`/`$ stop` command modules are rewired post-rename to call `AppActivityController.requestDeactivation/Activation` *in addition to* (or instead of — open question OQ-5.1) flipping the flag; controller flips flag then notifies listeners synchronously on the command thread.
    2. **Watchdog path (catch-all)**: a daemon thread `app-activity-watchdog` polls the flag every `EXECUTION_MODULE_ACTIVITY_WATCH_INTERVAL_MS` (default 250 ms, from `ExecutionModule`) so direct flag writes by legacy/consumer code still propagate. Daemon = never blocks JVM exit.
  - Notification dispatch: snapshot listeners, call each inside try/catch → `ProcessingResult.error(LogStatus.EXCEPTION, ...)` per listener, continue others. **Never construct `ProcessingResult` while holding the listener-map lock** (T-0002 rule): collect under lock-free snapshot (`ConcurrentHashMap` needs no lock anyway).
  - Deactivation fans out to `ExecutionManager.onGlobalDeactivation(reason)` which cancels every active workload token with reason `"app-deactivated"`.

- Wiring: `AppActivityControllerModule` built/registered during core bootstrap after `MainConfigurations` exists (post-rename: as a module in the appropriate builder group — see §06); `ExecutionManagerModule` subscribes at init with id `"execution-manager"`.

## 5.3 ExecutionWorkerPoolModule + ExecutionSchedulerModule

**Worker pool** (`WorkerPoolInt`, SPI):

```java
public interface WorkerPoolInt {
    ProcessingResult<ExecutionPermitInt> acquirePermit(String ownerId, int maxConcurrency); // blocks with cancellation checks
    ProcessingResult<Boolean> releasePermit(ExecutionPermitInt permit);
    ProcessingResult<Boolean> submit(ExecutionTask task);          // queue a unit of work (internal type, execution/models/)
    ProcessingResult<Integer> getActiveWorkerCount();
    ProcessingResult<Integer> getQueuedCount();
    ProcessingResult<Boolean> shutdown(long timeoutMillis);          // drain + stop
    ProcessingResult<Boolean> isShutdown();
}
```

Implementation `ExecutionWorkerPoolModule`:

- Backed by `Executors.newFixedThreadPool`-style `ThreadPoolExecutor` — **but** constructed manually (`new ThreadPoolExecutor(core, max, keepAlive, SynchronousQueue/LinkedBlockingQueue, threadFactory)`) so the `ThreadFactory` produces **daemon** threads named `execution-worker-<poolId>-<n>` with an uncaught-exception handler logging via `ProcessingResult.error(LogStatus.EXCEPTION, ...)`. Rationale: research shows every existing `new Thread` is daemon-configurable and non-daemon threads caused the T-0002-class exit deadlock; worker threads must never pin JVM exit.
- Pool size = composed ceiling per section 04 §4.4 step 7: `min(availableProcessors(), EXECUTION_MODULE_MAX_CONCURRENCY, perfCeiling.getMaxWorkerThreads())` — boot value resolved once at pool start from `ExecutionModule` + one `LxPerformanceConstraintsInt` read; per-workload `ConcurrencyConfiguration.getPreferredWorkerCount()` and per-task `effectiveMaxConcurrency` are *demands* gated by `acquirePermit(ownerId, maxConcurrency)` — the permit count actually granted is `min(demand, pool ceiling, live perf ceiling)`. **Live re-read mechanism (round-2 fix)**: `acquirePermit` fetches `LxPerformanceConstraintsInt` via `ModuleManager.requireModule(LxPerformanceConstraintsInt.class)` at acquisition time (engine internals MAY read ModuleManager — only the *resolver* is forbidden from doing so; it receives the contract as an explicit parameter instead). Absent module → `UnconstrainedPerformanceConstraintsModule` sentinel (all getters return `0` = unconstrained per the perf contract). `getReservedCores()` is subtracted from the hardware bound when sizing the pool; `getDefaultWorkerPriority()` is applied as the worker threads' scheduling priority at creation. Perf ceilings may tighten mid-run (adaptive policies); they never loosen a granted permit set below what was already acquired — new acquisitions simply wait.
- **Permit model**: `acquirePermit` uses a counting gate implemented as `Semaphore`-free approach per style (no `java.util.concurrent.Semaphore` precedent in repo — actually Semaphore is fine Java; style ban list covers streams/lambdas/var/enhanced-for, not concurrency utils). Prefer `Semaphore` with `tryAcquire(timeout, unit)` inside a loop that checks the cancellation token between attempts — this gives cooperative checkpoints *during resource acquisition* (required checkpoint location). On cancellation while waiting → return `errorWithoutOutput`? No — return a typed result `ProcessingResult.error(LogStatus.WARNING, "Permit acquisition cancelled.")` so caller distinguishes cancel from failure.
- `submit(ExecutionTask task)` wraps `Runnable` that: acquires permit → runs `task.run()` (which internally drives cycle/task processing) → releases permit in `finally` → on throwable, records `ProcessingResult.error(LogStatus.EXCEPTION, "Execution worker failed.", e)` into metrics + lifecycle (never propagates to pool thread death silently). `ExecutionTask` is an internal `execution/models/` type (no `Int` suffix — consumer boundary preserved per section 04 §4.3a).
- Queue: `LinkedBlockingQueue` with configurable bound (`EXECUTION_MODULE_QUEUE_CAPACITY`, default e.g. 1024); `submit` on full queue → `RejectedExecution`-style `ProcessingResult.error` (caller decides backpressure — batch distributor blocks on permit instead).
- `shutdown(timeout)`: `executor.shutdown()` → `awaitTermination(timeout)` → `shutdownNow()` + report still-active count. Called from `ShutdownController` path (§5.8) and `$ terminate`.

**Scheduler** (`ExecutionSchedulerInt` SPI / `ExecutionSchedulerModule`): translates `ExecutionStrategyType` + `TaskSchedulingMode` (section 04 §4.6) into pool submissions; owns the run-ordering bookkeeping (which task-runs are queued/running/completed) in a `ConcurrentHashMap<String, TaskRunState>`. Does NOT contain domain logic — pure orchestration.

## 5.4 ExecutionCancellationTokenModule — cooperative cancellation

`LxCancellationTokenInt` (interface, in `interfaces/`):

```java
public interface LxCancellationTokenInt {
    boolean isCancellationRequested();
    String getCancellationReason();              // null until requested
    /**
     * Cooperative checkpoint (B3 fix): pure hot-path check — returns true to continue,
     * false when cancellation was requested. Records the location string for diagnostics.
     * Cannot fail → plain boolean (small pure helper exception to the ProcessingResult rule);
     * MUST NOT allocate/log per call — use for per-batch/per-cycle hot loops.
     */
    boolean checkpoint(String location);
    ProcessingResult<Boolean> requestCancellation(String reason);  // idempotent
    ProcessingResult<Boolean> requestCancellation(String reason, boolean interruptThreads);
    void registerCheckpoint(LxCancellationCheckpointInt checkpoint); // engine-internal hooks
    ProcessingResult<Boolean> awaitCheckpoint(long timeoutMillis);   // blocking wait variant for long ops
}
```

`ExecutionCancellationTokenModule` implementation:

- State: `volatile boolean cancellationRequested`, `volatile String reason`, `final Set<Thread> trackedThreads` (`ConcurrentHashMap.newKeySet()`-equivalent via `Collections.newSetFromMap(new ConcurrentHashMap<>())`), checkpoint list.
- **Checkpoint locations (mandatory, per requirement "cooperative checkpoints between batches/cycles/tasks/resource-acquisition")**: engine calls `token.checkpoint("<location>")` (the boolean method added in B3 — pure check, safe for hot loops) at: before/after each batch dispatch, before/after each cycle iteration, before/after each task start/finish, inside `acquirePermit` wait loop, inside `CycleController` sleep intervals (implemented as interruptible sleep loop checking token every ≤100 ms), and once before finalization. `registerCheckpoint`/`awaitCheckpoint` remain for blocking long-op waits (e.g. inside a consumer I/O call that can park).
- `requestCancellation(reason, interruptThreads=true)`: sets flag, then `Thread.interrupt()` on all tracked threads — used for **long ops** (requirement: "long ops need interrupt/timeout"). Interrupt is escalation, not the mechanism: correct consumers poll `isCancellationRequested()`; interrupt covers stuck I/O where the consumer registered its thread.
- Token hierarchy: workload token is parent; each task gets a child token (`LxCancellationTokenInt` impl supports `createChild()` — internal method on module, interface exposes `getParentToken()`). Child cancel ⇒ only that task; parent/global cancel ⇒ cascades to all children (walk via parent linkage at check time — child checks `self || parent.isCancellationRequested()`).
- Global linkage: `ExecutionManager` subscribes to `LxAppActivityInt`; on deactivation calls `workloadToken.requestCancellation("app-deactivated", true)` for every active workload. Per-workload local cancel: `ExecutionManager.requestWorkloadCancellation(workloadId, reason)` public API (also invocable from a future `$ exe-cancel` command — control surface is another planner's section; engine exposes the API now).
- Thread tracking: worker threads register/unregister with the token of the unit they run (`token.trackCurrentThread()`/`untrack`) inside the `ExecutionTask` wrapper — bounded set, cleaned in `finally`.

## 5.5 LifecycleControllerModule — state machine

`ExecutionLifecycleState` enum (`execution/models/`):

```
REGISTERED → READY → RUNNING → COMPLETED
                │        ├→ STOP_REQUESTED → STOPPING → STOPPED
                │        └→ FAILED
                └→ (validation failure) → FAILED
```

- `STOP_REQUESTED`: cancellation requested, in-flight checkpoints not yet drained.
- `STOPPING`: quiesce in progress — no new batches/tasks accepted, workers draining.
- `STOPPED`: all workers released permits, progress sessions finalized, data released. Terminal.
- `COMPLETED`/`FAILED` also terminal. `FAILED` carries `failureReason` + last error `ProcessingResult` message.
- Transitions enforced by `LifecycleControllerModule.transition(state, reason)` → `ProcessingResult<ExecutionLifecycleState>`: validates against an explicit allowed-transition table (enum→set), invalid → `ProcessingResult.error(LogStatus.ERROR, "Illegal lifecycle transition [from] -> [to].")`.
- **Concurrency**: state held in `volatile ExecutionLifecycleState` + transition lock (`synchronized` on controller for the check-and-set — short critical section, **no `ProcessingResult` construction inside the lock**: compute result, exit lock, then construct — T-0002 rule). Listeners (`LxLifecycleListenerInt.onStateChanged`) notified after lock release.
- Scopes: one `LifecycleControllerModule` instance per workload run and per task run (cheap objects, not ModuleManager modules — they're created by the manager per run). `[ASSUMPTION]` naming: class `ExecutionLifecycleControllerModule` vs role `LifecycleControllerInt`(SPI).
- `$`-visible state: manager exposes `fetchWorkloadStates()` returning immutable snapshots for the stats command (section owned elsewhere).

## 5.6 CycleControllerModule — centralized cycle control

`CycleControllerInt`(SPI) / `CycleControllerModule` — owns the per-task (or per-workload, per `CycleConfiguration` scope) cycle loop:

```java
ProcessingResult<CycleRunOutcome> runCycles(TaskRun taskRun, LxCycleProcessorInt processor,
                                            LxExecutionContextInt context);
```

Algorithm (each step emits progress + checkpoint + metric):

1. **Init**: resolve `CycleConfiguration` from profile; validate `maxCycles` against global `EXECUTION_MODULE_MAX_CYCLES` cap (already clamped by resolver — controller re-checks defensively); prepare data via the scope-correct strategy method — `prepareSharedData` for `SHARED_*` (workload scope, once) or `prepareTaskData` for `COPY_PER_TASK`/`RELOAD_PER_TASK` (task scope, per §04 §4.5); create cycle-scoped `LxExecutionCycleInt` impl; start `startStepProgress("cycles-<taskId>", effectiveMaxCycles-or-estimated, ...)` — for unbounded cycles use PERCENT mode driven by duration or a large step total with `advanceSkippedSteps`? **Decision**: unbounded cycles → PERCENT progress on elapsed-vs-`maxDurationMillis` if set, else STEPS with total = `maxCycles` when bounded; truly unbounded+unlimited → progress session with total = -1 sentinel is NOT supported by `TerminalProgressState` — use a single indeterminate-ish step bar updated per cycle via `advanceSteps(1)` against `totalSteps = UNBOUNDED_CYCLE_PROGRESS_WINDOW` (internal constant, e.g. 100 — NOT an env var) — mark as implementation detail, OQ-5.4.
2. **Iterate**: for `cycleIndex` in `0..maxCycles-1` (or until termination):
   - checkpoint `"before-cycle-N"` → abort loop if cancelled (finalize progress `completeInterrupted`, release data, return success-with-cancelled flag — distinguish cancel from failure: return `ProcessingResult.success(..., CycleRunOutcome.CANCELLED)` payload or a dedicated `ProcessingResult<Boolean>` with data=false + WARNING log? **Decision**: return `ProcessingResult<CycleRunOutcome>` enum payload `COMPLETED|CANCELLED|TERMINATED|FAILED` — richer than boolean, still one result type).
   - enforce **max duration**: `System.nanoTime() - runStart > maxDurationMillis` → terminate gracefully (outcome `TERMINATED`, reason logged).
   - enforce **cycle interval**: interruptible sleep in ≤100 ms slices checking token (checkpoint every slice).
   - evaluate `LxCycleTerminationConditionInt` (consumer/global condition) → `TERMINATED`.
   - invoke `processor.processCycle(cycle, context)`; non-success → mark FAILED, abort.
   - `cycleIndex++`, `advanceStep()` on progress, record per-cycle metric (duration, outcome).
3. **Conditional data reload**: when `isReloadPerCycle()`, call `dataStrategy.releaseData` + `prepareData` between cycles (checkpoint before/after — reload is a long-op candidate for interrupt).
4. **Finalization** (always, via try/finally-equivalent DP-3510 style — no exceptions thrown but finally still used for cleanup): release data via `releaseData` (log-and-continue on failure), finalize progress exactly once, emit cycle summary metric + `MESSAGE`-level milestone log (per progress-vs-MESSAGE convention: cycle completion milestones = `MESSAGE` OK; per-cycle progress = bars).
5. **Checkpoints for resume**: `LxExecutionCheckpointInt` saved via `context.saveCheckpoint` at each cycle boundary when `CancellationConfiguration.isCheckpointingEnabled()` — payload opaque; **in-run resume only** (restart-resume out of scope, OQ-4.5).

## 5.7 ExecutionManagerModule — orchestrator

`LxExecutionManagerInt`:

```java
ProcessingResult<String> registerWorkload(LxWorkloadInt workload);        // returns workloadRunId
ProcessingResult<Boolean> unregisterWorkload(String workloadRunId);      // only when not RUNNING
ProcessingResult<String> runWorkload(String workloadRunId);              // async: returns runId; or runWorkloadSync for caller-thread
ProcessingResult<String> runWorkloadSync(String workloadRunId);          // blocks caller (used by ProcessingController-style loops/tests)
ProcessingResult<Boolean> requestWorkloadCancellation(String workloadRunId, String reason);
ProcessingResult<Boolean> requestGlobalShutdown(long drainTimeoutMillis);
ProcessingResult<List<WorkloadStateSnapshot>> fetchWorkloadStates();
ProcessingResult<Boolean> awaitTermination(long timeoutMillis);
ProcessingResult<String> addRunListener(String workloadRunId, LxExecutionListenerInt listener); // consumer observability hook (§04 §4.6)
```

Responsibilities:

- **Registration**: validate workload (`validateInputArgs`-style private validator + `workload.validate()`), resolve nothing yet (resolution is per-run so config objects can be swapped before run — `replaceWorkload` API), store in `ConcurrentHashMap<String, RegisteredWorkload>`; duplicate id → error.
- **Run orchestration** (`runWorkload`):
  1. `LifecycleController.transition(REGISTERED→READY→RUNNING)`.
  2. `workload.fetchTasks()` → fresh task list **once per run** → for each task: `task.validate()` + config `validate()`.
  3. Fetch `LxPerformanceConstraintsInt` once per run via `ModuleManager.requireModule(LxPerformanceConstraintsInt.class)` (absent → `UnconstrainedPerformanceConstraintsModule` sentinel, all `0`) → per task: `ConfigurationResolverInt.resolve(workload, task, ModuleManager.getExecutionModule(), perfConstraints)` (SPI; perf ceilings passed explicitly — resolver never reads ModuleManager) → `ExecutionProfile` → build `LxWorkloadContextInt` once per run + `LxExecutionContextInt` per task (task token child of workload token, metrics handle, progress parent = workload progress session) → wrap in `LxTaskProcessorInt` check → hand internal `TaskRun` descriptor to `ExecutionSchedulerModule` per `TaskSchedulingMode`.
  4. Scheduler dispatches to `WorkerPoolInt`(SPI) / strategy modules (`BatchDistributionStrategyModule`/`PartitioningStrategyModule` per profile). Dispatch is **async** — `scheduleTasks` returns on acceptance.
  5. **Outcome aggregation via listener (B1)**: the manager registers an `LxExecutionListenerInt` on the `WorkloadRun` before dispatch. Each `onTaskRunFinished(TaskRunResult)` updates the run's terminal-state map (`ConcurrentHashMap<String, TaskRunResult>`) and counts down the run latch; when all task-runs are terminal, `onWorkloadFinished(WorkloadRunResult)` fires (exactly once, on the last-finishing worker thread — listener contract §04 §4.6) → manager transitions lifecycle to `COMPLETED`/`FAILED`/`STOPPED`, records `recordWorkloadCompletion`, unregisters-or-keeps per `isAutoUnregister()`. `runWorkloadSync` = `runWorkload` + await the same latch with `CancellationConfiguration.getShutdownTimeoutMillis()`/global drain budget; `runWorkload` (async) returns the workloadRunId immediately after dispatch acceptance. Listener exceptions never affect outcomes (contract §4.6).
- **Error recovery policy** (per `ExecutionModule.EXECUTION_MODULE_FAILURE_POLICY`): `FAIL_FAST` (default: first task failure cancels siblings → workload FAILED), `CONTINUE_INDEPENDENT` (failed task marked FAILED, siblings continue; workload completes with partial-failure report), `RETRY_ONCE` (single retry per task with backoff — bounded, no infinite retry). Policy is global-configurable, per-workload overridable only to a *stricter* value (never weaker than global — same ceiling rule as other safety keys).
- **State tracking**: `ConcurrentHashMap<String, WorkloadRunState>` — runId → {workloadId, lifecycle controller, token, startedAt, per-task states, outcome}. Snapshots are immutable copies for stats.
- **Safe termination**: `requestGlobalShutdown(drainTimeout)` → transition all RUNNING workloads to STOP_REQUESTED → cancel tokens (no interrupt first — cooperative drain) → `awaitTermination` → escalate `interruptThreads=true` for stragglers → pool `shutdown(timeout)` → final states STOPPED/FAILED. Idempotent; safe to call twice.
- **Metrics wiring**: on every task-run terminal transition, `ExecutionMetricsRegistryModule.recordTaskCompletion(taskRun, outcome, durationNanos, itemsProcessed)`; on workload terminal, `recordWorkloadCompletion`. All metric writes use `errorWithoutOutput`-style quiet paths internally (metrics must never flood logs — registry writes to memory + optional throttled file line mirroring `PerformanceMonitor.writeStatsFileEntry` pattern).
- **Progress wiring**: `runWorkload` called from a command/thread with an active progress session → manager starts `startStepProgress("workload-<id>", taskCount, desc, parentProgress=null→implicit)`; per-task sessions use the **explicit** workload handle as parent (section 04 §4.7). `runWorkloadSync` on a bare thread with no active session → `startProgress` creates a root session (renders standalone — acceptable, documented).

## 5.8 ShutdownController integration

Modify `lifecycle/ShutdownController.shutdown(int)` (post-rename module equivalent):

```java
shutdown(status):
  1. NEW: ModuleManager.requireModule(LxExecutionManagerInt.class)
        .requestGlobalShutdown(EXECUTION_MODULE_SHUTDOWN_DRAIN_MS).getData()  // best-effort, ignore failure
  2. existing: stop LxPerformanceMonitorInt
  3. existing: FileLoggingController.stopWithResult()
  4. SHUTDOWN_HANDLER.shutdown(status)
```

- Drain budget from `ExecutionModule.EXECUTION_MODULE_SHUTDOWN_DRAIN_MS` (default e.g. 5000). If drain exceeds budget → escalate interrupts → proceed anyway (shutdown must never hang — T-0002 lesson).
- Also register a `Runtime.addShutdownHook`-style safety? FileLoggingController already has one; execution manager relies on `ShutdownController` path + JVM hook ordering is not guaranteed — **decision**: manager's `requestGlobalShutdown` is also invoked from a best-effort hook registered lazily on first `runWorkload` (daemon hook thread `execution-shutdown-hook`), mirroring `FileLoggingController.ensureShutdownHook`. OQ-5.5.
- `$ terminate` command flows through `ShutdownController` → gets drain for free. `$ stop` (IS_APP_ACTIVE=false) triggers graceful workload stop **without** JVM exit — the key user-facing distinction.

## 5.9 Threading & lock discipline (hard rules for implementers)

1. **Daemon threads only** for all engine-created threads (`execution-worker-*`, `app-activity-watchdog`, `execution-shutdown-hook`).
2. **Never construct `ProcessingResult` while holding**: listener-map locks, lifecycle transition locks, token state locks, pool internal locks, `CAPTURE_LOCK`/`OUTPUT_LOCK`/console locks (T-0002 ABBA precedent). Pattern: mutate under lock → release → construct result.
3. `volatile` for flags (`cancellationRequested`, lifecycle state, pool shutdown flag); `ConcurrentHashMap` for registries; `synchronized` only for short check-and-set transitions.
4. No streams/lambdas/enhanced-for/`var` — indexed loops; `Runnable` wrappers are anonymous classes or `ExecutionTask implements Runnable`.
5. Interrupt handling: catch `InterruptedException` → restore flag (`Thread.currentThread().interrupt()`) → treat as cancellation checkpoint → return cancelled outcome, never swallow.
6. Every observable long action gets its own progress bar (nested under task/workload sessions): data load, per-cycle processing, batch distribution drain, shutdown drain.
7. Hot loops (per-batch, per-item, per-permit-attempt) use `...WithoutOutput` result variants or plain boolean checks — no per-item log records.

## 5.10 Step decomposition (engine layer)

Step ids mirror STATUS.md EXE rows; `depends_on` uses the concrete post-split ids already recorded there (FND-01/02b/03/04b/08, REN-*, PERF-02, NMT-01, EXE-*).

### Step EXE-06 — AppActivityControllerModule (IS_APP_ACTIVE propagation)
- id: EXE-06
- stage: implementation
- title: `LxAppActivityInt`/`LxAppActivityListenerInt` contracts + `AppActivityControllerModule` + `$ start`/`$ stop` rewiring
- goal: §5.2 lands — listener registry, command-path notify + `app-activity-watchdog` daemon poll, deactivation fan-out hook for `ExecutionManagerModule`.
- depends_on: [FND-01, FND-04b, EXE-01]
- touches: [interfaces/LxAppActivityInt.java + LxAppActivityListenerInt.java (if not already in EXE-01 — contract files may land there; module impl here), execution/AppActivityControllerModule.java, terminal/available_commands/{StartCommand,StopCommand} equivalents post-rename]
- inputs: [sections/05 §5.2, research/execution-lifecycle-current.md §4/§6]
- outputs: [contracts (if not in EXE-01), AppActivityControllerModule, rewired start/stop commands, unit tests: subscribe/notify/watchdog/exception-isolation]
- acceptance:
  - flag flip via command notifies subscribers synchronously; direct flag write propagates within watchdog interval
  - throwing listener logged via `ProcessingResult.error(EXCEPTION)` and does not affect other listeners or the flag
  - watchdog thread is daemon named `app-activity-watchdog`; `mvn -B -ntp -f core/pom.xml test` green
- size: one module + two command edits

### Step EXE-07 — ExecutionWorkerPoolModule + ExecutionSchedulerModule
- id: EXE-07
- stage: implementation
- title: `WorkerPoolInt` SPI impl — bounded daemon-thread pool, cancellation-aware permits, live perf-ceiling reads, drain shutdown; scheduler skeleton
- goal: §5.3 lands — `ExecutionWorkerPoolModule` (manual `ThreadPoolExecutor`, daemon `execution-worker-<poolId>-<n>` factory, `LinkedBlockingQueue` bound `EXECUTION_MODULE_QUEUE_CAPACITY`, `acquirePermit` loop with `checkpoint()` + live `LxPerformanceConstraintsInt` re-read via `ModuleManager.requireModule`, `getReservedCores`/`getDefaultWorkerPriority` applied, `shutdown(timeout)` drain) + `ExecutionSchedulerModule` run-ordering bookkeeping.
- depends_on: [EXE-01, EXE-04, PERF-02]
- touches: [execution/spi/WorkerPoolInt.java + ExecutionSchedulerInt.java (if not in EXE-04), execution/ExecutionWorkerPoolModule.java, execution/ExecutionSchedulerModule.java]
- inputs: [sections/05 §5.3, sections/04 §4.4 step 7, LxPerformanceConstraintsInt contract (PERF-02)]
- outputs: [pool + scheduler modules, unit tests: permit bound, cancel-while-waiting, daemon-thread check, drain shutdown, live ceiling tighten]
- acceptance:
  - all pool threads daemon; `shutdown(timeout)` drains then `shutdownNow` with active-count report
  - permit grant = `min(demand, pool ceiling, live perf ceiling)`; tightened perf ceiling blocks NEW acquisitions immediately
  - cancellation during permit wait returns promptly (≤100 ms checkpoint granularity) with WARNING result
  - `mvn -B -ntp -f core/pom.xml test` green
- size: one module pair (pool + scheduler skeleton)

### Step EXE-08 — ExecutionCancellationTokenModule
- id: EXE-08
- stage: implementation
- title: `LxCancellationTokenInt` impl — parent/child tokens, `checkpoint(location)` hot path, interrupt escalation, thread tracking
- goal: §5.4 lands — token impl with volatile flag/reason, child-token parent cascade, tracked-thread set, `requestCancellation(reason, interruptThreads)`, checkpoint call-site helpers used by pool/cycle/manager.
- depends_on: [EXE-01]
- touches: [execution/ExecutionCancellationTokenModule.java (+ token impl class), interfaces/LxCancellationTokenInt.java if not in EXE-01]
- inputs: [sections/05 §5.4, LxCancellationCheckpointInt SPI if defined]
- outputs: [token module + tests: idempotent cancel, child cascade, checkpoint boolean semantics, interrupt propagation to tracked threads]
- acceptance:
  - `checkpoint()` allocates/logs nothing per call (hot-path rule); returns false once cancelled
  - child token cancelled ⇒ parent unaffected; parent/global cancel ⇒ all children observe via cascade check
  - `mvn -B -ntp -f core/pom.xml test` green
- size: one module

### Step EXE-09 — LifecycleControllerModule + ExecutionLifecycleState
- id: EXE-09
- stage: implementation
- title: Per-run state machine with STOP_REQUESTED/STOPPING/STOPPED
- goal: §5.5 lands — `ExecutionLifecycleState` enum + `LifecycleControllerInt` SPI impl `LifecycleControllerModule`: allowed-transition table, volatile state + short synchronized check-and-set (no `ProcessingResult` inside lock), post-lock listener notify, immutable `WorkloadStateSnapshot` for stats.
- depends_on: [EXE-01]
- touches: [execution/models/ExecutionLifecycleState.java, execution/LifecycleControllerModule.java (+ snapshot model), execution/spi/LifecycleControllerInt.java if not placed earlier]
- inputs: [sections/05 §5.5]
- outputs: [enum + controller + transition-table tests: every legal/illegal transition, concurrent transition safety]
- acceptance:
  - illegal transition → `ProcessingResult.error` naming from→to; terminal states reject all transitions
  - no `ProcessingResult` constructed inside the transition lock (verified by inspection + concurrency test)
  - `mvn -B -ntp -f core/pom.xml test` green
- size: one module + enum

### Step EXE-10 — CycleControllerModule
- id: EXE-10
- stage: implementation
- title: Centralized cycle loop — constraints, checkpoints, conditional reload, metrics, finalization
- goal: §5.6 lands — `CycleControllerInt` SPI impl: init (scope-correct `prepareSharedData`/`prepareTaskData`), iterate with `checkpoint("before-cycle-N")`, max-cycles/max-duration/interval enforcement, `LxCycleTerminationConditionInt` evaluation, per-cycle metrics + progress (`startStepProgress`, sliding-window for unbounded), interruptible interval sleep ≤100 ms slices, try/finally-equivalent release+finalize, `ProcessingResult<CycleRunOutcome>` (`COMPLETED|CANCELLED|TERMINATED|FAILED`).
- depends_on: [EXE-03, EXE-05, EXE-08, EXE-09]
- touches: [execution/CycleControllerModule.java, execution/spi/CycleControllerInt.java, execution/models/ cycle impls]
- inputs: [sections/05 §5.6, EXE-03 strategy modules, EXE-08 token, EXE-09 lifecycle]
- outputs: [cycle controller + tests: bounded cycles, max-duration terminate, interval cancel mid-sleep, reload-per-cycle data swap, finalize-on-failure]
- acceptance:
  - every exit path (complete/cancel/terminate/fail) releases data + finalizes progress exactly once
  - cancellation observed at every documented checkpoint location
  - `mvn -B -ntp -f core/pom.xml test` green
- size: one module (largest engine module — split data-prep vs loop only if review demands)

### Step EXE-11 — ExecutionManagerModule
- id: EXE-11
- stage: implementation
- title: Orchestrator — registration, async runs, listener aggregation, failure policies, safe termination
- goal: §5.7 lands — `LxExecutionManagerInt`: `registerWorkload`/`unregisterWorkload`/`runWorkload`/`runWorkloadSync`/`requestWorkloadCancellation`/`requestGlobalShutdown`/`awaitTermination`/`fetchWorkloadStates`/`addRunListener`; per-run `LxPerformanceConstraintsInt` fetch; `WorkloadRun`/`TaskRun` bookkeeping; `FAIL_FAST`/`CONTINUE_INDEPENDENT`/`RETRY_ONCE` policies; progress wiring (workload + explicit-parent task sessions).
- depends_on: [EXE-05, EXE-06, EXE-07, EXE-08, EXE-09, EXE-10, EXE-12]
- touches: [interfaces/LxExecutionManagerInt.java (if not in EXE-01), execution/ExecutionManagerModule.java, execution/models/ run-state models]
- inputs: [sections/05 §5.7, all upstream engine modules]
- outputs: [manager module + integration-ish unit tests with fake workload/tasks]
- acceptance:
  - `runWorkload` returns after dispatch; `runWorkloadSync` blocks to terminal outcome; `onWorkloadFinished` fires exactly once
  - failure policy matrix tested (fail-fast cancels siblings; continue-independent completes partial; retry-once bounded)
  - global shutdown: STOP_REQUESTED→drain→STOPPED/FAILED, idempotent, never hangs past drain+escalation budget
  - `mvn -B -ntp -f core/pom.xml test` green
- size: one module (orchestrator — expect the largest engine file; keep helpers in models package)

### Step EXE-12 — ExecutionMetricsRegistryModule
- id: EXE-12
- stage: implementation
- title: `LxExecutionMetricsInt` impl — per-workload/task counters, timers, throughput, throttled file line
- goal: §5.7 metrics wiring target — registry recording `recordTaskCompletion`/`recordWorkloadCompletion`, in-memory series for `fetchWorkloadStates`/stats commands, optional throttled `ProcessingResult` INFO file line per `EXECUTION_MODULE_METRICS_LOG_INTERVAL_MS` (perf-stats pattern, single sink).
- depends_on: [EXE-01]
- touches: [execution/ExecutionMetricsRegistryModule.java, execution/models/ metric series types]
- inputs: [sections/05 §5.7 metrics bullet, research/observability-progress.md §6.1]
- outputs: [registry module + tests: counter/timer correctness, throttle gating, quiet-path (no per-record log spam)]
- acceptance:
  - metric writes never construct non-WithoutOutput `ProcessingResult`s per record
  - throttled file line respects interval + `EXECUTION_MODULE_METRICS_ENABLED`
  - `mvn -B -ntp -f core/pom.xml test` green
- size: one module

### Step EXE-13 — ShutdownController integration + termination polish
- id: EXE-13
- stage: implementation
- title: Drain-before-exit wiring + execution shutdown hook + cancel API exposure
- goal: §5.8 lands — `ShutdownController.shutdown` gains `requestGlobalShutdown(EXECUTION_MODULE_SHUTDOWN_DRAIN_MS)` step before perf-monitor/file-logging stops; best-effort `execution-shutdown-hook` registered on first run; `$`-reachable local cancel path documented/exposed; progress finalization audit across all terminal transitions.
- depends_on: [EXE-11, FND-08]
- touches: [lifecycle/ShutdownController (post-FND-08 location), execution/ExecutionManagerModule (hook registration), terminal command surface if cancel command added here — else defer to EXE-18/control-surface planner]
- inputs: [sections/05 §5.8–5.9, EXE-11 manager API]
- outputs: [shutdown wiring + tests: shutdown during active run drains then exits handler; hook idempotent]
- acceptance:
  - `ShutdownController.shutdown` completes within drain budget + escalation even with stuck workers (daemon threads cannot block exit)
  - second `shutdown` call safe; `mvn -B -ntp -f core/pom.xml test` green
- size: one integration concern

### Step EXE-14 — Integration validation
- id: EXE-14
- stage: tests
- title: End-to-end in-test workloads + full verify
- goal: §5.10 validation — test-suite workloads exercising sequential scheduler, parallel scheduler, RELOAD_PER_TASK, cooperative cancel mid-cycle, listener aggregation, shutdown drain; full build green.
- depends_on: [EXE-13]
- touches: [core/src/test/java/io/github/dp3510/core/execution/ (integration test files only)]
- inputs: [all EXE-01..13 outputs, sections/05 §5.10]
- outputs: [integration tests + verification evidence]
- acceptance:
  - tests demonstrate: ordered sequential run, bounded-parallel run with max-in-flight assertion, reload-per-task data freshness, cancel → STOPPED with INTERRUPTED progress, shutdown drain path
  - `mvn -B -ntp -f core/pom.xml clean verify` green — record output in STATUS verification log
- size: one test group

### Step EXE-18 — Execution stats/status commands
- id: EXE-18
- stage: implementation
- title: `$ exe-stats`/`$ exe-status`-style commands over `ExecutionMetricsRegistryModule` + `fetchWorkloadStates()`
- goal: PLAN §9 control surface — non-interactive `LxNonInteractiveCommandInt` commands emitting strict `Output.printSection`/`printTable` rows: workload/run states (lifecycle, token state, per-task outcomes, durations), engine pool stats (active/queued workers, permits), metrics series summaries. Command names finalized per NMT-01 naming table (`$ exe-stats` snapshot vs `$ exe-status` live — or single command per table outcome).
- depends_on: [EXE-12, FND-04b, NMT-01]
- touches: [terminal/available_commands/ (post-FND-04b location) new *Command classes, CommandSetter registration lines, $ help entry if layer help covers it]
- inputs: [sections/05 §5.7 state tracking + §5.10 step map, research/observability-progress.md §3 command conventions, NMT-01 naming table]
- outputs: [command class(es) + registration + tests where command surface is testable]
- acceptance:
  - command names match NMT-01 table exactly (no invented names); registered via `placeCommand`/`replaceCommand` per convention
  - output uses strict table/section format (`Output.printSection`/`printTable`, `AnsiText` helpers — no caption machinery)
  - renders correctly with zero registered workloads (empty-state rows, no NPE)
  - `mvn -B -ntp -f core/pom.xml clean verify` green
- size: one command group (1–2 commands)

## 5.11 Open questions (section 05)

- **OQ-5.1** Do `$ start`/`$ stop` commands get rewired to `AppActivityController.requestActivation/Deactivation`, or does the watchdog (250 ms poll) suffice? Rewire = prompt + single code path; watchdog alone = zero command changes but up-to-250 ms latency. Recommend rewire + watchdog fallback.
- **OQ-5.2** RESOLVED (critic round 1): internal runnable type is `ExecutionTask` (no `Int` suffix, `execution/models/`) with `void run()` — pool threads cannot return results; outcomes flow via `LxExecutionListenerInt` callbacks + metrics/lifecycle.
- **OQ-5.3** Unbounded-cycle progress representation (OQ-5.4 in §4 was misnumbered — this is the sliding-window decision): confirm sliding-window STEPS bar vs PERCENT-on-duration.
- **OQ-5.4** RESOLVED: failure policy lives on `ExecutionModule.EXECUTION_MODULE_FAILURE_POLICY` (global) with per-workload clamp-to-stricter, consistent with §04 §4.4 ceiling rule.
- **OQ-5.5** JVM shutdown-hook for execution drain: add own hook vs rely on `ShutdownController` only. Recommend own best-effort hook (ordering vs FileLoggingController hook unspecified).
- **OQ-5.6** Whether `runWorkload` async uses pool threads for orchestration itself or a dedicated `execution-orchestrator` thread — recommend orchestration on caller thread up to dispatch, workers only for task execution (avoids thread explosion).
