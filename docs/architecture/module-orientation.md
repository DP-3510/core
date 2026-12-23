# Module orientation — role-interface catalog

Core 2.0.0 converts every class in `io.github.dp3510.core` into a module behind a
role-based interface. Interfaces are **role contracts, not API mirrors**: a class
composes the roles it needs, and concrete implementations are interchangeable
modules wired in by configuration or composition.

This is the current-line page, copied from the frozen
[module-orientation.md](module-orientation.md)
snapshot per [MIGRATION_MAP.md](../MIGRATION_MAP.md). Module dependency graphs
("which module uses which") are maintained separately as verified Mermaid
diagrams — see [core/module-registry.md](../core/module-registry.md) and
[core/universal-registry.md](../core/universal-registry.md).

All consumer-facing role interfaces live under `io.github.dp3510.core.interfaces`
in role subpackages (`commands`, `configuration`, `environment`, `execution`,
`lifecycle`, `logging`, `modules`, `network`, `performance`, `progress`,
`registry`, `terminal`) and use the `Lx...Int` suffix convention. Engine-internal orchestration contracts live
in `io.github.dp3510.core.execution.spi` as `...Int` **without** the `Lx` prefix
(their signatures reference internal run models and they are never implemented by
consumers). Concrete service implementations use the `Module` suffix and stay in
the same package as the class they replace.

## Role catalog

### Lifecycle & composition

| Interface | Role | Typical implementors |
|---|---|---|
| `LxExecutableInt` | `ProcessingResult<Boolean> execute()` — one-shot work unit | loaders, audit visitors, command adapters |
| `LxProcessingInt` / `Processing` | `void processing()` — legacy entry shape | reserved contract — currently **no implementor** (see audit exceptions) |
| `LxInitializableInt` | `ProcessingResult<Boolean> initialize()` | modules needing explicit init |
| `LxStartableInt` | `ProcessingResult<Boolean> start()` | `FileLoggingControllerModule`, `TerminalModule`, `PerformanceMonitorModule` |
| `LxStoppableInt` | `ProcessingResult<Boolean> stop()` | `FileLoggingControllerModule`, `PerformanceMonitorModule`, `TerminalModule`, `ShutdownControllerModule` |
| `LxAppStarterInt` | reserved starter contract (`void processing()`); currently has **no implementor** — `CoreStarterModule`/`CoreBootstrapModule` are composition-root classes, see audit exceptions | — |
| `LxModuleRegistryInt` | typed+keyed module registry role | `ModuleManagerModule` |
| `LxModuleBuilderControllerInt` | module/tool builder orchestration role (`buildLxModules`, `buildLxTools`, perf assembly) | `ModuleBuilderControllerModule` |
| `LxModuleFactoryInt` | factory producing a module instance | builder-registered factories |
| `LxBuildableInt<T>` | `ProcessingResult<T> build()` — generic builder contract | all `XModuleBuilder`s, HTTP client builders |
| `LxConfigurableInt` | marker role for module-owned configuration access | config POJOs (`XModule` classes under `modules/`) |
| `LxAppActivityInt` / `LxAppActivityListenerInt` | app-activity flag + lifecycle listener seam | `AppActivityControllerModule`, `ExecutionManagerModule` |
| `LxExecutionListenerInt` | run/task lifecycle notification role | engine run-aggregation listeners, consumer listeners |

### Terminal, commands & progress

| Interface | Role | Typical implementors |
|---|---|---|
| `LxCommandInt` | terminal command contract (`processing(TerminalCommandInvocation) → ProcessingResult<Boolean>`); interactive eligibility via `fetchInteractiveInput()`, cooperative interruption via `interrupt()` | all `*Command` classes |
| `LxCommandControllerInt` | command dispatch/input role | `TerminalCommandControllerModule` |
| `LxTerminalInt` | terminal command-registry and lifecycle role | `TerminalModule` |
| `LxTerminalLeaseOwnerInt` | terminal ownership/lease role | terminal tools |
| `LxProgressSessionInt` / `LxProgressTaskInt` / `LxProgressContextualCompletionInt` | progress-bar session/task/completion roles | `TerminalProgressModule` and renderers |
| `LxProgressControllerInt` | progress session factory/registry role | `TerminalProgressControllerModule` |
| `LxTerminalProgressRendererInt`, `LxTerminalProgressBlockRendererInt`, `LxTerminalProgressRendererResolverInt` | footer/progress rendering roles | `*TerminalProgress*RendererModule`s |

### Logging & audit

| Interface | Role | Typical implementors |
|---|---|---|
| `LxLoggerInt` | logging facade/output role | `LogOutputModule` |
| `LxLogSinkInt` | logging sink role (console/file) | `ConsoleLogSinkModule`, `FileLogSinkModule` |
| `LxLogFileReaderInt` / `LxLogLineParserInt` | log file reading/parsing roles | `LogFileReaderModule`, `LogLineParserModule` |
| `LxLogAuditVisitorInt` / `LxLogAuditTargetResolverInt` | audit traversal/target resolution roles | `LogAuditStatisticsModule`, `LogAuditTargetResolverModule` |

### Network, secrets & environment

| Interface | Role | Typical implementors |
|---|---|---|
| `LxNetworkClientInt` | universal request-sender role | `NetworkRequestSenderModule` (fixed root `network-request-sender`) |
| `LxSecretStoreInt` | secret storage role | `SecretManagerModule` |
| `LxRemoteSecretsSourceInt` | remote (Vault) secrets source role (legacy `JsonNode` contract — external callers only) | `VaultServerAdapterModule` |
| `LxRemoteSecretsEntriesInt` | String-minimizing remote secrets contract — `byte[]` body, `char[]` entries (secret-zero s1) | `VaultServerAdapterModule` |
| `LxDataLoadControllerInt` | secrets/data loading orchestration role | `DataLoadControllerModule` |
| `LxEnvironmentInt` | env overlay/parsing role | `EnvironmentModule` |

### Universal registry (ur wave)

| Interface | Role | Typical implementors |
|---|---|---|
| `LxRegistryInt` | single keyed/typed store contract (lock states, mutation batches) | `RegistryModule` |
| `LxRegistryManagerInt` | registry-of-registries manager contract | `RegistryManagerModule` |
| `LxRegistryEntryInt` | stored-entry view contract | `RegistryEntryModule` |

State vocabularies `RegistryLockState`, `RegistryEntryState`, and
`RegistryBootstrapPhase` are enums in the same `interfaces/registry` package;
operation events (`RegistryOperationEvent`) feed the log pipeline via
`LogOutputModule`. See [core/universal-registry.md](../core/universal-registry.md).

### Performance & adaptive

| Interface | Role | Typical implementors |
|---|---|---|
| `LxPerformanceMonitorInt` | performance monitor role (start/stop + metrics) | `PerformanceMonitorModule` |
| `LxMetricsRowProviderInt` / `LxMetricsLineBuilderInt` | live metrics footer row / snapshot→line builder | `PerformanceMonitorModule`, `PerformanceLineBuilderModule` |
| `LxPerfModuleInt` / `LxPerfMetricsInt` | perf-module facade / headless metrics registry | `PerfCoordinatorModule`, `PerfMetricsRegistryModule`, `NullPerfMetrics` |
| `LxMemoryManagementInt` / `LxGcMonitoringInt` / `LxAdaptivePolicyInt` / `LxAdaptiveDirectiveConsumerInt` / `LxAdaptiveRuntimeStateInt` | memory, GC, adaptive-policy roles | `MemoryManagerModule`, `GcControllerModule`, `AdaptivePolicyEngineModule`; directive consumer + applied-state reader = `AdaptiveDirectiveApplierModule` (execution plane, sole consumer) |

`AdaptiveDirectiveApplierModule` (`core/execution/`) is the single bridge
between the planes: the sole `LxAdaptiveDirectiveConsumerInt` (validates,
clamps, stores per-target applied state — `O(5)` slots) and the only writer
behind the read-only `LxAdaptiveRuntimeStateInt` contract every effect path
consumes (worker-pool ceiling/priority/delay, memory-threshold consult). It
is the **first perf→execution contract read**: `MemoryManagerModule`
(perf plane) consults `LxAdaptiveRuntimeStateInt` inside `sampleTick` — a
registered-contract seam through `ModuleManager`, not an internal
dependency on the execution plane (the contract lives in
`interfaces/execution`, the implementation in `execution/`). See
[core/performance/adaptive-policy.md](../core/performance/adaptive-policy.md).

### Execution engine (consumer-facing, `interfaces/` role subpackages)

| Interface | Role | Typical implementors |
|---|---|---|
| `LxWorkloadInt` / `LxTaskInt` / `LxSubtaskInt` | consumer-submitted execution units | consumer implementations |
| `LxTaskProcessorInt` / `LxCycleProcessorInt` | processor roles composed by tasks/cycles | consumer implementations, `ExecutionTaskProcessorAdapter` |
| `LxWorkloadContextInt` / `LxExecutionContextInt` | workload-scope / task-scope contexts | `ExecutionWorkloadContext`, `ExecutionTaskContext` |
| `LxExecutionCycleInt` / `LxExecutionCheckpointInt` / `LxCancellationTokenInt` / `LxCancellationCheckpointInt` | cycle, checkpoint, cancellation roles | `ExecutionCycle`, `ExecutionCheckpoint`, `ExecutionCancellationToken(Module)` |
| `LxDataHandleInt` / `LxDataStrategyInt` | data-handle and data-strategy roles | `DataHandle`, `AbstractDataStrategyModule` + 4 strategies |
| `LxBatchGeneratorInt` / `LxDataSourceInt` | consumer data-source/batch contracts | consumer implementations |
| `LxExecutionManagerInt` | engine façade: registration, run orchestration, cancellation, snapshots | `ExecutionManagerModule` |
| `LxExecutionMetricsInt` | execution metrics recording/query role | `ExecutionMetricsRegistryModule` |
| `LxExecutionProfileInt` / `LxWorkloadPerformanceProfileInt` | resolved profile contracts | `ExecutionProfile`, `WorkloadPerformanceProfile` |
| `LxPerformanceConstraintsInt` | cross-plane performance ceiling contract | perf constraints module |
| `Lx*ConfigurationInt` family (8 + composite) | per-plane config contracts (`LxWorkloadConfigurationInt`, `LxTaskConfigurationInt`, `LxCycleConfigurationInt`, `LxDataConfigurationInt`, `LxConcurrencyConfigurationInt`, `LxCancellationConfigurationInt`, `LxResourceConfigurationInt`, `LxExecutionConfigurationInt`, `LxBatchConfigurationInt`) | consumer config objects; resolved by `ConfigurationResolverInt` |

### Execution engine SPI (`execution/spi/`, no `Lx` prefix)

`ExecutionStrategyInt`, `TaskSchedulerInt`, `WorkerPoolInt`, `ExecutionPermitInt`,
`ExecutionSchedulerInt`, `DatasetPartitionerInt`, `BatchDistributorInt`,
`CycleControllerInt`, `LifecycleControllerInt`, `LifecycleListenerInt`,
`ConfigurationResolverInt` — orchestration contracts implemented only by built-in
`...Module` classes; consumed by `ExecutionManagerModule` and sibling engine
modules. Consumers never implement them.

## Naming rule (binding)

- **Config/settings POJOs** = `XModule` under the `modules/` package,
  implementing `LxConfigurableInt`. Example: `MainModule`, `DebuggingModule`,
  `FileLoggingModule`, `NetworkModule`, `VaultModule`, `ClientsModule`,
  `PerformanceModule`, `PerformanceTuningModule`, `ExecutionModule`.
- **Service classes** = role-named `...Module` in their own packages.
  Example: `TerminalModule`, `FileLoggingControllerModule`,
  `SecretManagerModule`, `NetworkRequestSenderModule`.
- The two families never share a simple name. If a collision appears, the
  service picks a domain-qualified name.
- `*Command` classes are role-named already and keep the `Command` suffix
  (naming-rule exception, see [reference/conventions/command-naming.md](../reference/conventions/command-naming.md)); they implement
  `LxCommandInt` (with `fetchInteractiveInput()`/`interrupt()` flags).
- `*Builder` classes keep the `Builder` suffix and implement `LxBuildableInt<T>`
  (naming-rule exception).
- Execution model classes that ARE the contract implementation keep their model
  name and implement the role directly (`ExecutionProfile implements
  LxExecutionProfileInt`, `ExecutionTaskContext implements LxExecutionContextInt`,
  `DataHandle implements LxDataHandleInt`, `ExecutionCancellationToken implements
  LxCancellationTokenInt`, `NullPerfMetrics implements LxPerfMetricsInt`).
- Immutable value types and enums (`ProcessingResult`, `LogStatus`,
  `TerminalProgressState`, `CoreLifecycleState`, `LogEntry`, execution/perf
  `models/` snapshots, `Parse`/`Output` statics, `@Sensitive`) keep concrete form
  and do not require interfaces.

## Fixed vs replaceable boundary

The registry reserves five fixed-root keys (`ModuleManagerModule.FIXED_ROOT_KEYS`):

| Fixed root (non-replaceable, owned by `core/`) | Replaceable (typed/keyed registry) |
|---|---|
| `module-registry` — `ModuleManagerModule` itself | All config POJOs (`XModule` classes under `modules/`) |
| `terminal` — `TerminalModule` (+ `TerminalCommandControllerModule`, console/input tools) | `FileLoggingControllerModule`/`FileLogSinkModule`, loaders |
| `terminal-progress-controller` — `TerminalProgressControllerModule` (+ renderers) | `SecretManagerModule`, `EnvironmentModule`, HTTP client builders' products |
| `network-request-sender` — `NetworkRequestSenderModule` | perf monitor/module, audit tooling, all `tools/*` helpers, all commands, execution engine modules |
| `registry-manager` — `RegistryManagerModule` (ur bootstrap-owned, keyed only — no fixed-root type) | |

Fixed root = the substrate every other module needs to exist (I/O, progress
rendering, network egress, the registry itself). Everything else may be replaced
by upper layers via `replaceModule`/`replaceAdditionalModule`; reserved
fixed-root keys cannot be overridden (rejected with `LogStatus.WARNING`).

The guards are enforced on every path, including the composition-root
`storeFixedRootModule` variants: they accept only fixed-root type/key pairs
and reject a `null` module instead of clearing an entry — fixed roots cannot
be removed through the registry at all. `LxProgressControllerInt` is a
fixed-root *type* as well as the `terminal-progress-controller` keyed entry,
so `ModuleManager.setTerminalProgressController(...)` writes both atomically
through the 3-arg store and typed/keyed lookups can never desynchronize.

## ModuleManager evolution

`ModuleManagerModule` implements `LxModuleRegistryInt` and owns both registries
(typed `TYPED_MODULES` + string-keyed `ADDITIONAL_MODULES`). It self-hosts: its
constructor seeds the maps and registers itself under the reserved key
`"module-registry"` before any facade call can fetch it.
`ModuleManager` remains a thin static facade delegating to the registry, plus
typed getters for the config POJOs and lazy `init*`/`get*` accessors for the
fixed roots (`getTerminal`, `getTerminalProgressController`,
`getNetworkClient`, `getSecretManager`, `getPerformanceMonitor`,
`getPerfModule`, `getAppActivity`, `getExecutionManager`, …).

Registers (populated during bootstrap):

- `BuilderRegistry` (`core/BuilderRegistry.java`) — module key →
  `LxBuildableInt` builder instance, enabling rebuild commands to re-run
  registered builders instead of a hardcoded list.
- `ModuleFactoryRegistry` (`core/ModuleFactoryRegistry.java`) — module key →
  factory producing the module instance, used by fixed-root wiring and
  upper-layer replacement.

## Orientation audit (recount 2026-12-22, post-terminal-rework)

Audit rule: every public top-level type in `core/src/main` is a `*Module`
implementing ≥1 role interface (directly or via `extends`), a value type, an
enum, an annotation, or a role interface itself. Sweep over 387 public types:

- **105 interfaces** — 92 in `interfaces/` across the 13 role subpackages
  (commands, configuration, environment, execution, lifecycle — incl.
  `Processing`, logging, modules, network, performance, progress, registry,
  security, terminal), 11 engine-internal `...Int` in `execution/spi/`,
  `lifecycle/ShutdownHandler`, and `modules/perf/MemoryAllocationProbeInt`
  (perf-plane probe SPI).
- **32 enums/annotations** — top-level enums incl. `CoreLifecycleState`,
  `ExecutionLifecycleState`, the `execution/models` outcome/state enums
  (`TaskRunState`, `TaskRunOutcome`, `WorkloadOutcome`, `CycleRunOutcome`,
  `ExecutionFailurePolicy`, `DataStrategyType`, `ExecutionStrategyType`,
  `BatchDistributionMode`, `TaskSchedulingMode`, `TaskDispatchState`), the
  registry state enums (`RegistryLockState`, `RegistryEntryState`,
  `RegistryBootstrapPhase`, `RegistryOperationKind`, `RootProtectionMode`),
  the security enums (`ModuleProtectionState`, `SecurityOperationKind`,
  `SecurityTokenState`, `TokenOperationKind`), the core-output enums
  (`LogEventCategory`, `CoreOperationKind`), perf enums
  (`MemoryPressureState`, `GcPauseKind`, `AdaptiveDirectiveTarget`,
  `CleanupPoint`), `TaskLogFinishStatus`, `NetworkRequestStage`,
  `TerminalProgressMode`, `TerminalProgressStatus`, the terminal-invocation
  enums (`TerminalCompletionContext`, `ChainGate`),
  and the `@Sensitive` annotation. (`LogStatus` is a nested enum inside
  `ProcessingResult`, not a top-level type.)
- **147 classes** implementing ≥1 interface directly (all `*Module` service
  classes, all `*Command`, all `*Builder`, execution model contract impls,
  `BufferedHttpResponse implements HttpResponse<T>`, `ExecutionTask implements
  Runnable`, `TerminalProgressCommandAdapter`, `SslSetterModule implements
  WebServerFactoryCustomizer`, the `security/` policy and token modules
  (`OpenSecurityPolicyModule`, `TokenAuthorizationPolicyModule`,
  `RootRegistrySecurityPolicyModule`, `TokenManagerModule`, `TokenModule`,
  `TokenScopeModule`, `TokenSecretModule`, `RegistryUnlockTokenTypeModule`),
  `RootProtectionModule`/`RootProtectionModuleBuilder`, and the
  terminal-engine modules/meta-flag commands (`TerminalChainExecutorModule`,
  `TerminalApprovalControllerModule`, the `terminal/engine/metaflags/*`
  modules, `TerminalStatsCommand`)).
- **5 classes** conforming via `extends` (role interface inherited):
  4 data-strategy modules via
  `AbstractDataStrategyModule implements LxDataStrategyInt`
  (`CopyPerTask`/`ReloadPerTask`/`SharedMutable`/`SharedReadOnly`),
  `ExecutionCancellationTokenModule` via `ExecutionCancellationToken implements
  LxCancellationTokenInt`.
- **Remainder — 96 classes**: value types, snapshots, statics, and utilities
  (`ProcessingResult`, `Output`, `Parse`, `CoreVersion`, `ModuleManager`,
  the terminal `invocation/` value types (`TerminalCommandInvocation`,
  `TerminalCommandDocs`, `TerminalMetaFlagContext`, argument-spec types),
  `CoreRuntimeStatus`, `CoreLifecycleStatus`, `BuilderRegistry`,
  `ModuleFactoryRegistry`, registry value types
  (`RegistryOperationEvent`, `RegistryMutationBatch`), security value types
  (`TokenRecordModule`, `TokenOperationEvent`), core-output value types
  (`CoreOperationEvent`),
  all `execution/models/*` and `modules/perf/models/*` POJOs/snapshots,
  `PerformanceMetrics`, `CallerUtil`, `ExceptionDiagnostics`, `LogEvent`,
  `LogSessionDirectoryNaming`, `AnsiText`, `EnvironmentInspectorTool`,
  `TaskRunExecutionSupport`, `ExecutionTaskLogSupport`,
  `ExecutionStrategySelector`, `AdaptivePolicyEngine`, `MemoryPressureMachine`,
  `MemoryScopeRegistry`, `TempResourceRegistry`, `PerfMetricsFacade`,
  footer/value helpers) — plus the `*Module` JDK-I/O wrappers and internal
  helpers counted as documented exceptions below (`ConsoleControllerModule`,
  `CommandInputStreamModule`, `InterruptibleInputStreamModule`,
  `TerminalInputStreamModule`, `TransientProgressFooterControllerModule`,
  `RuntimeDegradedModeModule`, `LogEventPipelineModule`,
  `HttpResponseBodyBudgetModule`, `PerfMetricsPersistenceModule`,
  `RegistryBootstrapModule`).
  Sum: 105 + 34 + 147 + 5 + 96 = 387.

### Documented exceptions

`*Module`-suffixed classes with **no** role interface (composition root,
JDK-I/O wrappers, and internal helpers that are never registry-replaced):

- Composition root: `CoreBootstrapModule`, `CoreStarterModule`,
  `CoreBootstrapProgressModule`, `RegistryBootstrapModule` (`core/`). Reserved contracts with **no
  implementor**: `LxAppStarterInt` (kept as the starter contract — revisit if a
  consumer-facing starter role is needed) and `LxProcessingInt`/`Processing`
  (`ProcessingControllerModule` implements `LxExecutableInt` and only *holds* an
  `LxProcessingInt`-typed field; no class implements the `void processing()`
  contract repo-wide).
- Terminal I/O helpers (`terminal/tools/`): `ConsoleControllerModule`,
  `CommandInputStreamModule`, `InterruptibleInputStreamModule`,
  `TerminalInputStreamModule`, `SttyCommandExecutorModule`,
  `TerminalWidthProbeModule` — JDK `InputStream`/`OutputStream` wrappers and
  process helpers.
- Progress internals (`tools/progress/`): `TerminalProgressDisplayControllerModule`,
  `TerminalProgressLineBuilderModule`, `TerminalProgressRunnerModule`,
  `TransientProgressFooterControllerModule` — synchronous composition helpers
  behind `LxProgressControllerInt`.
- Debugging internals (`tools/debugging/`): `RuntimeDegradedModeModule`
  (one-way OOM flag + emergency reporter) and `LogEventPipelineModule`
  (generator → interceptor chain → processor → router orchestration behind
  `LogOutputModule`) — pipeline machinery consumed directly, never
  registry-replaced.
- Network internals (`tools/network/`): `HttpResponseBodyBudgetModule` —
  process-wide aggregate body-budget counter shared by
  `HttpResponseBodyReaderModule` instances.
- Perf internals (`modules/perf/`): `GcMonitorModule`, `MemoryCaptureModule` —
  MXBean readers consumed by `GcControllerModule`/`MemoryManagerModule` and
  `PerfMetricsRegistryModule`; `PerfMetricsPersistenceModule` — metrics
  flush/persistence helper behind `LxPerfMetricsInt`; the role contracts are
  `LxGcMonitoringInt` / `LxMemoryManagementInt`.

Non-`Module` public classes implementing role interfaces (suffix exceptions
already covered by the naming rule): all `*Command`, all `*Builder`, and the
execution-model contract implementations listed above.

---

**Last verified:** 2.0.0 — 2026-12-23
