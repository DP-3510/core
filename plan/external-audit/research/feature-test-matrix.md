# Feature → test traceability matrix (mat-04)

- Step: `mat-04` (maturity program P2 — "Produce the feature→test traceability matrix")
- Date: 2026-12-16
- Tree: `dev` branch of `DP-3510/core`, post-fix-01..fix-13 + execution-management rename wave + ki-01..ki-05 hardening
- Inputs: `research/feature-inventory.md` (mat-02 stable IDs), `core/src/test/java` tree (118 test classes, 999 tests per mat-01/ki-05 baseline)
- Method: every inventoried ID was grepped against the test tree by type name; covering tests = dedicated `<Type>Test` plus any test class referencing the type or its sole built-in implementation. Status is mechanical, not a coverage-percentage claim — JaCoCo line/branch numbers live in `research/maturity-baseline.md` (mat-01).

## Status legend

| Status | Meaning |
| --- | --- |
| `covered` | Dedicated test class for the type/impl, or the contract is directly referenced and exercised by engine/integration tests. |
| `partial` | Only indirect coverage: signature/compat assertions (`BackwardCompatibilityTest`), registration-only checks, marker-interface transitively exercised, or thin smoke coverage. Feeds the mat-07/mat-08 gap backlog — not silent debt. |
| `none` | Zero test-tree references to the type or its implementation. Explicit gap. |

Test class names below are short (package `io.github.dp3510.core...` implied). `*`-suffixed groups in §7 are data carriers without stable IDs in mat-02 — covered as groups, listed for completeness.

---

## 1. Consumer-facing contracts — `interfaces/` (78 rows)

### 1.1 `interfaces/commands/`

| ID | Public type | Covering tests | Status |
| --- | --- | --- | --- |
| IFC-CMD-01 | `LxCommandInt` | TerminalModuleTest, TerminalCommandControllerModuleTest, all 23 dedicated command tests | covered |
| IFC-CMD-02 | `LxInterruptibleCommandInt` | TerminalCommandControllerModuleTest, TerminalModuleTest (`testInterruptCommandInterruptsActiveCommand`) | covered |
| IFC-CMD-03 | `LxNonInteractiveCommandInt` | TerminalCommandControllerModuleTest | covered |
| IFC-CMD-04 | `LxCommandControllerInt` | TerminalCommandControllerModuleTest (sole impl `TerminalCommandControllerModule`) | covered |

### 1.2 `interfaces/configuration/`

| ID | Public type | Covering tests | Status |
| --- | --- | --- | --- |
| IFC-CFG-01 | `LxConfigurableInt` | ModulesDefaultsTest, ModuleBuilderControllerModuleTest (marker; exercised via module POJOs) | partial |
| IFC-CFG-02 | `LxExecutionConfigurationInt` | ExecutionProfileResolverModuleTest, ExecutionManagerModuleTest (composite; aspect getters fall-through) | partial |
| IFC-CFG-03 | `LxBatchConfigurationInt` | ExecutionProfileResolverModuleTest, ExecutionManagerModuleTest, CycleControllerModuleTest, ExecutionEngineIntegrationTest | covered |
| IFC-CFG-04 | `LxCancellationConfigurationInt` | ExecutionProfileResolverModuleTest, ExecutionManagerModuleTest, CycleControllerModuleTest, ExecutionEngineIntegrationTest | covered |
| IFC-CFG-05 | `LxConcurrencyConfigurationInt` | ExecutionProfileResolverModuleTest, ExecutionStrategyAndSchedulersTest, ExecutionManagerModuleTest | covered |
| IFC-CFG-06 | `LxCycleConfigurationInt` | ExecutionProfileResolverModuleTest, ExecutionManagerModuleTest, CycleControllerModuleTest, ExecutionEngineIntegrationTest | covered |
| IFC-CFG-07 | `LxDataConfigurationInt` | ExecutionProfileResolverModuleTest, DataStrategyModulesTest, ExecutionManagerModuleTest | covered |
| IFC-CFG-08 | `LxResourceConfigurationInt` | ExecutionProfileResolverModuleTest, ExecutionManagerModuleTest, CycleControllerModuleTest | covered |
| IFC-CFG-09 | `LxTaskConfigurationInt` | ExecutionProfileResolverModuleTest, ExecutionManagerModuleTest, ExecutionStrategyAndSchedulersTest, TaskRunExecutionSupport*Test, RuntimeDegradedModeModuleTest | covered |
| IFC-CFG-10 | `LxWorkloadConfigurationInt` | ExecutionProfileResolverModuleTest, ExecutionManagerModuleTest, ExecutionWorkerPoolAndSchedulerTest, ExecutionStrategyAndSchedulersTest, ExecutionStatusCommandTest, ExecutionStatsCommandTest | covered |

### 1.3 `interfaces/environment/`

| ID | Public type | Covering tests | Status |
| --- | --- | --- | --- |
| IFC-ENV-01 | `LxEnvironmentInt` | EnvironmentModuleTest, RuntimeEnvironmentTest, BackwardCompatibilityTest, CoreBootstrapModuleTest, BuildModulesCommandTest, EnvListCommandTest, EnvVarInspectCommandTest, EditEnvironmentVariableCommandTest, EnvironmentInspectorToolTest, ExecutionModuleWiringTest | covered |
| IFC-ENV-02 | `LxDataLoadControllerInt` | BackwardCompatibilityTest (signature assertions on `DataLoadControllerModule` only) | partial |
| IFC-ENV-03 | `LxSecretStoreInt` | SecretManagerModuleTest, ModuleManagerRuntimeTest, AllSecretsStatusCommandTest, RemoveSecretsCommandTest, NetworkSecretsLoaderModuleTest, ColdStartBootstrapTest, CoreStarterSeededModulesTest | covered |
| IFC-ENV-04 | `LxRemoteSecretsSourceInt` | BackwardCompatibilityTest (signature only; `VaultServerAdapterModule` impl untested) | partial |

### 1.4 `interfaces/execution/`

| ID | Public type | Covering tests | Status |
| --- | --- | --- | --- |
| IFC-EXE-01 | `LxWorkloadInt` | ExecutionEngineIntegrationTest, ExecutionManagerModuleTest, ExecutionWorkerPoolAndSchedulerTest, ExecutionStrategyAndSchedulersTest, ExecutionMetricsRegistryModuleTest, ExecutionProfileResolverModuleTest, ExecutionTaskLogSupportTest, TaskRunExecutionSupport*Test, ExecutionStatusCommandTest, ExecutionStatsCommandTest, ShutdownControllerModuleTest, ExecutionOutOfMemoryHandlingTest, RuntimeDegradedModeModuleTest, RuntimeDegradedModeIntegrationTest ShutdownUnderLoadTest, ExecutionEngineSoakTest | covered |
| IFC-EXE-02 | `LxTaskInt` | ExecutionEngineIntegrationTest, ExecutionManagerModuleTest, ExecutionWorkerPoolAndSchedulerTest, ExecutionStrategyAndSchedulersTest, ExecutionProfileResolverModuleTest, TaskRunExecutionSupport*Test, ExecutionTaskLogSupportTest | covered |
| IFC-EXE-03 | `LxTaskProcessorInt` | ExecutionEngineIntegrationTest, ExecutionManagerModuleTest, ExecutionStrategyAndSchedulersTest, TaskRunExecutionSupport*Test, ExecutionOutOfMemoryHandlingTest, ExecutionTaskLogSupportTest, RuntimeDegradedModeIntegrationTest ShutdownUnderLoadTest, ExecutionEngineSoakTest | covered |
| IFC-EXE-04 | `LxSubtaskInt` | — (zero test references; no engine call site found either — reserved contract?; **mat-07 verdict: DEFERRED** — consumer-facing contract with no core implementation or call site, nothing core-side to test; reserved/dead-API question is a doc/API decision, not a test gap) | **none** |
| IFC-EXE-05 | `LxCycleProcessorInt` | ExecutionEngineIntegrationTest, ExecutionManagerModuleTest, CycleControllerModuleTest | covered |
| IFC-EXE-06 | `LxCycleTerminationConditionInt` | ExecutionEngineIntegrationTest, ExecutionManagerModuleTest, CycleControllerModuleTest, ExecutionProfileResolverModuleTest | covered |
| IFC-EXE-07 | `LxDataSourceInt` | ExecutionEngineIntegrationTest, ExecutionManagerModuleTest, DataStrategyModulesTest, CycleControllerModuleTest, ExecutionProfileResolverModuleTest | covered |
| IFC-EXE-08 | `LxDataStrategyInt` | ExecutionManagerModuleTest, DataStrategyModulesTest, CycleControllerModuleTest | covered |
| IFC-EXE-09 | `LxDataHandleInt` | ExecutionEngineIntegrationTest, DataStrategyModulesTest, CycleControllerModuleTest | covered |
| IFC-EXE-10 | `LxBatchGeneratorInt` | — (zero test references; name appears only in a `BatchDistributionStrategyModule` comment; **mat-07 verdict: DEFERRED** — consumer-facing batch-pull contract, no core implementation or call site; batch distribution itself is covered via `BatchDistributorInt`/strategy tests) | **none** |
| IFC-EXE-11 | `LxExecutionManagerInt` | ExecutionEngineIntegrationTest, ExecutionManagerModuleTest, ExecutionStatusCommandTest, ExecutionStatsCommandTest, ShutdownControllerModuleTest ShutdownUnderLoadTest, ExecutionEngineSoakTest | covered |
| IFC-EXE-12 | `LxExecutionListenerInt` | ExecutionEngineIntegrationTest, ExecutionManagerModuleTest, ExecutionWorkerPoolAndSchedulerTest, ExecutionStrategyAndSchedulersTest, TaskRunExecutionSupportTerminalOutcomeTest, ExecutionOutOfMemoryHandlingTest, ShutdownControllerModuleTest, RuntimeDegradedModeIntegrationTest, ExecutionListenerFaultInjectionTest ShutdownUnderLoadTest, ExecutionEngineSoakTest | covered |
| IFC-EXE-13 | `LxExecutionMetricsInt` | ExecutionMetricsRegistryModuleTest, ExecutionEngineIntegrationTest, ExecutionWorkerPoolAndSchedulerTest, ExecutionStrategyAndSchedulersTest, DataStrategyModulesTest, TaskRunExecutionSupport*Test, CycleControllerModuleTest, ExecutionStatsCommandTest, ExecutionModuleWiringTest | covered |
| IFC-EXE-14 | `LxExecutionProfileInt` | ExecutionProfileResolverModuleTest, ExecutionWorkerPoolAndSchedulerTest, ExecutionStrategyAndSchedulersTest, DataStrategyModulesTest, TaskRunExecutionSupport*Test, CycleControllerModuleTest, ExecutionOutOfMemoryHandlingTest | covered |
| IFC-EXE-15 | `LxExecutionContextInt` | ExecutionEngineIntegrationTest, ExecutionManagerModuleTest, ExecutionStrategyAndSchedulersTest, DataStrategyModulesTest, ExecutionTaskLogSupportTest, TaskRunExecutionSupport*Test, CycleControllerModuleTest, ExecutionOutOfMemoryHandlingTest, RuntimeDegradedModeIntegrationTest | covered |
| IFC-EXE-16 | `LxWorkloadContextInt` | ExecutionWorkerPoolAndSchedulerTest, ExecutionStrategyAndSchedulersTest, ExecutionManagerModuleTest, DataStrategyModulesTest, CycleControllerModuleTest, TaskRunExecutionSupportCancellationTest | covered |
| IFC-EXE-17 | `LxExecutionCycleInt` | ExecutionEngineIntegrationTest, ExecutionManagerModuleTest, ExecutionStrategyAndSchedulersTest, DataStrategyModulesTest, TaskRunExecutionSupport*Test, CycleControllerModuleTest, ExecutionOutOfMemoryHandlingTest | covered |
| IFC-EXE-18 | `LxExecutionCheckpointInt` | ExecutionStrategyAndSchedulersTest, DataStrategyModulesTest, TaskRunExecutionSupport*Test, CycleControllerModuleTest, ExecutionOutOfMemoryHandlingTest | covered |
| IFC-EXE-19 | `LxCancellationTokenInt` | ExecutionCancellationTokenModuleTest, ExecutionEngineIntegrationTest, ExecutionWorkerPoolAndSchedulerTest, ExecutionStrategyAndSchedulersTest, DataStrategyModulesTest, TaskRunExecutionSupport*Test, CycleControllerModuleTest, ExecutionModuleWiringTest, ExecutionOutOfMemoryHandlingTest | covered |
| IFC-EXE-20 | `LxCancellationCheckpointInt` | ExecutionCancellationTokenModuleTest, ExecutionWorkerPoolAndSchedulerTest, ExecutionStrategyAndSchedulersTest | covered |

### 1.5 `interfaces/lifecycle/`

| ID | Public type | Covering tests | Status |
| --- | --- | --- | --- |
| IFC-LFC-01 | `LxInitializableInt` | CoreStarterSeededModulesTest, ShutdownControllerModuleTest, ProcessingControllerModuleTest (marker role; lifecycle exercised transitively) | partial |
| IFC-LFC-02 | `LxStartableInt` | PerfCoordinatorModuleTest, FileLoggingControllerModule lifecycle via FileLoggingIntegrationTest/FileLoggingRebuildIntegrationTest | covered |
| IFC-LFC-03 | `LxStoppableInt` | PerfCoordinatorModuleTest, ShutdownControllerModuleTest | covered |
| IFC-LFC-04 | `LxExecutableInt` | NetworkSecretsLoaderModuleTest, BuildModulesCommandTest, RebuildToolsCommandTest and other command tests (loader/command `execute()` paths) | partial |
| IFC-LFC-05 | `LxProcessingInt` | ProcessingControllerModuleTest, CoreStarterModuleProgressTest, BackwardCompatibilityTest | covered |
| IFC-LFC-06 | `Processing` | ProcessingControllerModuleTest | covered |
| IFC-LFC-07 | `LxAppStarterInt` | CoreStarterSeededModulesTest, CoreStarterModuleProgressTest, ColdStartBootstrapTest (starter contract exercised; interface name not referenced) | partial |
| IFC-LFC-08 | `LxAppActivityInt` | AppActivityControllerModuleTest | covered |
| IFC-LFC-09 | `LxAppActivityListenerInt` | AppActivityControllerModuleTest | covered |

### 1.6 `interfaces/logging/`

| ID | Public type | Covering tests | Status |
| --- | --- | --- | --- |
| IFC-LOG-01 | `LxLoggerInt` | ProcessingResultTest, OutputTest, LogOutputModule exercised across the suite (impl `LogOutputModule`; name not directly referenced) | covered |
| IFC-LOG-02 | `LxLogSinkInt` | FileLoggingIntegrationTest, TaskLogSessionControllerModuleTest, TransientProgressFooterControllerModuleTest, PerformanceMonitorModuleTest, CoreBootstrapModuleTest | covered |
| IFC-LOG-03 | `LxLogFileReaderInt` | LogFileReaderModuleTest (sole impl) | covered |
| IFC-LOG-04 | `LxLogLineParserInt` | LogLineParserModuleTest (sole impl) | covered |
| IFC-LOG-05 | `LxLogAuditVisitorInt` | LogFileReaderModuleTest, LogAuditStatisticsModuleTest | covered |
| IFC-LOG-06 | `LxLogAuditTargetResolverInt` | LogAuditTargetResolverModuleTest, LogsAuditCommandTest (sole impl) | covered |

### 1.7 `interfaces/modules/`

| ID | Public type | Covering tests | Status |
| --- | --- | --- | --- |
| IFC-MOD-01 | `LxModuleRegistryInt` | ModuleManagerModuleTest, ModuleManagerRuntimeTest (sole impl `ModuleManagerModule`) | covered |
| IFC-MOD-02 | `LxModuleBuilderControllerInt` | ModuleBuilderControllerModuleTest (sole impl `ModuleBuilderControllerModule`) | covered |
| IFC-MOD-03 | `LxBuildableInt` | ModuleBuilderControllerModuleTest, ModuleManagerModuleTest | covered |
| IFC-MOD-04 | `LxModuleFactoryInt` | ModuleBuilderControllerModuleTest, ModuleManagerModuleTest | covered |

### 1.8 `interfaces/network/`

| ID | Public type | Covering tests | Status |
| --- | --- | --- | --- |
| IFC-NET-01 | `LxNetworkClientInt` | NetworkRequestSenderModuleTest, NetworkRequestFailureClassificationTest (sole impl `NetworkRequestSenderModule`), NetworkBodyReaderErrorPathTest NetworkLoopbackFailureMatrixTest | covered |

### 1.9 `interfaces/performance/`

| ID | Public type | Covering tests | Status |
| --- | --- | --- | --- |
| IFC-PRF-01 | `LxPerfModuleInt` | PerfCoordinatorModuleTest, PerfMetricsRegistryModuleTest, FileLoggingRebuildIntegrationTest | covered |
| IFC-PRF-02 | `LxPerfMetricsInt` | PerfMetricsRegistryModuleTest, PerfMetricsFacadeTest, PerfMetricsPersistenceModuleTest, PerfCoordinatorModuleTest, WorkloadMetricSeriesTest, PerfStatsCommandTest, ExecutionTaskLogSupportTest, RuntimeDegradedModeModuleTest, PerformanceMonitorModuleTest, FileLoggingRebuildIntegrationTest, PerfMetricsSeriesChurnTest, RuntimeDegradedModeIntegrationTest ExecutionEngineSoakTest | covered |
| IFC-PRF-03 | `LxMemoryManagementInt` | MemoryManagerModuleTest, MemoryPressureMachineTest, PerfCoordinatorModuleTest, PerfMetricsFacadeTest, PerfMetricsPersistenceModuleTest, AdaptivePolicyEngine*Test, PerfStatsCommandTest, MemoryManagerPressureDriveTest | covered |
| IFC-PRF-04 | `LxGcMonitoringInt` | GcControllerModuleTest, MemoryManagerModuleTest, PerfCoordinatorModuleTest, AdaptivePolicyEngineModuleTest, PerfMetricsRegistryModuleTest, PerfStatsCommandTest, MemoryManagerPressureDriveTest | covered |
| IFC-PRF-05 | `LxAdaptivePolicyInt` | AdaptivePolicyEngineModuleTest, AdaptivePolicyEngineTest, PerfCoordinatorModuleTest, PerfMetricsFacadeTest, PerfMetricsRegistryModuleTest, PerfStatsCommandTest | covered |
| IFC-PRF-06 | `LxAdaptiveDirectiveConsumerInt` | AdaptivePolicyEngineModuleTest, PerfCoordinatorModuleTest, PerfMetricsFacadeTest, PerfMetricsRegistryModuleTest, PerfStatsCommandTest | covered |
| IFC-PRF-07 | `LxPerformanceConstraintsInt` | AdaptivePolicyEngineTest, AdaptivePolicyEngineModuleTest, ExecutionProfileResolverModuleTest, ExecutionWorkerPoolAndSchedulerTest, PerfCoordinatorModuleTest, PerfMetricsRegistryModuleTest, WorkloadPerformanceProfileTest | covered |
| IFC-PRF-08 | `LxPerformanceMonitorInt` | PerformanceMonitorModuleTest, PerfStatsCommandTest, ExecutionManagerModuleTest, ShutdownControllerModuleTest | covered |
| IFC-PRF-09 | `LxWorkloadPerformanceProfileInt` | WorkloadPerformanceProfileTest, RuntimeDegradedModeModuleTest, ExecutionTaskLogSupportTest, PerfCoordinatorModuleTest, PerfMetricsRegistryModuleTest | covered |

### 1.10 `interfaces/progress/`

| ID | Public type | Covering tests | Status |
| --- | --- | --- | --- |
| IFC-PRG-01 | `LxProgressControllerInt` | TerminalProgressControllerModuleTest, TerminalProgressNestingTest, TerminalProgressRunnerModuleTest, TerminalProgressModuleWiringTest, ModuleManagerRuntimeTest, CoreStarterModuleProgressTest, TerminalProgressCommandAdapterTest, ExecutionEngineIntegrationTest, ModuleManagerModuleTest, NetworkRequestFailureClassificationTest, LogsAuditCommandTest, RebuildToolsCommandTest, ExecutionManagerFaultInjectionTest | covered |
| IFC-PRG-02 | `LxProgressSessionInt` | TerminalProgressModuleTest, TerminalProgressNestingTest, TerminalProgressControllerModuleTest, TerminalProgressRunnerModuleTest, CoreBootstrapProgressModuleTest + engine tests faking sessions | covered |
| IFC-PRG-03 | `LxProgressTaskInt` | TerminalProgressRunnerModuleTest, TerminalProgressCommandAdapterTest | covered |
| IFC-PRG-04 | `LxProgressContextualCompletionInt` | NetworkRequestFailureClassificationTest (fake session asserts `completeFailed`/`completeInterrupted` call counts), TerminalProgressModuleTest | covered |

### 1.11 `interfaces/terminal/`

| ID | Public type | Covering tests | Status |
| --- | --- | --- | --- |
| IFC-TRM-01 | `LxTerminalInt` | TerminalModuleTest, TerminalCommandControllerModuleTest + all command/status tests via `ModuleManager.getTerminal()` (sole impl `TerminalModule`; name not directly referenced) | covered |
| IFC-TRM-02 | `LxTerminalProgressRendererInt` | TerminalProgressModuleTest, TerminalProgressNestingTest, TerminalProgressControllerModuleTest, TerminalProgressRendererResolverLifecycleTest, NestedTerminalProgressSessionRendererModuleTest | covered |
| IFC-TRM-03 | `LxTerminalProgressBlockRendererInt` | TerminalProgressNestingTest, TerminalProgressRendererBehaviorTest, ConsoleFooterCompositionTest, ConsoleFooterBlockTest | covered |
| IFC-TRM-04 | `LxTerminalProgressRendererResolverInt` | TerminalProgressRendererResolverLifecycleTest, TerminalProgressNestingTest, TerminalProgressControllerModuleTest, NestedTerminalProgressSessionRendererModuleTest | covered |
| IFC-TRM-05 | `LxMetricsRowProviderInt` | PerformanceMonitorModuleTest, PerfStatsCommandTest, ConsoleFooterCompositionTest (impl `PerformanceMonitorModule`; contract exercised via footer composition) | covered |
| IFC-TRM-06 | `LxMetricsLineBuilderInt` | PerformanceLineBuilderModuleTest, PerformanceMonitorModuleTest, ConsoleFooterCompositionTest (sole impl `PerformanceLineBuilderModule`) | covered |
| IFC-TRM-07 | `LxTerminalLeaseOwnerInt` | PerformanceMonitorModuleTest, InteractiveTerminalProgressRendererModule via TerminalProgressRendererResolverLifecycleTest/ConsoleFooterCompositionTest | covered |

**Interfaces subtotal: 78 rows — covered 69, partial 7, none 2.**

---

## 2. Engine-internal SPI — `execution/spi/` (11)

| ID | Public type | Covering tests | Status |
| --- | --- | --- | --- |
| SPI-01 | `WorkerPoolInt` | ExecutionWorkerPoolAndSchedulerTest, ExecutionEngineIntegrationTest, ExecutionStrategyAndSchedulersTest, ExecutionManagerModuleTest, ExecutionTaskLogSupportTest, ExecutionStatusCommandTest, ExecutionStatsCommandTest ShutdownUnderLoadTest, ExecutionEngineSoakTest | covered |
| SPI-02 | `ExecutionPermitInt` | ExecutionWorkerPoolAndSchedulerTest, ExecutionStrategyAndSchedulersTest | covered |
| SPI-03 | `ExecutionSchedulerInt` | ExecutionEngineIntegrationTest, ExecutionManagerModuleTest, ExecutionTaskLogSupportTest, ExecutionWorkerPoolAndSchedulerTest ShutdownUnderLoadTest, ExecutionEngineSoakTest | covered |
| SPI-04 | `ExecutionStrategyInt` | ExecutionWorkerPoolAndSchedulerTest, ExecutionManagerModuleTest, ExecutionTaskLogSupportTest, ExecutionStrategyAndSchedulersTest ShutdownUnderLoadTest, ExecutionEngineSoakTest | covered |
| SPI-05 | `TaskSchedulerInt` | ExecutionWorkerPoolAndSchedulerTest, ExecutionManagerModuleTest, ExecutionTaskLogSupportTest, ExecutionStrategyAndSchedulersTest ShutdownUnderLoadTest, ExecutionEngineSoakTest | covered |
| SPI-06 | `BatchDistributorInt` | ExecutionStrategyAndSchedulersTest, ExecutionWorkerPoolAndSchedulerTest | covered |
| SPI-07 | `DatasetPartitionerInt` | ExecutionStrategyAndSchedulersTest, ExecutionManagerModuleTest | covered |
| SPI-08 | `ConfigurationResolverInt` | ExecutionProfileResolverModuleTest, ExecutionEngineIntegrationTest, ExecutionManagerModuleTest, ExecutionTaskLogSupportTest ShutdownUnderLoadTest, ExecutionEngineSoakTest | covered |
| SPI-09 | `CycleControllerInt` | CycleControllerModuleTest, ExecutionEngineIntegrationTest, ExecutionManagerModuleTest, ExecutionTaskLogSupportTest ShutdownUnderLoadTest, ExecutionEngineSoakTest | covered |
| SPI-10 | `LifecycleControllerInt` | LifecycleControllerModuleTest, TaskRunExecutionSupportTerminalOutcomeTest | covered |
| SPI-11 | `LifecycleListenerInt` | LifecycleControllerModuleTest | covered |

**SPI subtotal: 11 rows — covered 11.**

---

## 3. Core facade, bootstrap & registry (11)

| ID | Public type | Covering tests | Status |
| --- | --- | --- | --- |
| KEY-01 | `ModuleManager` | ModuleManagerModuleTest, ModuleManagerRuntimeTest, CoreStarterSeededModulesTest, ExecutionModuleWiringTest + referenced suite-wide | covered |
| KEY-02 | `ModuleManagerModule` | ModuleManagerModuleTest, ModuleManagerRuntimeTest, CoreStarterSeededModulesTest, ExecutionModuleWiringTest | covered |
| KEY-03 | `BuilderRegistry` | ModuleBuilderControllerModuleTest, ExecutionModuleWiringTest | covered |
| KEY-04 | `ModuleFactoryRegistry` | ModuleBuilderControllerModuleTest, ExecutionModuleWiringTest | covered |
| KEY-05 | `CoreBootstrapModule` | CoreBootstrapModuleTest, CoreBootstrapProgressModuleTest, PublicCoordinatesTest, CoreStarterSeededModulesTest, ColdStartBootstrapTest | covered |
| KEY-06 | `CoreBootstrapProgressModule` | CoreBootstrapProgressModuleTest | covered |
| KEY-07 | `CoreStarterModule` | CoreStarterSeededModulesTest, CoreStarterModuleProgressTest, BackwardCompatibilityTest, FileLoggingRebuildIntegrationTest | covered |
| KEY-08 | `CoreRuntimeStatus` | ModuleManagerRuntimeTest, RuntimeStatusCommandTest | covered |
| KEY-09 | `CoreVersion` | CoreVersionTest, PublicCoordinatesTest | covered |
| KEY-10 | `ProcessingResult` | ProcessingResultTest, OutputTest, ExceptionDiagnosticsTest + referenced by ~every test class | covered |
| KEY-11 | `LogOutputModule` | ProcessingResultTest, FileLoggingIntegrationTest, TerminalSessionCaptureControllerModuleTest, TaskLogSessionControllerModuleTest, TerminalSessionCaptureDeadlockTest, PerformanceMonitorModuleTest, PerfMetricsPersistenceModuleTest | covered |

**KEY subtotal: 11 rows — covered 11.**

---

## 4. Module implementations — `*Module` classes (86 inventory rows)

### 4.1 `core/`

| ID | Class | Covering tests | Status |
| --- | --- | --- | --- |
| MOD-CORE-01 | `CoreBootstrapModule` | CoreBootstrapModuleTest, PublicCoordinatesTest, ColdStartBootstrapTest | covered |
| MOD-CORE-02 | `CoreBootstrapProgressModule` | CoreBootstrapProgressModuleTest | covered |
| MOD-CORE-03 | `CoreStarterModule` | CoreStarterSeededModulesTest, CoreStarterModuleProgressTest, BackwardCompatibilityTest, CoreStarterBootstrapErrorTest | covered |
| MOD-CORE-04 | `ModuleManagerModule` | ModuleManagerModuleTest, ModuleManagerRuntimeTest | covered |

### 4.2 `builders/`

| ID | Class | Covering tests | Status |
| --- | --- | --- | --- |
| MOD-BLD-01 | `ModuleBuilderControllerModule` | ModuleBuilderControllerModuleTest, ExecutionModuleWiringTest, BuildModulesCommandTest | covered |

### 4.3 `execution/` engine

| ID | Class | Covering tests | Status |
| --- | --- | --- | --- |
| MOD-EXE-01 | `ExecutionManagerModule` | ExecutionManagerModuleTest, ExecutionEngineIntegrationTest, ExecutionTaskLogSupportTest, TaskRunExecutionSupportTerminalOutcomeTest, ExecutionStatusCommandTest, ExecutionModuleWiringTest, RuntimeDegradedModeIntegrationTest, ExecutionManagerFaultInjectionTest ShutdownUnderLoadTest, ExecutionEngineSoakTest | covered |
| MOD-EXE-02 | `ExecutionSchedulerModule` | ExecutionWorkerPoolAndSchedulerTest, ExecutionManagerModuleTest, ExecutionEngineIntegrationTest, ExecutionTaskLogSupportTest ShutdownUnderLoadTest, ExecutionEngineSoakTest | covered |
| MOD-EXE-03 | `ExecutionWorkerPoolModule` | ExecutionWorkerPoolAndSchedulerTest, ExecutionEngineIntegrationTest, ExecutionManagerModuleTest, ExecutionOutOfMemoryHandlingTest, ExecutionTaskLogSupportTest, ExecutionModuleWiringTest, RuntimeDegradedModeIntegrationTest, ExecutionWorkerPoolErrorPathTest ShutdownUnderLoadTest, ExecutionEngineSoakTest | covered |
| MOD-EXE-04 | `ExecutionCancellationTokenModule` | ExecutionCancellationTokenModuleTest, ExecutionEngineIntegrationTest, ExecutionModuleWiringTest | covered |
| MOD-EXE-05 | `ExecutionMetricsRegistryModule` | ExecutionMetricsRegistryModuleTest, ExecutionEngineIntegrationTest, ExecutionStatsCommandTest, ExecutionModuleWiringTest | covered |
| MOD-EXE-06 | `ExecutionProfileResolverModule` | ExecutionProfileResolverModuleTest, ExecutionEngineIntegrationTest, ExecutionManagerModuleTest, ExecutionTaskLogSupportTest ShutdownUnderLoadTest, ExecutionEngineSoakTest | covered |
| MOD-EXE-07 | `LifecycleControllerModule` | LifecycleControllerModuleTest, TaskRunExecutionSupportTerminalOutcomeTest | covered |
| MOD-EXE-08 | `CycleControllerModule` | CycleControllerModuleTest, ExecutionEngineIntegrationTest, ExecutionManagerModuleTest, ExecutionTaskLogSupportTest ShutdownUnderLoadTest, ExecutionEngineSoakTest | covered |
| MOD-EXE-09 | `AppActivityControllerModule` | AppActivityControllerModuleTest | covered |
| MOD-EXE-10 | `BatchDistributionStrategyModule` | ExecutionStrategyAndSchedulersTest, ExecutionWorkerPoolAndSchedulerTest, ExecutionManagerModuleTest, ExecutionTaskLogSupportTest ShutdownUnderLoadTest, ExecutionEngineSoakTest | covered |
| MOD-EXE-11 | `PartitioningStrategyModule` | ExecutionStrategyAndSchedulersTest, ExecutionManagerModuleTest, ExecutionTaskLogSupportTest ShutdownUnderLoadTest, ExecutionEngineSoakTest | covered |
| MOD-EXE-12 | `SequentialTaskSchedulerModule` | ExecutionWorkerPoolAndSchedulerTest, ExecutionStrategyAndSchedulersTest, ExecutionManagerModuleTest, ExecutionTaskLogSupportTest ShutdownUnderLoadTest, ExecutionEngineSoakTest | covered |
| MOD-EXE-13 | `ParallelTaskSchedulerModule` | ExecutionStrategyAndSchedulersTest, ExecutionManagerModuleTest, ExecutionTaskLogSupportTest ShutdownUnderLoadTest, ExecutionEngineSoakTest | covered |
| MOD-EXE-14 | `AbstractDataStrategyModule` | DataStrategyModulesTest (base contract exercised via all 4 concrete strategies), ExecutionManagerModuleTest | covered |
| MOD-EXE-15 | `SharedReadOnlyDataStrategyModule` | DataStrategyModulesTest, ExecutionManagerModuleTest | covered |
| MOD-EXE-16 | `SharedMutableDataStrategyModule` | DataStrategyModulesTest, ExecutionManagerModuleTest | covered |
| MOD-EXE-17 | `CopyPerTaskDataStrategyModule` | DataStrategyModulesTest, ExecutionManagerModuleTest | covered |
| MOD-EXE-18 | `ReloadPerTaskDataStrategyModule` | DataStrategyModulesTest, ExecutionManagerModuleTest | covered |

### 4.4 `lifecycle/`

| ID | Class | Covering tests | Status |
| --- | --- | --- | --- |
| MOD-LFC-01 | `ShutdownControllerModule` | ShutdownControllerModuleTest, ExecutionManagerModuleTest, ShutdownRegistryMutationCharacterizationTest ShutdownUnderLoadTest | covered |

### 4.5 `loaders/`

| ID | Class | Covering tests | Status |
| --- | --- | --- | --- |
| MOD-LDR-01 | `DataLoadControllerModule` | DataLoadControllerModuleTest (missing NETWORK_MODULE/secret-store seeds, env-parse failure, SSL/Vault skip gates, ki-01 fallback-chain legs through `loadRemoteSecrets`), BackwardCompatibilityTest | covered |
| MOD-LDR-02 | `NetworkSecretsEnvLoaderModule` | NetworkSecretsEnvLoaderModuleTest (NETWORK_MODULE missing, SSL/Vault skip gates, missing secret store, KEY_STORE_PWD/TRUST_STORE_PWD parse-failure and partial-store legs, preexisting-secret short-circuit), BackwardCompatibilityTest | covered |
| MOD-LDR-03 | `VaultSecretsEnvLoaderModule` | VaultSecretsEnvLoaderModuleTest (Vault/SSL/network skip gates, missing secret store, NTW_VAULT_SECRET_PATH/TOKEN parse failures with no-partial-store ki-13 assertions, happy-path coordinate load), BackwardCompatibilityTest | covered |
| MOD-LDR-04 | `NetworkSecretsLoaderModule` | NetworkSecretsLoaderModuleTest (dedicated, incl. ki-01 fallback-flag tests), LoadNetworkSecretsCommandTest, BackwardCompatibilityTest | covered |

### 4.6 `modules/` config POJOs (9)

| ID | Class | Covering tests | Status |
| --- | --- | --- | --- |
| MOD-CFG-01 | `MainModule` | ModulesDefaultsTest, ModuleBuilderControllerModuleTest, MainStatusCommandTest, CoreStarterSeededModulesTest, CoreVersionTest, AppActivityControllerModuleTest, FlexibilityAndSecurityTest, ColdStartBootstrapTest | covered |
| MOD-CFG-02 | `DebuggingModule` | ModulesDefaultsTest, ModuleBuilderControllerModuleTest, DebuggingStatusCommandTest, ProcessingResultTest, TerminalProgressModuleTest, BuildModulesCommandTest | covered |
| MOD-CFG-03 | `FileLoggingModule` | FileLoggingIntegrationTest, FileLoggingRebuildIntegrationTest, FileLogSinkModuleTest, AsyncFileLogSinkModuleTest, LogAuditTargetResolverModuleTest, TaskLogSessionControllerModuleTest, DebuggingStatusCommandTest, LogsAuditCommandTest, LogSessionsCommandTest, ExecutionTaskLogSupportTest, PerfMetricsPersistenceModuleTest | covered |
| MOD-CFG-04 | `NetworkModule` | ModulesDefaultsTest, ModuleBuilderControllerModuleTest, NetworkStatusCommandTest, SslSetterModuleTest, SslSetterModuleBoot4ContractTest, NetworkSecretsLoaderModuleTest, BuildModulesCommandTest, ColdStartBootstrapTest | covered |
| MOD-CFG-05 | `VaultModule` | ModulesDefaultsTest, ModuleBuilderControllerModuleTest, VaultStatusCommandTest, NetworkSecretsLoaderModuleTest, BuildModulesCommandTest, ColdStartBootstrapTest | covered |
| MOD-CFG-06 | `ClientsModule` | ModulesDefaultsTest (incl. ki-04 retry-policy + ki-01 fallback-flag parse tests), ModuleBuilderControllerModuleTest, HttpClientBuildersTest, ClientsStatusCommandTest, NetworkRequestSenderModuleTest, NetworkRequestFailureClassificationTest, NetworkSecretsLoaderModuleTest | covered |
| MOD-CFG-07 | `PerformanceModule` | PerformanceModuleBuilderTest, ModuleBuilderControllerModuleTest, PerformanceMonitorModuleTest, BuildModulesCommandTest, CoreStarterSeededModulesTest | covered |
| MOD-CFG-08 | `ExecutionModule` | ExecutionModuleTest, ExecutionModuleBuilderTest, ExecutionModuleWiringTest, ExecutionEngineIntegrationTest, ExecutionWorkerPoolAndSchedulerTest, ExecutionManagerModuleTest, ExecutionProfileResolverModuleTest, ShutdownControllerModuleTest, CoreStarterSeededModulesTest ShutdownUnderLoadTest, ExecutionEngineSoakTest | covered |
| MOD-CFG-09 | `PerformanceTuningModule` | PerformanceTuningModuleBuilderTest, MemoryManagerModuleTest, PerfCoordinatorModuleTest, PerfMetricsPersistenceModuleTest, AdaptivePolicyEngine*Test, PerfMetricsRegistryModuleTest, MemoryPressureMachineTest, GcControllerModuleTest, MemoryManagerPressureDriveTest | covered |

### 4.7 `modules/perf/` perf engines

| ID | Class | Covering tests | Status |
| --- | --- | --- | --- |
| MOD-PRF-01 | `PerfCoordinatorModule` | PerfCoordinatorModuleTest | covered |
| MOD-PRF-02 | `PerfMetricsRegistryModule` | PerfMetricsRegistryModuleTest, PerfMetricsFacadeTest, PerfMetricsPersistenceModuleTest, PerfStatsCommandTest, PerformanceMonitorModuleTest, PerfMetricsSeriesChurnTest ExecutionEngineSoakTest | covered |
| MOD-PRF-03 | `PerfMetricsPersistenceModule` | PerfMetricsPersistenceModuleTest | covered |
| MOD-PRF-04 | `MemoryManagerModule` | MemoryManagerModuleTest, MemoryPressureMachineTest, PerfMetricsPersistenceModuleTest, MemoryManagerPressureDriveTest | covered |
| MOD-PRF-05 | `MemoryCaptureModule` | MemoryManagerModuleTest (constructed directly with fake MXBeans/probe), MemoryManagerPressureDriveTest (scripted MemoryMXBean + unavailable-allocation-probe through the same 4-arg ctor) | covered |
| MOD-PRF-06 | `ThreadAllocationProbeModule` | ThreadAllocationProbeModuleTest (isSupported/isEnabled degrade paths, fetchAllocatedBytes incl. null-MXBean → -1) | covered |
| MOD-PRF-07 | `GcControllerModule` | GcControllerModuleTest (20 tests incl. fix-06 concurrency regression), MemoryManagerPressureDriveTest (real-controller verdicts driven end-to-end through the PRESSURE cleanup pipeline) | covered |
| MOD-PRF-08 | `GcMonitorModule` | GcControllerModuleTest | covered |
| MOD-PRF-09 | `AdaptivePolicyEngineModule` | AdaptivePolicyEngineModuleTest, AdaptivePolicyEngineTest | covered |
| MOD-PRF-10 | `PerformanceConstraintsModule` | PerfCoordinatorModuleTest, AdaptivePolicyEngineTest, AdaptivePolicyEngineModuleTest, ExecutionProfileResolverModuleTest | covered |

### 4.8 `processing/`

| ID | Class | Covering tests | Status |
| --- | --- | --- | --- |
| MOD-PRC-01 | `ProcessingControllerModule` | ProcessingControllerModuleTest | covered |

### 4.9 `secrets/`

| ID | Class | Covering tests | Status |
| --- | --- | --- | --- |
| MOD-SEC-01 | `SecretManagerModule` | SecretManagerModuleTest (9 tests incl. fix-04 rotation-zeroing + concurrency regression), ModuleManagerRuntimeTest, ColdStartBootstrapTest, CoreStarterSeededModulesTest | covered |

### 4.10 `setters/`

| ID | Class | Covering tests | Status |
| --- | --- | --- | --- |
| MOD-SET-01 | `CommandSetterModule` | CommandSetterModuleTest (null-terminal guards, all-28-command placement with type assertions, interrupt binding, idempotent re-execute, place-keeps-existing), TerminalModuleTest (`testBuiltInCommandsAreRegistered`, `testRemovedCommandNamesDoNotResolve`) | covered |
| MOD-SET-02 | `SslSetterModule` | SslSetterModuleTest, SslSetterModuleBoot4ContractTest, PublicCoordinatesTest | covered |

### 4.11 `terminal/` core

| ID | Class | Covering tests | Status |
| --- | --- | --- | --- |
| MOD-TRM-01 | `TerminalModule` | TerminalModuleTest (incl. fix-08 Error-survival regression), TerminalCommandControllerModuleTest, TerminalProgressRendererResolverLifecycleTest, RuntimeDegradedModeIntegrationTest (ki-10 OOM catch leg) | covered |
| MOD-TRM-02 | `TerminalCommandControllerModule` | TerminalCommandControllerModuleTest (incl. fix-08/fix-09 regressions), TerminalProgressCommandAdapterTest | covered |

### 4.12 `terminal/tools/`

| ID | Class | Covering tests | Status |
| --- | --- | --- | --- |
| MOD-TTL-01 | `ConsoleControllerModule` | TerminalModuleTest, ConsoleFooterCompositionTest, ConsoleFooterBlockTest, TerminalInputStreamModuleTest, TerminalProgressRendererResolverLifecycleTest, PerformanceMonitorModuleTest, NestedTerminalProgressSessionRendererModuleTest, TerminalProgressRendererBehaviorTest, PerfStatsCommandTest | covered |
| MOD-TTL-02 | `TerminalInputStreamModule` | TerminalInputStreamModuleTest, ConsoleFooterCompositionTest | covered |
| MOD-TTL-03 | `CommandInputStreamModule` | CommandInputStreamModuleTest | covered |
| MOD-TTL-04 | `InterruptibleInputStreamModule` | InterruptibleInputStreamModuleTest, TerminalModuleTest | covered |
| MOD-TTL-05 | `SttyCommandExecutorModule` | SttyCommandExecutorModuleTest | covered |
| MOD-TTL-06 | `TerminalWidthProbeModule` | TerminalWidthProbeModuleTest (stubbed `SttyCommandExecutorModule`: valid parse, executor failure, malformed output, non-numeric and non-positive width rejections) | covered |

### 4.13 `tools/` misc

| ID | Class | Covering tests | Status |
| --- | --- | --- | --- |
| MOD-TOOL-01 | `EnvironmentModule` | EnvironmentModuleTest, RuntimeEnvironmentTest, ParseTest + referenced across env/builder/command tests | covered |
| MOD-TOOL-02 | `VaultServerAdapterModule` | VaultServerAdapterModuleTest (null/missing-arg guards, scripted connect/DNS/TLS/timeout failures, non-2xx, malformed JSON, missing [/data/data] characterization, X-Vault-Token header, ki-04 5-attempt retry count, ki-13 coordinate wipe + `/***` log redaction, no-JsonNode-retention), BackwardCompatibilityTest, VaultServerAdapterErrorPathTest | covered |

### 4.14 `tools/debugging/` core

| ID | Class | Covering tests | Status |
| --- | --- | --- | --- |
| MOD-DBG-01 | `LogOutputModule` | ProcessingResultTest, FileLoggingIntegrationTest, TerminalSessionCaptureControllerModuleTest, TerminalSessionCaptureDeadlockTest, TaskLogSessionControllerModuleTest, TerminalProgressModuleTest, TransientProgressFooterControllerModuleTest, PerformanceMonitorModuleTest, CoreBootstrapModuleTest, PerfMetricsPersistenceModuleTest | covered |
| MOD-DBG-02 | `ConsoleLogSinkModule` | ConsoleLogSinkModuleTest (stdout/stderr routing, LogStatus-passthrough overload, broken-console no-throw), ProcessingResultTest, OutputTest | covered |
| MOD-DBG-03 | `FileLogSinkModule` | FileLogSinkModuleTest, AsyncFileLogSinkModuleTest, FileLoggingIntegrationTest, TerminalSessionCaptureDeadlockTest | covered |
| MOD-DBG-04 | `FileLoggingControllerModule` | FileLoggingIntegrationTest, FileLoggingRebuildIntegrationTest, TerminalSessionCaptureDeadlockTest, LogAuditTargetResolverModuleTest, PerformanceMonitorModuleTest, ExecutionManagerModuleTest, ExecutionTaskLogSupportTest, CoreStarterModuleProgressTest, DebuggingStatusCommandTest, LogsAuditCommandTest, BuildModulesCommandTest, TerminalModuleTest, ShutdownControllerModuleTest, PerfMetricsPersistenceModuleTest | covered |
| MOD-DBG-05 | `TaskLogSessionControllerModule` | TaskLogSessionControllerModuleTest, FileLoggingIntegrationTest, ExecutionTaskLogSupportTest | covered |
| MOD-DBG-06 | `TerminalSessionCaptureControllerModule` | TerminalSessionCaptureControllerModuleTest, TerminalSessionCaptureDeadlockTest, TerminalProgressNestingTest | covered |

### 4.15 `tools/debugging/audit/`

| ID | Class | Covering tests | Status |
| --- | --- | --- | --- |
| MOD-AUD-01 | `LogAuditTargetResolverModule` | LogAuditTargetResolverModuleTest, LogsAuditCommandTest, FileLoggingRebuildIntegrationTest | covered |
| MOD-AUD-02 | `LogFileReaderModule` | LogFileReaderModuleTest | covered |
| MOD-AUD-03 | `LogLineParserModule` | LogLineParserModuleTest | covered |
| MOD-AUD-04 | `LogAuditStatisticsModule` | LogAuditStatisticsModuleTest, LogFileReaderModuleTest, LogsAuditCommandTest | covered |

### 4.16 `tools/network/`

| ID | Class | Covering tests | Status |
| --- | --- | --- | --- |
| MOD-NET-01 | `NetworkRequestSenderModule` | NetworkRequestSenderModuleTest (incl. fix-05 body-cap + ki-04 retry regressions), NetworkRequestFailureClassificationTest, NetworkBodyReaderErrorPathTest NetworkLoopbackFailureMatrixTest | covered |
| MOD-NET-02 | `HttpResponseBodyReaderModule` | NetworkRequestSenderModuleTest + NetworkRequestFailureClassificationTest (body-read window: size-limit, mid-body failure, stall paths — class exercised via sender, never named directly), NetworkBodyReaderErrorPathTest (direct run() Error-propagation leg) NetworkLoopbackFailureMatrixTest (real mid-body close leg) | covered |

### 4.17 `tools/performance/`

| ID | Class | Covering tests | Status |
| --- | --- | --- | --- |
| MOD-PERF-01 | `PerformanceMonitorModule` | PerformanceMonitorModuleTest | covered |
| MOD-PERF-02 | `PerformanceLineBuilderModule` | PerformanceLineBuilderModuleTest, PerformanceMonitorModuleTest, ConsoleFooterCompositionTest | covered |

### 4.18 `tools/progress/`

| ID | Class | Covering tests | Status |
| --- | --- | --- | --- |
| MOD-PRG-01 | `TerminalProgressControllerModule` | TerminalProgressControllerModuleTest, TerminalProgressNestingTest, TerminalProgressRunnerModuleTest, TerminalProgressModuleWiringTest, ModuleManagerRuntimeTest, CoreStarterModuleProgressTest, TerminalProgressCommandAdapterTest, ModuleManagerModuleTest | covered |
| MOD-PRG-02 | `TerminalProgressModule` | TerminalProgressModuleTest, TerminalProgressNestingTest, TerminalProgressRendererBehaviorTest | covered |
| MOD-PRG-03 | `TerminalProgressRunnerModule` | TerminalProgressRunnerModuleTest | covered |
| MOD-PRG-04 | `TerminalProgressDisplayControllerModule` | TerminalProgressDisplayControllerModuleTest, TerminalProgressNestingTest, TerminalProgressControllerModuleTest, NestedTerminalProgressSessionRendererModuleTest | covered |
| MOD-PRG-05 | `NestedTerminalProgressSessionRendererModule` | NestedTerminalProgressSessionRendererModuleTest, TerminalProgressNestingTest, TerminalProgressControllerModuleTest | covered |
| MOD-PRG-06 | `InteractiveTerminalProgressRendererModule` | TerminalProgressRendererBehaviorTest, NestedTerminalProgressSessionRendererModuleTest, ConsoleFooterCompositionTest, TerminalProgressRendererResolverLifecycleTest | covered |
| MOD-PRG-07 | `PreTerminalProgressRendererModule` | PreTerminalProgressRendererModuleTest, NestedTerminalProgressSessionRendererModuleTest, TerminalProgressNestingTest, TerminalProgressRendererResolverLifecycleTest | covered |
| MOD-PRG-08 | `SimpleTerminalProgressRendererModule` | TerminalProgressRendererBehaviorTest, NestedTerminalProgressSessionRendererModuleTest, TerminalProgressNestingTest, TerminalProgressRendererResolverLifecycleTest | covered |
| MOD-PRG-09 | `TerminalProgressRendererResolverModule` | TerminalProgressRendererResolverLifecycleTest, NestedTerminalProgressSessionRendererModuleTest | covered |
| MOD-PRG-10 | `TerminalProgressLineBuilderModule` | TerminalProgressLineBuilderModuleTest, TerminalProgressModuleTest, TerminalProgressNestingTest, TerminalProgressRunnerModuleTest, TerminalProgressRendererBehaviorTest, TerminalProgressControllerModuleTest, PreTerminalProgressRendererModuleTest, TransientProgressFooterControllerModuleTest, TerminalProgressModuleWiringTest, CoreStarterModuleProgressTest, ConsoleFooterCompositionTest, TerminalFooterLineValidatorTest, TerminalProgressCommandAdapterTest | covered |
| MOD-PRG-11 | `TransientProgressFooterControllerModule` | TransientProgressFooterControllerModuleTest, TerminalSessionCaptureControllerModuleTest | covered |

**MOD subtotal: 86 inventory rows — covered 86, partial 0, none 0.**

---

## 5. Env builders (13)

| ID | Class | Covering tests | Status |
| --- | --- | --- | --- |
| BLD-01 | `ModuleBuilderControllerModule` | ModuleBuilderControllerModuleTest, BuildModulesCommandTest, ExecutionModuleWiringTest | covered |
| BLD-02 | `MainModuleBuilder` | ModulesDefaultsTest, FlexibilityAndSecurityTest, ModulesNegativePathsTest (`testMainModuleRejectsUnparsableBoolean`) | covered |
| BLD-03 | `DebuggingModuleBuilder` | ModulesDefaultsTest, ModulesNegativePathsTest (`testDebuggingModuleRejectsUnparsableLong`, `testDebuggingModuleRejectsUnparsableBoolean`) | covered |
| BLD-04 | `FileLoggingModuleBuilder` | FileLoggingIntegrationTest, FileLoggingRebuildIntegrationTest, ModulesDefaultsTest (incl. mode-validation negatives) | covered |
| BLD-05 | `NetworkModuleBuilder` | ModulesDefaultsTest, ModulesNegativePathsTest (`testNetworkModuleRejectsUnparsablePort`, `testNetworkModuleRejectsOutOfRangePort`, `testNetworkModuleRejectsUnsupportedTlsVersion`, `testNetworkModuleRejectsSslEnabledWithoutKeystore`) | covered |
| BLD-06 | `VaultModuleBuilder` | ModulesDefaultsTest, ModulesNegativePathsTest (`testVaultModuleRejectsUnparsablePort`, `testVaultModuleRejectsUnsupportedProtocol`, `testVaultModuleRejectsEnabledWithoutHost`) | covered |
| BLD-07 | `ClientsModuleBuilder` | ModulesDefaultsTest (incl. negative retry-timing/retryable-stage/fallback-flag parse tests), HttpClientBuildersTest | covered |
| BLD-08 | `PerformanceModuleBuilder` | PerformanceModuleBuilderTest (7 tests) | covered |
| BLD-09 | `PerformanceTuningModuleBuilder` | PerformanceTuningModuleBuilderTest (13 tests) | covered |
| BLD-10 | `ExecutionModuleBuilder` | ExecutionModuleBuilderTest (13 tests) | covered |
| BLD-11 | `DefaultHttpClientBuilder` | HttpClientBuildersTest (`testDefaultHttpClientUsesConfiguredTlsVersionAndHostnameVerification`, `testDisabledDefaultHttpClientIsNotBuilt`) | covered |
| BLD-12 | `CustomHttpClientBuilder` | HttpClientBuildersTest (`testCustomHttpClientNotBuiltWhenModulesMissing`, `testCustomHttpClientNotBuiltWhenFlagDisabled`, `testCustomHttpClientNotBuiltWhenSslDisabled` — mat-08 guard-branch negatives), ModuleManager.setCustomHttpClient injections in CoreStarterModuleProgressTest, RebuildToolsCommandTest, NetworkSecretsLoaderModuleTest, ColdStartBootstrapTest | covered |
| BLD-13 | `TrustEveryOneHttpClientBuilder` | HttpClientBuildersTest (`testTrustEveryOneHttpClientUsesConfiguredTlsVersionAndDisablesHostnameVerification`) | covered |

**BLD subtotal: 13 rows — covered 13, partial 0, none 0.**

---

## 6. Terminal commands (28)

| Group | Class | Covering test | Status |
| --- | --- | --- | --- |
| main/ | `StartCommand` (`$ start`) | StartCommandTest (app-activity delegation, MainModule-flag fallback, unavailable-activation error path, exception non-propagation), TerminalModuleTest registration | covered |
| main/ | `StopCommand` (`$ stop`) | StopCommandTest (app-activity delegation with reason arg, MainModule-flag fallback, unavailable-deactivation error path, exception non-propagation), TerminalModuleTest registration | covered |
| main/ | `TerminateCommand` (`$ terminate`) | TerminateCommandTest (shutdown sequence runs with status 0 via recording ShutdownHandler, repeated call does not re-enter, handler exception isolated), TerminalModuleTest registration | covered |
| main/ | `InterruptCommand` (`$ interrupt`) | InterruptCommandTest (null-terminal guard, terminal delegation, terminal-exception non-propagation, no-active-command repeat safety, active-command interrupt via latch), TerminalModuleTest (`testInterruptCommandInterruptsActiveCommand`) | covered |
| main/ | `ClearCommand` (`$ clear`) | ClearCommandTest (ANSI fallback without terminal and without console controller, console-controller delegation, delegate-failure non-propagation), TerminalModuleTest registration | covered |
| main/ | `HelpCommand` (`$ help`) | HelpCommandTest | covered |
| main/ | `GcCommand` (`$ gc`) | GcCommandTest | covered |
| modules_secrets_management/ | `BuildModulesCommand` (`$ rb-modules`) | BuildModulesCommandTest | covered |
| modules_secrets_management/ | `EditEnvironmentVariableCommand` | EditEnvironmentVariableCommandTest | covered |
| modules_secrets_management/ | `EnvListCommand` | EnvListCommandTest | covered |
| modules_secrets_management/ | `EnvVarInspectCommand` | EnvVarInspectCommandTest | covered |
| modules_secrets_management/ | `LoadNetworkSecretsCommand` | LoadNetworkSecretsCommandTest | covered |
| modules_secrets_management/ | `RebuildToolsCommand` | RebuildToolsCommandTest | covered |
| modules_secrets_management/ | `RemoveSecretsCommand` | RemoveSecretsCommandTest | covered |
| status/ | `AllStatusCommand` | AllStatusCommandTest | covered |
| status/ | `MainStatusCommand` | MainStatusCommandTest | covered |
| status/ | `RuntimeStatusCommand` | RuntimeStatusCommandTest | covered |
| status/ | `AllSecretsStatusCommand` | AllSecretsStatusCommandTest | covered |
| status/ | `ClientsStatusCommand` | ClientsStatusCommandTest | covered |
| status/ | `DebuggingStatusCommand` | DebuggingStatusCommandTest | covered |
| status/ | `NetworkStatusCommand` | NetworkStatusCommandTest | covered |
| status/ | `VaultStatusCommand` | VaultStatusCommandTest | covered |
| status/ | `ExecutionStatusCommand` | ExecutionStatusCommandTest | covered |
| status/ | `ExecutionStatsCommand` | ExecutionStatsCommandTest | covered |
| status/ | `PerfStatsCommand` | PerfStatsCommandTest | covered |
| status/ | `LogsAuditCommand` | LogsAuditCommandTest | covered |
| status/ | `LogSessionsCommand` | LogSessionsCommandTest | covered |
| status/ | `AdditionalModulesStatsCommand` | AdditionalModulesStatsCommandTest | covered |

**Commands subtotal: 28 rows — covered 28, partial 0, none 0.**

---

## 7. Model / data-carrier types (44, grouped — no stable IDs in mat-02)

Data carriers are exercised transitively by the suites below; listed for completeness so mat-12's guarantees registry can cite payload coverage.

| Group | Types | Covering tests | Status |
| --- | --- | --- | --- |
| `execution/models/` (27) | `ActiveWorkloadRun`, `BatchDistributionMode`, `CycleRunOutcome`, `DataHandle`, `DataStrategyType`, `ExecutionCheckpoint`, `ExecutionCycle`, `ExecutionDefaults`, `ExecutionFailurePolicy`, `ExecutionLifecycleState`, `ExecutionMetricSeries`, `ExecutionMetricsSnapshot`, `ExecutionProfile`, `ExecutionStrategyType`, `ExecutionTask`, `ExecutionTimerSnapshot`, `ExecutionTimerStats`, `RegisteredWorkload`, `TaskRun`, `TaskRunOutcome`, `TaskRunResult`, `TaskRunState`, `TaskSchedulingMode`, `WorkloadOutcome`, `WorkloadRun`, `WorkloadRunResult`, `WorkloadStateSnapshot` | ExecutionEngineIntegrationTest, ExecutionManagerModuleTest, ExecutionWorkerPoolAndSchedulerTest, ExecutionStrategyAndSchedulersTest, ExecutionMetricsRegistryModuleTest, ExecutionProfileResolverModuleTest, CycleControllerModuleTest, LifecycleControllerModuleTest, DataStrategyModulesTest, TaskRunExecutionSupport*Test + status command tests | covered (transitive) |
| `modules/perf/models/` (17) | `AdaptiveDirective`, `AdaptiveDirectiveTarget`, `AdaptiveEvaluationResult`, `BufferPoolSample`, `CleanupPoint`, `GcEventSummary`, `GcPauseKind`, `GcRequestContext`, `GcRequestDecision`, `GcStatsSnapshot`, `MemoryPoolSample`, `MemoryPressureState`, `MemorySample`, `MetricTimerSnapshot`, `PerfSample`, `WorkloadMetricSnapshot`, `WorkloadPerformanceProfile` | WorkloadPerformanceProfileTest (dedicated), MemoryPressureMachineTest, GcControllerModuleTest, MemoryManagerModuleTest, AdaptivePolicyEngine*Test, PerfMetrics*Test, PerfStatsCommandTest | covered (transitive) |

---

## Summary

| Section | Rows | covered | partial | none |
| --- | --- | --- | --- | --- |
| 1. Interfaces (`interfaces/`) | 78 | 69 | 7 | 2 |
| 2. Engine SPI (`execution/spi/`) | 11 | 11 | 0 | 0 |
| 3. Core facade/key types | 11 | 11 | 0 | 0 |
| 4. Module implementations | 86 | 86 | 0 | 0 |
| 5. Env builders | 13 | 13 | 0 | 0 |
| 6. Terminal commands | 28 | 28 | 0 | 0 |
| 7. Model groups | 2 | 2 | 0 | 0 |
| **Total** | **229** | **220** | **7** | **2** |

100% of inventoried IDs appear above (mat-02 §1–§6 IDs; §7 models are ID-less groups per the inventory).

## Gap backlog (feeds mat-07 / mat-08 — explicit, not silent debt)

### `none` — zero test coverage (2 remaining; 2 closed by mat-07)

| ID | Item | Note |
| --- | --- | --- |
| IFC-EXE-04 | `LxSubtaskInt` | Consumer contract; no test references and no engine call site found. **mat-07 verdict: DEFERRED** — no core implementation or call site exists to test; the reserved/dead-API question is a doc/API decision for the parent, not a test gap. |
| IFC-EXE-10 | `LxBatchGeneratorInt` | Referenced only in a `BatchDistributionStrategyModule` comment. **mat-07 verdict: DEFERRED** — consumer-facing batch-pull contract with no core implementation or call site; batch distribution covered via `BatchDistributorInt`/strategy tests. |

Closed by mat-07 (2026-12-16): MOD-PRF-06 `ThreadAllocationProbeModule` → `ThreadAllocationProbeModuleTest`; MOD-TTL-06 `TerminalWidthProbeModule` → `TerminalWidthProbeModuleTest`.

### `partial` — thin/indirect coverage (7)

- **Contract markers/composites (7):** IFC-CFG-01 `LxConfigurableInt`, IFC-CFG-02 `LxExecutionConfigurationInt`, IFC-ENV-02 `LxDataLoadControllerInt`, IFC-ENV-04 `LxRemoteSecretsSourceInt`, IFC-LFC-01 `LxInitializableInt`, IFC-LFC-04 `LxExecutableInt`, IFC-LFC-07 `LxAppStarterInt` — exercised transitively; dedicated contract tests optional.
- **Loaders/adapters signature-only (0 remaining):** closed by mat-09b (2026-12-16) — MOD-LDR-01 → `DataLoadControllerModuleTest`, MOD-LDR-02 → `NetworkSecretsEnvLoaderModuleTest`, MOD-LDR-03 → `VaultSecretsEnvLoaderModuleTest`, MOD-TOOL-02 → `VaultServerAdapterModuleTest`; env-parse failure paths, missing-seed legs, scripted remote-fetch failures and ki-01/ki-04/ki-13 assertions covered.
- **Commands without dedicated tests (0 remaining):** closed by mat-09c (2026-12-16) — `StartCommandTest`, `StopCommandTest`, `TerminateCommandTest`, `InterruptCommandTest`, `ClearCommandTest` added under `terminal/available_commands/main/` covering dispatch effects, guard branches and exception non-propagation.
- **Builders without dedicated parse-failure tests (0 remaining):** closed by mat-08 (2026-12-16) — BLD-02/03/05/06 gained `ModulesNegativePathsTest` parse-failure legs; BLD-12 `CustomHttpClientBuilder` gained guard-branch negatives in `HttpClientBuildersTest`. Every `builders/env/*ModuleBuilder` now has ≥1 invalid/missing-env → error-result test (inventory 9/9 vs test count verified).
- **Registration/dispatch internals (0 remaining):** closed by mat-09c (2026-12-16) — MOD-SET-01 `CommandSetterModule` → `CommandSetterModuleTest` (null-terminal guards, all-28 placement, interrupt binding, idempotency, place-keeps-existing), MOD-DBG-02 `ConsoleLogSinkModule` → `ConsoleLogSinkModuleTest` (stream routing, status passthrough, broken-console leg).
- **Interfaces covered only via sole-impl tests:** counted in §1 partials above; impls themselves are `covered` in §4.

## Update notes

- Living artifact: when a feature gains/loses a test, update the row's "Covering tests" cell and status; keep IDs stable (rename cross-references live in `feature-inventory.md` §rename table).
- mat-05/mat-06 (coverage summary + test profiles) consume the `none`/`partial` rows above to pick tiered/slow tests; mat-07 closes the concurrency/lifecycle `partial`+`none` items; mat-08 owns the builder parse-failure sweep.
