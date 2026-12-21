# Section 07 — perf-module: module shape, app-level configuration, per-workload runtime configuration

Scope: sections 01–03 (module-orientation rename, FND-*/REN-*) own the new `modules/` package layout, `XModule` naming, role-based `Lx...Int` contracts, and the builder/module registers. Sections 04–06 (execution engine, EXE-*) own workload/task orchestration. This section defines ONLY the perf-module: where it plugs in, its full configurable surface, and the contracts other layers consume. All names below use the **post-rename vocabulary** resolved against sections 01–02: config POJOs are `modules/XModule` (implementing `LxConfigurableInt`, section 02 OQ-R1 rule: config `XModule` vs service `XxxControllerModule`/`XxxMonitorModule`); runtime policy engines are service modules with role-suffixed `...Module` names.

**Naming decisions (critic F3 resolved):**

- The existing stats-log config `PerformanceConfigurations` → `modules/PerformanceModule` per REN-01 (section 02 §1, OQ-R2). It owns ONLY `PERFORMANCE_MODULE_STATS_LOG_*` (display-layer toggles) — it is NOT the perf-module config.
- The new app-level perf config POJO is **`PerformanceTuningModule`** (`modules/PerformanceTuningModule.java`, builder `PerformanceTuningModuleBuilder`) — the **binding name per section 02 §2a NAMING DECISION** (config POJO → `XModule`, `LxConfigurableInt`); distinct from `PerformanceModule` (stats-log config) per OQ-R2 resolution.
- Env prefix stays **`PERF_`** for all new vars — already module-domain-prefixed under the REN-03/OQ-R5 minimal-prefix rule (vars with domain prefixes are not re-prefixed). `[ASSUMPTION]` pending REN-03 gate.
- Runtime service modules: `MemoryManagerModule`, `GcControllerModule`, `AdaptivePolicyEngineModule`, `PerfMetricsRegistryModule` (service-role `...Module` names, same pattern as `FileLoggingControllerModule`).
- Umbrella: contract `LxPerfModuleInt` implemented by **`PerfCoordinatorModule`** — a thin lifecycle owner that starts/stops the four engines in dependency order; name per section 02 §2a ("`PerfCoordinatorModule`" explicitly allowed for the perf-module service umbrella).

## 1. Placement decision (confirmed requirement)

- perf-module is a **core MODULE at the same layer as network/vault/clients modules** — today those are the `configs/*Configurations` POJOs + `builders/env/configurations/*Builder` + `ModuleBuilderController` blocks (research/configuration-system.md §1–2; research/performance-current.md §4). It is NOT a tool, does NOT extend `tools/performance`, and PerformanceMonitor stays the display layer.
- Post-rename it lives under the new modules root (likely `modules/perf/` — **[open naming]**, depends on FND-* section 01–03 output) and is built by a dedicated builder invoked from the module-builder controller, then registered in `ModuleManager` via the typed-module registry (`TYPED_MODULES`, `addModule`/`requireModule` — research/prior-initiatives.md module-registry). No new volatile fields.
- Two artifacts per DP-3510 module shape:
  1. **Configuration module** — env-driven, immutable POJO with `public final UPPER_SNAKE` fields + `ARE_SET`, built by an env `...Builder` (`Environment.parseX` → `ProcessingResult`), exactly cloning `PerformanceConfigurationsBuilder`/`PerformanceConfigurations` (research/performance-current.md §5).
  2. **Runtime policy modules** — concrete classes implementing role interfaces from `interfaces/` (per the every-class-gets-an-interface mandate), registered as typed modules, exposing `processing()`/`stop()` `ProcessingResult` lifecycle per DP-3510 style.

## 2. Contract surface (core exposes, perf-module implements)

Role-based contracts per user mandate (interfaces are flexible/generic/composable — research/configuration-system.md §7). Proposed `interfaces/` additions (**[open naming]** — final names owned by FND-*):

| Contract | Role | Consumers |
|---|---|---|
| `LxPerformanceConstraintsInt` | **live perf-ceiling contract consumed by execution** — `getMaxWorkerThreads()`, `getMaxRealCores()`, `getReservedCores()`, `getDefaultWorkerPriority()` (int, `0` = unlimited for the first three); served by `PerformanceConstraintsModule` registered as a typed module. This is THE contract execution sections 04–06 reference; it replaces the earlier `PerfCeilings`/`fetchCeilings()` sketch (critic round 2). Memory/GC *policy* values are NOT constraints — they stay on `LxMemoryManagementInt`/`LxGcMonitoringInt`. | EXE-02/EXE-05 resolver (clamp input), EXE-07 worker pool (`acquirePermit` live read), PERF-06 adaptive engine |
| `LxPerfModuleInt` | umbrella module lifecycle (`processing()`, `stop()`, `isActive()`) + access to sub-components — impl `PerfCoordinatorModule` | ModuleManager, ShutdownController |
| `LxMemoryManagementInt` | memory monitor reads, pressure state, cleanup requests | execution engine (EXE-11), `$ prf-stats`, adaptive engine |
| `LxGcMonitoringInt` | GC stats snapshots, GC-event history, explicit-GC policy verdicts | execution engine, adaptive engine, `$ gc`/`$ prf-stats` |
| `LxAdaptivePolicyInt` | evaluate metrics → emit bounded adjustment directives | execution engine applies directives |
| `LxPerfMetricsInt` | workload/task metric recording + query (section 09) — facade side consumed by EXE-12 registry | execution engine reports, stats commands read |
| `LxWorkloadPerformanceProfileInt` | per-workload runtime config contract (section 2.3) | execution engine resolves, perf-module interprets |

Design rule (user requirement): **Core owns execution orchestration; perf-module owns policies.** The execution engine never calls `System.gc()`, never reads MXBeans for decisions, never computes thresholds — it calls the contracts above. perf-module must be replaceable (custom `ModuleManager.replaceModule`/`addModule` impls) without touching Core contracts.

## 3. App-level configuration surface (env-driven module)

New config module **`PerformanceTuningModule`** in `modules/` (post-REN-01 naming; implements `LxConfigurableInt` per section 02 OQ-R1 rule). Env prefix `PERF_`. `public final` fields; no-arg constructor defaults `ARE_SET=false`; full constructor `ARE_SET=true`. Builder: `PerformanceTuningModuleBuilder` in the post-rename builders dir (`builders/env/modules/` per REN-02 — `[ASSUMPTION]` pending final dir), `Environment.parseBoolean/parseLong/parseInt`, all-success gate, `ProcessingResult<PerformanceTuningModule> processing()`. Registered in the basic modules group of the module-builder controller (`buildBasicModules`, post-REN-02 name of `buildBasicConfigModules`, `ModuleBuilderController.java:39-86` analog).

### 3.1 CPU / worker ceilings

| Env var | Type | Default | Meaning |
|---|---|---|---|
| `PERF_MAX_REAL_CORES` | int | `0` (unlimited) | Hard ceiling on real CPU cores the app may use (0 = all available). Advisory to the execution engine's worker allocation — see §4 limits. |
| `PERF_RESERVED_CORES` | int | `0` | Cores reserved for OS/other apps; effective ceiling = `min(MAX_REAL_CORES, AVAILABLE − RESERVED)` when both >0. |
| `PERF_MAX_WORKER_THREADS` | int | `0` (unlimited) | Global ceiling on perf-managed worker threads; enforcement is the composed clamp at the EXE-05 resolver (perf supplies the bound only). |
| `PERF_DEFAULT_WORKER_PRIORITY` | int | JVM default | Base scheduling priority hint for perf-managed workers. |

### 3.2 Memory thresholds & pressure

| Env var | Type | Default | Meaning |
|---|---|---|---|
| `PERF_HEAP_WARNING_PERCENT` | int | `75` | Heap-used % → WARNING pressure state. |
| `PERF_HEAP_CRITICAL_PERCENT` | int | `90` | Heap-used % → CRITICAL pressure state; triggers adaptive evaluation. |
| `PERF_NON_HEAP_WARNING_BYTES` | long | `0` (off) | Non-heap committed-bytes warning threshold; 0 disables. |
| `PERF_DIRECT_MEMORY_WARNING_BYTES` | long | `0` (off) | Direct-buffer (BufferPoolMXBean) used-bytes warning; 0 disables. |
| `PERF_MEMORY_PRESSURE_CHECK_INTERVAL_MS` | long | `5000` | Pressure-state sampling cadence (independent of display refresh). |
| `PERF_ALLOCATION_RATE_WARNING_BYTES_PER_SEC` | long | `0` (off) | Allocation-rate ceiling for pressure detection. |

### 3.3 Cleanup policy

| Env var | Type | Default | Meaning |
|---|---|---|---|
| `PERF_CLEANUP_AFTER_BATCH` | bool | `false` | Allow post-batch cleanup evaluation. |
| `PERF_CLEANUP_AFTER_TASK` | bool | `false` | Allow post-task cleanup evaluation. |
| `PERF_CLEANUP_AFTER_CYCLE` | bool | `false` | Allow post-cycle cleanup evaluation. |
| `PERF_CLEANUP_HEAP_PERCENT_THRESHOLD` | int | `80` | Cleanup actions only fire at/above this heap %. |
| `PERF_EXPLICIT_GC_ENABLED` | bool | `false` | Permit policy-driven `System.gc()` requests at cleanup points; always subject to JVM `-XX:+DisableExplicitGC` detection (section 08). |
| `PERF_TEMP_RESOURCE_SWEEP_ENABLED` | bool | `true` | Allow temp-resource registry sweep during cleanup. |

### 3.4 GC policy

| Env var | Type | Default | Meaning |
|---|---|---|---|
| `PERF_GC_MONITOR_ENABLED` | bool | `true` | GCController collects count/duration/frequency stats + notifications. |
| `PERF_GC_NOTIFICATION_ENABLED` | bool | `true` | Register `GarbageCollectionNotificationInfo` listeners on GC notification emitters (JVM-wide). |
| `PERF_GC_AUTO_REQUEST_ENABLED` | bool | `false` | Permit automatic explicit-GC requests when thresholds breach (separate gate from `PERF_EXPLICIT_GC_ENABLED`; both required). |
| `PERF_GC_AUTO_REQUEST_HEAP_PERCENT` | int | `85` | Heap % that may trigger an auto GC request. |
| `PERF_GC_REQUEST_COOLDOWN_MS` | long | `60000` | Minimum interval between auto GC requests. |
| `PERF_GC_REQUEST_MAX_PER_WINDOW` | int | `3` | Max auto GC requests per rolling window. |
| `PERF_GC_PAUSE_WARNING_MS` | long | `0` (off) | Warn on GC pauses longer than this (any collector). |

### 3.5 Adaptive policy engine

| Env var | Type | Default | Meaning |
|---|---|---|---|
| `PERF_ADAPTIVE_ENABLED` | bool | `false` | Master switch for runtime adjustment directives. |
| `PERF_ADAPTIVE_CHECK_INTERVAL_MS` | long | `10000` | Evaluation cadence. |
| `PERF_ADAPTIVE_HEAP_HIGH_PERCENT` | int | `85` | Heap % above which batch/concurrency is reduced. |
| `PERF_ADAPTIVE_HEAP_LOW_PERCENT` | int | `60` | Heap % below which adjustments may relax (hysteresis band). |
| `PERF_ADAPTIVE_MAX_STEP_PERCENT` | int | `25` | Max single-step adjustment magnitude (% of current value). |
| `PERF_ADAPTIVE_COOLDOWN_MS` | long | `30000` | Min interval between directive emissions per target. |
| `PERF_ADAPTIVE_STABILIZATION_SAMPLES` | int | `3` | Consecutive same-direction samples required before acting. |

### 3.6 Monitoring / metrics persistence (lifecycle decision — see section 09)

| Env var | Type | Default | Meaning |
|---|---|---|---|
| `PERF_MONITOR_INTERVAL_MS` | long | `1000` | Metrics-collector sampling cadence (headless; independent of terminal display). |
| `PERF_METRICS_HISTORY_WINDOW` | int | `300` | Rolling samples retained per metric source for rate computation. |
| `PERF_WORKLOAD_METRICS_ENABLED` | bool | `true` | Per-workload/task metric recording. |
| `PERF_WORKLOAD_METRICS_FILE_LOG_ENABLED` | bool | `false` | Persist per-workload perf summaries to the log pipeline. |
| `PERF_WORKLOAD_METRICS_FILE_LOG_INTERVAL_MS` | long | `60000` | Throttle for the above. |
| `PERF_STATS_LOG_ENABLED` / `PERF_STATS_LOG_INTERVAL_MS` | (existing → renamed) | `true`/`60000` | Unchanged semantics; belong to display-layer **`PerformanceModule`** (REN-01 mapping of `PerformanceConfigurations`), env names become `PERFORMANCE_MODULE_STATS_LOG_*` per REN-03 — keep separate from `PerformanceTuningModule` to avoid double ownership. |

Validation in builder (conditional gates, `ProcessingResult.error` + `return null` precedent `NetworkConfigurationsBuilder`): `*_WARNING_PERCENT < *_CRITICAL_PERCENT`; adaptive low < high; all intervals >0 when their feature enabled; cooldown >0 when auto-GC enabled.

## 4. Per-workload runtime configuration

Two-level model, mirroring the confirmed requirement "app-level performance configuration + per-workload runtime configuration":

1. **App-level** = `PerformanceTuningModule` above (JVM/app-wide ceilings and policies).
2. **Per-workload runtime** = `WorkloadPerformanceProfile` objects, registered by consumers through the execution engine's workload-registration contract (EXE-02/EXE-05 resolver). A profile is an immutable value object carrying performance *intent*, not policy:
   - `workloadId`, `taskId` (optional scoping), `displayName`;
   - `requestedBatchSize`, `requestedConcurrency`, `requestedWorkerPriority` — **hints** the engine may honor within Core constraints;
   - `memoryBudgetBytes` (optional soft budget), `expectedElementsPerCycle` (for rate baselines);
   - `metricLabels`/tags for the metrics registry;
   - profile implements `LxWorkloadPerformanceProfileInt` so consumers may substitute custom profile types.

Resolution order: task profile > workload profile > perf-module built-in `WorkloadPerformanceProfile.defaults(...)` > app-level config ceilings. **The resolution chain itself is owned by the execution engine / hierarchical configuration (`ExecutionProfileResolverModule`, EXE-05, consuming EXE-02 contracts); perf-module only defines the profile contract, defaults, and supplies ceilings — it never enforces alone.**

**Composed-clamp formula (critic B4 — shared with planner B, enforce identically):** for every limit-type perf key the effective value is

```
effective = min( executionCeiling, perfCeiling, workloadRequest )
```

i.e. `min(EXECUTION_MAX_CONCURRENCY, PERF_MAX_WORKER_THREADS, profile.requestedConcurrency)` and `min(EXECUTION_MAX_PARALLEL_TASKS_PER_WORKLOAD-derived worker need, PERF_MAX_REAL_CORES share, profile.requestedCores)`. Global boolean safety switches still win unconditionally (section 04 §4.4 rule). **Enforcement point: the execution resolver (EXE-05) performs the clamp; perf-module's role is to SERVE the ceilings — it does not police engine internals.**

**Ceiling-serving contract (critic round 2 reconciliation):** perf-module registers **`PerformanceConstraintsModule`** implementing **`LxPerformanceConstraintsInt`** as a typed module in `ModuleManager`. The contract exposes live reads — `getMaxWorkerThreads()`, `getMaxRealCores()`, `getReservedCores()`, `getDefaultWorkerPriority()` — delegating to the immutable `PerformanceTuningModule` values. Consumers:

- **EXE-05 `ExecutionProfileResolverModule`** fetches the contract (via `ModuleManager.requireModule(LxPerformanceConstraintsInt.class, ...)` or constructor injection — resolver must NOT read ModuleManager statics during pure resolution per execution-section design; the engine injects the contract reference at composition time) and applies the composed clamp per key.
- **EXE-07 `ExecutionWorkerPoolModule`** re-reads `getMaxWorkerThreads()`/`getMaxRealCores()` at `acquirePermit` time so ceilings apply **tighten-only mid-run**: a lowered ceiling reduces new permits immediately; a raised ceiling never exceeds the value resolved at workload start until the next resolution cycle (prevents oscillation and honors "resolution is deterministic" from section 04 §4.8).
- **PERF-06 `AdaptivePolicyEngineModule`** reads the same contract when computing directive bounds.

For boolean/always-on perf switches (`PERF_EXPLICIT_GC_ENABLED` etc.) perf-module is sole authority since execution config holds no such keys (boundary confirmed by section 06 OQ-6.3/OQ-6.4: execution config = safety ceilings, perf-module = policies).

## 5. Module wiring (target state, post-rename)

```
ModuleBuilderController.buildBasicModules (REN-02 name)
  └─ PerformanceTuningModuleBuilder.processing(environment)
       └─ ModuleManager.setPerformanceTuningModule(...)                    // typed module, modules/PerformanceTuningModule
  └─ perf-module assembly step (after configs, before STARTED; registered via FND-03 registers)
       ├─ MemoryManagerModule           → ModuleManager.addModule(LxMemoryManagementInt.class, ...)   // PERF-04a/04b
       ├─ GcControllerModule             → ModuleManager.addModule(LxGcMonitoringInt.class, ...)      // PERF-05
       ├─ AdaptivePolicyEngineModule     → ModuleManager.addModule(LxAdaptivePolicyInt.class, ...)    // PERF-06
       ├─ PerfMetricsRegistryModule      → ModuleManager.addModule(LxPerfMetricsInt.class, ...)       // PERF-07 (section 09)
       ├─ PerformanceConstraintsModule   → ModuleManager.addModule(LxPerformanceConstraintsInt.class, ...) // PERF-03; live ceilings for EXE-05/EXE-07
       └─ PerfCoordinatorModule    → ModuleManager.addModule(LxPerfModuleInt.class, ...)        // PERF-03; owns start/stop order
```

- Lifecycle: `processing()` on each module starts its daemon(s) only when its config gate is enabled; `PerfCoordinatorModule.stop()` cascades to the four engines; `ShutdownController.shutdown` stops the perf umbrella alongside `LxPerformanceMonitorInt` and `FileLoggingControllerModule` (extends existing `ShutdownController.java:43-49` pattern — **depends on EXE-13 for final shutdown ordering**).
- Headless-safe: none of the runtime modules require a console (section 09 decouples metrics from `PerformanceMonitorModule`).
- Progress bars: perf-module internal loops (config build, module assembly, periodic sweeps) must emit nested `TerminalProgressController` sessions per the global progress rule; per-item resolution loops use `ProcessingResult.*WithoutOutput` factories.

## 6. Step decomposition (this section's steps)

Step IDs use prefix `PERF-`; `depends_on` entries reference concrete ids from sections 01–06, 10–11, 16 (REN-*, FND-*, EXE-*, LOG-*, DOC-*).

### Step PERF-01 — perf-module configuration module and env builder
- id: PERF-01
- stage: implementation
- title: PerformanceTuningModule + env builder + ModuleManager registration
- goal: Full env-driven app-level perf surface (§3) built and registered like other core modules.
- depends_on: [REN-01, REN-02, FND-09a]   // modules/ + XModule naming, builder-layer names, builders + module POJOs orientation
- touches: `modules/PerformanceTuningModule.java`, `builders/env/modules/PerformanceTuningModuleBuilder.java` (`[ASSUMPTION]` dir per REN-02), `builders/ModuleBuilderController.java`, `main/ModuleManager.java`, `docs/2.0.0/arguments/perf-module/` env docs
- inputs: this section §3; research/configuration-system.md §1–2; research/performance-current.md §5; sections/02 §1–2 naming mapping
- outputs: `PerformanceTuningModule`, `PerformanceTuningModuleBuilder`, `getPerformanceTuningModule()/setPerformanceTuningModule()` accessors, `buildBasicModules` wiring, env docs per var
- acceptance:
  - `mvn -B -ntp -f core/pom.xml clean verify` green including new builder defaults/validation tests
  - every §3 env var parses via `Environment.parseX` and appears in docs
  - builder returns `ProcessingResult.error` on invalid threshold ordering (warning ≥ critical etc.)
  - no `Configurations`-terminology identifiers introduced (post-rename audit clean)
- size: one config class + one builder + wiring

### Step PERF-02 — perf-module contract interfaces and profile model
- id: PERF-02
- stage: implementation
- title: Lx*Int perf contracts + WorkloadPerformanceProfile
- goal: Role-based interfaces (§2) and the immutable per-workload profile value object with defaults; defines `LxPerformanceConstraintsInt` — the live perf-ceiling contract the EXE-05 resolver and EXE-07 worker pool consume (replaces the earlier `PerfCeilings`/`fetchCeilings()` sketch).
- depends_on: [FND-01, EXE-02]   // role-interface catalog conventions; hierarchical-config contract shapes the profile mirrors
- touches: `interfaces/` (new Lx*Int contracts), `modules/perf/` profile model (`[ASSUMPTION]` package — perf runtime modules dir per FND-09a mapping)
- inputs: this section §2, §4; research/configuration-system.md §7; sections/04 §4.4 (resolver/clamp rules the profile feeds); user requirement "Core owns orchestration, perf-module owns policies"
- outputs: contract interfaces (`LxPerfModuleInt`, `LxPerformanceConstraintsInt`, `LxMemoryManagementInt`, `LxGcMonitoringInt`, `LxAdaptivePolicyInt`, `LxPerfMetricsInt`, `LxWorkloadPerformanceProfileInt`, `LxAdaptiveDirectiveConsumerInt`), `WorkloadPerformanceProfile` (+ `defaults()`), unit tests for clamp/precedence using a fake `LxPerformanceConstraintsInt`
- acceptance:
  - contracts compile against `ProcessingResult`/`LogStatus` conventions; no perf logic leaks into `interfaces/`
  - `LxPerformanceConstraintsInt` exposes exactly the four ceiling getters (`getMaxWorkerThreads`, `getMaxRealCores`, `getReservedCores`, `getDefaultWorkerPriority`) — memory/GC policy values stay on their own contracts
  - clamp tests prove `min(execution, perf, request)` composition and app-level ceilings always win over profile hints
  - `LxPerfMetricsInt` facade signature is stable — LOG-06 (sections/11) consumes PERF-10 which wraps it
  - `mvn -B -ntp -f core/pom.xml clean verify` green
- size: one contract group

### Step PERF-03 — perf-module runtime assembly and registration
- id: PERF-03
- stage: implementation
- title: PerfCoordinatorModule umbrella + sub-module registration in ModuleManager
- goal: perf-module assembled as a real module: `PerfCoordinatorModule` (`LxPerfModuleInt`) owns the four engines' lifecycle order plus `PerformanceConstraintsModule` (`LxPerformanceConstraintsInt` — live ceilings for EXE-05/EXE-07), all registered in `TYPED_MODULES` via FND-03 registers, started/stopped with core lifecycle.
- depends_on: [PERF-01, PERF-02, FND-02b, FND-03]   // ModuleManagerModule registry core (post-split id) + builder/module factory registers
- touches: `modules/perf/PerfCoordinatorModule.java` `[ASSUMPTION]`, `main/ModuleManager.java`, `builders/ModuleBuilderController.java`, `lifecycle/` shutdown wiring
- inputs: this section §5; research/execution-lifecycle-current.md §4–5 (ShutdownController, lazy-init pattern)
- outputs: coordinator module, `PerformanceConstraintsModule` (delegates to `PerformanceTuningModule`, null-tolerant → unlimited defaults when config absent), ModuleManager registration, shutdown wiring, bootstrap progress step
- acceptance:
  - coordinator starts engines in dependency order (metrics → memory → gc → adaptive) and stops in reverse; disabled-config engines start no threads (verified by test)
  - `LxPerformanceConstraintsInt` resolvable via `ModuleManager.requireModule` after bootstrap; returns config values, unlimited (`0`) when `PerformanceTuningModule` absent
  - `ShutdownController.shutdown` stops perf umbrella before file-logging stop (ordering finalized with EXE-13)
  - `mvn -B -ntp -f core/pom.xml clean verify` green
- size: one module boundary
