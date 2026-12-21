# Section 06 — Execution configuration modules (global env config + per-workload runtime path + ModuleManager registration)

Scope owner: planner B. Covers how execution configuration plugs into the **post-rename module system** (planner A owns the configs→modules rename — canonical decision recorded in `sections/02-rename-versioning.md`: config POJO `configs/XConfigurations.java` → `modules/XModule.java`, accessors `getXModule()/setXModule()`, builder `builders/env/configurations/XConfigurationsBuilder.java` → `builders/env/modules/XModuleBuilder.java`, env vars prefixed `<MODULE>_*`). All names below follow that canonical mapping. Evidence: `research/configuration-system.md` (config POJO + `ARE_SET` + builder `tryToBuild`/`processing()` + `ProcessingResult` contract; `ModuleBuilderController` fixed builder groups; `Environment.parse*`/`Parse.to*` defaults mechanism; `ModuleManager` typed registry post-mr-01), `research/execution-lifecycle-current.md` (`CoreStarter` call order), `research/performance-current.md` (`PerformanceConfigurations`/`PerformanceConfigurationsBuilder` = the template; renamed `PerformanceModule`/`PerformanceModuleBuilder` post-rename).

---

## 6.1 Two configuration planes (requirement: app-level + per-workload runtime)

| Plane | Source | Lifetime | Consumer |
|---|---|---|---|
| **Global execution constraints** | env vars → `ExecutionModule` (config POJO) | process-wide, built at bootstrap | resolver clamps every workload/task profile; engine reads ceilings directly |
| **Per-workload runtime configuration** | consumer implements `LxWorkloadConfigurationInt`/`LxTaskConfigurationInt` (section 04 §4.4) and attaches to `LxWorkloadInt`/`LxTaskInt` | per registration/run | `ExecutionProfileResolverModule` merges with global constraints |

Env vars **cannot** express per-workload config — per-workload config is programmatic by design (consumers "define processing implementations + workload structure + configs" per the master spec). The runtime path is: consumer builds config objects → attaches via `getConfiguration()` on workload/task → `ExecutionManagerModule.registerWorkload` → resolver produces `ExecutionProfile` at run time. No env parsing inside resolution.

## 6.2 `ExecutionModule` — global constraints config POJO

Post-rename shape follows the `PerformanceModule` template exactly (research/performance-current.md §5 + section-02 rename mapping): plain immutable POJO with `public final` fields + `ARE_SET`, in `modules/ExecutionModule.java`, built by `ExecutionModuleBuilder`, stored via `ModuleManager.getExecutionModule()/setExecutionModule()`.

```java
// modules/ExecutionModule.java
public final class ExecutionModule {
    // --- safety ceilings (cannot be overridden upward by workloads) ---
    public final boolean EXECUTION_MODULE_ENABLED;                    // master switch, default true
    public final int EXECUTION_MODULE_MAX_CONCURRENCY;                // global worker/permit ceiling, default = availableProcessors
    public final int EXECUTION_MODULE_MAX_WORKLOADS;                  // max simultaneously RUNNING workloads, default 8
    public final int EXECUTION_MODULE_MAX_PARALLEL_TASKS_PER_WORKLOAD; // ceiling for ConcurrencyConfiguration, default 4
    public final long EXECUTION_MODULE_MAX_CYCLES;                    // global cycle cap, -1 = unlimited, default -1
    public final int EXECUTION_MODULE_QUEUE_CAPACITY;                 // worker-pool queue bound, default 1024
    public final long EXECUTION_MODULE_SHUTDOWN_DRAIN_MS;             // drain budget on shutdown, default 5000
    public final int EXECUTION_MODULE_FAILURE_POLICY;                 // ordinal of ExecutionFailurePolicy, default FAIL_FAST
    // --- behavior toggles ---
    public final boolean EXECUTION_MODULE_CANCELLATION_ENABLED;       // global kill-switch for local cancel, default true
    public final long EXECUTION_MODULE_ACTIVITY_WATCH_INTERVAL_MS;    // IS_APP_ACTIVE watchdog poll, default 250
    public final boolean EXECUTION_MODULE_METRICS_ENABLED;            // metrics registry on/off, default true
    public final long EXECUTION_MODULE_METRICS_LOG_INTERVAL_MS;       // throttled metrics file line, default 60000 (0=off)
    public final boolean ARE_SET;
    // no-arg ctor → defaults + ARE_SET=false; full ctor → ARE_SET=true
}
```

Field names carry the `EXECUTION_MODULE_` prefix per the section-02 env/field naming rule (`DEBUGGING_MODULE_*`, `MAIN_MODULE_*`, `PERFORMANCE_MODULE_*` precedents). `ExecutionFailurePolicy` enum (`execution/models/`): `FAIL_FAST`, `CONTINUE_INDEPENDENT`, `RETRY_ONCE`.

**Ceiling semantics** (documented in module docs per §06.5): every field is either a hard ceiling the resolver clamps against (MAX_*/QUEUE_CAPACITY/SHUTDOWN_DRAIN_MS), an unconditional override (ENABLED=false disables execution entirely; CANCELLATION_ENABLED=false disables *local* cancellation requests but NOT global IS_APP_ACTIVE shutdown — global safety can never be disabled by config), or a pure behavior knob (METRICS_*, ACTIVITY_WATCH_INTERVAL_MS, FAILURE_POLICY default). Resolver implements `min/max` per key type exactly as section 04 §4.4 step 3.

**Cross-plane composition (B4, joint with perf planner — contract identity fixed in critic round 2)**: `EXECUTION_MODULE_MAX_CONCURRENCY` and `EXECUTION_MODULE_MAX_PARALLEL_TASKS_PER_WORKLOAD` are only *two inputs* to the composed formula in section 04 §4.4 step 7 — `effectiveMaxConcurrency = min(task request, workload request, EXECUTION_MODULE_MAX_CONCURRENCY, EXECUTION_MODULE_MAX_PARALLEL_TASKS_PER_WORKLOAD, perfConstraints.getMaxWorkerThreads(), availableProcessors())`. The perf-side input is the canonical contract **`LxPerformanceConstraintsInt`** (defined in `interfaces/` by section 04 §4.4; implemented by perf-module's **`PerformanceConstraintsModule`** per sections/07 §2 — PERF-03, delegating to `PerformanceTuningModule`; int getters return `0` = unconstrained). Two enforcement points: the **resolver** clamps with a per-run snapshot passed explicitly as a parameter (never reads ModuleManager); the **worker pool** re-reads `LxPerformanceConstraintsInt` live via `ModuleManager.requireModule` at `acquirePermit` (tighten-only mid-run). This section and the perf sections must state the identical formula — flagged for critic cross-check.

## 6.3 `ExecutionModuleBuilder`

Clone of `PerformanceModuleBuilder`/`MainModuleBuilder` contract (post-rename path `builders/env/modules/ExecutionModuleBuilder.java`):

- Field `private final Environment environment;`; dual constructors (no-arg → `ModuleManager.getEnvironment()`; `Environment` arg null-coalesces same way).
- `private ExecutionModule tryToBuild()`: `environment.parseBoolean/parseLong("EXECUTION_MODULE_<NAME>", default)` — `Environment` exposes `parseBoolean/parseString/parsePort/parseLong` per research; **integer parsing**: verify whether `parseInt` exists at implementation; if not, `parseLong` + range-check + cast, or `Parse.toInt` (configuration-system.md §2). Implementation detail, not a blocker.
- All `...Result` vars suffixed `Result`; single combined `getSuccess()` gate → `new ExecutionModule(...)` or `return null`.
- Post-parse validation in `tryToBuild` (precedent: `NetworkModuleBuilder` TLS-version gate, `PerformanceModuleBuilder` interval>0 check): `EXECUTION_MODULE_MAX_CONCURRENCY >= 1`, `EXECUTION_MODULE_MAX_WORKLOADS >= 1`, `EXECUTION_MODULE_QUEUE_CAPACITY >= 1`, `EXECUTION_MODULE_SHUTDOWN_DRAIN_MS >= 0`, `EXECUTION_MODULE_ACTIVITY_WATCH_INTERVAL_MS >= 50`, `EXECUTION_MODULE_FAILURE_POLICY` ordinal in range, `EXECUTION_MODULE_METRICS_LOG_INTERVAL_MS >= 0`.
- `public ProcessingResult<ExecutionModule> processing()` — try/catch wrap; null build → `error(LogStatus.ERROR, "Failed to build the execution module.")`; success → `success(LogStatus.INFO, "The execution module was built successfully.", module)`.

**Env var names** (canonical per section-02 `<MODULE>_*` rule — resolves former OQ-6.2):

| Env var | Type | Default | Constraint role |
|---|---|---|---|
| `EXECUTION_MODULE_ENABLED` | bool | `true` | master switch |
| `EXECUTION_MODULE_MAX_CONCURRENCY` | int | `Runtime.availableProcessors()` (resolved in builder) | composed-ceiling input |
| `EXECUTION_MODULE_MAX_WORKLOADS` | int | `8` | hard ceiling |
| `EXECUTION_MODULE_MAX_PARALLEL_TASKS_PER_WORKLOAD` | int | `4` | composed-ceiling input |
| `EXECUTION_MODULE_MAX_CYCLES` | long | `-1` | hard ceiling (when ≥0) |
| `EXECUTION_MODULE_QUEUE_CAPACITY` | int | `1024` | resource bound |
| `EXECUTION_MODULE_SHUTDOWN_DRAIN_MS` | long | `5000` | bound |
| `EXECUTION_MODULE_FAILURE_POLICY` | string→enum | `FAIL_FAST` | global default, clampable only stricter |
| `EXECUTION_MODULE_CANCELLATION_ENABLED` | bool | `true` | global default (cannot disable global stop) |
| `EXECUTION_MODULE_ACTIVITY_WATCH_INTERVAL_MS` | long | `250` | bound (≥50) |
| `EXECUTION_MODULE_METRICS_ENABLED` | bool | `true` | toggle |
| `EXECUTION_MODULE_METRICS_LOG_INTERVAL_MS` | long | `60000` | throttle (0=off) |

## 6.4 ModuleBuilder wiring (post-rename: module builder group)

`ModuleBuilderController.buildBasicConfigModules` (today `builders/ModuleBuilderController.java:39-86`; post-rename per planner A's register design) gains an execution block:

- **Option A (recommended)**: execution config is *basic* (needed before any upper layer can register workloads) → `// execution` block in the basic-modules group after `// performance`: debugging → file-logging → main → performance → **execution** → (vault/network/clients equivalents). Rationale: `ExecutionModule` has no dependencies on vault/network/clients; early availability lets L1/L2 register workloads during their own bootstrap.
- **Option B**: additional-modules group — rejected: execution is core-execution infrastructure, not optional.

Post-rename the controller becomes an interfaced module builder (planner A's FND-03 registers); this section fixes only ORDER and CONTENT. `CoreStarter` needs no direct change beyond the builder group (it already calls the basic-modules build at `CoreStarter.java:71`).

Engine modules (`ExecutionManagerModule`, `AppActivityControllerModule`, `ExecutionWorkerPoolModule`, `ExecutionMetricsRegistryModule`, `ExecutionProfileResolverModule`) are **lazily initialized via `ModuleManager.initX()`-style idempotent getters** (precedent: `initTerminalProgressController` ModuleManager.java:423-437, `initPerformanceMonitor` :452-466) rather than eager bootstrap construction — the engine must not spawn threads until first `runWorkload`. `[ASSUMPTION]` post-rename keeps this lazy-init pattern (FND-02b ModuleManagerModule).

## 6.5 ModuleManager registration

- `ExecutionModule`: typed-module slot — post-rename accessors `ModuleManager.getExecutionModule()/setExecutionModule()` with `TYPED_MODULES` entry keyed `ExecutionModule.class` (canonical per section-02 mapping). Default when absent: `new ExecutionModule()` no-arg defaults — implementation step must check whether existing config getters return defaults or null and mirror the dominant pattern (research shows static-block seeding for built-ins).
- Engine modules: `ModuleManager.addModule(LxExecutionManagerInt.class, new ExecutionManagerModule())` inside `initExecutionManager()` lazy initializer; same for `LxAppActivityInt`, `LxExecutionMetricsInt` (consumer-facing `interfaces/` contracts) and the SPI contracts `WorkerPoolInt`, `ExecutionSchedulerInt`, `LifecycleControllerInt`, `CycleControllerInt`, `ConfigurationResolverInt`, `ExecutionStrategyInt`, `TaskSchedulerInt` (engine SPI in `execution/spi/` — registered under their SPI types, never exposed to consumers). Consumers: `ModuleManager.requireModule(LxExecutionManagerInt.class)` → `ProcessingResult<LxExecutionManagerInt>`.
- `ExecutionManagerModule` init sequence (inside lazy init, on first access): construct → `appActivity.subscribe("execution-manager", listener)` → store. Worker pool constructed but **not started** until first run (threads spawn on `submit`).
- No additional-modules (string-key) registration needed for built-ins; the string registry remains for consumer extensions.

## 6.6 Per-workload runtime config path — concrete flow

```
consumer code (any layer):
  MyWorkload w = new MyWorkload(...);            // implements LxWorkloadInt
  w.getConfiguration() → MyWorkloadConfiguration // implements LxWorkloadConfigurationInt
  LxExecutionManagerInt mgr = ModuleManager.requireModule(LxExecutionManagerInt.class).getData();
  mgr.registerWorkload(w);                        // → ProcessingResult<String> workloadRunId
  mgr.runWorkload(id);                            // async — completion via LxExecutionListenerInt (§04 §4.6)
     └─ manager: fetchTasks (once per run) → fetch LxPerformanceConstraintsInt once
        → per task: resolver.resolve(workload, task,
           ModuleManager.getExecutionModule(), perfConstraints) → ExecutionProfile
         → LxWorkloadContextInt (once) + LxExecutionContextInt (per task)
         → scheduler → workers → onTaskRunFinished/onWorkloadFinished
```

- `registerWorkload` performs `validateInputArgs` + `workload.validate()` + **eager light validation** of config objects (`validate()` on each non-null sub-contract) so consumers get immediate feedback; full resolution deferred to run.
- Config objects may be **replaced between registration and run** via `workload.getConfiguration()` returning a new instance — resolution always reads current objects at run time (determinism preserved per run; mid-run mutation unsupported — profile resolved once per task-run, §04).
- Per-workload runtime overrides of *global safety keys* are clamped, never honored upward — e.g. workload asks `maxParallelTasks=64`, composed ceiling 8 → effective 8, and the clamp is **logged once per task-run at INFO** (`"Concurrency [64] clamped to composed limit [8]."`) so operators can see ignored wishes.

## 6.7 Env-var documentation & presets

- Each env var gets `docs/2.0.0/arguments/execution/<VAR>.md` (docs tree renamed to version per confirmed decision; exact doc layout is the docs planner's concern — this section only lists the required var set).
- `docker/java-21/core-env/debugging.env(.example)` preset files get the new vars commented with defaults (precedent: perf-stats-file-log mirrored `PERF_*` vars there — post-rename those become `PERFORMANCE_MODULE_*`).
- Command/env-naming convention table (user requirement #18, owned by NMT-01/DOC-03) must include the `EXECUTION_MODULE_` prefix row — coordinate at execution.

## 6.8 Step decomposition (config modules layer)

Step ids mirror STATUS.md EXE rows; `depends_on` uses the concrete post-split ids already recorded there (FND-02b ModuleManagerModule, FND-03 registers, FND-09a modules/ POJOs, REN-01/02 rename steps).

### Step EXE-15 — ExecutionModule POJO + enums + ExecutionDefaults
- id: EXE-15
- stage: implementation
- title: `modules/ExecutionModule.java` config POJO + `ExecutionFailurePolicy` + `ExecutionDefaults`
- goal: §6.2 lands — immutable config POJO with `public final EXECUTION_MODULE_*` fields + `ARE_SET`, no-arg defaults ctor + full ctor; `ExecutionFailurePolicy` enum (`FAIL_FAST`/`CONTINUE_INDEPENDENT`/`RETRY_ONCE`) in `execution/models/`; `ExecutionDefaults` constant table with a compiled-in default + clamp-direction comment for EVERY resolvable key (consumed by EXE-05 resolver).
- depends_on: [FND-09a, REN-01]  // mirrors STATUS row: FND-09a = modules/ POJOs on role interfaces; REN-01 = configs→modules rename
- touches: [modules/ExecutionModule.java (post-rename dir), execution/models/{ExecutionFailurePolicy,ExecutionDefaults}.java]
- inputs: [sections/06 §6.2 field table, sections/04 §4.4 resolution keys, sections/02 §2a naming mapping]
- outputs: [ExecutionModule + enums/defaults + unit test for ARE_SET/ctor parity mirroring existing *ModuleTest style]
- acceptance:
  - field names carry `EXECUTION_MODULE_` prefix; defaults match §6.2/§6.3 table exactly
  - `ExecutionDefaults` covers every key the resolver touches — cross-checked against EXE-02 contract list
  - `mvn -B -ntp -f core/pom.xml clean verify` green
- size: one config POJO + two small models

### Step EXE-16 — ExecutionModuleBuilder
- id: EXE-16
- stage: implementation
- title: `builders/env/modules/ExecutionModuleBuilder.java` env parsing + validation
- goal: §6.3 lands — dual `Environment` constructors, `tryToBuild()` with `...Result` vars + single `getSuccess()` gate, post-parse validation (all bounds from §6.3), `processing()` → `ProcessingResult<ExecutionModule>`.
- depends_on: [EXE-15, FND-09a]  // STATUS row; REN-02 builder-rename convention assumed landed via FND-09a
- touches: [builders/env/modules/ExecutionModuleBuilder.java, ExecutionModuleTest additions if pattern exists]
- inputs: [sections/06 §6.3, PerformanceModuleBuilder precedent (post-rename), Environment.parse* API]
- outputs: [builder + tests: parse success, missing-var defaults, each validation bound rejects]
- acceptance:
  - every `EXECUTION_MODULE_*` var parsed with documented default; invalid values → `ProcessingResult.error` + `return null` (no exceptions)
  - `EXECUTION_MODULE_MAX_CONCURRENCY` default resolves `Runtime.availableProcessors()` in builder
  - `mvn -B -ntp -f core/pom.xml test` green
- size: one builder

### Step EXE-17 — ModuleBuilder `// execution` block + ModuleManager slots + lazy engine init
- id: EXE-17
- stage: implementation
- title: Wire ExecutionModule into bootstrap + register engine modules lazily
- goal: §6.4–6.5 lands — `// execution` block in basic-modules group after `// performance`; `ModuleManager.getExecutionModule()/setExecutionModule()` typed slot with no-arg-defaults fallback; idempotent `initExecutionManager()`/`initAppActivity()`/`initWorkerPool()`/`initMetrics()` lazy initializers registering `LxExecutionManagerInt`, `LxAppActivityInt`, `LxExecutionMetricsInt` + SPI contracts (`WorkerPoolInt`, `ExecutionSchedulerInt`, `LifecycleControllerInt`, `CycleControllerInt`, `ConfigurationResolverInt`, `ExecutionStrategyInt`, `TaskSchedulerInt`) under their types; `ExecutionManagerModule` init subscribes `"execution-manager"` to app-activity.
- depends_on: [EXE-16, FND-02b, FND-03]
- touches: [builders/ModuleBuilderController (post-rename module builder) execution block, main/ModuleManagerModule accessors + lazy inits, execution/ module registrations]
- inputs: [sections/06 §6.4–6.5, EXE-16 builder output, FND-02b registry, FND-03 registers]
- outputs: [wiring + registration tests: requireModule resolves each contract; lazy init creates no threads before first run]
- acceptance:
  - bootstrap builds `ExecutionModule` in the documented group order; failure flips all-modules-built gate like other blocks
  - `requireModule(LxExecutionManagerInt.class)` succeeds after init; before init it errors cleanly (no eager thread spawn — verify no `execution-worker-*` threads exist pre-run)
  - `mvn -B -ntp -f core/pom.xml clean verify` green
- size: one wiring concern (controller block + registry accessors + lazy inits)

## 6.9 Open questions (section 06)

- **OQ-6.1** RESOLVED (critic F3 + section-02 canonical mapping): `ExecutionModule`/`ExecutionModuleBuilder`/`getExecutionModule()`/`EXECUTION_MODULE_*` — no longer an assumption.
- **OQ-6.2** RESOLVED: env prefix is `EXECUTION_MODULE_` per `<MODULE>_*` rule (not `EXECUTION_`/`EXEC_`).
- **OQ-6.3** Whether `EXECUTION_MODULE_MAX_CONCURRENCY` default should be `availableProcessors()` or `availableProcessors()-1` (headroom for terminal/IO) — recommend `availableProcessors()`; CPU-factor knob belongs to perf-module (requirement 16/19 boundary: execution module holds *safety ceilings*, perf-module holds *policies*).
- **OQ-6.4** RESOLVED (critic rounds 2–3, reconciled with perf planner sections/07 §2): contract identity is `LxPerformanceConstraintsInt` in `interfaces/` with exactly four getters — `getMaxWorkerThreads()`, `getMaxRealCores()`, `getReservedCores()`, `getDefaultWorkerPriority()` — `0` = unconstrained. Implemented by perf-module's `PerformanceConstraintsModule` (PERF-03, typed module delegating to `PerformanceTuningModule`, null-tolerant → `0` defaults). Execution resolver receives it as an explicit parameter (fetched once per run by `ExecutionManagerModule` via `ModuleManager.requireModule`, or composition-time injection); worker pool re-reads via `ModuleManager.requireModule` at `acquirePermit` (tighten-only mid-run); absent module → `UnconstrainedPerformanceConstraintsModule` sentinel (all `0`). Composed formula identical on both sides (§6.2 / §04 §4.4 step 7, with `0`→`Integer.MAX_VALUE` normalization before min()).
- **OQ-6.5** `EXECUTION_MODULE_METRICS_LOG_INTERVAL_MS` file-line mechanism reuses `PerformanceMonitor.writeStatsFileEntry` pattern — metrics registry is engine-owned; single sink constraint (no second file sink slot — observability-progress.md §6.4) → metrics lines go through normal `ProcessingResult` INFO path like perf-stats does.
