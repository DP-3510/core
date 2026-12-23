# Execution configuration

The execution engine has **two configuration planes**:

| Plane | Source | Lifetime | Consumer |
|-------|--------|----------|----------|
| **Global execution constraints** | `EXECUTION_MODULE_*` env vars → `ExecutionModule` (`modules/ExecutionModule.java`, built by `ExecutionModuleBuilder`) | process-wide, built at bootstrap | the resolver clamps every workload/task profile; engine modules read ceilings directly |
| **Per-workload runtime configuration** | consumer-implemented `LxWorkloadConfigurationInt` / `LxTaskConfigurationInt` attached via `LxWorkloadInt.getConfiguration()` / `LxTaskInt.getConfiguration()` | per registration/run | `ExecutionProfileResolverModule` merges them with the global constraints |

Env vars **cannot** express per-workload configuration — per-workload config is
programmatic by design. There is no env parsing inside resolution.

## Configuration aspects

`LxExecutionConfigurationInt` is the composite contract; `LxWorkloadConfigurationInt`
and `LxTaskConfigurationInt` extend it. Each aspect getter may return `null`, in
which case that aspect falls through to the next level. Implementations are
immutable snapshots: typed getters only, no setters.

| Aspect interface | Covers |
|------------------|--------|
| `LxBatchConfigurationInt` | `getBatchSize()` (0 = unbounded/adaptive), `getMaxBatchesPerCycle()` (0 = no cap), `getBatchDistributionMode()` (`DYNAMIC`/`STATIC`/`ADAPTIVE`), `isDynamicRebalanceEnabled()` |
| `LxConcurrencyConfigurationInt` | `getMaxParallelTasks()`, `getMaxParallelSubtasks()` (0 = unspecified → falls through), `getPreferredWorkerCount()` (hint only, never authoritative) |
| `LxDataConfigurationInt` | `getDataStrategy()` (`DataStrategyType`), `getSourceId()`/`getSource()` (`LxDataSourceInt`), `isReloadPerTask()`, `isReloadPerCycle()`, `isDataReusedAcrossTasks()` |
| `LxCycleConfigurationInt` | `getMaxCycles()` (`-1` = unbounded), `getCycleIntervalMillis()`, `getMaxDurationMillis()` (0 = unlimited), `getTerminationCondition()` (`LxCycleTerminationConditionInt`, may be null) |
| `LxResourceConfigurationInt` | `getMaxHeapPercent()`, `getMaxDirectMemoryMb()` (0 = none), `getCpuShare()` (0..1 hint), `isGcPressureAdaptive()` — advisory to the perf module |
| `LxCancellationConfigurationInt` | `getCheckpointIntervalMillis()` (0 = engine-mandated locations only), `isCancellationEnabled()`, `getShutdownTimeoutMillis()` (per-workload drain budget) |

`LxTaskConfigurationInt` additionally exposes
`getRequestedExecutionStrategy()` (`ExecutionStrategyType`, task-level only —
workload configs deliberately cannot request a strategy; see
[strategies](batch-and-data-strategies.md#execution-strategies--executionstrategytype)).

## Resolution chain

`ExecutionProfileResolverModule` (SPI `ConfigurationResolverInt`) resolves one
immutable `ExecutionProfile` per (workload, task) pair, **once per task per run** —
never re-resolved mid-run. For each key independently:

```text
task value  →  workload value  →  core built-in default (ExecutionDefaults)  →  global constraint clamp
```

Rules:

1. **Core defaults are compiled in.** `ExecutionDefaults`
   (`execution/models/ExecutionDefaults.java`) provides a default for every
   resolvable key so resolution never fails on absence.
2. **Global values are ceilings/floors/overrides, not values.** Limit-type keys
   resolve as `min(requested, globalCap)` / `max(requested, globalFloor)`;
   boolean safety switches can be overridden unconditionally (e.g.
   `EXECUTION_MODULE_CANCELLATION_ENABLED=false` wins over any workload request —
   global safety can never be disabled by config). Each key's clamp direction is
   documented on its `ExecutionDefaults` constant.
3. **Determinism.** Resolution is a pure function of (task config, workload
   config, `ExecutionModule`, `ExecutionDefaults`, the `LxPerformanceConstraintsInt`
   snapshot) — same inputs always produce an equal profile. The resolver never
   reads `ModuleManager`; perf ceilings arrive as an explicit parameter.
4. **Validation order:** `workload.validate()` → `task.validate()` → per-config
   `validate()` → resolution. First failure aborts with an error identifying
   level + key.
5. **Clamp visibility.** When a requested value is clamped (e.g. a workload asks
   for more parallelism than the composed ceiling allows), the resolver logs it
   so operators can see ignored wishes.

### Composed concurrency ceiling

`effectiveMaxConcurrency` is the strictest of every plane — no plane can raise
another's ceiling:

```text
effectiveMaxConcurrency =
    min( taskConcurrencyRequest,                          // LxTaskConfigurationInt (0 = unspecified)
         workloadConcurrencyRequest,                      // LxWorkloadConfigurationInt
         EXECUTION_MODULE_MAX_CONCURRENCY,                 // ExecutionModule global ceiling
         EXECUTION_MODULE_MAX_PARALLEL_TASKS_PER_WORKLOAD, // per-workload fan-out ceiling
         perfMaxWorkerThreads,                             // LxPerformanceConstraintsInt (0 = unconstrained)
         availableProcessors() )                          // hardware bound
```

Two enforcement points with different freshness: the **resolver** computes the
profile value once per task run from the passed-in perf-constraints snapshot;
the **worker pool** re-reads `LxPerformanceConstraintsInt` live at every permit
acquisition so perf ceilings that tighten mid-run (adaptive policies) block new
acquisitions immediately — already-granted permits are never revoked
(tighten-only).

### Core defaults table

Every resolvable key and its compiled-in default (`ExecutionDefaults`):

| Key | Default | Global clamp |
|-----|---------|--------------|
| `batchSize` | `0` (unbounded/adaptive) | none |
| `maxBatchesPerCycle` | `0` (no cap) | none |
| `batchDistributionMode` | `DYNAMIC` | none |
| `dynamicRebalanceEnabled` | `true` | none |
| `maxParallelTasks` | `1` (sequential default; parallelism is opt-in) | min(resolved, `EXECUTION_MODULE_MAX_PARALLEL_TASKS_PER_WORKLOAD`) then composed formula |
| `maxParallelSubtasks` | `1` | composed concurrency ceiling at enforcement |
| `preferredWorkerCount` | `0` (no preference; hint only) | none |
| `dataStrategy` | `SHARED_READ_ONLY` (cheapest safe default) | validate — values are checked, never clamped |
| `dataSourceId` / `dataSource` | `null` — strategies requiring a source fail validation | validate |
| `reloadPerTask` | `false` | none |
| `reloadPerCycle` | `false` | none |
| `dataReusedAcrossTasks` | `true` | none |
| `maxCycles` | `1` (single pass; `-1` = unbounded when configured) | min(resolved, `EXECUTION_MODULE_MAX_CYCLES`) when the global cap ≥ 0 |
| `cycleIntervalMillis` | `0` (no delay) | none (≥ 0 validated) |
| `maxDurationMillis` | `0` (unlimited) | none |
| `terminationCondition` | `null` | none |
| `maxHeapPercent` | `80` (advisory) | none — advisory to perf module |
| `maxDirectMemoryMb` | `0` (no budget) | none |
| `cpuShare` | `0.0` (no preference, 0..1 hint) | none |
| `gcPressureAdaptive` | `false` (matches perf dangerous-features gate) | none |
| `checkpointIntervalMillis` | `0` (engine-mandated locations only) | none (≥ 0 validated) |
| `cancellationEnabled` | `true` | **override** — `EXECUTION_MODULE_CANCELLATION_ENABLED=false` wins unconditionally |
| `shutdownTimeoutMillis` | `5000` (per-workload drain budget) | min(resolved, `EXECUTION_MODULE_SHUTDOWN_DRAIN_MS`) |

## Global constraints — `EXECUTION_MODULE_*` env vars

All twenty `EXECUTION_MODULE_*` env vars are parsed by `ExecutionModuleBuilder`;
nineteen land as `public final` fields on the immutable `EXECUTION_MODULE` POJO —
`EXECUTION_MODULE_IS_CUSTOM` is a builder-only switch that is not stored. One contract page per
variable lives under [reference/configuration/variables/execution/](../../reference/configuration/variables/execution/)
(group index:
[reference/configuration/variables/execution/README.md](../../reference/configuration/variables/execution/README.md)); the
consolidated index covering every core env var is
[reference/configuration/README.md](../../reference/configuration/README.md).

### Safety ceilings

| Env var | Type | Default | Role |
|---------|------|---------|------|
| `EXECUTION_MODULE_ENABLED` | boolean | `true` | master switch — `false` rejects `runWorkload`/`runWorkloadSync` |
| `EXECUTION_MODULE_MAX_CONCURRENCY` | int ≥ 1 | `availableProcessors()` | global worker/permit ceiling; composed-formula input |
| `EXECUTION_MODULE_MAX_WORKLOADS` | int ≥ 1 | `8` | max simultaneously RUNNING workloads — a positive value is a hard atomic ceiling; `<= 0` in a programmatically built `ExecutionModule` means unlimited (the env builder rejects `< 1`, so unlimited is reachable only programmatically) |
| `EXECUTION_MODULE_MAX_PARALLEL_TASKS_PER_WORKLOAD` | int | `4` | per-workload fan-out ceiling; composed-formula input |
| `EXECUTION_MODULE_MAX_CYCLES` | long | `-1` | global cycle cap (`-1` = unlimited); clamps resolved `maxCycles` when ≥ 0 |
| `EXECUTION_MODULE_QUEUE_CAPACITY` | int ≥ 1 | `1024` | worker-pool queue bound (shared across all priority lanes of `PriorityAwareWorkerQueue`) |
| `EXECUTION_MODULE_PRIORITY_AGING_STEP_MILLIS` | long > 0 | `500` | worker-queue starvation aging step — effective priority level +1 per step of queue wait, promotion bound ≈ 9 × step (~4.5 s default); latched into the queue at pool construction → effective on worker-pool rebuild or **restart** (`$ rb-modules` alone does not recreate the pool) |
| `EXECUTION_MODULE_SHUTDOWN_DRAIN_MS` | long ≥ 0 | `5000` | global drain budget; also the `requestGlobalShutdown` default source |
| `EXECUTION_MODULE_FAILURE_POLICY` | string | `FAIL_FAST` | `FAIL_FAST` / `CONTINUE_INDEPENDENT` / `RETRY_ONCE` — global default failure policy |

### Behavior toggles

| Env var | Type | Default | Role |
|---------|------|---------|------|
| `EXECUTION_MODULE_CANCELLATION_ENABLED` | boolean | `true` | global kill-switch for *local* cancellation requests — `false` disables `requestWorkloadCancellation`/token cancels but NOT global `IS_APP_ACTIVE` shutdown |
| `EXECUTION_MODULE_CANCELLATION_ABANDON_TIMEOUT_MS` | long ≥ 0 | `0` | opt-in abandon deadline for unresponsive cancellations — `0` = disabled (purely cooperative); `> 0` lets the `execution-abandon-watchdog` thread force-finalize stuck runs — see [multi-task-and-cancellation.md](multi-task-and-cancellation.md#abandon-watchdog-opt-in) |
| `EXECUTION_MODULE_ACTIVITY_WATCH_INTERVAL_MS` | long ≥ 50 | `250` | `IS_APP_ACTIVE` watchdog poll interval (ms) |
| `EXECUTION_MODULE_METRICS_ENABLED` | boolean | `true` | metrics registry on/off |
| `EXECUTION_MODULE_METRICS_LOG_INTERVAL_MS` | long ≥ 0 | `60000` | throttled metrics file line interval (ms); `0` = off |
| `EXECUTION_MODULE_PERMIT_WAIT_ENABLED` | boolean | `false` | opt-in bounded permit-acquisition wait — `false` keeps the historical unbounded wait (waiters stay bounded by queue capacity, pool ceiling and workload ceiling) |
| `EXECUTION_MODULE_PERMIT_WAIT_MILLIS` | long ≥ 0 | `30000` | permit wait bound (ms); meaningful only when `PERMIT_WAIT_ENABLED=true` — on expiry `acquirePermit` fails with WARNING instead of parking |

### Batch distributor bounds

| Env var | Type | Default | Role |
|---------|------|---------|------|
| `EXECUTION_MODULE_BATCH_QUEUE_CAPACITY` | int ≥ 1 | `1024` | hand-off queue bound for `BatchDistributionStrategyModule`'s distributor — `< 1` fails the module build |
| `EXECUTION_MODULE_BATCH_OFFER_TIMEOUT_MS` | long | `30000` | block-with-timeout bound for batch offers; `<= 0` blocks until space frees |

Invalid non-empty values fail the builder; missing values use the documented
defaults.

## Per-workload runtime path — concrete flow

```java
MyWorkload w = new MyWorkload(...);            // implements LxWorkloadInt
// w.getConfiguration() returns a LxWorkloadConfigurationInt implementation

LxExecutionManagerInt mgr = ModuleManager.getExecutionManager();
ProcessingResult<String> reg = mgr.registerWorkload(w);   // eager light validation of config objects
ProcessingResult<String> run = mgr.runWorkload(reg.getData());  // or runWorkloadSync
```

At run time the manager:

1. transitions lifecycle `REGISTERED → READY → RUNNING`;
2. calls `workload.fetchTasks()` **once per run** and validates each task +
   non-null config (`validate()`);
3. fetches `LxPerformanceConstraintsInt` once per run and calls
   `ConfigurationResolverInt.resolve(workload, task, executionModule, perfConstraints)`
   per task → immutable `ExecutionProfile`;
4. builds one `LxWorkloadContextInt` per run and one `LxExecutionContextInt`
   per task (task token is a child of the workload token);
5. hands internal `TaskRun` descriptors to the execution scheduler per the
   resolved `ExecutionStrategyType` / `TaskSchedulingMode`.

Config objects may be **replaced between registration and run** — resolution
always reads the current objects at run time. Mid-run mutation is unsupported:
the profile is resolved once per task run.

Per-workload requests that exceed global safety keys are **clamped, never
honored upward** — e.g. `maxParallelTasks=64` against a composed ceiling of 8
resolves to 8 and the clamp is logged.

**Last verified:** 2.0.0 — 2026-12-23
