# Section 04 — Execution contracts (workload/task/subtask/cycle/profile/context + hierarchical configuration)

Scope owner: planner B (execution sections 04–06). Depends conceptually on the foundation rename steps owned by planner A (sections 01–03): post-rename world = `modules/` naming, `XModule` concrete classes, role-based `Lx...Int` interfaces in `interfaces/`, builders interfaced and registered. **All names below are design proposals; where the rename mapping is not final they are marked `[ASSUMPTION]` / open questions at the end.**

Evidence base: `research/execution-lifecycle-current.md` (greenfield — no executor/workload types exist, `ModuleManager` typed registry is the registration seam, `LxInterruptibleCommandInt` is the only existing cancellation contract), `research/configuration-system.md` (config POJO + `ARE_SET` + `...Builder` + `ProcessingResult` pattern; **no config interface precedent** — this section introduces it), `research/observability-progress.md` (parent-aware `startProgress`/`startStepProgress` overloads on `LxTerminalProgressControllerInt`; `TerminalProgressRunner` synchronous primitive; `successWithoutOutput`/`errorWithoutOutput` for hot paths).

---

## 4.1 Package and naming layout `[ASSUMPTION — pending rename mapping]`

- New top-level package group `io.github.dp3510.core.execution` with subpackages:
  - `execution/spi/` — **engine-internal SPI contracts** (critic round-2 fix): orchestration interfaces that reference internal run models (`WorkloadRun`, `TaskRun`, `ExecutionTask`) must NOT live in `interfaces/` (they are not consumer contracts — consumers never implement or call them). Named `...Int` **without** the `Lx` prefix (the `Lx` prefix is reserved for the `interfaces/` package convention): `ExecutionStrategyInt`, `TaskSchedulerInt`, `WorkerPoolInt`, `ExecutionSchedulerInt`, `LifecycleControllerInt`, `CycleControllerInt`, `ConfigurationResolverInt`. Implemented only by built-in `...Module` classes in `execution/`; consumed by `ExecutionManagerModule` and sibling engine modules.
  - `interfaces/` — **consumer-facing contracts only** (`Lx...Int`): everything a consumer app implements or receives — workload/task/subtask/cycle processor roles, both context levels, listener/metrics/token/config contracts, and cross-module service contracts (`LxAppActivityInt`, `LxPerformanceConstraintsInt`, `LxTerminalProgressControllerInt` etc.).
  - `execution/` — engine modules (`ExecutionManagerModule`, `LifecycleControllerModule`, `CycleControllerModule`, `ExecutionWorkerPoolModule`, schedulers, strategies, resolvers). Concrete classes carry the `Module` suffix per the confirmed rename mandate.
  - `execution/models/` — immutable data objects (`ExecutionProfile`, `ExecutionCycleSnapshot`, checkpoint payloads) — plain POJOs, `final` fields.
- Enum types keep current convention (`CoreLifecycleState` precedent): `execution/models/` or beside their contract, e.g. `DataStrategyType`, `ExecutionLifecycleState`, `TaskSchedulingMode`.

Every contract is a **role interface** (per confirmed mandate: `LxExecutableInt`, `LxInitializableInt`, `LxStoppableInt` style composition), minimal and generic — consumers implement only the roles a workload needs. Every implementation class is a `...Module` registered via `ModuleManager.addModule(Class<T>, T)` / `requireModule` (never new volatile fields — module-registry precedent).

## 4.2 Workload hierarchy contracts

### `LxWorkloadInt` — the consumer-submitted top-level unit

```java
public interface LxWorkloadInt {
    String getWorkloadId();                       // unique kebab/dot id, used in logs, progress names, module keys
    String getWorkloadName();                     // human-readable
    ProcessingResult<List<LxTaskInt>> fetchTasks(); // tasks in declared order; called ONCE PER runWorkload invocation — a fresh list each run (task set may differ between runs; never cached by the engine)
    LxWorkloadConfigurationInt getConfiguration(); // may return null → resolver falls through to defaults
    ProcessingResult<Boolean> validate();          // consumer-side validation; engine calls before run
}
```

Design notes:
- `fetchTasks()` returns `ProcessingResult<List<LxTaskInt>>` per the universal result contract and is invoked **once per `runWorkload`/`runWorkloadSync` call** (not at registration) — this lets consumers vary the task set per run while keeping registration cheap; the engine never catches consumer exceptions silently — it wraps them via `ProcessingResult.error(LogStatus.EXCEPTION, ...)`.
- `getConfiguration()` returning `null` is legal and means "no workload-level overrides" — the resolver must not NPE (mirrors the `ModuleManager.getXModule() == null` practice).
- Workloads are **definitions**, not threads. Submitting a workload registers it; running is a separate explicit act (`ExecutionManager.run(...)`) so consumers control when execution happens.

### `LxTaskInt` — schedulable unit inside a workload

```java
public interface LxTaskInt {
    String getTaskId();                            // unique within the workload
    LxTaskConfigurationInt getConfiguration();     // may return null
    ProcessingResult<Boolean> validate();
}
```

A task is *executed* through its processor role — a task object may itself implement `LxTaskProcessorInt`:

```java
public interface LxTaskProcessorInt {             // role interface, composed by the task impl
    ProcessingResult<Boolean> processTask(LxExecutionContextInt context);
}
```

(`LxExecutionContextInt` here is the **task-scoped** context — §4.3a.)

The engine dispatches `processTask` on the resolved `ExecutionContext`. A task that does not implement `LxTaskProcessorInt` is rejected at validation with `ProcessingResult.error` naming the missing role — this keeps "consumer defines processing implementations" literal (requirement: consumers submit implementations; Core controls HOW).

### `LxSubtaskInt` — optional finer-grained unit

```java
public interface LxSubtaskInt {
    String getSubtaskId();
    ProcessingResult<Boolean> processSubtask(LxExecutionContextInt context); // task-scoped (§4.3a)
}
```

Subtasks are produced by the task's own iteration (e.g. per-batch or per-item work inside `processTask`) and are executed **synchronously on the task's worker thread** by default. A `LxSubtaskSchedulerInt` role (`supportsParallelSubtasks()`, `schedule(...)`) allows a task to opt into parallel subtasks bounded by the same global concurrency ceiling — but the default is sequential so consumers get correct behavior without concurrency bugs. Subtask-level progress uses nested `startStepProgress` under the task's progress session (see §4.7).

### `LxCycleProcessorInt` — one pass of the cycle loop

The Execution Cycle is a **Core-owned concept** (requirement: cycle control centralized in Core). The consumer supplies only the per-cycle processor:

```java
public interface LxCycleProcessorInt {
    ProcessingResult<Boolean> processCycle(LxExecutionCycleInt cycle, LxExecutionContextInt context);
}
```

(`context` is task-scoped; the cycle object itself is cycle-scoped.)

`LxExecutionCycleInt` (context object, §4.5) exposes `getCycleIndex()`, `getCycleStartedAt()`, data handles, checkpoint access, and the cancellation token. Whether a task loops cycles at all is decided by its resolved `CycleConfiguration` (`maxCycles`, `cycleIntervalMillis`, `maxDurationMillis`, `terminationCondition`); `maxCycles == 1` or `UNBOUNDED` sentinel semantics are defined in §4.4.

## 4.3 Execution Profile and Execution Context

### 4.3a Context scoping — `LxWorkloadContextInt` parent, `LxExecutionContextInt` task-scoped (B2 fix)

The earlier draft used one `LxExecutionContextInt` for both workload-level orchestration and per-task processing — ambiguous (`getTaskId()`/`getTaskProgress()`/`getCurrentCycle()`/`fetchCheckpoint()` are meaningless at workload scope). Split into a two-level hierarchy:

```java
public interface LxWorkloadContextInt {          // workload scope — one per workload run
    String getWorkloadId();
    LxCancellationTokenInt getCancellationToken();        // workload-level token (parent of all task tokens)
    LxCancellationTokenInt getWorkloadCancellationToken(); // explicit parent accessor — same object at workload scope; on task scope ALWAYS returns the parent even though getCancellationToken() is overridden to the task token
    LxExecutionMetricsInt getMetrics();             // workload-level metrics handle
    LxTerminalProgressInt getWorkloadProgress();    // progress session for the whole workload run — NULLABLE per null contract below
    LxWorkloadConfigurationInt getConfiguration();  // resolved workload-level config snapshot
    ProcessingResult<Boolean> requestWorkloadTermination(String reason); // cooperative stop of remaining tasks
}

public interface LxExecutionContextInt extends LxWorkloadContextInt {  // task scope — one per task run
    String getTaskId();
    LxExecutionProfileInt getProfile();              // resolved per-task profile (non-null at task scope)
    LxTerminalProgressInt getTaskProgress();         // NULLABLE — see null contract below
    LxExecutionCycleInt getCurrentCycle();           // null outside cycle processing
    ProcessingResult<LxExecutionCheckpointInt> fetchCheckpoint();
    ProcessingResult<Boolean> saveCheckpoint(LxExecutionCheckpointInt checkpoint);
    LxCancellationTokenInt getTaskCancellationToken(); // child of workload token
}
```

Semantics:

- Strategy/scheduler SPI signatures (`executeWorkload`, `scheduleTasks`) receive **`LxWorkloadContextInt`** — they orchestrate across tasks and must not see task-scope members.
- `processTask`/`processCycle`/`processSubtask` receive **`LxExecutionContextInt`** — full task scope.
- Token accessors (round-2 fix — `getWorkloadCancellationToken()` was referenced but missing): `getCancellationToken()` is scope-relative — workload token at workload scope, **task token** at task scope (documented covariant override); `getWorkloadCancellationToken()` ALWAYS returns the workload-level parent token regardless of scope; `getTaskCancellationToken()` exists only at task scope. Cancellation checks inside task code should use `getCancellationToken()` (task token already cascades parent cancellation — child checks `self || parent`).
- **`getTaskProgress()` null contract**: returns `null` when (a) no `LxTerminalProgressControllerInt` module is registered, (b) progress was disabled for the run via config, or (c) the progress session failed to start (engine logs the failure once). Consumers MUST null-check before calling progress methods; the engine still finalizes metrics/cancellation normally. Same null contract applies to `getWorkloadProgress()`.
- `getConfiguration()` on workload context returns the *resolved effective* workload-level view (post-clamp), not the raw consumer object — consumers needing raw values keep their own reference.

### `LxExecutionProfileInt` + `ExecutionProfile` (resolved immutable object)

`ExecutionProfile` (`execution/models/ExecutionProfile.java`) is the **deterministically resolved** configuration for one (workload, task) pair — plain POJO, `final` fields, `ARE_SET`-style `RESOLVED` flag not needed because the resolver only returns fully-populated instances or an error result. **Naming disambiguation (round-2)**: `LxExecutionProfileInt` is the consumer-facing *read* contract exposed via `LxExecutionContextInt.getProfile()` (getters only, in `interfaces/`); `ExecutionProfile` is the engine-internal immutable *implementation* in `execution/models/` that implements it. Consumers code against the `Int`; the engine constructs the POJO.

Carries the resolved values of every contract in §4.4 plus derived fields: `effectiveMaxConcurrency`, `effectiveDataStrategy`, `effectiveSchedulingMode`, `resolvedWorkerCount`. Produced **once per task per run** by `ConfigurationResolverInt` (SPI, §4.4) and stored in the context — never re-resolved mid-run (determinism requirement).

Contexts are created by `ExecutionManager`/`CycleController`: one `LxWorkloadContextInt` per workload run, one `LxExecutionContextInt` per task run (refreshed per cycle for cycle-scoped data). They are the **only** objects consumers receive — consumers never touch `ModuleManager`, worker threads, engine run descriptors, or engine internals. This is the domain-independence boundary: a consumer implementation depends only on `interfaces/` contracts. Engine-internal run state (`WorkloadRun`, `TaskRun`, scheduler queues) deliberately stays in `execution/models/` as **plain internal types** — internal types must not leak into `interfaces/` signatures (round-2 rule: SPI contracts referencing them live in `execution/spi/`, §4.1).

### `LxExecutionCycleInt`

```java
public interface LxExecutionCycleInt {
    long getCycleIndex();                            // 0-based
    long getCycleStartedAtNanos();
    LxDataHandleInt getData();                       // strategy-produced data view (§4.5)
    LxExecutionCheckpointInt getCheckpoint();
    ProcessingResult<Boolean> requestEarlyTermination(String reason); // cooperative: ends loop after this cycle
}
```

## 4.4 Hierarchical configuration contracts — all INTERFACES

Per the mandate, every configuration is a contract interface in `interfaces/`, implemented by consumer `...Module`/`...Configurations` classes. Naming follows `Lx...Int`. Each interface exposes `ProcessingResult<X> validate()` (validators log their own concrete failure then return false per style) and typed getters only — **no setters**; implementations are immutable snapshots.

| Interface | Responsibility | Key members (sketch) |
|---|---|---|
| `LxWorkloadConfigurationInt` | workload-level defaults for all aspects | `getBatch()`, `getConcurrency()`, `getData()`, `getCycle()`, `getResource()`, `getCancellation()` — each returns the sub-contract or `null` |
| `LxTaskConfigurationInt` | task-level overrides (highest precedence) | same shape as workload config |
| `LxBatchConfigurationInt` | batch generation & distribution | `getBatchSize()` (0 = unbounded/adaptive), `getMaxBatchesPerCycle()`, `getBatchDistributionMode()` (`DYNAMIC`/`STATIC`/`ADAPTIVE`), `isDynamicRebalanceEnabled()` |
| `LxConcurrencyConfigurationInt` | parallelism wishes | `getMaxParallelTasks()`, `getMaxParallelSubtasks()`, `getPreferredWorkerCount()` (hint only — never authoritative) |
| `LxDataConfigurationInt` | dataset + strategy + reload | `getDataStrategy()` (`DataStrategyType`), `getSourceId()`/`getSource()` (`LxDataSourceInt`), `isReloadPerTask()`, `isReloadPerCycle()`, `isDataReusedAcrossTasks()` |
| `LxCycleConfigurationInt` | cycle control | `getMaxCycles()` (`-1` = unbounded, must be capped by global `EXECUTION_MODULE_MAX_CYCLES` when set), `getCycleIntervalMillis()`, `getMaxDurationMillis()` (`0` = unlimited), `getTerminationCondition()` (`LxCycleTerminationConditionInt` — role interface, e.g. `LxTimeLimitConditionInt`, `LxExternalSignalConditionInt`, consumer impls) |
| `LxResourceConfigurationInt` | memory/CPU/resource budgets | `getMaxHeapPercent()`, `getMaxDirectMemoryMb()`, `getCpuShare()` (0..1 hint), `isGcPressureAdaptive()` — **advisory to perf-module**; core enforces only hard safety ceilings from global config |
| `LxCancellationConfigurationInt` | local cancellation policy | `getCheckpointIntervalMillis()` (min 0), `isCancellationEnabled()`, `getShutdownTimeoutMillis()` (per-workload drain budget) |

`LxExecutionConfigurationInt` — optional composite convenience interface returning the seven sub-contracts at once; `LxWorkloadConfigurationInt`/`LxTaskConfigurationInt` may extend it. (Open question OQ-4.2: whether the two level interfaces literally `extends` the composite or duplicate the getters — extension is cleaner and recommended.)

### Deterministic resolution — `ConfigurationResolverInt` (SPI, `execution/spi/`)

```java
public interface ConfigurationResolverInt {
    ProcessingResult<LxExecutionProfileInt> resolve(
        LxWorkloadInt workload, LxTaskInt task, ExecutionModule global,
        LxPerformanceConstraintsInt perfConstraints);   // explicit input — resolver NEVER reads ModuleManager
}
```

`LxPerformanceConstraintsInt` is a **cross-module contract in `interfaces/`** — canonical identity reconciled with the perf planner (sections/07 §2): perf-module registers **`PerformanceConstraintsModule`** implementing it as a typed module, delegating to the immutable `PerformanceTuningModule` values (null-tolerant → unlimited when perf config absent). Contract members — **exactly these four** (perf planner's frozen signature; `0` = unlimited for the int getters):

```java
public interface LxPerformanceConstraintsInt {
    int getMaxWorkerThreads();       // 0 = unconstrained
    int getMaxRealCores();           // 0 = unconstrained
    int getReservedCores();          // cores reserved for non-engine work
    int getDefaultWorkerPriority();  // scheduling priority hint for worker threads
}
```

Memory/GC *policy* values are NOT part of this contract — they stay on `LxMemoryManagementInt`/`LxGcMonitoringInt` (perf-side boundary). `getMaxWorkerThreads()`/`getMaxRealCores()` feed the composed-clamp formula (§4.4 step 7); `getReservedCores()`/`getDefaultWorkerPriority()` feed worker-pool sizing hints and thread priority, not the concurrency clamp.

Caller side: `ExecutionManagerModule` fetches the contract **once per run** via `ModuleManager.requireModule(LxPerformanceConstraintsInt.class)` (or injects it at composition time — equivalent; the resolver itself never reads ModuleManager). Absent module → pass the built-in `UnconstrainedPerformanceConstraintsModule` sentinel (all getters return `0`) — resolution degrades to execution-only clamps.

Resolution algorithm (implemented by `ExecutionProfileResolverModule`, §05-adjacent but contract-level here):

1. For each configuration aspect independently: **task value → workload value → core built-in default → global constraint clamp**.
2. "Core built-in default" = constants in `ExecutionDefaults` (`execution/models/ExecutionDefaults.java`) — the `core-defaults` level. Every key has a compiled-in default so resolution never fails on absence.
3. **Global constraints are ceilings/floors, not values**: for limit-type keys (concurrency, worker count, max cycles when globally capped, batch size max, shutdown timeout max) the resolved value is `min(requested, globalCap)` / `max(requested, globalFloor)`; for boolean safety switches (e.g. `EXECUTION_MODULE_CANCELLATION_ENABLED=false` globally) the global value wins unconditionally. Documented per-key in `ExecutionDefaults` javadoc-free constant table.
4. Determinism: pure function of (task config, workload config, `ExecutionModule`, `ExecutionDefaults`, the **`perfConstraints` parameter snapshot**) — same inputs ⇒ same `ExecutionProfile`. No time, no randomness, **no `ModuleManager` reads inside resolution at all** (the perf ceiling arrives as an explicit argument — round-2 fix; previously "live read" made the formula unimplementable under this rule).
5. Hot-path rule: resolver runs **once per task per run** (not per batch/cycle/item). Any per-item lookups inside strategies must use `successWithoutOutput`/`errorWithoutOutput` (configuration-system.md §4).
6. Validation order: `workload.validate()` → `task.validate()` → per-config `validate()` → resolution. First failure aborts with `ProcessingResult.error` identifying level+key.
7. **Cross-plane ceiling composition (B4 — joint decision with perf planner)**: execution-plane limits and perf-module limits both constrain the same resources. ONE formula, applied at resolution time and re-checked at enforcement time:

   ```
   effectiveMaxConcurrency =
       min( taskConcurrencyRequest,                          // LxTaskConfigurationInt, 0 = unspecified
            workloadConcurrencyRequest,                      // LxWorkloadConfigurationInt
            EXECUTION_MODULE_MAX_CONCURRENCY,                 // ExecutionModule global ceiling
            EXECUTION_MODULE_MAX_PARALLEL_TASKS_PER_WORKLOAD, // per-workload fan-out ceiling
            perfMaxWorkerThreads,                             // LxPerformanceConstraintsInt.getMaxWorkerThreads(),
                                                             //   0 (unconstrained) normalized to Integer.MAX_VALUE before min()
            availableProcessors() )                          // hardware bound
   ```

   - `LxPerformanceConstraintsInt` contract identity (reconciled with perf planner, sections/07 §2): defined in `interfaces/` — perf-module's **`PerformanceConstraintsModule`** implements it (PERF-03), delegating to `PerformanceTuningModule`; `0` return = unconstrained. Absent perf-module → `UnconstrainedPerformanceConstraintsModule` sentinel (all `0`) passed by the manager; formula degrades to execution-only clamps.
   - **Ownership of enforcement** (two enforcement points, different freshness):
     1. *Resolver* (`ConfigurationResolverInt`/`ExecutionProfileResolverModule`): computes `effectiveMaxConcurrency` using the `perfConstraints` **snapshot passed in** — recorded immutably in `ExecutionProfile` for the whole run.
     2. *Worker pool* (`ExecutionWorkerPoolModule.acquirePermit`): re-reads `LxPerformanceConstraintsInt` **live via `ModuleManager.requireModule` at acquisition time** (engine internals MAY read ModuleManager — only the resolver is pure) so ceilings that tighten mid-run (adaptive perf policies) take effect for *new* acquisitions; already-granted permits are never revoked. Perf ceilings may tighten but the pool never loosens below the profile value.
   - Precedence is uniform: **min() composition** — no plane can raise another plane's ceiling; the strictest wins. Documented identically in sections 06 and the perf sections (perf planner mirrors this formula).

## 4.5 Data strategies — `LxDataStrategyInt` + four modules

Requirement: distinguish **dataset partitioning vs batch generation vs distribution vs thread allocation**. These are four separate contracts — do not conflate:

| Concern | Contract | Owner |
|---|---|---|
| Dataset partitioning (how the source dataset is sliced) | `DatasetPartitionerInt`(SPI) | strategy module |
| Batch generation (items → batches) | `LxBatchGeneratorInt` | strategy module |
| Distribution (which worker gets which batch) | `BatchDistributorInt`(SPI) | execution strategy (§4.6) |
| Thread allocation | `WorkerPoolInt`(SPI) / `ExecutionWorkerPoolModule` (§05) | engine |

Boundary note (round-2): `DatasetPartitionerInt`, `BatchDistributorInt`, `WorkerPoolInt` are engine SPI (`execution/spi/`, no `Lx` prefix) — implemented by built-in strategy/pool modules only. `LxBatchGeneratorInt` and `LxDataSourceInt` stay consumer-facing in `interfaces/` — tasks/data sources are consumer implementations.

`LxDataStrategyInt` is the role interface consumers/strategies compose:

```java
public interface LxDataStrategyInt {
    DataStrategyType getType();
    ProcessingResult<LxDataHandleInt> prepareSharedData(LxDataConfigurationInt config,
                                                      LxWorkloadContextInt context);   // SHARED_* strategies, once per workload run
    ProcessingResult<LxDataHandleInt> prepareTaskData(LxDataConfigurationInt config,
                                                    LxExecutionContextInt context);   // COPY_PER_TASK / RELOAD_PER_TASK, per task (or per cycle when reloadPerCycle)
    ProcessingResult<Boolean> releaseData(LxDataHandleInt data, LxWorkloadContextInt context); // cleanup hook, workload scope
}
```

Scope rule (B2 consistency): shared strategies (`SHARED_READ_ONLY`, `SHARED_MUTABLE`) implement `prepareSharedData` (workload scope, once); per-task strategies implement `prepareTaskData` (task scope). Both return the same `LxDataHandleInt` type; `releaseData` always runs at workload scope during finalization. A strategy implementing the wrong scope method returns `ProcessingResult.error` — never silently share mutable state across the scope boundary.

`LxDataHandleInt` — opaque handle exposing `getPartitionCount()`, `fetchPartition(index)`, `isReloadRequired()`; consumers read data only through it (keeps strategies interchangeable).

Four built-in strategy modules (all `execution/` package, `Module` suffix):

| `DataStrategyType` | Module | Semantics |
|---|---|---|
| `SHARED_READ_ONLY` | `SharedReadOnlyDataStrategyModule` | one immutable dataset loaded once per workload run; all tasks read concurrently; no copy, no reload; requires source to be thread-safe-read-only (validated) |
| `SHARED_MUTABLE` | `SharedMutableDataStrategyModule` | one shared dataset instance with **serialized mutation**: engine wraps access in a single-writer gate (one `synchronized`-equivalent permit — a `ReentrantLock`-free permit via worker-pool lane or `synchronized` block per style rules); tasks see consistent snapshots via copy-on-read if configured |
| `COPY_PER_TASK` | `CopyPerTaskDataStrategyModule` | each task gets its own deep/shallow copy produced by `LxDataSourceInt.copyData()`; isolation guaranteed; memory cost documented |
| `RELOAD_PER_TASK` | `ReloadPerTaskDataStrategyModule` | `LxDataSourceInt.reload()` invoked before **each task** (and optionally each cycle when `isReloadPerCycle()`); freshest data, highest I/O cost; release hook always runs even on failure |

`LxDataSourceInt` — consumer-implemented role interface for the actual dataset:

```java
public interface LxDataSourceInt {
    String getSourceId();
    ProcessingResult<Object> load();                 // raw dataset object (type is consumer's; engine treats as opaque)
    ProcessingResult<Object> copyData(Object source); // for COPY_PER_TASK
    ProcessingResult<Object> reload();               // for RELOAD_PER_TASK (default impl may delegate to load())
    ProcessingResult<Boolean> validateSource(Object data);
}
```

Unknown `DataStrategyType` or missing `LxDataSourceInt` → resolver/validation error, never silent fallback.

## 4.6 Execution strategy selection — batch distribution vs partitioning

`ExecutionStrategyInt`(SPI) — orchestrates *how tasks' work is spread over workers*:

```java
public interface ExecutionStrategyInt {
    ExecutionStrategyType getType();                 // BATCH_DISTRIBUTION | PARTITIONING | SEQUENTIAL_SINGLE
    ProcessingResult<Boolean> executeWorkload(WorkloadRun run, LxWorkloadContextInt workloadContext);
}
```

Two built-in modules (plus implicit sequential fallback when `maxParallelTasks <= 1`):

- **`BatchDistributionStrategyModule`** (`ExecutionStrategyType.BATCH_DISTRIBUTION`): tasks produce batches via `LxBatchGeneratorInt`; a shared `BatchDistributorInt`(SPI) hands batches to idle workers **dynamically** (work-conserving: next batch goes to whichever worker finishes first — dynamic workload balancing per requirement). Suits heterogeneous/streaming workloads. Batch size + `isDynamicRebalanceEnabled` come from `BatchConfiguration`.
- **`PartitioningStrategyModule`** (`ExecutionStrategyType.PARTITIONING`): dataset is split upfront by `DatasetPartitionerInt`(SPI) into N partitions (N = resolved worker count); each partition is pinned to one worker for the whole run — deterministic, cache-friendly, but suffers straggler imbalance. Chosen explicitly via profile, never auto-selected.

Selection rule (deterministic, in resolver): `PARTITIONING` only when task config explicitly requests it AND data strategy supports partitioning (`SHARED_READ_ONLY`, `COPY_PER_TASK`); otherwise `BATCH_DISTRIBUTION` when `maxParallelTasks > 1`; else `SEQUENTIAL_SINGLE`. Recorded into `ExecutionProfile` for observability (`$`-stats later).

`TaskSchedulerInt`(SPI) — sibling role for **task-level** scheduling inside a workload run:

```java
public interface TaskSchedulerInt {
    TaskSchedulingMode getMode();                    // SEQUENTIAL | PARALLEL | MIXED
    ProcessingResult<Boolean> scheduleTasks(List<TaskRun> taskRuns, LxWorkloadContextInt workloadContext);
}
```

**Completion semantics (B1 fix — async dispatch + listener notification, chosen over blocking):**

`scheduleTasks`/`executeWorkload` return once work is **accepted for execution**, not when it finishes — task-runs execute on `WorkerPoolInt`(SPI) worker threads. Completion is reported through a listener contract so `ExecutionManagerModule` can aggregate outcomes (§05 §5.7):

```java
public interface LxExecutionListenerInt {           // engine-facing AND consumer-optional role interface
    void onTaskRunFinished(TaskRunResult result);   // called exactly once per task-run, on the worker thread
    void onWorkloadFinished(WorkloadRunResult result); // called once per workload run, after all task-runs terminal
}
```

- `TaskRunResult`/`WorkloadRunResult` are **contract-level immutable snapshots** in `execution/models/` (non-`Int` data types — the `Int` suffix marks behavioral contracts, not data carriers): fields = ids, `TaskRunOutcome`/`WorkloadOutcome` enums (`COMPLETED|FAILED|CANCELLED|TERMINATED`), `durationNanos`, `itemsProcessed`, `errorMessage` (nullable), `failureResult` summary.
- Listener invocation contract: exactly-once per run; invoked **outside all engine locks**; listener exceptions are caught → `ProcessingResult.error(LogStatus.EXCEPTION, ...)` and never propagated into the worker (a throwing listener must not kill the pool thread or mask the task outcome).
- `ExecutionManagerModule` registers its aggregation listener per run and blocks on a terminal latch (`CountDownLatch`-style or lock+`wait/notify` per style — no `synchronized` hold across result construction); consumers may register additional listeners via `LxExecutionManagerInt.addRunListener(...)` for observability.
- **Why not blocking**: a blocking `scheduleTasks` would force the orchestration thread to wait for all workers, serializing parallel dispatch (strategy modules calling `scheduleTasks` from inside a worker for nested parallelism would self-deadlock on pool exhaustion). Async + listener keeps dispatch O(accept) and lets the manager aggregate without holding scheduler locks. Sequential mode still *appears* synchronous to the caller because the manager awaits the workload-finished event before returning from `runWorkloadSync`.

- `SequentialTaskSchedulerModule` — tasks run one at a time in declared order; used when `maxParallelTasks == 1` or mode `SEQUENTIAL`; still creates per-task contexts/progress/cancellation; fires `onTaskRunFinished` immediately after each task before starting the next.
- `ParallelTaskSchedulerModule` — submits task-runs to `WorkerPoolInt`(SPI) bounded by the **composed concurrency ceiling** (§4.4a: `min(task request, workload request, EXECUTION_MODULE_MAX_CONCURRENCY, perf-module ceiling)`); completion order irrelevant, **start order = declared order** for determinism of side effects where the consumer requires it (consumer opts into ordering via config flag `isOrderPreserving()`).
- Multi-task requirement satisfied: sequential+parallel+reload-per-task all expressible — `SEQUENTIAL` scheduler + `RELOAD_PER_TASK` data strategy + `maxParallelTasks=1`.

`WorkloadRun` / `TaskRun` — engine-internal run descriptors (`execution/models/`, plain classes, **no `Int` suffix, not in `interfaces/`**): workload instance + resolved profile + lifecycle state + token + listener list. Consumers never see them; they cross the boundary only inside `TaskRunResult`/`WorkloadRunResult` snapshots.

## 4.7 Progress contract binding

Consumers never call `ModuleManager.getTerminalProgressController()` directly for per-action bars — the engine injects `LxTerminalProgressInt` handles through `LxExecutionContextInt.getTaskProgress()` (nullable per §4.3a — null-check required; `getWorkloadProgress()` same contract). Engine-side rules (detailed in §05):

- One `startStepProgress("task-<workloadId>-<taskId>", totalSteps, description, workloadProgress)` per task — **explicit parent** = workload progress session (never rely on implicit innermost: worker threads start sessions while other bars are live; implicit nesting is start-order-dependent — observability-progress.md §6.3).
- Workload run gets `startProgress`/`startStepProgress` under whatever session is active at `run()` call time (typically the invoking command's session).
- Subtasks/batches call `startStepProgress(name, steps, desc, taskProgress)` with the task handle as explicit parent → true nesting, respects `MAX_VISIBLE_PROGRESS_ROWS=8` collapse.
- On cooperative cancel: `markInterrupted()` then `completeInterrupted()`; on failure `completeFailed()`; exactly-once finalization is the engine's duty (progress sessions are not auto-finalized).
- High-frequency per-item loops must not create a progress session per item — one session per batch/subtask at most; per-item updates go through `advanceSteps`.

## 4.8 Contract test obligations (per step acceptance)

- Determinism test: same inputs → equal `ExecutionProfile` (field-by-field `equals` on the POJO).
- Precedence test: task>workload>default>global-clamp for every key, incl. a case where task requests above global cap.
- Strategy tests: each `DataStrategyType` module against a fake `LxDataSourceInt`; unknown strategy → error result.
- Scheduler tests: sequential order preserved; parallel bounded by fake worker pool counting max in-flight.
- Listener tests: `onTaskRunFinished` exactly-once per task incl. failure/cancel paths; `onWorkloadFinished` fires only after all task-runs terminal; throwing listener does not affect outcome.
- Context-scope tests: strategy/scheduler receive `LxWorkloadContextInt` and cannot compile against task-scope members; task processor receives `LxExecutionContextInt` with non-null profile.

## 4.9 Open questions (section 04)

Resolved in critic round 1: context scoping (→ §4.3a `LxWorkloadContextInt`/`LxExecutionContextInt`), completion notification (→ §4.6 `LxExecutionListenerInt` + `TaskRunResult`/`WorkloadRunResult`), cross-plane ceilings (→ §4.4 step 7 composed min() formula + `LxPerformanceConstraintsInt`).

- **OQ-4.1** `[ASSUMPTION]` Flat `interfaces/` package will gain ~20 execution contracts; if planner A's rename introduces per-module `interfaces/` subpackages, execution contracts should follow that mapping instead.
- **OQ-4.2** Whether `LxWorkloadConfigurationInt`/`LxTaskConfigurationInt` extend a common `LxExecutionConfigurationInt` composite or stay parallel — recommend extends.
- **OQ-4.3** `SHARED_MUTABLE` single-writer gate mechanism: dedicated engine permit vs `synchronized` — must comply with "no locks held while constructing `ProcessingResult`" (T-0002 lesson); lean to a worker-pool "mutation lane" (single-thread lane) rather than a monitor.
- **OQ-4.4** `LxDataSourceInt.load()` return type `Object` is maximally generic but forces consumers to cast inside their own processor — acceptable (engine stays domain-independent) or should it be generic `<T>`? Generifying interfaces conflicts with the "minimal role interface" style; recommend `Object` + consumer-side cast documented in docs.
- **OQ-4.5** Checkpoint payload type: `LxExecutionCheckpointInt` as opaque `byte[]`/`Object` holder vs typed — recommend opaque `Object` payload + `String checkpointType` discriminator, engine stores/restores via consumer-provided `LxCheckpointCodecInt` only if resume-across-restart is required (likely out of scope; in-run checkpoints only).
- **OQ-4.6** `LxExecutionListenerInt` notification ordering guarantees: listeners fire on worker threads in completion order (not declared order) — consumers needing ordered notification must sort by task index themselves; document or add `getTaskIndex()` to `TaskRunResult` (recommended: add the field, cheap).

## 4.10 Step decomposition (contracts layer)

Step ids mirror STATUS.md EXE rows; `depends_on` uses concrete post-split foundation ids (FND-01 role-interface catalog, FND-04b terminal commands, FND-08 lifecycle orientation, FND-09a modules/ POJOs, FND-02b ModuleManagerModule, FND-03 registers, REN-01/02 rename steps, PERF-02 perf contracts, NMT-01 naming doc).

### Step EXE-01 — Consumer-facing execution contracts + internal models
- id: EXE-01
- stage: implementation
- title: Workload/task/subtask/cycle/context/profile/listener/metrics/token contracts + data-handle contracts + internal run models
- goal: All consumer-facing `Lx...Int` contracts of §4.2–4.3, §4.3a, §4.6 listener block, §4.7 progress binding land in `interfaces/`; internal `WorkloadRun`/`TaskRun`/`ExecutionTask`/`TaskRunResult`/`WorkloadRunResult`/`CycleRunOutcome`/checkpoint payload models land in `execution/models/`; `execution/spi/` package skeleton created (empty until EXE-04/05/07–10 fill it).
- depends_on: [FND-01]
- touches: [core/src/main/java/io/github/dp3510/core/interfaces/, core/src/main/java/io/github/dp3510/core/execution/models/, core/src/main/java/io/github/dp3510/core/execution/spi/ (new, package-info only)]
- inputs: [sections/04-execution-contracts.md §4.1–4.3a, §4.6, research/execution-lifecycle-current.md §7, research/observability-progress.md §1]
- outputs: [interfaces/LxWorkloadInt.java, LxTaskInt.java, LxSubtaskInt.java, LxTaskProcessorInt.java, LxCycleProcessorInt.java, LxWorkloadContextInt.java, LxExecutionContextInt.java, LxExecutionCycleInt.java, LxExecutionProfileInt.java, LxExecutionCheckpointInt.java, LxDataHandleInt.java, LxExecutionMetricsInt.java, LxExecutionListenerInt.java, LxCancellationTokenInt.java, LxAppActivityInt.java, LxAppActivityListenerInt.java, LxBatchGeneratorInt.java, LxDataSourceInt.java, LxPerformanceConstraintsInt.java; execution/models/{WorkloadRun,TaskRun,ExecutionTask,TaskRunResult,WorkloadRunResult,CycleRunOutcome,...}.java; execution/spi/ package]
- acceptance:
  - every interface compiles; signatures match §4 sketches exactly (context split, token accessors, listener exactly-once contract documented in comments)
  - `LxPerformanceConstraintsInt` has exactly the four perf-planner getters with `0`=unconstrained javadoc-free contract comments
  - internal models carry NO `Int`/`Lx` consumer markers and live outside `interfaces/`
  - `mvn -B -ntp -f core/pom.xml clean verify` green
- size: one contract group (~20 interfaces + ~8 models) — the largest single contracts step; split further only if review demands (e.g. models into EXE-02)

### Step EXE-02 — Hierarchical configuration contracts + profile/defaults models
- id: EXE-02
- stage: implementation
- title: Eight `Lx...ConfigurationInt` contracts + composite + `ExecutionProfile`/`ExecutionDefaults` models
- goal: §4.4 contract table lands: `LxWorkloadConfigurationInt`, `LxTaskConfigurationInt`, `LxExecutionConfigurationInt` (composite, extends-relationship per OQ-4.2 resolution), `LxBatchConfigurationInt`, `LxConcurrencyConfigurationInt`, `LxDataConfigurationInt`, `LxCycleConfigurationInt`, `LxResourceConfigurationInt`, `LxCancellationConfigurationInt`, `LxCycleTerminationConditionInt`, `DataStrategyType`/`TaskSchedulingMode`/`ExecutionStrategyType` enums; `ExecutionProfile` immutable POJO + `ExecutionDefaults` constant table in `execution/models/`.
- depends_on: [FND-01, EXE-01]
- touches: [interfaces/ (config Ints + condition Int), execution/models/ (ExecutionProfile, ExecutionDefaults, enums)]
- inputs: [sections/04 §4.4 table + resolution steps, sections/06 §6.2 field list]
- outputs: [the contract files + models listed in goal]
- acceptance:
  - every config interface exposes `ProcessingResult<X> validate()` + typed getters only (no setters)
  - `ExecutionDefaults` contains a compiled-in default for EVERY resolvable key incl. per-key clamp direction comment
  - enums cover exactly the values named in §4.4/§4.5/§4.6
  - `mvn -B -ntp -f core/pom.xml clean verify` green
- size: one contract group

### Step EXE-03 — Data strategy layer
- id: EXE-03
- stage: implementation
- title: `LxDataStrategyInt` + scope-split prepare methods + four strategy modules + dataset/batch SPI
- goal: §4.5 lands: `LxDataStrategyInt` (`prepareSharedData`/`prepareTaskData`/`releaseData` scope rules), `DataStrategyType` enum (already in EXE-02 if placed there — keep enum with strategy modules to avoid double-touch; final placement decided at implementation, record in deviation log if moved), SPI `DatasetPartitionerInt`/`BatchDistributorInt` in `execution/spi/`, and modules `SharedReadOnlyDataStrategyModule`, `SharedMutableDataStrategyModule`, `CopyPerTaskDataStrategyModule`, `ReloadPerTaskDataStrategyModule` + `LxDataHandleInt` impl.
- depends_on: [FND-01, EXE-01, EXE-02]
- touches: [interfaces/LxDataStrategyInt.java (if consumer-facing — else execution/spi/), execution/spi/{DatasetPartitionerInt,BatchDistributorInt}.java, execution/{SharedReadOnlyDataStrategyModule,SharedMutableDataStrategyModule,CopyPerTaskDataStrategyModule,ReloadPerTaskDataStrategyModule}.java, execution/models/ data-handle impls]
- inputs: [sections/04 §4.5, research/configuration-system.md §7 reuse path]
- outputs: [strategy contracts + 4 modules + tests against fake LxDataSourceInt]
- acceptance:
  - each strategy module implements the scope-correct prepare method; wrong-scope call returns `ProcessingResult.error`
  - `RELOAD_PER_TASK` invokes `reload()` before each task and `releaseData` on success AND failure paths
  - unknown `DataStrategyType` → error result, never silent fallback
  - unit tests per §4.8 strategy bullet green under `mvn -B -ntp -f core/pom.xml test`
- size: one module group (4 strategy modules + contracts)

### Step EXE-04 — Execution strategy + task schedulers (SPI)
- id: EXE-04
- stage: implementation
- title: `ExecutionStrategyInt`/`TaskSchedulerInt` SPI + batch-distribution/partitioning strategies + sequential/parallel schedulers
- goal: §4.6 lands in `execution/spi/`: `ExecutionStrategyInt`, `TaskSchedulerInt`; modules `BatchDistributionStrategyModule`, `PartitioningStrategyModule`, `SequentialTaskSchedulerModule`, `ParallelTaskSchedulerModule` implementing the async-dispatch + `LxExecutionListenerInt` completion contract; deterministic strategy-selection helper consumed by resolver.
- depends_on: [EXE-02, EXE-03]
- touches: [execution/spi/{ExecutionStrategyInt,TaskSchedulerInt}.java, execution/{BatchDistributionStrategyModule,PartitioningStrategyModule,SequentialTaskSchedulerModule,ParallelTaskSchedulerModule}.java]
- inputs: [sections/04 §4.6, EXE-01 listener contract, EXE-03 BatchDistributorInt/DatasetPartitionerInt SPI]
- outputs: [SPI interfaces + 4 modules + tests]
- acceptance:
  - `scheduleTasks` returns on acceptance; `onTaskRunFinished`/`onWorkloadFinished` exactly-once verified by test incl. failure path
  - sequential scheduler preserves declared order; parallel bounded by injected fake `WorkerPoolInt` (pool itself is EXE-07 — scheduler codes against SPI only)
  - selection rule (§4.6) unit-tested: PARTITIONING only when explicitly requested + supported strategy
  - `mvn -B -ntp -f core/pom.xml test` green for new tests
- size: one SPI group (2 contracts + 4 modules)

### Step EXE-05 — ExecutionProfileResolverModule
- id: EXE-05
- stage: implementation
- title: Deterministic hierarchical configuration resolution + composed ceilings
- goal: `ConfigurationResolverInt` (SPI) implemented by `ExecutionProfileResolverModule`: task>workload>core-defaults>global-constraints per §4.4 steps 1–6, composed min() ceiling formula step 7 with `LxPerformanceConstraintsInt` explicit param (`0`→unconstrained normalization), clamp INFO logging once per task-run, validation ordering, pure/deterministic (no ModuleManager reads).
- depends_on: [EXE-02, EXE-15, EXE-17, PERF-02]
- touches: [execution/spi/ConfigurationResolverInt.java, execution/ExecutionProfileResolverModule.java, execution/models/ resolution helpers if any]
- inputs: [sections/04 §4.4, sections/06 §6.2/§6.6, ExecutionModule (EXE-15), LxPerformanceConstraintsInt (PERF-02)]
- outputs: [resolver module + tests: determinism, precedence per key, clamp-above-global case, absent-perf sentinel path]
- acceptance:
  - same inputs → equal `ExecutionProfile` (field-by-field equals test)
  - task request above global cap → clamped value + exactly one INFO log naming requested/effective
  - `perfConstraints == null` handled via sentinel path without NPE
  - `mvn -B -ntp -f core/pom.xml test` green
- size: one module
