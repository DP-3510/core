# Migration guide — `1.5.x` → `2.0.0`

This guide is the breaking-change reference for consumers upgrading core from the
`1.5.x` line (`1.5.1-beta-01-SNAPSHOT` and earlier) to `2.0.0`.

## Status and scope

- `2.0.0` is published on Maven Central as `io.github.dp-3510:core:2.0.0` — consumers can declare
  it as a normal dependency.
- **There is no backward compatibility.** Every rename, package move, signature change, and removed API
  listed below is final for the `2.0.0` line: old names do not exist, no deprecation shims or dual
  packages are provided, and already-compiled `1.5.x` bytecode does not link against `2.0.0`.
- The migration is core-only. The SDK and infra-plane coordinate, package, dependency, and Spring
  migration work belongs to their own initiatives; see their repositories' docs.
- The Maven coordinate did **not** change in this release: consumers already on
  `io.github.dp-3510:core` keep the same `groupId`/`artifactId` and only bump `<version>`. The Java
  package root `io.github.dp3510.core` also did not change — but many **sub-packages, class names,
  method names, variables, and terminal commands did**. Appendix A covers consumers still
  on the pre-`1.5.x` legacy `core.*` / `DP-3510-frameworks:core` line, which must apply **both**
  migrations.

## Compatibility matrix

| Line | Maven coordinate | Java package root | Consumer effect |
| --- | --- | --- | --- |
| `1.5.x` | `io.github.dp-3510:core:1.5.1-beta-01-SNAPSHOT` | `io.github.dp3510.core.*` | Source/binary identity of the previous line; not compatible with `2.0.0`. |
| `2.0.0` | `io.github.dp-3510:core:2.0.0` | `io.github.dp3510.core.*` | Same coordinate and root package; requires version bump, import/package rewrites, var and command updates, and recompilation. |
| Pre-`1.5.x` legacy | `DP-3510-frameworks:core` | `core.*` | Legacy source/binary identity; requires the Appendix A coordinate migration **and** this guide. |

## 1. Version and dependency changes

| Area | `1.5.x` | `2.0.0` | Migration consequence |
| --- | --- | --- | --- |
| Version | `1.5.1-beta-01-SNAPSHOT` | `2.0.0` | Bump `<version>` in the consumer POM; coordinate unchanged. `CoreVersion`/`MainModule.CORE_VERSION` flow from the filtered `core-version.properties`, no code change needed. |
| Java | Java 21 (build enforces `[21,)`) | Java 27 (build enforces `[27,)`) | Core bytecode is class-file version 71 — a Java 27-or-newer runtime is required, or the bundled jlink runtime image (§12). |
| Spring Boot | Boot BOM `4.2.0` | unchanged | `SslSetterModule` is compiled against Boot 4 packages; Boot 3 consumers remain incompatible with this surface. |
| Jackson | `tools.jackson.core:jackson-databind`, effective `3.3.1` via the imported `tools.jackson:jackson-bom:3.3.1` (listed before the Spring Boot BOM, so it wins) | unchanged | `ObjectMapper`/`JsonNode` coupling points are still Jackson 3 types, not Jackson 2. |
| JUnit | `junit-jupiter` `6.1.3`, test scope | unchanged | Affects consumer test alignment only. |

Because the dependency generation is unchanged, a `1.5.x` consumer does **not** need to realign Spring
Boot or Jackson — but the JDK floor moved to 27 (§12), so the runtime JDK **does** need realignment.
**Consumer compatibility floor (API-M4).** `2.0.0` hard-requires three platform generations
(unchanged from `1.5.x`, but absolute for any consumer) — there is no fallback:

- **Java 27+** — bytecode is compiled with `maven.compiler.release=27` (class-file version 71);
  runtimes older than Java 27 cannot load it. Consumers pinned to JDK 21–26 can instead run on the
  bundled jlink runtime image (§12).
- **Jackson 3** (`tools.jackson.core:jackson-databind`, BOM `tools.jackson:jackson-bom:3.3.1`) —
  every `ObjectMapper`/`JsonNode`/`JsonFactory` type in the public surface is a Jackson 3 type.
  Jackson 2 (`com.fasterxml.jackson`) artifacts are **not** compatible; consumers must migrate
  their own Jackson usage or run both major lines side by side deliberately.
- **Spring Boot 4** — `SslSetterModule` and the Boot-facing surface are compiled against Boot 4
  packages (`org.springframework.boot.web.server.*`, `tools.jackson`-aligned Boot starters).
  Spring Boot 3 consumers cannot use that surface; run Boot 4 or omit the Boot integration.

Align the consumer POM with all three before upgrading the core artifact.

## 2. Package moves

| Old package (`1.5.x`) | New package (`2.0.0`) | Contents |
| --- | --- | --- |
| `io.github.dp3510.core.main` | `io.github.dp3510.core.core` | `ModuleManager`, `CoreStarterModule`, `CoreBootstrapModule`, `CoreRuntimeStatus`, `CoreVersion` (the `main/` directory was emptied and removed). |
| `io.github.dp3510.core.configs` | `io.github.dp3510.core.modules` | The seven module configuration POJOs (`XModule` classes). |
| `io.github.dp3510.core.builders.env.configurations` | `io.github.dp3510.core.builders.variables.modules` | The seven `XModuleBuilder` classes. |
| `io.github.dp3510.core.terminal.available_commands.configurations_secrets_managment` | `io.github.dp3510.core.terminal.available_commands.modules_secrets_management` | Module/secrets management commands (spelling corrected: `managment` → `management`). |
| `io.github.dp3510.core.tools.other` | `io.github.dp3510.core.tools.network` | Network adapter classes (`NetworkRequestSenderModule`, `HttpResponseBodyReaderModule`, `BufferedHttpResponse`, `NetworkRequestStage`). |
| *(new)* | `io.github.dp3510.core.execution` (+ `.models`, `.spi`) | Execution engine modules, models, and internal SPI contracts. |
| *(new)* | `io.github.dp3510.core.modules.perf` (+ `.models`) | perf-module implementation (`PerfCoordinatorModule`, `MemoryManagerModule`, `GcControllerModule`, `AdaptivePolicyEngineModule`, `PerfMetricsRegistryModule`, …). |
| *(new)* | `io.github.dp3510.core.core` | Composition-root modules and registries: `ModuleManagerModule`, `BuilderRegistry`, `ModuleFactoryRegistry`. |

Every other package keeps its path; only the class names inside changed (next section).

## 3. Class and type renames

The `2.0.0` module-orientation refactor renamed nearly every service class to the `Module` suffix
and every configuration POJO from `XConfigurations` to `XModule`. The tables below are the complete
rename inventory; test classes mirror the same renames (`XTest` → `XModuleTest`).

### 3.1 Configuration POJOs and builders

| `1.5.x` | `2.0.0` |
| --- | --- |
| `configs.MainConfigurations` | `modules.MainModule` |
| `configs.DebuggingConfigurations` | `modules.DebuggingModule` |
| `configs.FileLoggingConfigurations` | `modules.FileLoggingModule` |
| `configs.NetworkConfigurations` | `modules.NetworkModule` |
| `configs.VaultConfigurations` | `modules.VaultModule` |
| `configs.ClientsConfigurations` | `modules.ClientsModule` |
| `configs.PerformanceConfigurations` | `modules.PerformanceModule` |
| `builders.env.configurations.MainConfigurationsBuilder` | `builders.variables.modules.MainModuleBuilder` |
| `builders.env.configurations.DebuggingConfigurationsBuilder` | `builders.variables.modules.DebuggingModuleBuilder` |
| `builders.env.configurations.FileLoggingConfigurationsBuilder` | `builders.variables.modules.FileLoggingModuleBuilder` |
| `builders.env.configurations.NetworkConfigurationsBuilder` | `builders.variables.modules.NetworkModuleBuilder` |
| `builders.env.configurations.VaultConfigurationsBuilder` | `builders.variables.modules.VaultModuleBuilder` |
| `builders.env.configurations.ClientsConfigurationsBuilder` | `builders.variables.modules.ClientsModuleBuilder` |
| `builders.env.configurations.PerformanceConfigurationsBuilder` | `builders.variables.modules.PerformanceModuleBuilder` |

Field names inside the POJOs are unchanged; only the type and class names changed. New POJOs
`modules.PerformanceTuningModule` (perf-module app-level config) and `modules.ExecutionModule`
(execution engine config) were added with their own `XModuleBuilder`s.

### 3.2 Core root and composition

| `1.5.x` | `2.0.0` |
| --- | --- |
| `main.CoreStarter` | `core.CoreStarterModule` |
| `main.CoreBootstrap` | `core.CoreBootstrapModule` |
| `main.CoreBootstrapProgressController` | `core.CoreBootstrapProgressModule` |
| `main.ModuleManager` | `core.ModuleManager` (package move only; see §4 for accessor changes) |
| `main.CoreRuntimeStatus` | `core.CoreRuntimeStatus` (package move only) |
| `tools.CoreVersion` | `core.CoreVersion` (package move only) |
| *(new)* | `core.ModuleManagerModule`, `core.BuilderRegistry`, `core.ModuleFactoryRegistry` |

### 3.3 Setters, terminal, and terminal tools

| `1.5.x` | `2.0.0` |
| --- | --- |
| `setters.CommandSetter` | `setters.CommandSetterModule` |
| `setters.Command_Setter` | **removed** — use `CommandSetterModule` |
| `setters.SslSetter` | `setters.SslSetterModule` (Spring `@Import` target updated accordingly) |
| `terminal.Terminal` | `terminal.TerminalModule` |
| `terminal.TerminalCommandController` | `terminal.TerminalCommandControllerModule` |
| `terminal.tools.CommandInputStream` | `terminal.tools.CommandInputStreamModule` |
| `terminal.tools.ConsoleController` | `terminal.tools.ConsoleControllerModule` |
| `terminal.tools.InterruptibleInputStream` | `terminal.tools.InterruptibleInputStreamModule` |
| `terminal.tools.SttyCommandExecutor` | `terminal.tools.SttyCommandExecutorModule` |
| `terminal.tools.TerminalInputStream` | `terminal.tools.TerminalInputStreamModule` |
| `terminal.tools.TerminalWidthProbe` | `terminal.tools.TerminalWidthProbeModule` |

### 3.4 Debugging, logging sinks, and audit

| `1.5.x` | `2.0.0` |
| --- | --- |
| `tools.debugging.LogOutput` | `tools.debugging.LogOutputModule` |
| `tools.debugging.ConsoleLogSink` | `tools.debugging.ConsoleLogSinkModule` |
| `tools.debugging.FileLogSink` | `tools.debugging.FileLogSinkModule` |
| `tools.debugging.FileLoggingController` | `tools.debugging.FileLoggingControllerModule` |
| `tools.debugging.TerminalSessionCaptureController` | `tools.debugging.TerminalSessionCaptureControllerModule` |
| `tools.debugging.audit.LogAuditStatistics` | `tools.debugging.audit.LogAuditStatisticsModule` |
| `tools.debugging.audit.LogAuditTargetResolver` | `tools.debugging.audit.LogAuditTargetResolverModule` |
| `tools.debugging.audit.LogFileReader` | `tools.debugging.audit.LogFileReaderModule` |
| `tools.debugging.audit.LogLineParser` | `tools.debugging.audit.LogLineParserModule` |
| `tools.debugging.audit.LogAuditVisitorInt` | `interfaces.logging.LxLogAuditVisitorInt` (moved to the role-contract package) |
| *(new)* | `tools.debugging.TaskLogSessionControllerModule`, `tools.debugging.TaskLogTaskContext` (per-task log writer) |

### 3.5 Tools: variables, performance, progress, network, secrets, loaders, lifecycle

| `1.5.x` | `2.0.0` |
| --- | --- |
| `tools.Variables` | `tools.VariablesModule` |
| `tools.performance.PerformanceMonitor` | `tools.performance.PerformanceMonitorModule` |
| `tools.performance.PerformanceLineBuilder` | `tools.performance.PerformanceLineBuilderModule` |
| `tools.progress.TerminalProgress` | `tools.progress.TerminalProgressModule` |
| `tools.progress.TerminalProgressController` | `tools.progress.TerminalProgressControllerModule` |
| `tools.progress.TerminalProgressDisplayController` | `tools.progress.TerminalProgressDisplayControllerModule` |
| `tools.progress.TerminalProgressLineBuilder` | `tools.progress.TerminalProgressLineBuilderModule` |
| `tools.progress.TerminalProgressRendererResolver` | `tools.progress.TerminalProgressRendererResolverModule` |
| `tools.progress.TerminalProgressRunner` | `tools.progress.TerminalProgressRunnerModule` |
| `tools.progress.TransientProgressFooterController` | `tools.progress.TransientProgressFooterControllerModule` |
| `tools.progress.SimpleTerminalProgressRenderer` | `tools.progress.SimpleTerminalProgressRendererModule` |
| `tools.progress.InteractiveTerminalProgressRenderer` | `tools.progress.InteractiveTerminalProgressRendererModule` |
| `tools.progress.NestedTerminalProgressSessionRenderer` | `tools.progress.NestedTerminalProgressSessionRendererModule` |
| `tools.progress.PreTerminalProgressRenderer` | `tools.progress.PreTerminalProgressRendererModule` |
| `tools.other.HttpRequestSender` | `tools.network.NetworkRequestSenderModule` (accessed via `ModuleManager.getNetworkClient()`) |
| `tools.other.HttpResponseBodyReader` | `tools.network.HttpResponseBodyReaderModule` |
| `tools.other.BufferedHttpResponse` | `tools.network.BufferedHttpResponse` (package move only) |
| *(new)* | `tools.network.NetworkRequestStage` (typed failure-stage enum) |
| `tools.adapters.VaultServerAdapter` | `tools.adapters.VaultServerAdapterModule` |
| `tools.adapters.VaultServerAddapter` (typo alias) | **removed** — use `VaultServerAdapterModule` |
| `secrets.SecretManager` | `secrets.SecretManagerModule` |
| `loaders.DataLoadController` | `loaders.DataLoadControllerModule` |
| `loaders.variables.secrets.NetworkSecretsVarLoader` | `loaders.variables.secrets.NetworkSecretsVarLoaderModule` |
| `loaders.variables.secrets.VaultSecretsVarLoader` | `loaders.variables.secrets.VaultSecretsVarLoaderModule` |
| `loaders.remote.secrets.NetworkSecretsLoader` | `loaders.remote.secrets.NetworkSecretsLoaderModule` |
| `processing.ProcessingController` | `processing.ProcessingControllerModule` |
| `lifecycle.ShutdownController` | `lifecycle.ShutdownControllerModule` |
| `builders.ModuleBuilderController` | `builders.ModuleBuilderControllerModule` |

Terminal command classes (`*Command`) keep their names; only the package of the
modules/secrets-management group changed (see §2).

## 4. `ModuleManager` accessor renames

`ModuleManager` is still the static facade, but it now delegates to the
`ModuleManagerModule` registry and returns interface or `Module`-suffixed types.

| `1.5.x` accessor | `2.0.0` accessor |
| --- | --- |
| `getMainConfigurations()` / `setMainConfigurations(MainConfigurations)` | `getMainModule()` / `setMainModule(MainModule)` |
| `getDebuggingConfigurations()` / `setDebuggingConfigurations(DebuggingConfigurations)` | `getDebuggingModule()` / `setDebuggingModule(DebuggingModule)` |
| `getFileLoggingConfigurations()` / `setFileLoggingConfigurations(FileLoggingConfigurations)` | `getFileLoggingModule()` / `setFileLoggingModule(FileLoggingModule)` |
| `getNetworkConfigurations()` / `setNetworkConfigurations(NetworkConfigurations)` | `getNetworkModule()` / `setNetworkModule(NetworkModule)` |
| `getVaultConfigurations()` / `setVaultConfigurations(VaultConfigurations)` | `getVaultModule()` / `setVaultModule(VaultModule)` |
| `getClientsConfigurations()` / `setClientsConfigurations(ClientsConfigurations)` | `getClientsModule()` / `setClientsModule(ClientsModule)` |
| `getPerformanceConfigurations()` / `setPerformanceConfigurations(PerformanceConfigurations)` | `getPerformanceModule()` / `setPerformanceModule(PerformanceModule)` |
| `getFileLoggingController()` / `setFileLoggingController(FileLoggingController)` | `getFileLoggingControllerModule()` / `setFileLoggingControllerModule(FileLoggingControllerModule)` |
| `getVariables()` → `Variables` | `getVariables()` → `LxVariablesInt` (implemented by `VariablesModule`) |
| `getSecretManager()` → `SecretManager` | `getSecretManager()` → `LxSecretStoreInt` (implemented by `SecretManagerModule`) |
| `getTerminal()` / `fetchTerminal()` → `Terminal` | `getTerminal()` / `fetchTerminal()` → `TerminalModule` |
| `getTerminalProgressController()` → `LxTerminalProgressControllerInt` | `getTerminalProgressController()` → `LxProgressControllerInt` |

New accessors added in `2.0.0`:

- `getNetworkClient()` / `initNetworkClient()` / `setNetworkClient(...)` /
  `getPreferredHttpClient()` — the universal network sender (`LxNetworkClientInt`, fixed root
  `network-request-sender`).
- `getPerfModule()` (`LxPerfModuleInt`), `getPerformanceConstraints()`
  (`LxPerformanceConstraintsInt`), `getPerformanceTuningModule()` /
  `setPerformanceTuningModule(...)`, `getExecutionModule()` / `setExecutionModule(...)`.
- `getAppActivity()` (`LxAppActivityInt`), `getExecutionManager()`
  (`LxExecutionManagerInt`), `getExecutionMetrics()`, `getExecutionCancellationToken()`,
  `getExecutionScheduler()`, `getExecutionCycleController()`,
  `getExecutionResolver()`.
- `getModuleRegistry()` (`LxModuleRegistryInt`), `getBuilderRegistry()`,
  `getModuleFactoryRegistry()`.

Removed accessors (see §8): the plural void convenience methods
`addAdditionalModules(String, Object)`, `replaceAdditionalModules(String, Object)`, and
`removeAdditionalModules(String)`. Use the singular boolean-returning
`addAdditionalModule` / `replaceAdditionalModule` / `removeAdditionalModule` instead.

## 5. Interface contract changes

### 5.1 Renamed progress interfaces

| `1.5.x` | `2.0.0` |
| --- | --- |
| `interfaces.LxTerminalProgressInt` | `interfaces.progress.LxProgressSessionInt` |
| `interfaces.LxTerminalProgressControllerInt` | `interfaces.progress.LxProgressControllerInt` |
| `interfaces.LxTerminalProgressTaskInt` | `interfaces.progress.LxProgressTaskInt` |
| `interfaces.LxTerminalProgressContextualCompletionInt` | `interfaces.progress.LxProgressContextualCompletionInt` |

The method signatures are unchanged apart from the session type name; `ModuleManager.getTerminalProgressController()`
now returns `LxProgressControllerInt` and `startProgress(...)`/`startStepProgress(...)` return
`LxProgressSessionInt`.

### 5.2 Redesigned contracts (same name, new shape)

| Interface | `1.5.x` shape | `2.0.0` shape |
| --- | --- | --- |
| `LxCommandInt` | standalone `void processing()` command contract | `extends LxExecutableInt`; `processing(TerminalCommandInvocation)` returns `ProcessingResult<Boolean>` — the data flag is the `&&` chain gate; `execute()`/`execute(invocation)` adapt to `LxExecutableInt`; marker interfaces `LxNonInteractiveCommandInt`/`LxInterruptibleCommandInt` deleted — see §11 |
| `LxDataLoadControllerInt` | `void loadVarData()`, `void loadRemoteData()`, `void loadVarSecrets()`, `void loadRemoteSecrets()` | all four return `ProcessingResult<Boolean>` |
| `LxModuleBuilderControllerInt` | `void buildLxConfigurationModules()`, `void buildLxTools()` | `ProcessingResult<Boolean> buildLxModules()`, `ProcessingResult<Boolean> buildLxTools()` |
| `LxBuildableInt<T>` | *(did not exist)* | new generic builder contract: `ProcessingResult<T> build()` — implemented by every `XModuleBuilder` and HTTP client builder (replaces each builder's old `processing()` entry point) |

`LxAppStarterInt` is retained as a reserved starter contract but currently has no implementor;
`Processing` is kept and now `extends` the new `LxProcessingInt`. The full role-interface catalog
(`LxExecutableInt`, `LxInitializableInt`, `LxStartableInt`, `LxStoppableInt`, `LxConfigurableInt`,
`LxModuleRegistryInt`, `LxNetworkClientInt`, `LxSecretStoreInt`, the `Lx*ConfigurationInt` family,
the execution `Lx*Int` contracts, and the `execution/spi/` internal contracts) is documented in
[architecture/module-orientation.md](architecture/module-orientation.md).

### 5.3 lifecycle-hardening (Areas 4-5) contract changes

Within the `2.0.0` line the lifecycle-hardening steps (plan/lifecycle-hardening
b-01..b-07) changed the execution and shutdown contracts below. Consumers who
implemented against an earlier `2.0.0` pre-release build must adjust; consumers
migrating from `1.5.x` see these as part of the new contracts.

| Contract | Change |
| --- | --- |
| `ExecutionLifecycleState`, `TaskRunOutcome`, `WorkloadOutcome` | new `ABANDONED` constant — force-finalized runs (abandon watchdog, shutdown drain exceeded, dispatch escape) now report `ABANDONED` instead of `FAILED`: "declared terminal while the worker may still run". `onWorkloadFinished`, `WorkloadRunResult.outcome`, `fetchWorkloadStates()` snapshots, and the `tasks.*`/`workloads.*` outcome counters may return `ABANDONED` where `FAILED` appeared |
| `WorkloadStateSnapshot` | constructor gained three trailing fields — `cancelRequestedAtNanos`, `cancelAcknowledgedAtNanos`, `lastCheckpointLocation`; direct constructor callers must pass them (BC break). Snapshot consumers should prefer the getters via `fetchWorkloadStates()` |
| `LxStoppableInt.stop()` | contract hardened — implementations MUST now be idempotent, re-entrant (concurrent and post-failure calls included), and MUST NOT block indefinitely. The shutdown teardown walk invokes `stop()` on every registered stoppable module, including on non-exiting shutdowns |
| `LxTeardownInt` *(new)* | optional `LxStoppableInt` extension adding `teardownOwnership()` (`TeardownOwnership`: `APP`/`CORE_INFRA`/`EXTERNAL`) and `teardownOrder()` (default `0`). Teardown order: `APP` before `CORE_INFRA`, `teardownOrder()` ascending, reverse registration (LIFO) within a class, `EXTERNAL` audit-logged but never invoked. An unmigrated `LxStoppableInt` is classified `CORE_INFRA`/`0` with a one-time WARNING |
| `LxExecutionManagerInt.fetchAbandonedRuns()` *(new)* | **default** method returning an empty success list — foreign implementations keep compiling; override it to expose the bounded abandoned-run audit (`AbandonedRunRecord`) |
| `LifecycleControllerInt.recordCancellationObservation(...)` *(new)* | default no-op observation hook used by the engine to record cancel acknowledgement (`STOP_REQUESTED → STOPPING`, `cancel-acknowledged`) |
| var knobs *(new)* | `EXECUTION_MODULE_ABANDONED_RUNS_MAX` (abandoned-audit bound; default `1024`, `-1` = unbounded residency opt-in, `0` = disabled) and `HTTP_BODY_READER_SHUTDOWN_DRAIN_MS` (body-reader executor drain on shutdown; default `5000`). Pages: `docs/2.0.0/arguments/execution/EXECUTION_MODULE_ABANDONED_RUNS_MAX.md`, `docs/2.0.0/arguments/clients/HTTP_BODY_READER_SHUTDOWN_DRAIN_MS.md` |

No interface signature was removed; `LxAppActivityInt.unsubscribe(String)` is
unchanged (the execution manager's teardown now calls the pre-existing method).

### 5.4 lifecycle-hardening (Areas 6-8) contract changes

The lifecycle-hardening steps (plan/lifecycle-hardening c-01..c-07) added the
runtime-resilience surface — degraded-mode state model, memory reserve,
admission control, async logging discipline, terminal secret input, log
redaction, and secret-hygiene residuals. Consumers who implemented against an
earlier `2.0.0` pre-release build must adjust for the behavioral changes
below; all new contracts are additive.

| Contract / surface | Change |
| --- | --- |
| `ModuleManager.isOutOfMemoryDetected()` | now DERIVED from `LxDegradedModeInt.getState() != NORMAL` once `RuntimeDegradedModeControllerModule` is registered (the legacy `OUT_OF_MEMORY_DETECTED` volatile remains the pre-registration fallback). PRESSURE sheds identically to EMERGENCY; `setOutOfMemoryDetected(true)` still latches and now also drives the EMERGENCY transition. Shed-guard behavior is unchanged — compatible semantics, new derivation |
| `LxLogSinkInt` | documentation-level contract clause added (c-04): sinks on lock-held dispatch paths SHOULD complete in bounded time — prefer bounded enqueue + dedicated writer. No signature change; foreign sink implementations should audit for unbounded blocking |
| Route sinks (`LxLogRouterInt.registerRoute`) | ordering change (behavioral): routes dispatch through `AsyncLogRouteDispatcher` when `RUNTIME_RESILIENCE_LOG_ROUTE_ASYNC_ENABLED=true` (default) — per-sink FIFO preserved, ordering vs the built-in console/file fan-out is best-effort. `=false` restores synchronous dispatch, still off `OUTPUT_LOCK` |
| CORE-category log delivery | behavioral: a stalled sink no longer blocks `OUTPUT_LOCK` forever — CORE entries get a bounded `RUNTIME_RESILIENCE_LOG_ENQUEUE_TIMEOUT_MS` offer (default 250 ms) then a COUNTED drop; ROUTINE entries evict-oldest then bounded-offer. Drops surface via `CoreRuntimeStatus.LOG_SATURATION_*` and `$ res-stats` |
| `SecretManagerModule.getRegistryStore()` | semantics narrowed (c-07): the live stored `char[]` is reachable only through the package-private owner credential on the policy-gated `RegistryModule` — foreign packages get `SECURITY` denials. Cross-boundary secret material uses the new `LxSecretHandleInt` (`LxSecretStoreInt.openHandle`) |
| `LxDegradedModeInt` *(new)* | degraded-mode observation/control contract (`interfaces/runtime`); `RuntimeDegradedState` enum (`NORMAL`/`PRESSURE`/`EMERGENCY`) in `io.github.dp3510.core.core`; default `RuntimeDegradedModeControllerModule`; `ModuleManager.getDegradedMode()` |
| `LxAdmissionPolicyInt`, `AdmissionContext`, `AdmissionDecision` *(new)* | allocation-free admission verdicts consulted before queue/thread/dispatch allocation; default `DefaultAdmissionPolicyModule`; `ModuleManager.getAdmissionPolicy()`; see [core/execution/admission-control.md](../core/execution/admission-control.md) |
| `LxLogOverflowPolicyInt`, `LogOverflowPolicies`, `LogOverflowPolicyResolverInt`, `LogQueueEntryInt`, `LogEnqueueOutcome`, `LogOverflowAction`, `LxLogSaturationMetricsInt`, `LogSaturationMetrics`, `LogSaturationSnapshot` *(new)* | per-category overflow policies + shared saturation counters for the async log pipeline (`interfaces/logging`) |
| `LogEvent.withMessage`/`withStackTrace` *(new)* | copy-on-write methods for pipeline stages that rewrite content (the built-in `SecretRedactionInterceptor`); additive |
| `LxSecretInputInt`, `SecretInputModule` *(new)* | masked `char[]` terminal secret-input lane (`interfaces/terminal`); `ModuleManager.getSecretInput()`; command-side markers `LxCommandInt.fetchSecretInputExpected()`/`consumeSecretInputExpected()` (default methods — additive); `CommandInputStreamModule.writeSecret(char[])` consume-and-destroy queueing (new method — additive) |
| `LxSecretHandleInt`, `SecretHandleModule`, `LxSecretStoreInt.openHandle` *(new)* | secret-material container for cross-module-boundary crossings (`interfaces/security`); `openHandle` is a default method — additive |
| `LxVariablesInt.getSecretCharArray` *(new)* | default method returning var values as an owned wipeable `char[]`; narrows the wire representation only — the `String` var residual is JVM-inherent |
| var knobs *(new)* | `RUNTIME_RESILIENCE_*` family (17 knobs): degraded-mode probe/recovery (`PRESSURE_HEAP_PERCENT`, `RECOVERY_PROBE_INTERVAL_MS`, `RECOVERY_PROBE_COUNT`, `RECOVERY_HEAP_THRESHOLD_PERCENT`), memory reserve (`OOM_MEMORY_RESERVE_BYTES` — NOT reloadable, restart required), admission (`ADMISSION_ENABLED`, `ADMISSION_DEFER_TIMEOUT_MS`, `CONTROL_PLANE_EXTRA_COMMAND_IDS`), logging (`LOG_QUEUE_CAPACITY`, `LOG_ROUTE_QUEUE_CAPACITY`, `LOG_ROUTE_ASYNC_ENABLED`, `LOG_MAX_ROUTES`, `LOG_ENQUEUE_TIMEOUT_MS`, `LOG_SATURATION_REPORT_INTERVAL_MS`, `CONSOLE_ASYNC_ENABLED`), secrets (`SECRET_REDACTION_ENABLED`, `TERMINAL_SECRET_INPUT_MAX_LENGTH`). Reference: [arguments/runtime-resilience/](arguments/runtime-resilience/) |
| `$ res-stats` *(new command)* | `RuntimeResilienceStatsCommand` prints the live degraded state, every effective `RUNTIME_RESILIENCE_*` value, reserve held/released state, admission counters, and log saturation counters |

## 6. Variable renames

Var vars are still parsed by the `builders/variables/modules/*ModuleBuilder` classes and the var secret
loaders; the parsing mechanics are unchanged. The rename applied the **module-prefix** rule: every
variable is now namespaced by its owning module (`<MODULE>_MODULE_*`). Variables that already carried a
module or subsystem prefix (`FILE_LOGGING_*`, `HTTP_REQUESTS_*`, `HTTP_BODY_READER_*`,
`HTTP_RESPONSE_*`, `*_HTTP_CLIENT_*`, `BUILD_*_HTTP_CLIENT`, `PERF_*`, `TERMINAL_*`, `EXECUTION_MODULE_*`,
`ROOT_PROTECTION_*`, `SECURITY_TOKEN_*`, `MAIN_MODULE_*`, `DEBUGGING_MODULE_*`, `PERFORMANCE_MODULE_*`,
`CLIENTS_MODULE_IS_CUSTOM`, `*_MODULE_IS_CUSTOM`) kept their names; the bare SSL/Vault/keystore names
below were renamed. Secret-store keys are **not** variables and kept their names
(`KEY_STORE_PWD`, `TRUST_STORE_PWD`, `NTW_VAULT_SECRET_PATH`, `NTW_VAULT_SECRET_TOKEN`).

| `1.5.x` variable | `2.0.0` variable | Owner |
| --- | --- | --- |
| `INFO_OUT_PUT` | `DEBUGGING_MODULE_INFO_OUT_PUT` | `DebuggingModule` |
| `MESSAGE_OUT_PUT` | `DEBUGGING_MODULE_MESSAGE_OUT_PUT` | `DebuggingModule` |
| `WARNING_OUT_PUT` | `DEBUGGING_MODULE_WARNING_OUT_PUT` | `DebuggingModule` |
| `ERROR_OUT_PUT` | `DEBUGGING_MODULE_ERROR_OUT_PUT` | `DebuggingModule` |
| `EXCEPTION_OUT_PUT` | `DEBUGGING_MODULE_EXCEPTION_OUT_PUT` | `DebuggingModule` |
| `SECURITY_OUT_PUT` | `DEBUGGING_MODULE_SECURITY_OUT_PUT` | `DebuggingModule` |
| `TOGGLE_TIME_HOURS` | `DEBUGGING_MODULE_TOGGLE_TIME_HOURS` | `DebuggingModule` |
| `APP_NAME` | `MAIN_MODULE_APP_NAME` | `MainModule` |
| `APP_PORT` | `MAIN_MODULE_APP_PORT` | `MainModule` |
| `CORE_AUTO_START` | `MAIN_MODULE_CORE_AUTO_START` | `MainModule` |
| `IS_APP_ACTIVE` | `MAIN_MODULE_IS_APP_ACTIVE` | `MainModule` |
| `PERF_STATS_LOG_ENABLED` | `PERFORMANCE_MODULE_STATS_LOG_ENABLED` | `PerformanceModule` |
| `PERF_STATS_LOG_INTERVAL_MS` | `PERFORMANCE_MODULE_STATS_LOG_INTERVAL_MS` | `PerformanceModule` |
| `SSL_ENABLED` | `NETWORK_MODULE_SSL_ENABLED` | `NetworkModule` |
| `TLS_VERSION` | `NETWORK_MODULE_TLS_VERSION` | `NetworkModule` |
| `SSL_CONTEXT_NAME` | `NETWORK_MODULE_SSL_CONTEXT_NAME` | `NetworkModule` |
| `KEY_STORE_PATH` | `NETWORK_MODULE_KEY_STORE_PATH` | `NetworkModule` |
| `KEY_STORE_TYPE` | `NETWORK_MODULE_KEY_STORE_TYPE` | `NetworkModule` |
| `KEY_STORE_ALIAS` | `NETWORK_MODULE_KEY_STORE_ALIAS` | `NetworkModule` |
| `TRUST_STORE_PATH` | `NETWORK_MODULE_TRUST_STORE_PATH` | `NetworkModule` |
| `TRUST_STORE_TYPE` | `NETWORK_MODULE_TRUST_STORE_TYPE` | `NetworkModule` |
| `mTLS_ENABLED` | `NETWORK_MODULE_MTLS_ENABLED` | `NetworkModule` |
| `KEY_STORE_PWD` (var) | `NETWORK_MODULE_KEY_STORE_PWD` | `NetworkSecretsVarLoaderModule` |
| `TRUST_STORE_PWD` (var) | `NETWORK_MODULE_TRUST_STORE_PWD` | `NetworkSecretsVarLoaderModule` |
| `VAULT_USE` | `VAULT_MODULE_USE` | `VaultModule` |
| `VAULT_PROTOCOL` | `VAULT_MODULE_PROTOCOL` | `VaultModule` |
| `VAULT_HOST` | `VAULT_MODULE_HOST` | `VaultModule` |
| `VAULT_PORT` | `VAULT_MODULE_PORT` | `VaultModule` |
| `NTW_VAULT_SECRET_PATH` (var) | `VAULT_MODULE_SECRET_PATH` | `VaultSecretsVarLoaderModule` |
| `NTW_VAULT_SECRET_TOKEN` (var) | `VAULT_MODULE_SECRET_TOKEN` | `VaultSecretsVarLoaderModule` |

New variables introduced by `2.0.0` (all optional; see `docs/2.0.0/arguments/` for the per-variable
contract pages):

- `DEBUGGING_MODULE_CORE_OUT_PUT`, `DEBUGGING_MODULE_CORE_EVENT_OUT_PUT`,
  `FILE_LOGGING_CORE_OUT_PUT`, `FILE_LOGGING_CORE_EVENT_OUT_PUT`,
  `FILE_LOGGING_CORE_EVENT_FILE_NAME` — the `LogStatus.CORE` / `LogEventCategory.CORE`
  output channels (core-milestone status toggle plus the dedicated core-events audit file).
  On the console a `LogEventCategory.CORE` line requires BOTH
  `DEBUGGING_MODULE_CORE_EVENT_OUT_PUT` and the per-status `*_OUT_PUT` toggle for its
  `LogStatus`; the file channel is gated only by `FILE_LOGGING_CORE_EVENT_OUT_PUT`.
- `FILE_LOGGING_TASK_LOGS_ENABLED`, `FILE_LOGGING_TASKS_DIRECTORY_NAME` — per-task log files.
- `EXECUTION_MODULE_*` (16 module vars: `ENABLED`, `MAX_WORKLOADS`, `MAX_CONCURRENCY`,
  `MAX_PARALLEL_TASKS_PER_WORKLOAD`, `QUEUE_CAPACITY`, `MAX_CYCLES`, `FAILURE_POLICY`,
  `SHUTDOWN_DRAIN_MS`, `ACTIVITY_WATCH_INTERVAL_MS`, `CANCELLATION_ENABLED`,
  `CANCELLATION_ABANDON_TIMEOUT_MS`, `METRICS_ENABLED`,
  `METRICS_LOG_INTERVAL_MS`, `PERMIT_WAIT_ENABLED`, `PERMIT_WAIT_MILLIS`, `IS_CUSTOM`) — execution engine.
  Two further `EXECUTION_MODULE_BATCH_*` knobs bound the per-run batch hand-off queue —
  `EXECUTION_MODULE_BATCH_QUEUE_CAPACITY` (default `1024`; `< 1` fails the module build)
  and `EXECUTION_MODULE_BATCH_OFFER_TIMEOUT_MS` (default `30000`; `<= 0` blocks until space
  frees). Both are `ExecutionModule` fields parsed once by `ExecutionModuleBuilder` at
  module build — like every sibling `EXECUTION_MODULE_*` knob, a var edit takes effect
  only after a `$ rb-modules` rebuild; `BatchDistributionStrategyModule` resolves the
  latched module per run via `ModuleManager.getExecutionModule()`.
- `PERF_*` (37 vars under ``arguments/perf-module/``, incl. `PERF_MODULE_IS_CUSTOM`) — perf-module policies: CPU/core ceilings,
  memory/GC thresholds, adaptive policy, metrics persistence.
- HTTP client additions: retry policy (`HTTP_REQUESTS_RETRY_DELAY_MS`,
  `HTTP_REQUESTS_RETRY_BACKOFF_BASE_MS`, `HTTP_REQUESTS_RETRY_BACKOFF_MAX_MS`,
  `HTTP_REQUESTS_RETRY_JITTER_MS`, `HTTP_REQUESTS_RETRYABLE_FAILURE_STAGES`,
  `HTTP_REQUESTS_RETRY_NON_IDEMPOTENT_METHODS`), bounded body-reader queue
  (`HTTP_BODY_READER_POOL_SIZE`, `HTTP_BODY_READER_QUEUE_CAPACITY`,
  `HTTP_BODY_READER_WAIT_ENABLED`, `HTTP_BODY_READER_WAIT_MILLIS`), response size
  caps (`HTTP_RESPONSE_MAX_BODY_BYTES`, `HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES`),
  and per-client fallbacks (`CUSTOM_HTTP_CLIENT_FALLBACK_ENABLED`,
  `DEFAULT_HTTP_CLIENT_FALLBACK_ENABLED`, `TRUST_EVERY_ONE_HTTP_CLIENT_FALLBACK_ENABLED`,
  `TRUST_EVERY_ONE_HTTP_CLIENT_OVERRIDE`).
- `ROOT_PROTECTION_MODE`, `ROOT_PROTECTION_MAX_ACTIVE_TOKENS` — root-registry protection policy.
- `SECURITY_TOKEN_SECRET_LENGTH_CHARS`, `SECURITY_TOKEN_ID_GENERATION_ATTEMPTS` — token infrastructure.
- `TERMINAL_PROGRESS_*` (8 vars under ``arguments/perf-module/`/progress/`) — terminal progress rendering.
- `TERMINAL_*` (10 vars under [``arguments/terminal/``](arguments/terminal/README.md)) — `TerminalConfigurationsModule` line-editor/engine knobs: `TERMINAL_HISTORY_MAX_SIZE`, `TERMINAL_COMPLETION_MAX_ROWS`, `TERMINAL_COMPLETION_MAX_CANDIDATES`, `TERMINAL_ESCAPE_SEQUENCE_TIMEOUT_MS`, `TERMINAL_MAX_CHAIN_SEGMENTS`, `TERMINAL_MAX_SEGMENT_TOKENS`, `TERMINAL_APPROVAL_MAX_ATTEMPTS`, `TERMINAL_CHAIN_SEGMENT_TIMEOUT_MS`, `TERMINAL_COMMAND_TRACKER_MAX_ENTRIES`, `TERMINAL_MAX_CONCURRENT_COMMANDS`. The same release moved two progress defaults: `TERMINAL_PROGRESS_DEFAULT_WIDTH` `80`→`240` and `TERMINAL_PROGRESS_MAX_LINE_WIDTH` `120`→`360` (explicit var overrides still win; only the fallback defaults changed). `TERMINAL_MAX_CONCURRENT_COMMANDS` (default `32`, `>= 1`, all-or-nothing like its siblings) caps process-wide in-flight command + chain threads via `TerminalConcurrencyGateModule` — fail-fast on saturation; the gate additionally live-resolves the same var name per dispatch so an `$ var-edit` applies immediately without `$ rb-modules` (invalid values degrade to the default with a WARNING on that path only); `$ term-stats` prints the effective cap and in-flight count.
- `MAIN_MODULE_FAILSAFE_MODE` — on core bootstrap failure, keep the JVM alive with a
  fully workable non-daemon terminal and return the original failure result; also
  suppresses `ShutdownControllerModule.shutdown(status != 0)` while the bootstrap
  window is open (until a normal terminal session is established).
- `MAIN_MODULE_NEVER_TERMINATE_MODE` — suppress every `status != 0` shutdown for the
  app lifetime (no teardown, no `System.exit`); `status == 0` termination is never
  suppressed. Read at shutdown-call time.
- `CORE_DEFAULT_PRESET_FALLBACK` — on a failed module build in the core groups, fall
  back to the builder's `LxBuildableInt.buildDefaultPreset()` factory default
  (WARNING-logged, original ERROR kept). **No exclusions**: a `main-module` fallback
  yields `CORE_AUTO_START=true` (the full bootstrap still runs), and security-posture
  defaults can weaken `vault-module` (`VAULT_MODULE_USE=false`) and `network-module`
  (`NETWORK_MODULE_SSL_ENABLED=false`/`NETWORK_MODULE_MTLS_ENABLED=false`) — see the
  [variable page](arguments/modules/CORE_DEFAULT_PRESET_FALLBACK.md).
- Thirteen `*_IS_CUSTOM` module flags (`MAIN_MODULE_IS_CUSTOM`, `DEBUGGING_MODULE_IS_CUSTOM`,
  `FILE_LOGGING_IS_CUSTOM`, `EXECUTION_MODULE_IS_CUSTOM`, `PERFORMANCE_MODULE_IS_CUSTOM`,
  `PERF_MODULE_IS_CUSTOM`, `ROOT_PROTECTION_IS_CUSTOM`, `SECURITY_MODULE_IS_CUSTOM`,
  `TERMINAL_PROGRESS_IS_CUSTOM`, `CLIENTS_MODULE_IS_CUSTOM`, `NETWORK_MODULE_IS_CUSTOM`,
  `VAULT_MODULE_IS_CUSTOM`, `MODULE_BUILDING_IS_CUSTOM`) — set to `false` to ignore every
  custom variable of that module and build it with pure defaults.

Deployment artifacts carrying var literals were updated in the same release:
`docker/java-27/core-var/*.env.example` (plus `*.filled.env.example` custom-value variants) and `expl/variables/*.env.example`.

## 7. Terminal command changes

Command names follow the convention registry in
[conventions/command-naming.md](conventions/command-naming.md) — that page is the canonical owner;
this table lists only the `1.5.x` → `2.0.0` deltas.

| `1.5.x` command | `2.0.0` command | Note |
| --- | --- | --- |
| `$ rb-config` (`BuildConfigurationsModulesCommand`) | `$ rb-modules` (`BuildModulesCommand`) | Class and package renamed (`modules_secrets_management`); old name removed, no alias. |
| `$ log-audit` (`LogsAuditCommand`) | `$ log-audit` (same name) | Name unchanged; the workflow changed — it is now the audit half of the `$ log-sessions` + `$ log-audit` pair and interactively picks a session/date-session. |

Commands with **no** `1.5.x` equivalent (new in `2.0.0`):

| Command | Purpose |
| --- | --- |
| `$ log-sessions` | Lists auditable root log-session directories (level-1 app-session dirs). |
| `$ exe-stats` | Execution engine metrics snapshot (registry, worker pool, per-scope series). |
| `$ exe-status` | Live execution workload run states. |
| `$ term-stats` | Every effective `TERMINAL_*` value — the 10 `TerminalConfigurationsModule` knobs (incl. the live-resolved-per-dispatch `TERMINAL_MAX_CONCURRENT_COMMANDS` cap) plus the `TERMINAL_PROGRESS_*` set and the in-flight count. |
| `$ tok-stats` | Every effective `SECURITY_*` value (token secret length, id-generation attempts) with module state. |
| `$ root-stats` | Every effective `ROOT_PROTECTION_*` value (protection mode, max active tokens) with module state. |
| `$ filelog-stats` | Every effective `FILE_LOGGING_*` value (enable flag, base directory, mode, capture and per-status toggles) with module state. |

All other `$` commands (`$ help`, `$ start`, `$ stop`, `$ interrupt`, `$ terminate`, `$ clear`,
`$ gc`, the `*-stats` family, `$ var`, `$ var-var`, `$ var-edit`, `$ rb-tools`, `$ ld-ntw-sec`,
`$ rm-sec`) keep their `1.5.x` names.

## 8. Removed APIs (no replacement under the old name)

| Removed in `2.0.0` | Replacement |
| --- | --- |
| `core.main.CoreStarter.processing()` — deprecated `void` method (`forRemoval`) | `CoreStarterModule.processingWithResult()` or `processing(LxVariablesInt)` |
| `setters.Command_Setter` (deprecated duplicate) | `setters.CommandSetterModule` |
| `tools.adapters.VaultServerAddapter` (misspelled alias) | `tools.adapters.VaultServerAdapterModule` |
| `tools.other.HttpRequestSender` class | `ModuleManager.getNetworkClient()` → `LxNetworkClientInt.trySend(...)` |
| `interfaces.LxTerminalProgressInt` / `LxTerminalProgressControllerInt` / `LxTerminalProgressTaskInt` / `LxTerminalProgressContextualCompletionInt` | `interfaces.progress.LxProgressSessionInt` / `LxProgressControllerInt` / `LxProgressTaskInt` / `LxProgressContextualCompletionInt` (§5.1) |
| `tools.debugging.audit.LogAuditVisitorInt` | `interfaces.logging.LxLogAuditVisitorInt` |
| `ModuleManager.addAdditionalModules` / `replaceAdditionalModules` / `removeAdditionalModules` (plural `void` methods) | singular `addAdditionalModule` / `replaceAdditionalModule` / `removeAdditionalModule` returning `boolean` |
| `ModuleManager.getExecutionWorkerPool()` (deprecated dangerous-use accessor) | `ModuleManager.getModule(WorkerPoolInt.class)` via `getExecutionManager()` (`LxExecutionManagerInt`) |
| Builder entry point `processing()` on every `XModuleBuilder`/HTTP client builder | `build()` from `LxBuildableInt<T>` |
| `LxDataLoadControllerInt` `void` methods, `LxModuleBuilderControllerInt` `void` methods | `ProcessingResult<Boolean>` signatures (§5.2) |
| Deprecated legacy `void` overloads across loaders/setters (removed per the no-backward-compatability mandate) | the `ProcessingResult`-returning variants |
| `interfaces.commands.LxNonInteractiveCommandInt` / `LxInterruptibleCommandInt` marker interfaces | folded into `LxCommandInt.fetchInteractiveInput()` (default `false` since the 2.0.0 BC break — interactive commands opt in with `true`) and `LxCommandInt.interrupt()` (default no-op) — §11 |
| `LxCommandInt.processing()` no-arg `void` signature; `LxTerminalInt.invokeCommand(String)`; `LxCommandControllerInt.startCommand(command)` | `processing(TerminalCommandInvocation)` → `ProcessingResult<Boolean>`; `invokeCommand(TerminalCommandInvocation)`; `startCommand(invocation, command)` + `awaitCommandCompletion` — §11 |

Deprecated-API note: the `1.5.x` line deliberately preserved deprecated compatibility names during
the earlier coordinate/package rename (see Appendix A). `2.0.0` removes them — anything listed in
Appendix A's "preserved deprecated APIs" section no longer exists unless re-listed above as kept.

## 9. New capabilities in `2.0.0`

These are additions, not replacements — consumers can ignore them, but they change defaults worth
knowing (e.g. per-task logs and the execution engine are var-gated and off by default).

- **Execution engine** (`io.github.dp3510.core.execution`): workloads → tasks → subtasks → cycles
  with batch/data strategies, schedulers, hierarchical configuration
  (task > workload > app/module > global constraints), cooperative cancellation, per-task progress
  bars, per-task logs, and per-task performance records. Consumer contracts are the `LxWorkloadInt` /
  `LxTaskInt` / `LxSubtaskInt` family in `interfaces/`; the engine façade is
  `ModuleManager.getExecutionManager()`. Configured via `EXECUTION_MODULE_*` variables or
  `ExecutionModule`/`modules.ExecutionModuleBuilder`. Docs: `docs/2.0.0/execution/`.
- **perf-module** (`io.github.dp3510.core.modules.perf`): app-level performance configuration and
  policies (CPU/core ceilings, memory pressure, GC monitoring, adaptive directives, metrics
  persistence) at the same layer as the other core modules, plus per-workload runtime profiles
  (`LxWorkloadPerformanceProfileInt`). Facade: `ModuleManager.getPerfModule()` /
  `getPerformanceConstraints()`; config POJOs `PerformanceTuningModule` + `PerformanceModule`.
  Configured via `PERF_*` variables. Docs: `docs/2.0.0/performance/`.
- **Universal network adapter** (`tools.network`): `NetworkRequestSenderModule` implements
  `LxNetworkClientInt` behind the fixed root `network-request-sender`, with stage-tagged typed
  failures (`NetworkRequestStage`: validation, DNS resolve, connect, TLS handshake, request write,
  response headers, body read, timeout, interrupted) and detailed `ProcessingResult` errors. Docs:
  `docs/2.0.0/network/`.
- **Restructured file logging + per-task logs**: the session root is now a two-level tree
  (`<base>/<app-session>/<date-session>/`) with an in-progress `current-run` directory, `!`-prefixed
  recovered sessions, and a `tasks/` subdirectory holding per-task `<task>.log` and
  `<task>.perf.log` files when the execution engine runs. New audit workflow: `$ log-sessions` lists
  sessions, `$ log-audit` audits one. Docs: `docs/2.0.0/logging/`.
- **Module orientation**: every class is a module behind a role interface (`Lx...Int` in
  `interfaces/`; engine-internal SPI contracts in `execution/spi/`), concrete implementations carry
  the `Module` suffix, composition-root classes live in `core/`, and
  `BuilderRegistry`/`ModuleFactoryRegistry` enable registry-driven rebuilds. Fixed (non-replaceable)
  roots: `module-registry`, `terminal`, `terminal-progress-controller`, `network-request-sender`.
  Reference: [architecture/module-orientation.md](architecture/module-orientation.md).

## 10. Consumer migration checklist (`1.5.x` → `2.0.0`)

1. Bump the dependency version (coordinate unchanged):

   ```xml
   <dependency>
       <groupId>io.github.dp-3510</groupId>
       <artifactId>core</artifactId>
       <version>2.0.0</version>
   </dependency>
   ```

2. Declare the released artifact as a normal Maven dependency — `2.0.0` is already published on
   Maven Central; install core locally only when developing core itself.
3. Rewrite imports for the package moves in §2 (`main` → `core`, `configs` → `modules`,
   `builders.env.configurations` → `builders.variables.modules`,
   `configurations_secrets_managment` → `modules_secrets_management`, `tools.other` →
   `tools.network`). The package root `io.github.dp3510.core` is unchanged, so a mechanical
   `io.github.dp3510.core.` → same-prefix rewrite is **not** needed — only the sub-packages.
4. Apply the class renames in §3 (`XConfigurations` → `XModule`, service classes → `*Module`,
   deleted names in §8).
5. Update `ModuleManager` accessor calls per §4 (config getters/setters, `getSecretManager()` /
   `getVariables()` now return interfaces, `getTerminal()` returns `TerminalModule`).
6. Update progress-bar code per §5.1 (`LxProgressSessionInt` etc.); update command implementations
   for the `LxCommandInt`/`LxExecutableInt` shape if you implement commands — the terminal command
   contract was fully reworked; follow §11.
7. Replace `new HttpRequestSender(...)` usage with `ModuleManager.getNetworkClient()`
   (`LxNetworkClientInt.trySend`); align error handling with the `NetworkRequestStage` taxonomy.
8. Rename the 30 variables in §6 in deployment config, `.env` files, and `docker/`/`expl/` examples;
   review the new `EXECUTION_MODULE_*`, `PERF_*`, and `FILE_LOGGING_TASK_*` vars for opt-in features.
9. Update terminal automation/scripts: `$ rb-config` → `$ rb-modules`; optionally adopt
   `$ log-sessions`/`$ log-audit` and `$ exe-stats`/`$ exe-status`.
10. Update the bootstrap call site — the fluent shape is unchanged, only names moved:

    ```java
    import io.github.dp3510.core.core.CoreBootstrapModule;
    import io.github.dp3510.core.tools.VariablesModule;
    import io.github.dp3510.core.tools.debugging.ProcessingResult;

    ProcessingResult<Boolean> bootstrapResult = CoreBootstrapModule.builder()
        .appVersion("my-app")
        .variables(VariablesModule.of(System.getenv()))
        .startTerminal(true)
        .build()
        .start();
    ```

11. Spring users: the component-scan package string `io.github.dp3510.core` is unchanged, but the
    `@Import`/scan target class is now `io.github.dp3510.core.setters.SslSetterModule`. Boot 4 / Jackson
    3 alignment requirements are unchanged from `1.5.x`.
12. Remove the old `1.5.x` core jar from the dependency graph and inspect for mixed transitive copies
    (see the mixed-artifact warning in Appendix A — it applies to any two different core artifacts).
13. Recompile every downstream module; do not deploy `1.5.x` bytecode against `2.0.0`.
14. Run integration smoke tests: bootstrap, module lookup, terminal commands, file logging (including
    the new session tree), network sender error paths, and — if adopted — execution-engine workloads.
15. Update downstream documentation, examples, and var templates in the SDK/infra-plane initiatives.

## 11. Terminal command-line rework (`LxCommandInt` contract, parser, meta flags, approval)

The interactive terminal was reworked end-to-end: a real command-line parser,
`&&`/`&&*` chain operators, an approval gate, meta flags (`-y`, `--help`,
`--change-args`), TAB completion, `\` line continuation, bounded history, and a
shared progress blink clock. Every change below is breaking for consumers that
implement `LxCommandInt`, call `invokeCommand`, or drive
`LxCommandControllerInt` directly. Command-line reference:
[usage/terminal.md](usage/terminal.md); per-knob contracts: [`arguments/terminal/`](arguments/terminal/README.md).

### 11.1 `LxCommandInt` — new signature

| Previous shape | `2.0.0` shape |
| --- | --- |
| `void processing()` | `ProcessingResult<Boolean> processing(TerminalCommandInvocation)` |

- `TerminalCommandInvocation` (new `terminal/invocation/` DTO package) is an
  immutable snapshot: normalized command name, ordered raw argument map,
  `approved` flag, and the raw/masked source segment.
  `TerminalCommandInvocation.EMPTY` is the programmatic no-arg instance.
- The returned `data` flag is the truthful `&&` gate: `true` means the command
  completed successfully. Return honest results — chain gating depends on them.
- `execute()` / `execute(invocation)` bridge to `LxExecutableInt` for
  non-terminal callers; `interrupt()` is now a `default` no-op on the contract
  (it replaces the deleted `LxInterruptibleCommandInt` marker).

### 11.2 Marker interfaces deleted — `fetchInteractiveInput()`

`LxNonInteractiveCommandInt` and `LxInterruptibleCommandInt` no longer exist.

- Interactive-input eligibility is now `LxCommandInt.fetchInteractiveInput()`,
  **default `false`** (changed from the pre-release `true` default — a plain
  command no longer occupies the interactive-input slot; interactive commands
  MUST opt in with `true`). Commands migrating from
  `LxNonInteractiveCommandInt` need no override — `false` is now the default;
  commands that read stdin **MUST override to `true`** to keep working.
- `interrupt()` keeps a `default` success result; override only when the
  command handles cooperative interruption.

### 11.3 Registration, lookup, and dispatch signatures

- `LxTerminalInt.placeCommand` / `replaceCommand` / `removeCommand` return
  `ProcessingResult<Boolean>` and enforce canonical kebab-case registry keys
  (`[a-z0-9][a-z0-9-]*`). The `$` prefix is a cosmetic input alias stripped by
  normalization — `placeCommand("$ help", ...)` and `placeCommand("help", ...)`
  register the same bare key; non-kebab and reserved names are rejected.
- `invokeCommand(TerminalCommandInvocation)` replaces `invokeCommand(String)` —
  the trusted programmatic bypass that skips parsing and approval.
- `LxCommandControllerInt.startCommand(TerminalCommandInvocation, LxCommandInt)`
  replaces `startCommand(command)`; new
  `awaitCommandCompletion(invocation, timeoutMs)` lets chain segments await
  completion (tracker bounded by `TERMINAL_COMMAND_TRACKER_MAX_ENTRIES`,
  timeout by `TERMINAL_CHAIN_SEGMENT_TIMEOUT_MS`).
- New `fetchCommandNames()` returns an immutable sorted snapshot of registered
  command names — the seam `$ help` and TAB completion enumerate.

### 11.4 Command docs contract — `TerminalCommandDocs` / `TerminalCommandArgSpec`

`LxCommandInt.fetchCommandDocs()` declares the argument spec (`name`, aliases,
`required`, `sensitive`) plus group/description. It feeds `$ help` rendering,
TAB completion, approval rendering, and engine-side validation — and
**undeclared arguments now REJECT at parse time** (they were silently ignored
before). This is a consumer-visible breaking change: commands that tolerated
stray args must declare them or expect rejections.

### 11.5 Meta flags, chain operators, and the approval gate

- Meta flags are stripped from the segment BEFORE argument validation and never
  enter the argument map. Built-ins: `-y` (pre-approve), `--help` (print docs,
  skip dispatch), `--change-args <pairs>` (patch args at the approval prompt).
  Upper layers register their own via `LxTerminalInt.placeMetaFlag` /
  `fetchMetaFlags` against the `LxTerminalMetaFlagInt` contract.
- `&&` runs the next segment only when the previous returned `data=true`;
  `&&*` always runs the next segment (bash `;` semantics). `\` at end of line
  continues the logical line. Caps: `TERMINAL_MAX_CHAIN_SEGMENTS` (16) and
  `TERMINAL_MAX_SEGMENT_TOKENS` (64).
- **Approval gate:** a command dispatched with supplied (non-meta) arguments
  and not already approved (`-y`) prompts `y`/`n`/`--change-args`; malformed or
  unrecognized answers are capped by `TERMINAL_APPROVAL_MAX_ATTEMPTS` (3).
  Intended behaviors consumers must know:
  - `cmd --change-args` with ZERO supplied args is **inert** — approval never
    triggers (there is nothing to approve);
  - `help <cmd>` **does** trigger approval when args are supplied — intended;
    bare `$ help` does not.
- File-logging session capture kinds are now `command` (the masked logical
  line), `command-answer`, `invalid`, and `approval-answer`; values bound to
  `sensitive=true` arg specs render as `***` in captured lines and approval
  echoes.

### 11.6 Variables defaults, new knobs, and the shared blink clock

- `TERMINAL_PROGRESS_DEFAULT_WIDTH` default `80`→`240` and
  `TERMINAL_PROGRESS_MAX_LINE_WIDTH` `120`→`360`; explicit var overrides still
  win — only the fallback defaults moved.
- New `TerminalConfigurationsModule` (Phase-1 basic module
  `terminal-configurations-module`, 10 `TERMINAL_*` knobs, all `>= 1`,
  all-or-nothing parse) — see [`arguments/terminal/`](arguments/terminal/README.md). `$ term-stats` prints every
  effective `TERMINAL_*` value; `$ rb-modules` rebuilds the module so edits
  take effect at runtime.
- The progress frontier-cell blink moved from per-session threads to ONE
  shared process-wide clock (`TerminalProgressBlinkClockModule`);
  `TERMINAL_PROGRESS_BLINK_PERIOD_MS` still tunes the period. Behavioral note
  only — no public API change.

### 11.7 Command-implementation migration checklist

- Implement `processing(TerminalCommandInvocation)` and return honest
  `ProcessingResult<Boolean>` (`data=true` only on real success).
- `fetchInteractiveInput()` defaults to `false` — no override needed for former
  `LxNonInteractiveCommandInt` implementers or non-interactive commands; override
  to `true` for every command that reads stdin. Override `interrupt()` only if
  the command handles interruption.
- Declare `fetchCommandDocs()` argument specs — undeclared args now reject.
- Replace `invokeCommand(String)` call sites with
  `invokeCommand(TerminalCommandInvocation)`; replace
  `startCommand(command)` with `startCommand(invocation, command)`.
- Audit terminal automation for the approval prompt: commands invoked with
  args now prompt unless `-y` is supplied on the command line.

## 12. JDK 27 runtime migration

`2.0.0` builds and runs on Java 27. Consumers on `1.5.x` (Java 21) must upgrade their runtime —
there is no Java 21–26 fallback:

- **Bytecode floor.** `maven.compiler.release=27` emits class-file version 71; a Java 21–26
  runtime cannot load core classes. The escape hatch is the bundled
  [jlink runtime image](integration/jlink-runtime.md): a self-contained JDK 27 runtime ships as a
  release artifact, so the consumer host needs no JDK at all — launch with
  `runtime/bin/java -cp "app.jar:deps/*" <main-class>`.
- **Build enforcer.** Building core itself requires Java `[27,)` (was `[21,)`); Maven `[3.8,)`
  is unchanged.
- **TLS (JEP 527).** JDK 27 negotiates post-quantum hybrid key exchange where peers support it —
  transparent through `javax.net.ssl`, so core's HTTP clients inherit it with no code change and
  no consumer action. Classical-only peers keep classical handshakes.
- **G1 GC work (JEP 523).** Transparent to core: production code references no GC names. Consumers
  pinning `-XX:+UseParallelGC`/`-XX:+UseZGC`/etc. keep their explicit flags.
- **Compact object headers (JEP 534).** Object headers shrink roughly 10–20%, so heap footprints
  are smaller for the same workload. Core's memory thresholds are percent-based (`PERF_*`
  knobs) and self-adjust; absolute-byte alerts or dashboards tuned on JDK 21 heap sizes should be
  re-baselined — see [known-issues.md](known-issues.md).
- **Feature audit outcomes (no consumer action).** Stream Gatherers (JEP 485) were audited and
  rejected — `core/src/main` contains no `java.util.stream` pipelines for a gatherer to serve.
  Scoped Values (JEP 506) audited to a no-op — core has no `ThreadLocal` on a hot path (the only
  one is a cold reentrancy guard) and already propagates context explicitly through immutable
  parameter objects. Virtual threads were evaluated and deferred — the named platform-thread
  worker model and consumer `ThreadLocal` expectations are a behavioral contract. The Vector API
  (JEP 537, incubator) is deferred: adopting it would force
  `--add-modules jdk.incubator.vector` on every consumer's compile and run command, breaking the
  plain-jar contract. Revisit triggers: the API leaving incubation, core adopting real
  `module-info`/moditect, or a JMH-measured hotspot proving the scalar loops
  (`TokenSecretModule` constant-time compare, `Parse.toSha256` hex encoding) are a real
  bottleneck.

## Appendix A — Legacy coordinate migration (pre-`1.5.x` `core.*` consumers)

This appendix preserves the earlier migration guide for consumers still on
`DP-3510-frameworks:core` / `core.*`. Such consumers must apply **both** migrations: first the
coordinate/package rename below, then every section above.

### A.1 Maven coordinate identity

`DP-3510-frameworks` and `io.github.dp-3510` are different Maven group IDs. Maven does not treat them
as two versions of one artifact, so dependency mediation cannot reliably choose one logical core copy
when both coordinates are present.

### A.2 Java source and binary identity

`core.main.CoreStarter` and `io.github.dp3510.core.core.CoreStarterModule` are different source and
binary types. Old source imports do not compile against only the new artifact; already-compiled
consumer bytecode references the old binary names and cannot link; reflection or string-based package
references must be updated manually. There is no dual-package compatibility layer.

### A.3 Dependency generation

| Area | Current core line | Migration consequence |
| --- | --- | --- |
| Java | Java 27 | Core bytecode is class-file version 71 and requires a Java 27-or-newer runtime (or the jlink runtime image); building core enforces Java `[27,)`. |
| Spring Boot | Spring Boot BOM `4.2.0` | `SslSetterModule` is compiled against Boot 4 packages. Boot 3 consumers are not compatible with this integration surface. |
| Optional Spring web integration | `org.springframework.boot:spring-boot-starter-webmvc`, optional | Consumers using Spring must provide a compatible Boot web stack; core does not force it transitively. |
| Jackson | `tools.jackson.core:jackson-databind` `3.3.0` (Jackson 3, managed by the `tools.jackson:jackson-bom:3.3.1` import that precedes the Spring Boot BOM) | Public or effectively public `ObjectMapper`/`JsonNode` types are Jackson 3 types, not Jackson 2. |
| JUnit | `org.junit.jupiter:junit-jupiter`, test scope, `6.1.3` | Affects core's own tests and consumer test alignment, not the runtime API. |

Coupling points to align: `ModuleManager` `ObjectMapper` accessors expose
`tools.jackson.databind.ObjectMapper`; Vault adapter methods expose `tools.jackson.databind.JsonNode`;
`SslSetterModule` references Boot 4 Tomcat factory classes.

### A.4 Relocation metadata and old-artifact distribution

Maven relocation metadata can redirect coordinate resolution, but it cannot preserve Java source or
binary compatibility after a package rename. At the time this guide was written, public Maven Central
inspection did not show a published `DP-3510-frameworks:core` artifact; that is not conclusive proof
about private repositories, local installations, or direct file distribution.

- **If** the old coordinates were never publicly distributed, no relocation POM is planned.
- **If** later evidence proves old artifacts were publicly distributed, relocation metadata, a final
  old-coordinate relocation release, migration ordering, and the release version decision must be
  reconsidered before publication.
- In either case, relocation metadata is only a dependency-resolution hint; it is not compatibility
  with renamed Java packages.

### A.5 Deprecated APIs preserved by `1.5.x` — removed by `2.0.0`

The `1.5.x` line preserved deprecated compatibility names during the coordinate/package rename.
`2.0.0` removes them under the no-backward-compatibility mandate — see §8 for the replacements.
Deprecation warnings no longer apply; the names do not compile.

Removed names (verified against the `1.5.x` sources):

- `tools.adapters.VaultServerAddapter` — the misspelled alias of `VaultServerAdapter`; use
  `VaultServerAdapterModule`.
- `setters.Command_Setter` — the deprecated duplicate of `CommandSetter`; use `CommandSetterModule`.
- `ModuleBuilderController`'s deprecated `void` builder entry points — `builBasicConfigModules()`
  (including the misspelled `buil` variant), `buildBasicConfigModules()`,
  `buildAdditionalConfigModules()`, `buildBasicTools()`, and `buildHttpClients()` — replaced by the
  `ProcessingResult<Boolean>`-returning `buildBasicModules(WithResult)`,
  `buildAdditionalModules(WithResult)`, `buildBasicToolsWithResult()`, and
  `buildHttpClientsWithResult()` on `ModuleBuilderControllerModule`. (`buildBasicModules` itself is a
  **new** `2.0.0` name, not a removed `1.5.x` API.)
- `ModuleManager`'s plural `void` additional-module methods (`addAdditionalModules`,
  `replaceAdditionalModules`, `removeAdditionalModules`) — use the singular `boolean`-returning
  variants.
- `CoreStarter.processing()` — the deprecated `void` overload (`forRemoval`); use
  `CoreStarterModule.processingWithResult()`.
- The `configurations_secrets_managment` package segment — renamed to the correctly spelled
  `modules_secrets_management` (§2).

Explicitly **kept** (do not remove these from consumer code): `setBuildInCommands` still exists as
`CommandSetterModule.setBuildInCommands` and is called by `TerminalModule` during bootstrap — it was
never deprecated.

### A.6 Mixed old/new artifact warning

Never treat `DP-3510-frameworks:core` and `io.github.dp-3510:core` — or `1.5.x` and `2.0.0` — as
interchangeable copies in one application. Different coordinates and package identities let Maven
and the JVM load both at the same time; each copy owns independent static `ModuleManager` state, so a
mixed classpath can split runtime variables values, modules, secrets, terminal ownership and
command registries, typed and string-keyed modules, lifecycle state, and Spring SSL/port
customization. Remove old artifacts from the full dependency graph before recompiling and testing.

### A.7 Semantic-versioning tension

Strict semantic versioning treats incompatible API changes as major-version changes for published
consumers. This repository uses `2.0.0` because the maintainer treats the line as
coordinated pre-first-public development. That choice is reasonable only if the old line was never
meaningfully published to external consumers; the old-artifact distribution question is not fully
proven here.

Handle the tension transparently:

- do not call the renamed artifact compatible with old consumers;
- do not hide the breaking coordinate/package/API migration;
- do not infer that the `-SNAPSHOT` suffix makes the change non-breaking;
- make the future non-SNAPSHOT release version and any relocation decision explicit before real
  publication.

**Last verified:** 2.0.0 — 2026-12-23
