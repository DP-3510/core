# Interfaces Reorganization — Role Classification Research

Repo: `/home/main/Projects/Repositories/own/sdks/core` (branch `dev`)
Package under review: `core/core/src/main/java/io/github/dp3510/core/interfaces/` — **79 files** (78 `Lx*Int` + `Processing.java`).

---

## 1. Full inventory (file → what it contracts)

| Interface | Contract (from key methods) |
|---|---|
| `LxAdaptiveDirectiveConsumerInt` | Callback: `onAdaptiveDirective(...)` — receives adaptive-perf directives. |
| `LxAdaptivePolicyInt` | `fetchActiveDirectives`, `registerDirectiveConsumer`, `isActive` — adaptive tuning policy engine. |
| `LxAppActivityInt` | `isAppActive`, `subscribe`, `unsubscribe`, `requestDeactivation/Activation` — app active/idle state controller. |
| `LxAppActivityListenerInt` | `onAppActivityChanged(...)` — app-activity event listener. |
| `LxAppStarterInt` | `void processing()` — layer starter entry point (L0/L1/L2 starters). |
| `LxBatchConfigurationInt` | `getBatchSize`, `getMaxBatchesPerCycle`, `getBatchDistributionMode`, `validate` — batch config. |
| `LxBatchGeneratorInt` | `hasNextBatch`, `fetchNextBatch` — produces work batches per cycle. |
| `LxBuildableInt<T>` | `ProcessingResult<T> build()` — generic builder contract. |
| `LxCancellationCheckpointInt` | `onCheckpoint(...)` — cancellation checkpoint callback. |
| `LxCancellationConfigurationInt` | `getCheckpointIntervalMillis`, `isCancellationEnabled`, `getShutdownTimeoutMillis` — cancellation config. |
| `LxCancellationTokenInt` | `isCancellationRequested`, `requestCancellation`, `registerCheckpoint`, `awaitCheckpoint`, `getParentToken` — cooperative cancellation token. |
| `LxCommandControllerInt` | `startCommand`, `interruptActiveCommand`, `writeCommandInput`, `waitForActiveCommand` — command process controller (interactive input). |
| `LxCommandInt` | `processing()`, default `execute()`; extends `LxExecutableInt` — terminal command. |
| `LxConcurrencyConfigurationInt` | `getMaxParallelTasks/Subtasks`, `getPreferredWorkerCount` — concurrency config. |
| `LxConfigurableInt` | **Empty marker interface.** |
| `LxCycleConfigurationInt` | `getMaxCycles`, `getCycleIntervalMillis`, `getTerminationCondition` — cycle config. |
| `LxCycleProcessorInt` | `processCycle(...)` — per-cycle work execution. |
| `LxCycleTerminationConditionInt` | `shouldTerminate(...)` — cycle stop predicate. |
| `LxDataConfigurationInt` | `getDataStrategy`, `getSource`, `isReloadPerTask/Cycle` — data-source config. |
| `LxDataHandleInt` | `getPartitionCount`, `fetchPartition`, `isReloadRequired` — handle to prepared dataset. |
| `LxDataLoadControllerInt` | `loadEnvData`, `loadRemoteData`, `loadEnvSecrets`, `loadRemoteSecrets` — env/remote loading orchestration. |
| `LxDataSourceInt` | `load`, `reload`, `copyData`, `validateSource` — consumer-implemented dataset source. |
| `LxDataStrategyInt` | `prepareSharedData`, `prepareTaskData`, `releaseData` — dataset preparation strategy. |
| `LxEnvironmentInt` | `get`, `isSet`, `parseString/Int/Port/Long/Boolean/CharArray`, `with/withAll`, `asMap`, overrides — env-var access/parsing. |
| `LxExecutableInt` | `ProcessingResult<Boolean> execute()` — generic executable. |
| `LxExecutionCheckpointInt` | `getCheckpointType`, `getCheckpointIndex`, `getPayload` — checkpoint data. |
| `LxExecutionConfigurationInt` | Aggregates `getBatch/Concurrency/Data/Cycle/Resource/Cancellation` configs — root execution config. |
| `LxExecutionContextInt` | extends `LxWorkloadContextInt`; `getTaskId`, `getProfile`, `getTaskProgress`, `getCurrentCycle`, checkpoint save/fetch — per-task run context. |
| `LxExecutionCycleInt` | `getCycleIndex`, `getData`, `getCheckpoint`, `requestEarlyTermination` — one cycle of a task run. |
| `LxExecutionListenerInt` | `onTaskRunFinished`, `onWorkloadFinished` — run-completion listener. |
| `LxExecutionManagerInt` | `registerWorkload`, `runWorkload(Sync)`, `requestWorkloadCancellation`, `requestGlobalShutdown`, `fetchWorkloadStates`, `awaitTermination`, `addRunListener` — engine facade. |
| `LxExecutionMetricsInt` | `incrementCounter`, `recordDurationNanos`, `setGauge` — metrics recorder. |
| `LxExecutionProfileInt` | Flattened resolved view of all config knobs (28 getters) — resolved execution profile. |
| `LxGcMonitoringInt` | `fetchGcStatsSnapshot`, `evaluateGcRequest`, `isExplicitGcDisabled` — GC monitor. |
| `LxInitializableInt` | `initialize()` — init lifecycle. |
| `LxInterruptibleCommandInt` | extends `LxCommandInt`; `interrupt()` — interruptible command. |
| `LxLogAuditTargetResolverInt` | `resolveRunDirectory`, `selectLogFiles`, `listAuditableSessions`, `resolveDateSessionDirectory` — log audit file selection. |
| `LxLogAuditVisitorInt` | `visit`, `visitUnparsable` — log-audit entry visitor. |
| `LxLogFileReaderInt` | `processing(...)` — reads/parses a log file. |
| `LxLogLineParserInt` | `processing(...) → LogEntry` — parses one log line. |
| `LxLogSinkInt` | `print(output, errorStream)` — log output sink. |
| `LxLoggerInt` | `print(...)` overloads, `printCommandOutput`, `setSink/setFileSink` — logger. |
| `LxMemoryManagementInt` | `fetchPressureState`, `beginScope/endScope`, `requestCleanup`, `registerTempResource`, `sweepTempResources` — memory manager. |
| `LxMetricsLineBuilderInt` | `build() → TerminalFooterLine` — builds footer metrics line. |
| `LxMetricsRowProviderInt` | `fetchMetricsRow() → TerminalFooterLine` — supplies a footer row. |
| `LxModuleBuilderControllerInt` | `buildLxModules`, `buildLxTools` — module-build orchestration. |
| `LxModuleFactoryInt<T>` | `create()` — module factory. |
| `LxModuleRegistryInt` | `add/replace/get/remove/exist/requireModule` (typed + keyed), `getBuilderRegistry`, `getModuleFactoryRegistry`, `storeModule` — module registry. |
| `LxNetworkClientInt` | `trySend(...) → HttpResponse<T>` (×2) — HTTP client. |
| `LxNonInteractiveCommandInt` | extends `LxCommandInt`, no extra methods — marker for non-interactive commands. |
| `LxPerfMetricsInt` | `registerWorkloadProfile`, `recordTaskLifecycle`, `recordElements`, `recordWorkerAllocation`, `closeScope` — perf metrics recorder. |
| `LxPerfModuleInt` | extends Startable/Stoppable; getters for MemoryManagement/GcMonitoring/AdaptivePolicy/PerfMetrics/Constraints — perf module facade. |
| `LxPerformanceConstraintsInt` | `getMaxWorkerThreads`, `getMaxRealCores`, `getReservedCores`, `getDefaultWorkerPriority` — perf constraints config. |
| `LxPerformanceMonitorInt` | extends Startable/Stoppable/`LxMetricsRowProviderInt`; `isActive` — perf monitor. |
| `LxProcessingInt` | `void processing()` — base "entry method" contract. |
| `LxProgressContextualCompletionInt` | `complete/completeInterrupted/completeFailed → TerminalProgressState` — contextual progress completion. |
| `LxProgressControllerInt` | `startProgress`, `startStepProgress` (overloads), `hasActiveProgress`, `fetchActiveState(s)` — progress-bar controller. |
| `LxProgressSessionInt` | `updatePercent`, `updateSteps`, `advanceStep(s)`, `markInterrupted`, `complete*`, `fetchState` — one progress bar session. |
| `LxProgressTaskInt` | `processing(...) → ProcessingResult<Boolean>` — runnable task under a progress bar. |
| `LxRemoteSecretsSourceInt` | `fetchSecrets(...) → JsonNode` — remote secrets provider. |
| `LxResourceConfigurationInt` | `getMaxHeapPercent`, `getMaxDirectMemoryMb`, `getCpuShare`, `isGcPressureAdaptive` — resource config. |
| `LxSecretStoreInt` | `put/exist/get/remove/keySet/clear/use/useAndClear` (+ nested `SecretAction`) — secret store. |
| `LxStartableInt` | `start()` — start lifecycle. |
| `LxStoppableInt` | `stop()` — stop lifecycle. |
| `LxSubtaskInt` | `getSubtaskId`, `processSubtask` — unit of work inside a task. |
| `LxTaskConfigurationInt` | extends `LxExecutionConfigurationInt`; `getRequestedExecutionStrategy` — task config. |
| `LxTaskInt` | `getTaskId`, `getConfiguration`, `validate` — task definition. |
| `LxTaskProcessorInt` | `processTask(...)` — task work execution (dispatched by engine). |
| `LxTerminalInt` | `fetch/place/replace/remove/invokeCommand`, `interruptActiveCommand`, `fetchTerminalEnabled` — terminal command registry. |
| `LxTerminalLeaseOwnerInt` | `isLeaseOwnerAlive()` — terminal lease ownership check. |
| `LxTerminalProgressBlockRendererInt` | extends renderer; `renderFooterBlock`, `clearFooterBlock` — footer-block renderer. |
| `LxTerminalProgressRendererInt` | `render`, `commitFinal`, `isLive`, `fetchTerminalWidth/RendererName` — progress bar renderer. |
| `LxTerminalProgressRendererResolverInt` | `processing() → LxTerminalProgressRendererInt` — picks the right renderer. |
| `LxWorkloadConfigurationInt` | extends `LxExecutionConfigurationInt` — workload-level config. |
| `LxWorkloadContextInt` | `getWorkloadId`, cancellation tokens, `getMetrics`, `getWorkloadProgress`, `getConfiguration`, `requestWorkloadTermination` — workload run context. |
| `LxWorkloadInt` | `getWorkloadId/Name`, `fetchTasks`, `getConfiguration`, `validate` — workload definition. |
| `LxWorkloadPerformanceProfileInt` | workload/task id, requested batch/concurrency/priority, memory budget, metric labels — perf profile descriptor. |
| `Processing` | extends `LxProcessingInt` — **legacy/back-compat alias** (see `BackwardCompatibilityTest.java`). |

## 2. Role classification (primary → secondary)

- **Lifecycle**: LxStartableInt, LxStoppableInt, LxInitializableInt, LxAppStarterInt, LxProcessingInt, Processing (alias), LxExecutableInt, LxAppActivityInt (secondary: controller), LxAppActivityListenerInt (secondary: listener — keep beside its source).
- **Configuration** (incl. marker): all `Lx*ConfigurationInt` contracts + `LxConfigurableInt` (empty marker — USER DECISION 2026-12-16: placed in `configuration`, not `lifecycle`).
- **Commands**: LxCommandInt, LxInterruptibleCommandInt, LxNonInteractiveCommandInt, LxCommandControllerInt (secondary: controller).
- **Terminal/progress UI**: LxTerminalInt, LxTerminalLeaseOwnerInt, LxTerminalProgressRendererInt, LxTerminalProgressBlockRendererInt, LxTerminalProgressRendererResolverInt, LxMetricsLineBuilderInt, LxMetricsRowProviderInt (both render `TerminalFooterLine`), LxProgressControllerInt, LxProgressSessionInt, LxProgressTaskInt, LxProgressContextualCompletionInt.
- **Logging**: LxLoggerInt, LxLogSinkInt, LxLogLineParserInt, LxLogFileReaderInt, LxLogAuditVisitorInt, LxLogAuditTargetResolverInt.
- **Execution engine**: LxExecutionManagerInt, LxExecutionContextInt, LxWorkloadContextInt, LxExecutionCycleInt, LxExecutionListenerInt, LxExecutionMetricsInt, LxExecutionProfileInt (secondary: configuration — it's the resolved config view), LxExecutionCheckpointInt, LxWorkloadInt, LxTaskInt, LxSubtaskInt, LxTaskProcessorInt, LxCycleProcessorInt, LxCycleTerminationConditionInt, LxBatchGeneratorInt, LxCancellationTokenInt, LxCancellationCheckpointInt, LxDataSourceInt, LxDataHandleInt, LxDataStrategyInt.
- **Configuration**: LxExecutionConfigurationInt, LxWorkloadConfigurationInt, LxTaskConfigurationInt, LxBatchConfigurationInt, LxConcurrencyConfigurationInt, LxCycleConfigurationInt, LxDataConfigurationInt, LxResourceConfigurationInt, LxCancellationConfigurationInt.
- **Performance/monitoring**: LxPerfModuleInt, LxPerfMetricsInt, LxPerformanceMonitorInt, LxPerformanceConstraintsInt, LxMemoryManagementInt, LxGcMonitoringInt, LxAdaptivePolicyInt, LxAdaptiveDirectiveConsumerInt, LxWorkloadPerformanceProfileInt (secondary: configuration).
- **Module wiring**: LxModuleRegistryInt, LxModuleFactoryInt, LxModuleBuilderControllerInt, LxBuildableInt.
- **Environment/secrets**: LxEnvironmentInt, LxSecretStoreInt, LxRemoteSecretsSourceInt, LxDataLoadControllerInt (loads env data + secrets).
- **Network**: LxNetworkClientInt.

## 3. Proposed subpackage map

All names are single lowercase words or established repo-style names (`available_commands`, `modules_secrets_management` exist; `execution`, `terminal`, `tools/progress` already exist as class packages, so these names mirror the main tree).

| Subpackage | Justification |
|---|---|
| `interfaces.lifecycle` | Mirrors `core/lifecycle/` package; holds start/stop/init/app-starter/app-activity contracts. Also holds the `processing()` base contracts since every starter/command builds on them. |
| `interfaces.commands` | Role name "Command" is a first-class suffix; the `Lx*CommandInt` family + `LxCommandControllerInt` is a tight cluster. |
| `interfaces.terminal` | Mirrors `core/terminal/`; terminal registry, lease, progress renderers, footer metrics rows (they produce `TerminalFooterLine`). |
| `interfaces.progress` | Mirrors `core/tools/progress/`; progress session/controller/task contracts are a distinct subsystem consumed by execution, separate from rendering. |
| `interfaces.logging` | Logging sinks/logger/audit/parser; implemented under `core/tools/debugging/` + `FileLogging` modules. |
| `interfaces.execution` | Mirrors `core/execution/`; the workload/task/cycle/cancellation/data-strategy engine contracts — the largest cluster (20). |
| `interfaces.configuration` | Role suffix "Configuration(s)"; all `Lx*ConfigurationInt` contracts aggregated by `LxExecutionConfigurationInt`. |
| `interfaces.performance` | Mirrors `core/modules/perf/` + `tools/performance/`; perf module, metrics, memory/GC, adaptive policy. |
| `interfaces.modules` | Module registry/factory/builder wiring; mirrors `ModuleManager`/`builders` concern. |
| `interfaces.environment` | Env-var access + secret stores + env/remote data loaders — all "provision configuration/secrets into the runtime". (Alt: split `interfaces.secrets` for the 3 secret interfaces.) |
| `interfaces.network` | Mirrors `core/tools/network/`; single file today but a clear domain seam (`LxNetworkClientInt` is the HTTP abstraction). |

That's 11 subpackages. To hit ≤10, either fold `interfaces.network` into `interfaces.environment` (less clean), or fold `interfaces.commands` into `interfaces.terminal` (defensible: `LxTerminalInt` references `LxCommandInt`; commands are a terminal concern). Recommendation: keep 11 — commands are implemented across every downstream layer, not just terminal internals.

**Complete mapping table (all 79 files):**

| Interface | Subpackage |
|---|---|
| LxStartableInt | `interfaces.lifecycle` |
| LxStoppableInt | `interfaces.lifecycle` |
| LxInitializableInt | `interfaces.lifecycle` |
| LxAppStarterInt | `interfaces.lifecycle` |
| LxProcessingInt | `interfaces.lifecycle` |
| Processing | `interfaces.lifecycle` |
| LxExecutableInt | `interfaces.lifecycle` |
| LxAppActivityInt | `interfaces.lifecycle` |
| LxAppActivityListenerInt | `interfaces.lifecycle` |
| LxConfigurableInt | `interfaces.configuration` |
| LxCommandInt | `interfaces.commands` |
| LxInterruptibleCommandInt | `interfaces.commands` |
| LxNonInteractiveCommandInt | `interfaces.commands` |
| LxCommandControllerInt | `interfaces.commands` |
| LxTerminalInt | `interfaces.terminal` |
| LxTerminalLeaseOwnerInt | `interfaces.terminal` |
| LxTerminalProgressRendererInt | `interfaces.terminal` |
| LxTerminalProgressBlockRendererInt | `interfaces.terminal` |
| LxTerminalProgressRendererResolverInt | `interfaces.terminal` |
| LxMetricsLineBuilderInt | `interfaces.terminal` |
| LxMetricsRowProviderInt | `interfaces.terminal` |
| LxProgressControllerInt | `interfaces.progress` |
| LxProgressSessionInt | `interfaces.progress` |
| LxProgressTaskInt | `interfaces.progress` |
| LxProgressContextualCompletionInt | `interfaces.progress` |
| LxLoggerInt | `interfaces.logging` |
| LxLogSinkInt | `interfaces.logging` |
| LxLogLineParserInt | `interfaces.logging` |
| LxLogFileReaderInt | `interfaces.logging` |
| LxLogAuditVisitorInt | `interfaces.logging` |
| LxLogAuditTargetResolverInt | `interfaces.logging` |
| LxExecutionManagerInt | `interfaces.execution` |
| LxExecutionContextInt | `interfaces.execution` |
| LxWorkloadContextInt | `interfaces.execution` |
| LxExecutionCycleInt | `interfaces.execution` |
| LxExecutionListenerInt | `interfaces.execution` |
| LxExecutionMetricsInt | `interfaces.execution` |
| LxExecutionProfileInt | `interfaces.execution` |
| LxExecutionCheckpointInt | `interfaces.execution` |
| LxWorkloadInt | `interfaces.execution` |
| LxTaskInt | `interfaces.execution` |
| LxSubtaskInt | `interfaces.execution` |
| LxTaskProcessorInt | `interfaces.execution` |
| LxCycleProcessorInt | `interfaces.execution` |
| LxCycleTerminationConditionInt | `interfaces.execution` |
| LxBatchGeneratorInt | `interfaces.execution` |
| LxCancellationTokenInt | `interfaces.execution` |
| LxCancellationCheckpointInt | `interfaces.execution` |
| LxDataSourceInt | `interfaces.execution` |
| LxDataHandleInt | `interfaces.execution` |
| LxDataStrategyInt | `interfaces.execution` |
| LxExecutionConfigurationInt | `interfaces.configuration` |
| LxWorkloadConfigurationInt | `interfaces.configuration` |
| LxTaskConfigurationInt | `interfaces.configuration` |
| LxBatchConfigurationInt | `interfaces.configuration` |
| LxConcurrencyConfigurationInt | `interfaces.configuration` |
| LxCycleConfigurationInt | `interfaces.configuration` |
| LxDataConfigurationInt | `interfaces.configuration` |
| LxResourceConfigurationInt | `interfaces.configuration` |
| LxCancellationConfigurationInt | `interfaces.configuration` |
| LxPerfModuleInt | `interfaces.performance` |
| LxPerfMetricsInt | `interfaces.performance` |
| LxPerformanceMonitorInt | `interfaces.performance` |
| LxPerformanceConstraintsInt | `interfaces.performance` |
| LxMemoryManagementInt | `interfaces.performance` |
| LxGcMonitoringInt | `interfaces.performance` |
| LxAdaptivePolicyInt | `interfaces.performance` |
| LxAdaptiveDirectiveConsumerInt | `interfaces.performance` |
| LxWorkloadPerformanceProfileInt | `interfaces.performance` |
| LxModuleRegistryInt | `interfaces.modules` |
| LxModuleFactoryInt | `interfaces.modules` |
| LxModuleBuilderControllerInt | `interfaces.modules` |
| LxBuildableInt | `interfaces.modules` |
| LxEnvironmentInt | `interfaces.environment` |
| LxSecretStoreInt | `interfaces.environment` |
| LxRemoteSecretsSourceInt | `interfaces.environment` |
| LxDataLoadControllerInt | `interfaces.environment` |
| LxNetworkClientInt | `interfaces.network` |

## 4. Dependency sanity check

- **No `import io.github.dp3510.core.interfaces.*` inside the package** — all cross-references are unqualified same-package names. After the split the moved files will need new imports; this is mechanical.
- **Cross-group references that will become cross-package imports:**
  - `commands → lifecycle`: `LxCommandInt extends LxExecutableInt`.
  - `terminal → commands`: `LxTerminalInt.fetchCommand/invokeCommand` use `LxCommandInt`. (If you merge commands into terminal, this disappears.)
  - `terminal → progress`: `LxTerminalProgressRendererResolverInt` returns `LxTerminalProgressRendererInt` (same pkg); `LxProgressContextualCompletionInt`/`Session`/`Controller` use model `TerminalProgressState` (not an interface).
  - `execution → configuration`: `LxExecutionConfigurationInt` aggregates the 6 sub-configs; `LxTaskConfigurationInt`/`LxWorkloadConfigurationInt` extend it; `LxTaskInt`/`LxWorkloadInt`/`LxWorkloadContextInt` return config types; `LxCycleConfigurationInt.getTerminationCondition()` returns `LxCycleTerminationConditionInt` (configuration → execution direction too). These two packages are mutually referential — that argues for keeping them as the two biggest, clearly-bounded packages rather than trying to split further.
  - `execution → progress`: `LxWorkloadContextInt.getWorkloadProgress`, `LxExecutionContextInt.getTaskProgress` return `LxProgressSessionInt`.
  - `performance → lifecycle` + `terminal`: `LxPerfModuleInt`/`LxPerformanceMonitorInt` extend `LxStartableInt`/`LxStoppableInt`; `LxPerformanceMonitorInt` extends `LxMetricsRowProviderInt` (terminal).
  - `lifecycle` self-contained: `Processing extends LxProcessingInt` — keep both together.
  - `environment` self-contained: `LxEnvironmentInt.with()` returns itself.
- **No cycles possible** (Java packages don't cycle; interface inheritance is acyclic). The densest coupling is `execution ↔ configuration`; if a single-package execution+config grouping were preferred it would be ~29 files — kept split because `*ConfigurationInt` is a clean role seam and matches the "Configurations" suffix convention.
- **References to non-interface classes**: interfaces already reference models/enums outside the package (`TerminalProgressState`, `TerminalFooterLine`, `AdaptiveDirective`, `GcStatsSnapshot`, `MemoryPressureState`, `MemorySample`, `GcRequestDecision`, `LogEntry`, `LogAuditSessionInfo`, `WorkloadStateSnapshot`, `DataStrategyType`, `BatchDistributionMode`, `TaskSchedulingMode`, `ExecutionStrategyType`, `BuilderRegistry`, `ModuleFactoryRegistry`, `HttpResponse`). Those imports are unaffected by the move.

## 5. Importer census (blast radius)

- **Total files importing `io.github.dp3510.core.interfaces.*`: 221 files, 672 import lines.**
  - `core/src/main`: **146 files**
  - `core/src/test`: **70 files**
  - `expl/consumer-maven` example: 1 file (`TerminalProgressExample.java`)
  - `docs/`: 4 markdown files with literal `import io.github.dp3510.core.interfaces.*` snippets (`docs/2.0.0/execution/examples/minimal-workload.md` 10×, `docs/2.0.0/integration/interfaces.md` 2×, `docs/2.0.0/network/README.md`, `docs/2.0.0/getting-started.md`).
- **Top importing packages (src/main):**
  - `core/execution/` (~25 files; `ExecutionManagerModule` 14 imports, `CycleControllerModule` 13, `ExecutionProfileResolverModule` 15, models + schedulers + data strategies) — heaviest blast zone.
  - `core/terminal/` incl. `available_commands/{main,status,modules_secrets_management}` (~25 files, mostly `LxCommandInt` + `LxEnvironmentInt`/`LxSecretStoreInt`).
  - `core/tools/` — `progress` (11), `debugging` + `debugging/audit` (10), `network`, `performance`, `adapters`.
  - `core/modules/perf/` (~10 files) + `core/modules/*Module.java` (7 one-liners implementing `LxProcessingInt`).
  - `core/core/` (`ModuleManager` alone has 13 interface imports), `core/builders/` (`ModuleBuilderControllerModule` 10, env module builders, http client builders), `core/loaders/`, `core/setters/`, `core/processing/`, `core/lifecycle/`, `core/secrets/`.
  - `core/execution/spi/` — note there are already **non-Lx interfaces living outside the interfaces package** (`ConfigurationResolverInt`, `TaskSchedulerInt`, `ExecutionSchedulerInt`, `CycleControllerInt`, `ExecutionStrategyInt`); they import the flat package and are unaffected by moves.
- **Heaviest test files**: `ExecutionEngineIntegrationTest` (23), `ExecutionManagerModuleTest` (21), `CycleControllerModuleTest` (20), `ExecutionStrategyAndSchedulersTest` (16), `ExecutionProfileResolverModuleTest` (14), `TaskRunExecutionSupportCancellationTest` (13), `DataStrategyModulesTest` (12).

## 6. Edge cases

- **`Processing.java`**: `public interface Processing extends LxProcessingInt` — a back-compat alias (see `BackwardCompatibilityTest`, `PublicCoordinatesTest`). Keep it next to `LxProcessingInt` in `interfaces.lifecycle`; do NOT move it alone. ⚠️ Check `PublicCoordinatesTest` — it may assert the exact package `io.github.dp3510.core.interfaces` for public API coordinates; update the test expectations.
- **Marker/empty interfaces**: `LxConfigurableInt` (literally empty body) and `LxNonInteractiveCommandInt` (no extra methods) are markers. `LxConfigurableInt` resolved by user decision 2026-12-16 → `interfaces.configuration`.
- **No `@Deprecated` interfaces** found.
- **No reflection/ServiceLoader usage**: zero hits for `Class.forName`, `ServiceLoader`, or string-qualified `core.interfaces` references in Java or non-Java sources. The only string references are the 4 docs `.md` files above (code snippets to update) and `expl/consumer-maven` example.
- **Interface-internal nested type**: `LxSecretStoreInt.SecretAction` — moves with its parent, no issue.
- **Files referencing the package by directory** (e.g. JPMS `module-info.java`, `exports`): none found (no `module-info` in repo — worth a final `find` confirm by the implementer).
- **Ordering note for the move**: because interfaces cross-reference each other by simple name, every moved file needs new imports for siblings that land in other subpackages — a single `git mv` + scripted import rewrite per subpackage, then fix compile errors, is the safest sequence. Update the 4 docs files and `expl/consumer-maven/TerminalProgressExample.java` in the same change.
