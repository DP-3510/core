# Feature / component inventory (mat-02)

- Step: `mat-02` (maturity program P0 — "Build the feature inventory that anchors traceability")
- Date: 2026-12-16
- Tree: `dev` branch of `DP-3510/core`, post-fix-01..fix-13 + execution-management rename wave (REN-01..REN-08, FND-*, EXE-*, PERF-*, LOG-*, NET-*, NMT-* all IMPLEMENTED per `plan/execution-management/STATUS.md`)
- Purpose: durable inventory of every public contract and major module — the input for the mat-04 feature→test matrix and mat-12 guarantees registry. One line per item; stable IDs survive downstream renames.

## Counts (measured on this tree)

| Category | Count | Location |
| --- | --- | --- |
| Consumer-facing contract files | 78 (77 `Lx*Int` + `Processing.java`) | `core/src/main/java/io/github/dp3510/core/interfaces/` — 11 subpackages |
| Engine-internal SPI interfaces | 11 (+ `package-info.java`) | `core/src/main/java/io/github/dp3510/core/execution/spi/` |
| `*Module` implementation classes | 86 | throughout `io.github.dp3510.core.*` |
| Terminal command classes | 28 | `terminal/available_commands/{main,modules_secrets_management,status}/` |
| Env module builders | 9 (+ `ModuleBuilderControllerModule`, 3 HTTP-client builders) | `builders/env/modules/`, `builders/clients/` |
| Execution/perf model types | 44 (27 `execution/models` + 17 `modules/perf/models`, excl. `package-info.java`) | data carriers, listed grouped in §7 |

Note on step-spec drift: the step text cites "83 `interfaces/Lx*Int` files" and claim V cites 83 files in `interfaces/`; the current tree has 77 `Lx*Int` + `Processing.java` = 78 files after the interfaces-reorg subpackage split and execution-management FND refactor. Counts above are measured, not assumed.

## Rename cross-reference (execution-management)

The configs→modules rename (REN-01..REN-08) and module-orientation refactor (FND-*) have ALREADY LANDED on `dev`. "Status" below therefore reads `current (renamed from <old> — REN-0x)` where a rename applied, so downstream matrices keep both names. Old→new pairs recorded once here and referenced per row:

| Old name (pre-rename) | Current name | Step |
| --- | --- | --- |
| `configs/` package | `modules/` package | REN-01 |
| `MainConfigurations` / `DebuggingConfigurations` / `FileLoggingConfigurations` / `NetworkConfigurations` / `VaultConfigurations` / `ClientsConfigurations` / `PerformanceConfigurations` | `MainModule` / `DebuggingModule` / `FileLoggingModule` / `NetworkModule` / `VaultModule` / `ClientsModule` / `PerformanceModule` | REN-01 |
| `builders/env/configurations/` + `*ConfigurationsBuilder` | `builders/env/modules/` + `*ModuleBuilder` | REN-01/02 |
| `ModuleManager.getXConfigurations()/setXConfigurations()` | `getXModule()/setXModule()` | REN-02 |
| `LxModuleBuilderControllerInt.buildLxConfigurationModules()` | `buildLxModules()` | FND-09a |
| `ModuleBuilderController.buildBasicConfigModules()/buildAdditionalConfigModules()` | `buildBasicModules()/buildAdditionalModules()` | REN-02 |
| `configurations_secrets_managment/` package + `BuildConfigurationsModulesCommand` (`$ rb-config`) | `modules_secrets_management/` + `BuildModulesCommand` (`$ rb-modules`) | REN-04 |
| flat `interfaces/` + `interfaces/Processing.java` | `interfaces/` 11 subpackages + `interfaces/lifecycle/Processing.java` | interfaces-reorg / FND |
| engine SPIs without `Lx` prefix in `execution/spi/` | unchanged — deliberately non-`Lx` (internal contracts) | EXE series |

Env-var renames (REN-03) follow the same `*_CONFIGURATIONS_*`→`*_MODULE_*` mapping; per-variable pages live under `docs/2.0.0/arguments/`.

---

## 1. Consumer-facing contracts — `interfaces/` (78 files)

Role column: `contract` = consumer-implementable SPI-style role; `facade` = engine-provided handle; `lifecycle` = uniform lifecycle role. All interfaces are public API (japicmp/revapi scope per mat-10).

### 1.1 `interfaces/commands/` (4)

| ID | Public type | Package | Role | Responsibility |
| --- | --- | --- | --- | --- |
| IFC-CMD-01 | `LxCommandInt` | `io.github.dp3510.core.interfaces.commands` | contract | Terminal command unit: `processing()` entry, `execute()` default adapts to `LxExecutableInt`. |
| IFC-CMD-02 | `LxInterruptibleCommandInt` | same | contract | Command that supports mid-run `interrupt()`. |
| IFC-CMD-03 | `LxNonInteractiveCommandInt` | same | contract | Marker: command runs without interactive input. |
| IFC-CMD-04 | `LxCommandControllerInt` | same | facade | Command dispatch control: input stream, start/interrupt/write of the active command. |

### 1.2 `interfaces/configuration/` (10)

| ID | Public type | Package | Role | Responsibility |
| --- | --- | --- | --- | --- |
| IFC-CFG-01 | `LxConfigurableInt` | `io.github.dp3510.core.interfaces.configuration` | contract | Marker for immutable config POJOs (`XModule` classes). |
| IFC-CFG-02 | `LxExecutionConfigurationInt` | same | contract | Composite: exposes all configuration aspects at once; aspect getters may return null → fall-through. |
| IFC-CFG-03 | `LxBatchConfigurationInt` | same | contract | Batch generation/distribution aspect (batch size, per-cycle cap, distribution mode, rebalance). |
| IFC-CFG-04 | `LxCancellationConfigurationInt` | same | contract | Local cancellation policy aspect (checkpoint interval, drain timeout, enable flag). |
| IFC-CFG-05 | `LxConcurrencyConfigurationInt` | same | contract | Parallelism wishes aspect — requests clamped by composed ceiling; worker-count hint only. |
| IFC-CFG-06 | `LxCycleConfigurationInt` | same | contract | Cycle control aspect (max cycles/duration/interval, termination condition). |
| IFC-CFG-07 | `LxDataConfigurationInt` | same | contract | Dataset/strategy/reload aspect; identifies the `LxDataSourceInt`. |
| IFC-CFG-08 | `LxResourceConfigurationInt` | same | contract | Memory/CPU budget aspect — advisory to perf module; hard ceilings live in `ExecutionModule`. |
| IFC-CFG-09 | `LxTaskConfigurationInt` | same | contract | Task-level config — highest precedence in task>workload>defaults>constraints hierarchy. |
| IFC-CFG-10 | `LxWorkloadConfigurationInt` | same | contract | Workload-level config — defaults for all aspects. |

### 1.3 `interfaces/environment/` (4)

| ID | Public type | Package | Role | Responsibility |
| --- | --- | --- | --- | --- |
| IFC-ENV-01 | `LxEnvironmentInt` | `io.github.dp3510.core.interfaces.environment` | facade | Typed env-var access (`get`/`isSet`/`parseString`/`parseInt`/…). |
| IFC-ENV-02 | `LxDataLoadControllerInt` | same | contract | Triggers env/remote data + env/remote secrets loading. |
| IFC-ENV-03 | `LxSecretStoreInt` | same | contract | Secret store role: put/get/remove/clear/use over `char[]` secrets. |
| IFC-ENV-04 | `LxRemoteSecretsSourceInt` | same | contract | Remote secrets fetch role (HTTP client + store + path/token keys → `JsonNode`). |

### 1.4 `interfaces/execution/` (20)

| ID | Public type | Package | Role | Responsibility |
| --- | --- | --- | --- | --- |
| IFC-EXE-01 | `LxWorkloadInt` | `io.github.dp3510.core.interfaces.execution` | contract | Consumer-submitted top-level execution unit (definition, not a thread). |
| IFC-EXE-02 | `LxTaskInt` | same | contract | Schedulable unit inside a workload; carries optional task config + `validate()`. |
| IFC-EXE-03 | `LxTaskProcessorInt` | same | contract | Role composed by the task: `processTask` on the task-scoped context. |
| IFC-EXE-04 | `LxSubtaskInt` | same | contract | Optional finer-grained unit inside `processTask` (per-batch/per-item). |
| IFC-EXE-05 | `LxCycleProcessorInt` | same | contract | Consumer per-cycle processor invoked by the cycle controller. |
| IFC-EXE-06 | `LxCycleTerminationConditionInt` | same | contract | Consumer/global early-termination predicate evaluated per cycle. |
| IFC-EXE-07 | `LxDataSourceInt` | same | contract | Consumer dataset role: `load`/`copyData`/`reload` produce opaque data. |
| IFC-EXE-08 | `LxDataStrategyInt` | same | contract | Dataset-preparation strategy role; scope rule SHARED_* vs COPY/RELOAD_PER_TASK enforced. |
| IFC-EXE-09 | `LxDataHandleInt` | same | contract | Opaque data view produced by a strategy; consumers read via `fetchPartition`. |
| IFC-EXE-10 | `LxBatchGeneratorInt` | same | contract | Pulls next opaque batch out of a strategy-produced data handle. |
| IFC-EXE-11 | `LxExecutionManagerInt` | same | facade | Single consumer entry point: register/run workloads (async + sync), observe runs. |
| IFC-EXE-12 | `LxExecutionListenerInt` | same | contract | Run-listener role: exactly-once terminal callbacks outside engine locks. |
| IFC-EXE-13 | `LxExecutionMetricsInt` | same | facade | Consumer metrics handle injected via contexts; quiet-path counters/timers. |
| IFC-EXE-14 | `LxExecutionProfileInt` | same | facade | Read contract for the resolved per-task execution profile (post-clamp). |
| IFC-EXE-15 | `LxExecutionContextInt` | same | facade | Task-scoped context (extends workload context; task token + profile). |
| IFC-EXE-16 | `LxWorkloadContextInt` | same | facade | Workload-scoped context (workload id, parent token, progress). |
| IFC-EXE-17 | `LxExecutionCycleInt` | same | facade | Cycle-scoped object handed to `processCycle`. |
| IFC-EXE-18 | `LxExecutionCheckpointInt` | same | contract | Opaque in-run checkpoint payload (store/restore via contexts). |
| IFC-EXE-19 | `LxCancellationTokenInt` | same | facade | Cooperative cancellation token; parent/child cascade hierarchy. |
| IFC-EXE-20 | `LxCancellationCheckpointInt` | same | contract | Engine-internal checkpoint hook on a token; notification-only. |

### 1.5 `interfaces/lifecycle/` (8)

| ID | Public type | Package | Role | Responsibility |
| --- | --- | --- | --- | --- |
| IFC-LFC-01 | `LxInitializableInt` | `io.github.dp3510.core.interfaces.lifecycle` | lifecycle | `initialize()` role. |
| IFC-LFC-02 | `LxStartableInt` | same | lifecycle | `start()` role. |
| IFC-LFC-03 | `LxStoppableInt` | same | lifecycle | `stop()` role. |
| IFC-LFC-04 | `LxExecutableInt` | same | lifecycle | One-shot `execute()` work-unit role. |
| IFC-LFC-05 | `LxProcessingInt` | same | lifecycle | Legacy `processing()` void role. |
| IFC-LFC-06 | `Processing` | same | contract | Marker extending `LxProcessingInt` (kept for consumer compat). |
| IFC-LFC-07 | `LxAppStarterInt` | same | contract | Layered-app starter role (`L0/L1/L2AppStarter` implement it). |
| IFC-LFC-08 | `LxAppActivityInt` | same | facade | App-activity signal: `isAppActive` + listener subscription over the `IS_APP_ACTIVE` flag. |
| IFC-LFC-09 | `LxAppActivityListenerInt` | same | contract | Non-blocking app-activity change callback. |

(9 rows — `lifecycle/` holds 8 `Lx*Int` + `Processing.java`; see counts.)

### 1.6 `interfaces/logging/` (6)

| ID | Public type | Package | Role | Responsibility |
| --- | --- | --- | --- | --- |
| IFC-LOG-01 | `LxLoggerInt` | `io.github.dp3510.core.interfaces.logging` | facade | Top-level print contract used by `ProcessingResult`/modules. |
| IFC-LOG-02 | `LxLogSinkInt` | same | contract | Output sink role (`print` with optional `LogStatus`). |
| IFC-LOG-03 | `LxLogFileReaderInt` | same | contract | Reads a log file, drives a visitor; returns record count. |
| IFC-LOG-04 | `LxLogLineParserInt` | same | contract | Parses one log line into a `LogEntry`. |
| IFC-LOG-05 | `LxLogAuditVisitorInt` | same | contract | Per-entry audit callback (incl. `visitUnparsable` default). |
| IFC-LOG-06 | `LxLogAuditTargetResolverInt` | same | contract | Resolves which session dirs/files `$ log-audit` audits. |

### 1.7 `interfaces/modules/` (4)

| ID | Public type | Package | Role | Responsibility |
| --- | --- | --- | --- | --- |
| IFC-MOD-01 | `LxModuleRegistryInt` | `io.github.dp3510.core.interfaces.modules` | facade | Typed + keyed module registry (add/replace/remove/fetch). |
| IFC-MOD-02 | `LxModuleBuilderControllerInt` | same | facade | Builds config POJOs (`buildLxModules`/`buildLxTools`); renamed from `buildLxConfigurationModules` (FND-09a). |
| IFC-MOD-03 | `LxBuildableInt<T>` | same | contract | Generic `build()` factory role. |
| IFC-MOD-04 | `LxModuleFactoryInt<T>` | same | contract | Generic `create()` factory role. |

### 1.8 `interfaces/network/` (1)

| ID | Public type | Package | Role | Responsibility |
| --- | --- | --- | --- | --- |
| IFC-NET-01 | `LxNetworkClientInt` | `io.github.dp3510.core.interfaces.network` | facade | Universal egress contract: typed `trySend` with timeout + classified failures. |

### 1.9 `interfaces/performance/` (9)

| ID | Public type | Package | Role | Responsibility |
| --- | --- | --- | --- | --- |
| IFC-PRF-01 | `LxPerfModuleInt` | `io.github.dp3510.core.interfaces.performance` | facade | Perf-module umbrella: lifecycle + sub-component accessors (metrics/memory/gc/adaptive). |
| IFC-PRF-02 | `LxPerfMetricsInt` | same | facade | Headless perf-metrics contract: lifecycle events + consumer counters; high-frequency-safe. |
| IFC-PRF-03 | `LxMemoryManagementInt` | same | facade | Memory-domain contract: pressure state, samples, scope markers, cleanup requests. |
| IFC-PRF-04 | `LxGcMonitoringInt` | same | facade | GC-domain contract: stats snapshot + explicit-GC request policy. |
| IFC-PRF-05 | `LxAdaptivePolicyInt` | same | facade | Adaptive-policy contract: bounded adjustment directives per scope. |
| IFC-PRF-06 | `LxAdaptiveDirectiveConsumerInt` | same | contract | Push-side callback receiving directives (engine-side impl). |
| IFC-PRF-07 | `LxPerformanceConstraintsInt` | same | facade | Cross-module perf ceilings; `0` = unconstrained; tighten-only live re-read. |
| IFC-PRF-08 | `LxPerformanceMonitorInt` | same | facade | Live perf footer monitor: start/stop + metrics row provider. |
| IFC-PRF-09 | `LxWorkloadPerformanceProfileInt` | same | contract | Immutable per-workload perf intent value object (hint getters, 0 = unspecified). |

### 1.10 `interfaces/progress/` (4)

| ID | Public type | Package | Role | Responsibility |
| --- | --- | --- | --- | --- |
| IFC-PRG-01 | `LxProgressControllerInt` | `io.github.dp3510.core.interfaces.progress` | facade | Progress session factory: `startProgress`/`startStepProgress` (parent-aware overloads for nesting). |
| IFC-PRG-02 | `LxProgressSessionInt` | same | facade | One progress session: percent/steps/advance/complete updates. |
| IFC-PRG-03 | `LxProgressTaskInt` | same | contract | Work unit run under a progress session. |
| IFC-PRG-04 | `LxProgressContextualCompletionInt` | same | facade | Context-aware complete/completeInterrupted/completeFailed variants. |

### 1.11 `interfaces/terminal/` (7)

| ID | Public type | Package | Role | Responsibility |
| --- | --- | --- | --- | --- |
| IFC-TRM-01 | `LxTerminalInt` | `io.github.dp3510.core.interfaces.terminal` | facade | Terminal command registry facade: fetch/place/replace/remove commands. |
| IFC-TRM-02 | `LxTerminalProgressRendererInt` | same | contract | Single-line footer renderer contract. |
| IFC-TRM-03 | `LxTerminalProgressBlockRendererInt` | same | contract | Block-capable renderer for the composite nested-session footer. |
| IFC-TRM-04 | `LxTerminalProgressRendererResolverInt` | same | facade | Selects the active progress renderer (display-controller-aware overload). |
| IFC-TRM-05 | `LxMetricsRowProviderInt` | same | contract | Supplies one metrics footer row (perf monitor implements it). |
| IFC-TRM-06 | `LxMetricsLineBuilderInt` | same | contract | Builds a `TerminalFooterLine` from `PerformanceMetrics` + width. |
| IFC-TRM-07 | `LxTerminalLeaseOwnerInt` | same | contract | Liveness probe for terminal-output lease ownership. |

---

## 2. Engine-internal SPI — `execution/spi/` (11 interfaces)

All implemented only by built-in engine modules; NOT consumer contracts (deliberately no `Lx` prefix; may reference `execution/models` run types).

| ID | Public type | Package | Responsibility |
| --- | --- | --- | --- |
| SPI-01 | `WorkerPoolInt` | `io.github.dp3510.core.execution.spi` | Bounded worker pool: permit-gated submit, daemon threads, drain shutdown. Impl: `ExecutionWorkerPoolModule`. |
| SPI-02 | `ExecutionPermitInt` | same | Opaque concurrency-permit handle (id, owner, granted concurrency). |
| SPI-03 | `ExecutionSchedulerInt` | same | Workload-run dispatcher + task-run state bookkeeping. Impl: `ExecutionSchedulerModule`. |
| SPI-04 | `ExecutionStrategyInt` | same | Spreads a workload run over workers (batch distribution vs partitioning). Impls: `BatchDistributionStrategyModule`, `PartitioningStrategyModule`. |
| SPI-05 | `TaskSchedulerInt` | same | Task-level scheduling inside a run (sequential/parallel). Impls: `SequentialTaskSchedulerModule`, `ParallelTaskSchedulerModule`. |
| SPI-06 | `BatchDistributorInt` | same | Work-conserving batch hand-off producer/consumer contract. Impl inside `BatchDistributionStrategyModule`. |
| SPI-07 | `DatasetPartitionerInt` | same | Deterministic dataset slicing (partition count + slices). Impl inside `PartitioningStrategyModule`. |
| SPI-08 | `ConfigurationResolverInt` | same | Pure hierarchical config resolution → `LxExecutionProfileInt`. Impl: `ExecutionProfileResolverModule`. |
| SPI-09 | `CycleControllerInt` | same | Per-task-run cycle loop owner (prepare/release, limits, termination). Impl: `CycleControllerModule`. |
| SPI-10 | `LifecycleControllerInt` | same | Per-run lifecycle state machine. Impl: `LifecycleControllerModule` (per-run instance, not a ModuleManager module). |
| SPI-11 | `LifecycleListenerInt` | same | Non-blocking post-transition lifecycle callback. |
| — | `package-info.java` | same | Documents the no-`Lx`-prefix internal-contract rule. |

---

## 3. Core facade, bootstrap & registry (key public classes)

| ID | Public type | Package | Responsibility |
| --- | --- | --- | --- |
| KEY-01 | `ModuleManager` | `io.github.dp3510.core.core` | Static facade: lazy typed/keyed module accessors, fixed-root store guards (D7), `IS_APP_ACTIVE`/env access for the whole process. |
| KEY-02 | `ModuleManagerModule` | same | `LxModuleRegistryInt` implementation backing the registry slots; fixed-root type/key validation. |
| KEY-03 | `BuilderRegistry` | same | Registry of env/module builders used by `ModuleBuilderControllerModule`. |
| KEY-04 | `ModuleFactoryRegistry` | same | Registry of module factories (`LxModuleFactoryInt`). |
| KEY-05 | `CoreBootstrapModule` | same | Bootstrap builder: appVersion/environment/property/startTerminal → `build()`. |
| KEY-06 | `CoreBootstrapProgressModule` | same | Bootstrap progress-session wrapper (start/advance/skip/complete variants). |
| KEY-07 | `CoreStarterModule` | same | Layered starter `processing()`: starts lower layers then adds own modules; logs `=== Lx NAME STARTED ===`. |
| KEY-08 | `CoreRuntimeStatus` | same | Runtime status snapshot type. |
| KEY-09 | `CoreVersion` | same | Version constants (`core.version` from filtered properties). |
| KEY-10 | `ProcessingResult<T>` | `io.github.dp3510.core.tools.debugging` | Ubiquitous result/log carrier; construction prints to configured sinks unless suppressed. |
| KEY-11 | `LogOutputModule` | same | Central `ProcessingResult`→sink dispatcher (`LxLoggerInt`+`LxLogSinkInt`). |

---

## 4. Module implementations — `*Module` classes (86)

Status `current` everywhere; renamed rows note the old name. Grouped by owning package.

### 4.1 `core/` (5)

| ID | Class | Responsibility |
| --- | --- | --- |
| MOD-CORE-01 | `CoreBootstrapModule` | Bootstrap configuration builder (§3 KEY-05). |
| MOD-CORE-02 | `CoreBootstrapProgressModule` | Bootstrap progress wrapper (§3 KEY-06). |
| MOD-CORE-03 | `CoreStarterModule` | L0 starter orchestration (§3 KEY-07). |
| MOD-CORE-04 | `ModuleManagerModule` | Registry implementation + fixed-root guards (§3 KEY-02). |

### 4.2 `builders/` (1)

| ID | Class | Responsibility |
| --- | --- | --- |
| MOD-BLD-01 | `ModuleBuilderControllerModule` | `LxModuleBuilderControllerInt`: builds all env config POJOs + tools; perf-module assembly. |

### 4.3 `execution/` engine (19)

| ID | Class | Responsibility |
| --- | --- | --- |
| MOD-EXE-01 | `ExecutionManagerModule` | Workload-run orchestrator; only `LxExecutionManagerInt` impl; composition root of the engine. |
| MOD-EXE-02 | `ExecutionSchedulerModule` | Only `ExecutionSchedulerInt` impl: strategy selection + task-run state map. |
| MOD-EXE-03 | `ExecutionWorkerPoolModule` | Only `WorkerPoolInt` impl: bounded daemon pool + permit gate + drain shutdown. |
| MOD-EXE-04 | `ExecutionCancellationTokenModule` | Root cancellation token + per-scope token factory. |
| MOD-EXE-05 | `ExecutionMetricsRegistryModule` | `LxExecutionMetricsInt` impl + engine-side completion recording + metrics-file flush. |
| MOD-EXE-06 | `ExecutionProfileResolverModule` | Only `ConfigurationResolverInt` impl: deterministic task>workload>defaults>constraints resolution. |
| MOD-EXE-07 | `LifecycleControllerModule` | Per-run state machine (`LifecycleControllerInt`); per-run instances, not a registry module. |
| MOD-EXE-08 | `CycleControllerModule` | Only `CycleControllerInt` impl: per-task-run cycle loop. |
| MOD-EXE-09 | `AppActivityControllerModule` | `LxAppActivityInt` impl: subscriber registry + watchdog propagation of `IS_APP_ACTIVE`. |
| MOD-EXE-10 | `BatchDistributionStrategyModule` | `BATCH_DISTRIBUTION` strategy + built-in `BatchDistributorInt`. |
| MOD-EXE-11 | `PartitioningStrategyModule` | `PARTITIONING` strategy + built-in `DatasetPartitionerInt`. |
| MOD-EXE-12 | `SequentialTaskSchedulerModule` | `SEQUENTIAL` task scheduler (declared-order single dispatch). |
| MOD-EXE-13 | `ParallelTaskSchedulerModule` | `PARALLEL` task scheduler (one `ExecutionTask` per task run). |
| MOD-EXE-14 | `AbstractDataStrategyModule` | Base for data strategies: enforces single-scope prepare contract. |
| MOD-EXE-15 | `SharedReadOnlyDataStrategyModule` | `SHARED_READ_ONLY` strategy: one immutable dataset per workload run. |
| MOD-EXE-16 | `SharedMutableDataStrategyModule` | `SHARED_MUTABLE` strategy: shared dataset behind single-writer gate. |
| MOD-EXE-17 | `CopyPerTaskDataStrategyModule` | `COPY_PER_TASK` strategy: per-task `copyData` with per-workload base cache. |
| MOD-EXE-18 | `ReloadPerTaskDataStrategyModule` | `RELOAD_PER_TASK` strategy: `reload()` before each task/cycle. |

### 4.4 `lifecycle/` (1)

| ID | Class | Responsibility |
| --- | --- | --- |
| MOD-LFC-01 | `ShutdownControllerModule` | Ordered shutdown steps (monitor/perf/file-logging/handler), per-step failure isolation (fix-10), aggregate result. |

### 4.5 `loaders/` (4)

| ID | Class | Responsibility |
| --- | --- | --- |
| MOD-LDR-01 | `DataLoadControllerModule` | Only `LxDataLoadControllerInt` impl: orchestrates env/remote data + secrets loads. |
| MOD-LDR-02 | `NetworkSecretsEnvLoaderModule` | Env-driven remote-secrets fetch (`LxExecutableInt`). |
| MOD-LDR-03 | `VaultSecretsEnvLoaderModule` | Env-driven Vault secrets fetch (`LxExecutableInt`). |
| MOD-LDR-04 | `NetworkSecretsLoaderModule` | Remote (HTTP) secrets loader (`LxExecutableInt`). |

### 4.6 `modules/` config POJOs (9 — all `LxConfigurableInt`, immutable)

| ID | Class | Old name (REN-01) | Responsibility |
| --- | --- | --- | --- |
| MOD-CFG-01 | `MainModule` | `MainConfigurations` | App-level flags/constants: `IS_APP_ACTIVE`, `CORE_AUTO_START`, `CORE_VERSION`. |
| MOD-CFG-02 | `DebuggingModule` | `DebuggingConfigurations` | Debug/logging-level toggles. |
| MOD-CFG-03 | `FileLoggingModule` | `FileLoggingConfigurations` | File-logging settings; `hasSameSettings`/`hasSameLifecycleSettings` for rebuild diffing. |
| MOD-CFG-04 | `NetworkModule` | `NetworkConfigurations` | Network/HTTP client settings. |
| MOD-CFG-05 | `VaultModule` | `VaultConfigurations` | Vault connection settings. |
| MOD-CFG-06 | `ClientsModule` | `ClientsConfigurations` | HTTP client pool settings incl. `HTTP_RESPONSE_MAX_BODY_BYTES` cap (D10). |
| MOD-CFG-07 | `PerformanceModule` | `PerformanceConfigurations` | Stats-log/perf display config (bare `PerformanceModule` name owned here per OQ-R2). |
| MOD-CFG-08 | `ExecutionModule` | — (new, EXE-15) | Global execution constraints: `EXECUTION_MODULE_*` hard ceilings + behavior toggles. |
| MOD-CFG-09 | `PerformanceTuningModule` | — (new, PERF-01) | Perf-plane ceiling/policy values backing `PerformanceConstraintsModule`. |

### 4.7 `modules/perf/` perf engines (11)

| ID | Class | Responsibility |
| --- | --- | --- |
| MOD-PRF-01 | `PerfCoordinatorModule` | Only `LxPerfModuleInt` impl: lifecycle owner for metrics→memory→gc→adaptive engines. |
| MOD-PRF-02 | `PerfMetricsRegistryModule` | Only `LxPerfMetricsInt` impl: headless metrics collector + series registry (evict-on-close, D18). |
| MOD-PRF-03 | `PerfMetricsPersistenceModule` | Throttled metrics persistence channels owned by the registry. |
| MOD-PRF-04 | `MemoryManagerModule` | Only `LxMemoryManagementInt` impl: sampler daemon + pressure state machine + cleanup points. |
| MOD-PRF-05 | `MemoryCaptureModule` | MXBean capture layer: heap/non-heap/direct/pool samples + allocation rate. |
| MOD-PRF-06 | `ThreadAllocationProbeModule` | `ThreadMXBean` allocation-counter probe (degrades to unsupported). |
| MOD-PRF-07 | `GcControllerModule` | Only `LxGcMonitoringInt` impl: GC stats + explicit-GC request policy gates. |
| MOD-PRF-08 | `GcMonitorModule` | GC capture layer: MXBean counters + bounded event ring. |
| MOD-PRF-09 | `AdaptivePolicyEngineModule` | Only `LxAdaptivePolicyInt` impl: bounded directive engine (default OFF). |
| MOD-PRF-10 | `PerformanceConstraintsModule` | Only `LxPerformanceConstraintsInt` impl: live perf ceilings delegating to `PerformanceTuningModule`. |

### 4.8 `processing/` (1)

| ID | Class | Responsibility |
| --- | --- | --- |
| MOD-PRC-01 | `ProcessingControllerModule` | Holds the app's `LxProcessingInt`; `execute()` runs it; activation wait. |

### 4.9 `secrets/` (1)

| ID | Class | Responsibility |
| --- | --- | --- |
| MOD-SEC-01 | `SecretManagerModule` | Only `LxSecretStoreInt` impl: `char[]` secret store, serialized map-monitor access, zero-on-remove (fix-04). |

### 4.10 `setters/` (2)

| ID | Class | Responsibility |
| --- | --- | --- |
| MOD-SET-01 | `CommandSetterModule` | `LxExecutableInt`: registers all terminal commands (`placeCommand` sites) + help. |
| MOD-SET-02 | `SslSetterModule` | Tomcat SSL `WebServerFactoryCustomizer` (infra-plane integration seam). |

### 4.11 `terminal/` core (2)

| ID | Class | Responsibility |
| --- | --- | --- |
| MOD-TRM-01 | `TerminalModule` | Only `LxTerminalInt` impl + lifecycle: command registry, console ownership, session start/stop. |
| MOD-TRM-02 | `TerminalCommandControllerModule` | Only `LxCommandControllerInt` impl: command thread, `COMMAND_LOCK` discipline, active-command tracking. |

### 4.12 `terminal/tools/` (6)

| ID | Class | Responsibility |
| --- | --- | --- |
| MOD-TTL-01 | `ConsoleControllerModule` | Console stream/ANSI/width/prompt owner; installs `ConsoleOutputStream` wrappers. |
| MOD-TTL-02 | `TerminalInputStreamModule` | Main terminal stdin `InputStream` (cursor/prompt/footer state). |
| MOD-TTL-03 | `CommandInputStreamModule` | Blocking-safe command stdin via reader thread + bounded buffer. |
| MOD-TTL-04 | `InterruptibleInputStreamModule` | `available()`-safe interruptible input wrapper (dedicated reader thread). |
| MOD-TTL-05 | `SttyCommandExecutorModule` | `stty` shell-out for terminal size/echo control. |
| MOD-TTL-06 | `TerminalWidthProbeModule` | Terminal width detection. |

### 4.13 `tools/` misc (2)

| ID | Class | Responsibility |
| --- | --- | --- |
| MOD-TOOL-01 | `EnvironmentModule` | Only `LxEnvironmentInt` impl: immutable env map + typed `Parse.toX` accessors. |
| MOD-TOOL-02 | `VaultServerAdapterModule` (`tools/adapters/`) | Only `LxRemoteSecretsSourceInt` impl: Vault HTTP API secrets fetch. |

### 4.14 `tools/debugging/` core (6)

| ID | Class | Responsibility |
| --- | --- | --- |
| MOD-DBG-01 | `LogOutputModule` | Central log dispatcher (§3 KEY-11). |
| MOD-DBG-02 | `ConsoleLogSinkModule` | `LxLogSinkInt` console sink. |
| MOD-DBG-03 | `FileLogSinkModule` | `LxLogSinkInt` file sink: ANSI strip, flush cadence, `AutoCloseable`. |
| MOD-DBG-04 | `FileLoggingControllerModule` | Run-directory lifecycle, session capture wiring, task-log registry access; `LxStartableInt`/`LxStoppableInt`. |
| MOD-DBG-05 | `TaskLogSessionControllerModule` | Per-task `.log`/`.perf.log` writers under `tasks/` (LOG-04). |
| MOD-DBG-06 | `TerminalSessionCaptureControllerModule` | Whole-session mirror file (out/err + user input lines). |

### 4.15 `tools/debugging/audit/` (4)

| ID | Class | Responsibility |
| --- | --- | --- |
| MOD-AUD-01 | `LogAuditTargetResolverModule` | Only `LxLogAuditTargetResolverInt` impl: resolves audit dirs/files via `LogSessionDirectoryNaming`. |
| MOD-AUD-02 | `LogFileReaderModule` | Only `LxLogFileReaderInt` impl. |
| MOD-AUD-03 | `LogLineParserModule` | Only `LxLogLineParserInt` impl → `LogEntry`. |
| MOD-AUD-04 | `LogAuditStatisticsModule` | `LxLogAuditVisitorInt` impl: aggregate audit stats (counts, gaps, errors). |

### 4.16 `tools/network/` (2)

| ID | Class | Responsibility |
| --- | --- | --- |
| MOD-NET-01 | `NetworkRequestSenderModule` | Only `LxNetworkClientInt` impl: fixed-root universal egress, retry, `NetworkRequestStage` failure taxonomy, body-size cap. |
| MOD-NET-02 | `HttpResponseBodyReaderModule` | Bounded async response-body reader enforcing `HTTP_RESPONSE_MAX_BODY_BYTES` (fix-05). |

### 4.17 `tools/performance/` (2)

| ID | Class | Responsibility |
| --- | --- | --- |
| MOD-PERF-01 | `PerformanceMonitorModule` | `LxPerformanceMonitorInt` + `LxTerminalLeaseOwnerInt`: live perf footer monitor thread. |
| MOD-PERF-02 | `PerformanceLineBuilderModule` | Only `LxMetricsLineBuilderInt` impl: metrics+width → `TerminalFooterLine`. |

### 4.18 `tools/progress/` (11)

| ID | Class | Responsibility |
| --- | --- | --- |
| MOD-PRG-01 | `TerminalProgressControllerModule` | Only `LxProgressControllerInt` impl: `startProgress`/`startStepProgress` session factory. |
| MOD-PRG-02 | `TerminalProgressModule` | `LxProgressSessionInt` + `LxProgressContextualCompletionInt`: one live progress session. |
| MOD-PRG-03 | `TerminalProgressRunnerModule` | Runs an `LxProgressTaskInt` under a session. |
| MOD-PRG-04 | `TerminalProgressDisplayControllerModule` | Composite footer-block owner for nested sessions (ordered sessionId→line map). |
| MOD-PRG-05 | `NestedTerminalProgressSessionRendererModule` | Per-session renderer facade onto the composite display. |
| MOD-PRG-06 | `InteractiveTerminalProgressRendererModule` | Interactive block renderer + lease owner. |
| MOD-PRG-07 | `PreTerminalProgressRendererModule` | Pre-terminal buffered block renderer. |
| MOD-PRG-08 | `SimpleTerminalProgressRendererModule` | Plain block renderer fallback. |
| MOD-PRG-09 | `TerminalProgressRendererResolverModule` | Only `LxTerminalProgressRendererResolverInt` impl: renderer selection. |
| MOD-PRG-10 | `TerminalProgressLineBuilderModule` | Progress frame → `TerminalFooterLine` builder. |
| MOD-PRG-11 | `TransientProgressFooterControllerModule` | Footer erase/redraw `OutputStream` wrappers. |

---

## 5. Env builders (12)

| ID | Class | Package | Responsibility |
| --- | --- | --- | --- |
| BLD-01 | `ModuleBuilderControllerModule` | `builders` | §4.2 — orchestrates all env builders. |
| BLD-02..10 | `MainModuleBuilder`, `DebuggingModuleBuilder`, `FileLoggingModuleBuilder`, `NetworkModuleBuilder`, `VaultModuleBuilder`, `ClientsModuleBuilder`, `PerformanceModuleBuilder`, `PerformanceTuningModuleBuilder`, `ExecutionModuleBuilder` | `builders/env/modules` | Per-POJO env parsing (`Parse.toX` + `getSuccess()` checks → `ProcessingResult<XModule>`); renamed from `builders/env/configurations/*ConfigurationsBuilder` (REN-01/02). |
| BLD-11..13 | `DefaultHttpClientBuilder`, `CustomHttpClientBuilder`, `TrustEveryOneHttpClientBuilder` | `builders/clients` | `java.net.http` client construction variants. |

## 6. Terminal commands (28)

All implement `LxCommandInt` (or sub-interfaces); registered by `CommandSetterModule`. Grouped by package; renamed: `BuildModulesCommand` was `BuildConfigurationsModulesCommand` (`$ rb-config`→`$ rb-modules`, REN-04).

| Group | Classes |
| --- | --- |
| `main/` (7) | `StartCommand` ($ start — app activation), `StopCommand` ($ stop), `TerminateCommand` ($ terminate), `InterruptCommand` ($ interrupt), `ClearCommand` ($ clear), `HelpCommand` ($ help), `GcCommand` ($ gc — unconditional explicit GC) |
| `modules_secrets_management/` (7) | `BuildModulesCommand` ($ rb-modules), `EditEnvironmentVariableCommand`, `EnvListCommand`, `EnvVarInspectCommand`, `LoadNetworkSecretsCommand`, `RebuildToolsCommand`, `RemoveSecretsCommand` |
| `status/` (14) | `AllStatusCommand`, `MainStatusCommand`, `RuntimeStatusCommand`, `AllSecretsStatusCommand`, `ClientsStatusCommand`, `DebuggingStatusCommand`, `NetworkStatusCommand`, `VaultStatusCommand`, `ExecutionStatusCommand`, `ExecutionStatsCommand`, `PerfStatsCommand`, `LogsAuditCommand`, `LogSessionsCommand`, `AdditionalModulesStatsCommand` |

## 7. Model / data-carrier types (44, grouped)

Not contracts — listed for completeness so feature→test matrices can reference payload types. Full enumeration (excl. `package-info.java`):

- `execution/models/` (27): `ActiveWorkloadRun`, `BatchDistributionMode`, `CycleRunOutcome`, `DataHandle`, `DataStrategyType`, `ExecutionCheckpoint`, `ExecutionCycle`, `ExecutionDefaults`, `ExecutionFailurePolicy`, `ExecutionLifecycleState`, `ExecutionMetricSeries`, `ExecutionMetricsSnapshot`, `ExecutionProfile`, `ExecutionStrategyType`, `ExecutionTask`, `ExecutionTimerSnapshot`, `ExecutionTimerStats`, `RegisteredWorkload`, `TaskRun`, `TaskRunOutcome`, `TaskRunResult`, `TaskRunState`, `TaskSchedulingMode`, `WorkloadOutcome`, `WorkloadRun`, `WorkloadRunResult`, `WorkloadStateSnapshot`.
- `modules/perf/models/` (17): `AdaptiveDirective`, `AdaptiveDirectiveTarget`, `AdaptiveEvaluationResult`, `BufferPoolSample`, `CleanupPoint`, `GcEventSummary`, `GcPauseKind`, `GcRequestContext`, `GcRequestDecision`, `GcStatsSnapshot`, `MemoryPoolSample`, `MemoryPressureState`, `MemorySample`, `MetricTimerSnapshot`, `PerfSample`, `WorkloadMetricSnapshot`, `WorkloadPerformanceProfile`.

---

## Traceability notes for mat-04

- Contract→implementation map is derivable from §1/§2 "Impl:" annotations and §4 module headers; every `Lx*Int` has exactly one built-in impl except consumer-implementable roles (`LxCommandInt`, `LxDataSourceInt`, `LxTaskProcessorInt`, `LxCycleProcessorInt`, `LxCycleTerminationConditionInt`, `LxExecutionListenerInt`, `LxWorkloadInt`, `LxTaskInt`, `LxSubtaskInt`, `LxDataStrategyInt`-custom, `LxSecretStoreInt`-custom, `LxRemoteSecretsSourceInt`-custom, `LxProgressTaskInt`, renderer/visitor roles) which have built-in defaults but are consumer-substitutable.
- Fixed-root modules (cannot be removed/replaced — D7/FND): `TerminalModule`, `TerminalProgressControllerModule`, `ModuleManagerModule`(registry), `NetworkRequestSenderModule`, `FileLoggingControllerModule`, `SecretManagerModule` — verify exact set against `ModuleManager.isFixedRootType/isFixedRootKey` when building the matrix.
- Items whose names changed under execution-management are marked; no item is listed twice under old+new names — old names appear only in the rename cross-reference table and per-row notes.
