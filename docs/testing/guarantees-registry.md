# Engineering Guarantees Registry

**Source:** `io.github.dp3510.core` — whole artifact (registry spans `execution/`, `core/`, `lifecycle/`, `modules/perf/`, `tools/`, `secrets/`, `terminal/`, `builders/`)
**API surface:** [api/](../api/) contract pages + [core/](../core/) subsystem pages
**Audience:** contributors, reviewers, integrators auditing behavioral guarantees

## Purpose

This page is the published, condensed form of the Engineering Guarantees
Registry required by the external-audit maturity program (decision D28). Every
row maps one engineering guarantee to the code that enforces it and the test
class(es) that prove it. It exists so reviewers and consumers can answer "what
does core promise, and what proves the promise?" without re-deriving coverage
from the test tree.

The audit-depth working draft — with claim IDs, `file:line` anchors, and
STATUS.md step evidence — lives at
`plan/external-audit/research/guarantees-registry.md` in the repository working
tree (`plan/` is gitignored; it is the local evidence artifact, not a published
doc). Coverage percentages and per-type test mapping live in the mat-04
traceability matrix summarized by this registry's `partial` rows.

## How to read the status column

| Status | Meaning |
|--------|---------|
| `covered` | Dedicated test class(es) exist, pass in `mvn clean verify`, and assert the guarantee's observable contract. |
| `partial` | Coverage is indirect, thin, or in-flight — never silently upgraded. See the note column/footnote for what is missing. |
| `documented-limitation` | An accepted, documented bound of the guarantee (a recorded decision, not a defect). Tests pin the current behavior. |

Test class names are short forms under `core/src/test/java` (package implied).
Enforcing-code entries name the primary class; the research draft carries exact
`file:line` anchors verified against `dev` on 2026-12-17.

## Execution engine

| Guarantee | Enforcing code | Proving test(s) | Status |
|-----------|----------------|-----------------|--------|
| Workload finalization and `onWorkloadFinished` fire exactly once per run under every interleaving. | `ActiveWorkloadRun.finalized` CAS; `ExecutionManagerModule.notifyWorkloadFinishedListeners` / `forceFinalizeRun` | `ExecutionEngineIntegrationTest`, `ExecutionManagerModuleTest`, `ExecutionManagerDispatchFailureRegressionTest`, `TaskRunExecutionSupportTerminalOutcomeTest` | covered |
| Task terminal notification (`onTaskRunFinished`) fires exactly once per `TaskRun`; losing claims log at INFO. | `TaskRun.terminalNotificationSent` / `tryClaimTerminalNotification`; `TaskRunExecutionSupport` claim sites | `TaskRunExecutionSupportTerminalOutcomeTest`, `ExecutionManagerDispatchFailureRegressionTest` | covered |
| Terminal outcome claim is first-wins and atomic (outcome+state+finishedAt+errorMessage as one unit). | `TaskRun.trySetTerminalOutcome`; `forceFinalizeRun` per-task lifecycle drive | `TaskRunExecutionSupportTerminalOutcomeTest`, `TaskRunExecutionSupportCancellationTest`, `ExecutionManagerModuleTest` | covered |
| In-flight workload ceiling is an atomic hard bound: `MAX_WORKLOADS <= 0` unlimited, `> 0` hard ceiling, no check-then-act overshoot. | `ExecutionManagerModule.tryReserveInFlightSlot` CAS + `discardUnadmittedRun` unwind | `ExecutionManagerModuleTest`, `ExecutionManagerDispatchFailureRegressionTest`, `ExecutionEngineIntegrationTest` | covered |
| Cancellation is cooperative, first-writer-wins on reason, idempotent; `awaitCheckpoint` is version-race-free. | `ExecutionCancellationToken` (`AtomicLong checkpointVersion`, `stateLock` ordering) | `ExecutionCancellationTokenModuleTest`, `ExecutionEngineIntegrationTest`, `TaskRunExecutionSupportCancellationTest` | covered |
| Interrupt escalation reaches worker threads (`trackCurrentThread` wired on the dispatch funnel); opt-in abandon watchdog escalates then force-finalizes (default OFF). | `TaskRunExecutionSupport` track/untrack; `ExecutionManagerModule` abandon watchdog | `TaskRunExecutionSupportCancellationTest`, `ExecutionManagerModuleTest` | covered |
| Cancellation is cooperative-only by contract — unresponsive tasks run to completion; no isolation guarantee (D5). | Documented bound; engine checkpoints at task/cycle/permit boundaries | `ExecutionCancellationTokenModuleTest`, `ExecutionEngineIntegrationTest` pin semantics | documented-limitation |
| Failure policies are bounded: `FAIL_FAST` cancels siblings, `CONTINUE_INDEPENDENT` isolates, `RETRY_ONCE` retries exactly once (CAS guard, interruptible backoff). | `ExecutionTaskProcessorAdapter`; `ExecutionFailurePolicy` | `ExecutionEngineIntegrationTest`, `ExecutionStrategyAndSchedulersTest`, `ExecutionOutOfMemoryHandlingTest` | covered |
| Workload aggregation counts recorded outcomes; metrics/progress fold once per run. | `ExecutionManagerModule.aggregateWorkloadResult`, `RunAggregationListener` | `ExecutionEngineIntegrationTest`, `ExecutionManagerModuleTest`, `ExecutionMetricsRegistryModuleTest`, `ExecutionStatsCommandTest` | covered |
| Shutdown drain is bounded; stragglers are force-finalized; daemon workers cannot pin JVM exit. | `ExecutionManagerModule.requestGlobalShutdown`/`forceFinalizeRun`; `ExecutionWorkerPoolModule.shutdown` | `ExecutionManagerModuleTest`, `ShutdownControllerModuleTest`, `ExecutionWorkerPoolAndSchedulerTest` | covered |
| New workloads are rejected after shutdown begins. | `ExecutionManagerModule` `shutdownInitiated` gate | `ExecutionManagerModuleTest`, `ShutdownControllerModuleTest` | covered |
| OOM degraded mode: first `OutOfMemoryError` flips `OUT_OF_MEMORY_DETECTED`, emits exactly one bounded report (stderr fallback), shed guards skip non-essential emit/record paths. | `RuntimeDegradedModeModule`; `ProcessingResult.errorWithoutOutput`; `catch (OutOfMemoryError)` at inventoried hot sites | `RuntimeDegradedModeModuleTest`, `ExecutionOutOfMemoryHandlingTest` | covered |
| Dispatch acceptance is mark-based, not terminal-count-based: per-`TaskRun` `TaskDispatchState` claims around atomic `WorkerPoolInt.submit` plus shared `WorkloadRun.pendingTaskCount`; schedule errors reconcile by marks — `REJECTED` slots fail exactly once, `ACCEPTED` slots never falsified, proven-zero-accepted returns `runWorkload` error; `terminalTaskCount` is diagnostic-only. | `TaskRun.tryMarkSubmissionStarted`/`tryMarkDispatchAccepted`/`tryMarkDispatchRejected`/`tryMarkExecutionStarted`; `WorkloadRun.tryArmPendingTaskCount`; `TaskRunExecutionSupport.reconcileUndispatchedTaskRuns`/`failDispatchRejectedTaskRuns`; `ExecutionManagerModule` schedule-error branch + `countProvenAcceptedTaskRuns`/`countAmbiguousTaskRuns` | `ExecutionManagerPartialDispatchAccountingTest`, `ExecutionManagerDispatchFailureRegressionTest`, `ExecutionManagerDispatchReconciliationTest` | covered |
| A non-conforming foreign scheduler/strategy returning error with unmarked slots leaves acceptance unknown — the run stays tracked until real terminal events or explicit force-finalization; accepted limitation (OQ-1), built-in dispatchers always mark. | `ExecutionManagerModule` ambiguous-dispatch WARNING branch (no synthesized FAILED for unmarked slots) | `ExecutionManagerDispatchReconciliationTest` (`testAmbiguousForeignSchedulerKeepsRunTrackedUntilForceFinalize`, `testUnmarkedForeignSubmitsCompleteHonestlyWithoutSynthesizedFailures`) | documented-limitation |

## Concurrency & shared state

| Guarantee | Enforcing code | Proving test(s) | Status |
|-----------|----------------|-----------------|--------|
| Fixed-root registry entries cannot be bypassed, overwritten, or cleared; `LxProgressControllerInt` typed+keyed slots stay in sync. | `ModuleManagerModule` fixed-root table + guarded `storeFixedRootModule` | `ModuleManagerModuleTest`, `ModuleManagerRuntimeTest`, `RegistryProtectionTest`, `RegistryModuleTest` | covered |
| Universal-registry stores are atomic, single-winner under concurrency, lifecycle-gated. | `registry/` package (`RegistryModule`, `RegistryManagerModule`, `RegistryBootstrapModule`) | `RegistryModuleTest`, `RegistryConcurrencyTest`, `RegistryManagerModuleTest`, `RegistryOperationEventTest`, `RegistryBootstrapModuleTest`, `ExecutionWorkloadRegistryStoreTest` | covered |
| Permit acquisition is a short critical section; blocking waits happen outside `permitGate`. | `ExecutionWorkerPoolModule.acquirePermitUnits` | `ExecutionWorkerPoolAndSchedulerTest`, `ExecutionStrategyAndSchedulersTest` | covered |
| No `ProcessingResult` is constructed inside a monitor (T-0002); deferred-result pattern throughout. | `TerminalCommandControllerModule`, `FileLoggingControllerModule`, `SecretManagerModule`, capture controllers | `TerminalSessionCaptureDeadlockTest`, `TerminalCommandControllerModuleTest`, `SecretManagerModuleTest`, `LogEventPipelineConcurrencyTest` | covered |
| `OUTPUT_LOCK` serializes console+file output including blocking sink I/O — by design; async file sink reduces file-write pressure. | `LogOutputModule`; `AsyncFileLogSinkModule` | `ProcessingResultTest`, `AsyncFileLogSinkModuleTest`, `FileLoggingIntegrationTest` | documented-limitation |
| Shared-state conventions: volatile flags, Atomic* counters, CopyOnWriteArrayList listeners, ConcurrentHashMap registries, defensive copies. | `MainModule.IS_APP_ACTIVE`, `ModuleManager.APP_VERSION`, engine Atomic* fields | Convention verified by audit; spot-pinned by `AppActivityControllerModuleTest`, `LifecycleControllerModuleTest`, `ModuleManagerRuntimeTest` | partial |
| GC request rate limiting is atomic (single `POLICY_LOCK` check-and-record). | `GcControllerModule` | `GcControllerModuleTest` | covered |
| Hot counters cannot lose updates (`AtomicLong checkpointVersion`); scheduler `taskRunStates` is diagnostic-only — authoritative state is bound lifecycle controllers. | `ExecutionCancellationToken`; `ExecutionSchedulerModule`; `TaskRun`/`WorkloadRun` lifecycle binding | `ExecutionCancellationTokenModuleTest`, `LifecycleControllerModuleTest`, `ExecutionWorkerPoolAndSchedulerTest` | covered |

## Lifecycle, bootstrap & shutdown

| Guarantee | Enforcing code | Proving test(s) | Status |
|-----------|----------------|-----------------|--------|
| Shutdown runs once, in dependency-aware order, re-entry safe; SHUTTING_DOWN then TERMINATED reported. | `ShutdownControllerModule` (`SHUTDOWN_LOCK`, stored result); `CoreLifecycleState` | `ShutdownControllerModuleTest` | covered |
| A failure in any shutdown step does not abort remaining steps or JVM exit; aggregate result reports failures. | `ShutdownControllerModule.executeShutdownSequence` per-step isolation | `ShutdownControllerModuleTest` | covered |
| Bootstrap failure records `FAILED` and returns error; seeded-module preconditions produce named errors. | `CoreStarterModule` pipeline + `validateSeededModules`; `CoreBootstrapModule` | `CoreStarterSeededModulesTest`, `ColdStartBootstrapTest`, `CoreBootstrapModuleTest`, `CoreStarterModuleProgressTest` | covered |
| Bootstrap is repeat-idempotent but has no rollback and no concurrent-bootstrap guard; FAILED state is advisory — registered modules stay live. | `ModuleBuilderControllerModule` upsert semantics; `CoreStarterModule` | `CoreStarterSeededModulesTest` (retry leg), `ModuleBuilderControllerModuleTest` | documented-limitation |
| Test isolation via `ModuleManager.resetForTests()` — clears typed/keyed/additional modules, drains builder/factory registries, restores seeds + `APP_VERSION`. | `ModuleManagerModule.resetForTests`; `ModuleManager` facade | `ModuleManagerModuleTest`, `ModuleManagerRuntimeTest`, `CoreStarterSeededModulesTest` | covered |
| App-activity deactivation propagates as cooperative cancellation; listener dispatch is lock-free and per-listener isolated. | `AppActivityControllerModule`; `ExecutionManagerModule.onAppActivityChanged` | `AppActivityControllerModuleTest`, `ExecutionManagerModuleTest` | covered |

## Memory, GC & OOM

| Guarantee | Enforcing code | Proving test(s) | Status |
|-----------|----------------|-----------------|--------|
| Metric-series registry is bounded: `closeScope` evicts via value-conditional remove after snapshot/persist ordering. | `PerfMetricsRegistryModule` (`SERIES_LOCK`, `seriesCount` seam) | `PerfMetricsRegistryModuleTest`, `PerfMetricsFacadeTest`, `PerfMetricsPersistenceModuleTest` | covered |
| Memory accounting is advisory and correctly bracketed (scope mutations under lock, positive deltas only, MXBean deltas not live-heap). | `MemoryScopeRegistry`; `ThreadAllocationProbeModule`; `MemoryManagerModule` | `MemoryManagerModuleTest`, `ThreadAllocationProbeModuleTest` | covered |
| Scope-registry/temp-resource tracking surfaces are dormant (no production callers); `SCOPES` has no removal API — designed leak once wired. | `MemoryScopeRegistry`; `TempResourceRegistry` | `TempResourceRegistryTest`; dormancy grep-verified | documented-limitation |
| GC control is verdict-only and rate-limited; explicit GC OFF by default; `$ gc` is a documented operator override. | `GcControllerModule`; `MemoryManagerModule`; `PerformanceTuningModule` defaults | `GcControllerModuleTest`, `MemoryManagerModuleTest`, `GcCommandTest` | covered |
| Pressure machine measures JVM heap/non-heap/direct/alloc-rate — no process-RSS metric (container OOM-kill invisible). | `MemoryPressureMachine`; `MemoryCaptureModule` | `MemoryPressureMachineTest`, `MemoryManagerModuleTest` | documented-limitation |
| Resource lifecycle: HTTP body streams closed in `finally` + stall cleanup; `stty` `destroyForcibly`; GC listener unregistered on stop; worker pool shutdown escalates correctly. | `HttpResponseBodyReaderModule`; `NetworkRequestSenderModule`; `SttyCommandExecutorModule`; `GcControllerModule` | `HttpResponseBodyReaderModuleTest`, `NetworkRequestSenderModuleTest`, `SttyCommandExecutorModuleTest`, `ExecutionWorkerPoolAndSchedulerTest` | covered |
| Perf sampler `stop()` uses `shutdown()` without `awaitTermination` — in-flight ticks can race post-stop state; daemon threads keep JVM exit safe. | Perf module `stop()` implementations; `PerformanceMonitorModule` | `PerfCoordinatorModuleTest` (reverse-order stop) | documented-limitation |
| OOM handling covers the inventoried hot sites; `catch (Throwable)` reporting still allocates during OOM; paths outside the ki-10 inventory are not OOM-guarded. | `RuntimeDegradedModeModule`; fix-08 `Throwable` widening on terminal paths | `ExecutionOutOfMemoryHandlingTest`, `RuntimeDegradedModeModuleTest`, `TerminalModuleTest` | partial |

## Network, egress & secrets

| Guarantee | Enforcing code | Proving test(s) | Status |
|-----------|----------------|-----------------|--------|
| HTTP response bodies are size-capped per response (`HTTP_RESPONSE_MAX_BODY_BYTES`, default 1 GiB) plus an aggregate in-flight budget. | `HttpResponseBodyReaderModule`; `HttpResponseBodyBudgetModule`; `ClientsModule` knob | `NetworkRequestSenderModuleTest`, `HttpResponseBodyReaderModuleTest`, `ModulesDefaultsTest` | covered |
| Body reads have a stall timeout but no total time cap — a slow-drip peer can hold the caller up to the size cap. | `NetworkRequestSenderModule.readStreamBody`; reader-thread cleanup | `NetworkRequestSenderModuleTest`, `HttpResponseBodyReaderModuleTest` | partial |
| Failure classification is a typed taxonomy with bounded retries, exponential backoff + jitter, retryable-stage allowlist, and interrupt-safe sleeps. | `NetworkRequestSenderModule` (`classifyFailure`, `isRetryableStage`, `resolveRetryPolicy`, `sendWithRetries`); `ClientsModuleBuilder` | `NetworkRequestFailureClassificationTest`, `NetworkRequestSenderModuleTest`, `ModulesDefaultsTest`, `ModulesNegativePathsTest` | covered |
| TLS posture: default truststore + hostname verification; custom client keeps chain validation + optional mTLS; trust-everything client is opt-in, `SECURITY`-logged, and per-client fallback flags default OFF. | `DefaultHttpClientBuilder`; `CustomHttpClientBuilder`; `TrustEveryOneHttpClientBuilder`; `NetworkSecretsLoaderModule` fallback gating | `HttpClientBuildersTest`, `SslSetterModuleTest`, `SslSetterModuleBoot4ContractTest`, `ModulesDefaultsTest`, `NetworkSecretsLoaderModuleTest` | covered |
| `SecretManagerModule` storage is race-safe: serialized `char[]` access, replaced/removed arrays zeroed, copies wiped on use paths. | `SecretManagerModule` (`SECRET_LOCK` blocks, `Arrays.fill` zeroing) | `SecretManagerModuleTest` | covered |
| Secret hygiene has a documented String-escape boundary (env `String`s, SSL/Vault `String`s retained; `char[]` wiped where core controls them). | `Parse.toCharArray`; `SslSetterModule`; `VaultServerAdapterModule`; `NetworkSecretsLoaderModule` | `SecretManagerModuleTest`, `NetworkSecretsLoaderModuleTest`, `SslSetterModuleTest` pin behavior; boundary documented | documented-limitation |
| Log/secret redaction: sensitive names print `<redacted>`; URIs strip credentials and redact Vault-token paths to `/***`; name-heuristic limitation documented. | `Output.isSensitiveName`; `NetworkRequestSenderModule.sanitizeUri`/`scrubRawUri`; env inspector + commands | `OutputTest`, `EnvironmentInspectorToolTest`, `EnvListCommandTest`, `NetworkRequestSenderModuleTest` | covered |
| Remote-secret loading is bounded and gated: env loaders validate before store; Vault responses stay method-local; per-client fallback flags gate the client chain. | `NetworkSecretsLoaderModule`; env loader modules; `VaultServerAdapterModule` | `NetworkSecretsLoaderModuleTest`, `NetworkSecretsEnvLoaderModuleTest`, `VaultSecretsEnvLoaderModuleTest`, `LoadNetworkSecretsCommandTest` | covered |

## Logging, progress & terminal I/O

| Guarantee | Enforcing code | Proving test(s) | Status |
|-----------|----------------|-----------------|--------|
| Per-task `tasks/` log layout; task sessions open/close with the run; observability finish bracket emits once. | `TaskLogSessionControllerModule`; `FileLoggingControllerModule`; `ExecutionTaskLogSupport` | `TaskLogSessionControllerModuleTest`, `FileLoggingIntegrationTest`, `ExecutionTaskLogSupportTest`, `LogSessionsCommandTest` | covered |
| Nested progress sessions attach to the innermost live session; renderer resolution is lifecycle-aware. | `TerminalProgressControllerModule`; `TerminalProgressModule`; nested/interactive/simple renderers | `TerminalProgressNestingTest`, `TerminalProgressControllerModuleTest`, `NestedTerminalProgressSessionRendererModuleTest`, `TerminalProgressModuleWiringTest` | covered |
| File logging is ordered and loss-bounded: bounded queue + blocking put (backpressure), FIFO daemon drain, serialized close. | `AsyncFileLogSinkModule`; `FileLoggingControllerModule` | `AsyncFileLogSinkModuleTest`, `FileLoggingIntegrationTest`, `TerminalSessionCaptureDeadlockTest` | covered |
| Terminal loop and command threads survive `Error` (catch `Throwable`); command-thread state cleans up in `finally`. | `TerminalModule`; `TerminalCommandControllerModule` | `TerminalModuleTest`, `TerminalCommandControllerModuleTest`, `TerminalProgressCommandAdapterTest` | covered |
| Log audit/read path: dedicated reader/parser/statistics/resolver modules; event pipeline contracts + routing tested. | `tools/debugging/audit/*`; `LogEventPipelineModule`; `LogEventRouterModule` | `LogFileReaderModuleTest`, `LogLineParserModuleTest`, `LogAuditStatisticsModuleTest`, `LogsAuditCommandTest`, `LogEventPipeline*Test`, `LogEventRouterModuleTest` | covered |

## API contracts, configuration & public surface

| Guarantee | Enforcing code | Proving test(s) | Status |
|-----------|----------------|-----------------|--------|
| `ProcessingResult<T>` contract: factories log on construction; `getSuccess()`/`getData()` semantics consistent; WARNING convention codified (D16). | `ProcessingResult`; `LogStatus`; documented convention | `ProcessingResultTest`, `OutputTest`, `ExceptionDiagnosticsTest` | covered |
| Env-var configuration validates at build time: all 9 `builders/env/*ModuleBuilder` classes reject invalid/missing env with error results. | `builders/env/modules/*ModuleBuilder`; immutable `EnvironmentModule.with()` | `ModulesNegativePathsTest`, `ModulesDefaultsTest`, `ExecutionModuleBuilderTest`, `PerformanceModuleBuilderTest`, `PerformanceTuningModuleBuilderTest`, `ParseTest` | covered |
| Public-API compatibility is advisory-gated: `BackwardCompatibilityTest` pins signatures; japicmp report-only at `verify` (all break flags false); no 1.x compat declared for the 2.0.0 line. | `core/pom.xml` japicmp + baseline script; `BackwardCompatibilityTest`; `CHANGELOG.md` | `BackwardCompatibilityTest`, `PublicCoordinatesTest`, `CoreVersionTest` | covered |
| Contract catalog: 99 `interfaces/` files (92 contracts — 91 `Lx*Int` + `Processing` — plus 7 enums: 4 `interfaces/registry` + 3 `interfaces/security`) + 11 `execution/spi/` interfaces with Javadoc (D29) and doc pages; 7 interface rows + 2 deferred-none remain thin in the mat-04 matrix (the 2 deferred-none are `LxSubtaskInt`/`LxBatchGeneratorInt` — user-decided reserved consumer-facing role contracts, documented in Javadoc + api/core execution pages). The `interfaces/security` package and `RootProtectionMode` postdate the mat-04 matrix baseline — they carry dedicated rows in the root-protection section below instead. | `interfaces/**`; `execution/spi/`; `docs/api/` | Matrix §1: 69 covered / 7 partial / 2 deferred-none; §2 SPI: 11/11 | partial |
| Config updates are atomic: immutable `EnvironmentModule` swapped wholesale; config POJOs use `public final` fields. | `EnvironmentModule`; `ModuleManager` env setters; `modules/*Module` | `EnvironmentModuleTest`, `RuntimeEnvironmentTest`, `EditEnvironmentVariableCommandTest`, `EnvVarInspectCommandTest` | covered |
| Terminal command surface: 28 commands registered; dedicated tests per command (mat-09 wave landing `*CommandTest` for the last 5). | `CommandSetterModule`; `terminal/available_commands/**` | `TerminalModuleTest`, `CommandSetterModuleTest`, 23+ dedicated command tests | partial |
| Module/build wiring: `LxBuildableInt` builders → config POJOs; builder results aggregated with partial-failure reporting; typed+keyed registries. | `ModuleBuilderControllerModule`; `BuilderRegistry`; `ModuleFactoryRegistry` | `ModuleBuilderControllerModuleTest`, `BuildModulesCommandTest`, `ExecutionModuleWiringTest`, `RegistryManagerModuleTest` | covered |

## Root protection, tokens & core output

| Guarantee | Enforcing code | Proving test(s) | Status |
|-----------|----------------|-----------------|--------|
| Root-protection mode is selected exactly once inside `completeBootstrap()` and latched: same-mode re-selection idempotent, different-mode and post-`COMPLETED` selection rejected; latch precedes the root LOCK and phase flip. | `RegistryManagerModule.selectProtectionMode`/`applySelectProtectionMode`; `RegistryBootstrapModule.completeBootstrap`/`resolveProtectionMode`; `RootProtectionModule` config | `RootProtectionModeLatchTest`, `RegistryBootstrapProtectionModeTest`, `RegistryBootstrapModuleTest`, `RegistryManagerModuleTest`, `RootProtectionModuleBuilderTest` | covered |
| `isRootTokenIssuancePermitted` matrix: issuance allowed for the whole `IN_PROGRESS` window in both modes, after `COMPLETED` only under `DYNAMIC_ACCESS`; `STRICT_PROTECTION` denies post-bootstrap issuance with `SECURITY`. | `RegistryManagerModule.isRootTokenIssuancePermitted`; `RegistryBootstrapModule.issueRootUnlockToken` gate | `RootProtectionModeLatchTest` (`testIsRootTokenIssuancePermittedMatrix`), `RegistryBootstrapModuleTest` (issuance legs) | covered |
| Every `core-root` mutation requires a validated `LxTokenInt` scoped to the registry id (`UNLOCK` for `requestUnlock(token)`, `WRITE` for `mutateUnlocked`) — the production root's `RootRegistrySecurityPolicyModule` delegates token credentials to the full `LxTokenManagerInt.validateToken` pipeline (revoked/expired/foreign-scope/wrong-secret denied before any state is touched); direct entry mutation outside the privileged batch window is rejected; batch is atomic all-or-nothing. | `RootRegistrySecurityPolicyModule` → `TokenAuthorizationPolicyModule`; `RegistryModule.checkPermission`/`isUnlockTokenApplicable`/`IN_PRIVILEGED_BATCH`; `applyUnlockedBatch` snapshots+rollback | `RootProtectionTokenTest` (valid/revoked/expired/foreign-scope on the production root, exactly-one-denial, revoke-vs-mutate linearization), `RegistryProtectionTest`, `RegistryModuleSecurityTest`, `RegistryTokenAuthorizationTest`, `RegistryModuleTest`, `RegistryConcurrencyTest` | covered |
| Token-store validation pipeline: record exists → `ACTIVE`/not-expired (lazy expiry) → scope permits → type `authorizeUse` → constant-time `char[]` secret match → single-use consume; revocation linearizes under `TOKEN_LOCK`; active-token limit enforced atomically at issuance. | `TokenManagerModule` (`TOKEN_LOCK` critical sections, `DeferredResult`); `TokenSecretModule.constantTimeEquals`; `RegistryUnlockTokenTypeModule` policy | `TokenManagerModuleTest`, `TokenManagerModuleValidationTest`, `TokenManagerConcurrencyTest`, `TokenSecureStorageTest`, `TokenScopeModuleTest`, `TokenOperationEventTest`, `jcstress/TokenManagerStressTest` | covered |
| Test-scoped escapes bypass the root gate by design: `getRegistryStore()` exposes the raw `RegistryModule` (live payloads, mutations outside `TOKEN_LOCK`/policy), and `clearForTests()` purges entries including on root; registries built without a policy argument keep the open `OpenSecurityPolicyModule` default (only the factory-built production root carries `RootRegistrySecurityPolicyModule`). | `RegistryModule` dangerous-use accessors; `RegistryManagerModule.createWithRootRegistry` policy wiring; `OpenSecurityPolicyModule` default | `RegistryTokenAuthorizationTest` (`testOpenPolicyRegistryKeepsStructuralScopeBinding`), `RegistryModuleTest`, `RegistryProtectionTest` pin current behavior | documented-limitation |
| `LogEventCategory.CORE` events are created regardless of display config, bypass the all-channels-off processor suppression, and route only through the dedicated CORE-event toggles — console `DEBUGGING_MODULE_CORE_EVENT_OUT_PUT`, file `FILE_LOGGING_CORE_EVENT_OUT_PUT` → `FILE_LOGGING_CORE_EVENT_FILE_NAME` (`core-events.log`) in every `FILE_LOGGING_MODE` with immediate flush; severity stays orthogonal. | `LogEvent.category`; `LogEventProcessorModule` CORE exemption; `LogEventRouterModule` category-aware console gate; `FileLogSinkModule.writeCoreEvent`; `AsyncFileLogSinkModule` category passthrough; `CoreOperationEventEmitter`/`RegistryOperationEventEmitter`/`TokenOperationEventEmitter` | `LogEventCategoryTest`, `CoreOutputClassificationTest`, `CoreOperationEventTest`, `RegistryOperationEventTest`, `TokenOperationEventTest`, `LogEventRouterModuleTest`, `FileLogSinkModuleTest`, `AsyncFileLogSinkModuleTest`, `FileLoggingIntegrationTest` | covered |
| Root-protection and CORE-event env vars validate at build time (`ROOT_PROTECTION_MODE` enum name, `ROOT_PROTECTION_MAX_ACTIVE_TOKENS >= 1`, file-name rules for `FILE_LOGGING_CORE_EVENT_FILE_NAME`). | `RootProtectionModuleBuilder`; `DebuggingModuleBuilder`; `FileLoggingModuleBuilder` | `RootProtectionModuleBuilderTest`, `DebuggingModuleBuilderTest`, `FileLoggingModuleBuilderTest` | covered |
| `LxModuleSecInt` adoption is opt-in and behavior-neutral by default: `RegistryModule`/`ModuleManagerModule` expose `getSecurityContract()` views delegating to the store `MUTATION_LOCK`; functional module add/replace/remove never passes through the gate; the default `OpenSecurityPolicyModule` permits everything while an injected stricter policy gates only the protection transitions. | `RegistryModule.SecurityContractView`; `ModuleManagerModule.SecurityContractView`/`checkPermission`; `OpenSecurityPolicyModule`; `TokenAuthorizationPolicyModule` | `RegistryModuleSecurityTest`, `ModuleManagerSecurityTest`, `SecurityContractsTest`, `RegistryModuleTest`, `ModuleManagerModuleTest` | covered |
| Token issuance is atomic under `TOKEN_LOCK` (type lookup → `validateScope` → lazy expiry → active-limit check → id → `SecureRandom` secret → record insert → handle build); ANY post-insert failure removes the record and wipes both secret copies — failed issuance leaves no partial token. | `TokenManagerModule.issueToken`/`issueTokenLocked`; `TokenSecretModule.generate`; `TokenRecordModule` ctor copy | `TokenManagerModuleTest`, `TokenSecureStorageTest`, `TokenManagerConcurrencyTest`, `jcstress/TokenManagerStressTest` | covered |
| Token secret material is `char[]` end to end: independent master/handle copies, defensive copy-in/copy-out, constant-time compare inside `TOKEN_LOCK`, `Arrays.fill` wipe on revoke/expire/consume/failed issuance; no `String` is ever created for a token secret and no secret reaches `ProcessingResult` data/messages or audit payloads. | `TokenSecretModule` (`useSecret`/`clear`/`constantTimeEquals`); `TokenRecordModule.copySecret`/`secretForValidation`/`wipeSecret`; `TokenModule`; `TokenOperationEventEmitter` | `TokenSecretModuleTest`, `TokenSecureStorageTest`, `TokenOperationEventTest`, `TokenManagerModuleTest` | covered |
| Revocation and single-use consumption linearize against validation under the same `TOKEN_LOCK`: `ACTIVE → REVOKED` + secret wipe is the linearization point for new authorizations — revoke-first denies every later validation, validate-first lets in-flight work finish; reuse after revoke/expire is impossible because the wiped record secret fails the compare (state check fails first anyway). | `TokenManagerModule.revokeTokenLocked`/`revokeTokensForTargetLocked`/`validateTokenLocked`/`sweepExpiredLocked` | `TokenManagerConcurrencyTest`, `jcstress/TokenManagerStressTest`, `TokenManagerModuleValidationTest`, `RootProtectionTokenTest` | covered |
| `char[]` token/secret discipline cannot defeat `String` intermediates the JVM/GC may retain, heap dumps, or reflection — an accepted, documented bound (D-SEC-10), not a defect; `@Sensitive` remains a marker only. | `LxTokenSecretInt`/`LxSecretStoreInt` contract Javadoc; `docs/core/module-security.md`; `docs/operations/known-issues.md` "Secret material in immutable strings" | `TokenSecureStorageTest`, `SecretManagerModuleTest` pin current wipe/copy behavior | documented-limitation |

## Build, test & release infrastructure

| Guarantee | Enforcing code | Proving test(s) | Status |
|-----------|----------------|-----------------|--------|
| CycloneDX SBOM always generated (`target/bom.{json,xml}`). | `core/pom.xml` cyclonedx-maven-plugin `makeAggregateBom` | Build artifact verified by mat-10 | covered |
| Vulnerability scanning: dep-check CVSS≥7 under opt-in `security-scan`; Trivy HIGH/CRITICAL CI lane (report-only on PR, blocking on push/schedule); weekly cron. | `core/pom.xml` dep-check; `.github/workflows/ci.yml` `vulnerability-scan` | CI lanes verified by mat-10/mat-10b | covered |
| JMH benchmark suite for hot paths, opt-in `benchmarks` profile, no CI gating (D26). | `core/src/jmh/java` (6 classes / 12 benchmarks); pom profile | Benchmark probe run green; `maturity-baseline.md` §10 | covered |
| PIT mutation testing opt-in (`mutation` profile), report-only, default `clean verify` unchanged. | `core/pom.xml` pitest profile | Smoke: 9 mutations / 8 killed (mat-08) | covered |
| Test-tier isolation: default surefire excludes `slow,concurrency,integration`; profiles re-include on demand. | `core/pom.xml` surefire `excludedGroups` + profiles | Profile probes verified (mat-06) | covered |
| Documentation gate is blocking in CI: markdownlint + link check + mermaid render. | `tools/docs/check-docs.sh`; `ci.yml` docs job | `bash tools/docs/check-docs.sh` green | covered |
| Reproducible-build posture: pinned inputs + SBOM/scan provenance evidenced (mat-12b); jar bytes NOT bit-reproducible (documented); `outputTimestamp` hardening deferred. | `core/pom.xml` literal versions; `reproducible-builds-evidence.md` (research artifact) | Evidence doc: pinned-version inventory + dated dependency-tree capture | documented-limitation |

## Related

- [core/module-registry.md](../core/module-registry.md) — typed/keyed module registry and fixed-root guards
- [core/universal-registry.md](../core/universal-registry.md) — UR store contracts this registry's concurrency rows rely on
- [core/bootstrap-and-lifecycle.md](../core/bootstrap-and-lifecycle.md) — boot sequence and lifecycle states behind the lifecycle guarantees
- [core/network-request-sender.md](../core/network-request-sender.md) — sender retry/classification/body-cap behavior
- [core/secrets-management.md](../core/secrets-management.md) — secret store contract and hygiene boundary
- [core/module-security.md](../core/module-security.md) — `LxModuleSecInt` contract and token infrastructure behind the root-protection rows
- [core/output-and-progress-conventions.md](../core/output-and-progress-conventions.md) — `ProcessingResult`/`LogStatus`/progress conventions
- [architecture/module-orientation.md](../architecture/module-orientation.md) — module orientation and verified mermaid wiring
- [api/README.md](../api/README.md) — `Lx*Int` contract catalog referenced by G-API rows
- [reference/configuration/README.md](../reference/configuration/README.md) — all 122 env vars cited by config guarantees
- [development/onboarding.md](../development/onboarding.md) — how to run the proving test suites

---

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-17
