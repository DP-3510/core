# Changelog

All notable changes to this project are documented here. The format is based on Keep a Changelog,
and the project uses semantic versioning once published.

## [2.0.0] - 2026-12-23

### Breaking

- Version bumped to `2.0.0`; the `1.5.x` line is superseded and no backward
  compatibility is provided.
- The `configs` concept is renamed to `modules` end to end: the `io.github.dp3510.core.configs`
  package is now `io.github.dp3510.core.modules`, the seven `*Configurations` configuration objects
  are now `*Module` (`MainModule`, `DebuggingModule`, `FileLoggingModule`, `NetworkModule`,
  `VaultModule`, `ClientsModule`, `PerformanceModule`), builders live under
  `builders/env/modules/`, the secrets-management package is `modules_secrets_management`, and the
  rebuild command is `$ rb-modules` (was `$ rb-config`). Environment variables gained module
  prefixes: the previously unprefixed SSL/Vault knobs were renamed —
  `SSL_ENABLED`→`NETWORK_MODULE_SSL_ENABLED`, `TLS_VERSION`→`NETWORK_MODULE_TLS_VERSION`,
  `SSL_CONTEXT_NAME`→`NETWORK_MODULE_SSL_CONTEXT_NAME`, `KEY_STORE_*`/`TRUST_STORE_*`→
  `NETWORK_MODULE_KEY_STORE_*`/`NETWORK_MODULE_TRUST_STORE_*` (incl. `*_PWD` env vars),
  `mTLS_ENABLED`→`NETWORK_MODULE_MTLS_ENABLED`, `VAULT_USE`/`VAULT_PROTOCOL`/`VAULT_HOST`/
  `VAULT_PORT`→`VAULT_MODULE_*`, `NTW_VAULT_SECRET_*`→`VAULT_MODULE_SECRET_*`, plus
  `DEBUGGING_MODULE_*`, `MAIN_MODULE_*`, `PERFORMANCE_MODULE_STATS_LOG_*`; secret-store keys
  (`KEY_STORE_PWD`, `TRUST_STORE_PWD`, `NTW_VAULT_SECRET_*`) are unchanged. See
  `docs/2.0.0/migration.md`.
- Module orientation: every core class now implements role-based contracts (`Lx...Int` interfaces
  in `interfaces/`), concrete implementations carry the `Module` suffix, composition-root classes
  moved to the new `io.github.dp3510.core.core` package, and builders/modules are registered in
  `BuilderRegistry`/`ModuleFactoryRegistry` for reconstruction. Deprecated `ModuleManager`
  plural additional-module APIs, the deprecated `CoreStarterModule.processing()` overload, the
  deprecated `ModuleManager.getExecutionWorkerPool()` accessor (use
  `getModule(WorkerPoolInt.class)`/`LxExecutionManagerInt`), and the old
  no-arg builder entry points were removed.
- File logging uses a two-level session tree `<base>/<app-session>/current-run → yyyy.MM.dd-NN`
  for every application; the previous flat layout is no longer produced. Per-task log files live
  under `tasks/` inside the session directory and are gated by `FILE_LOGGING_TASK_LOGS_ENABLED`.
- The log audit surface is split into two commands: `$ log-sessions` lists auditable sessions and
  `$ log-audit` runs the audit on a selected session (the old single-command behavior is gone).
- The universal network adapter moved from `tools/other/HttpRequestSender` to
  `tools/network/NetworkRequestSenderModule`, reports stage-tagged classified errors built from
  specific network exception types, and is registered as the fixed-root `network-request-sender`
  module.
- `LxDataLoadControllerInt` methods now return `ProcessingResult<Boolean>`; loaders implement
  `LxExecutableInt.execute()`. `LxModuleBuilderControllerInt` build methods return
  `ProcessingResult<Boolean>`.
- The flat `io.github.dp3510.core.interfaces` package is split into role-based subpackages:
  `interfaces.lifecycle`, `interfaces.commands`, `interfaces.terminal`, `interfaces.progress`,
  `interfaces.logging`, `interfaces.execution`, `interfaces.configuration`,
  `interfaces.performance`, `interfaces.modules`, `interfaces.environment`, and
  `interfaces.network`. All `Lx*Int` contracts (and the `Processing` alias, now in
  `interfaces.lifecycle`) moved; every importer must update its imports. No forwarding stubs
  are provided.
- The `$ allsec-stats` alias was removed; `$ sec-stats` remains the secrets-status command.
- `LxCommandInt.fetchInteractiveInput()` now defaults to `false` — commands that read
  interactive input must opt in explicitly (BC break for downstream command authors).
- `ModuleManager.getExecutionWorkerPool()` removed entirely; use
  `getModule(WorkerPoolInt.class)` / `LxExecutionManagerInt`.

### Added

- Universal execution management framework (`io.github.dp3510.core.execution`): workload/task/
  subtask contracts, cycle and task processors, four data strategies, sequential and parallel task
  schedulers, batch-distribution and partitioning strategies, hierarchical configuration
  resolution, cooperative cancellation tokens, lifecycle states including `STOP_REQUESTED`,
  `STOPPING` and `STOPPED`, run listeners, and the `ExecutionManagerModule` composition root
  exposed through `LxExecutionManagerInt` and `$ exe-stats`/`$ exe-status` commands.
- Performance module (`modules/perf`, `PerformanceTuningModule`): app-level and per-workload
  performance configuration, `PerfCoordinatorModule` umbrella, live performance constraints,
  memory manager with pressure machine/scope registry/temp resources, GC monitoring and
  explicit-GC policy, adaptive policy engine, headless metrics registry with per-workload series,
  metric persistence including per-task `perf.log` records, and `$ prf-stats`/`$ gc` extensions.
- Per-task logging: `TaskLogSessionControllerModule` writes `<slug>.log` and `<slug>.perf.log`
  under `tasks/`, driven by the execution engine's observability emission contract.
- `LogSessionDirectoryNaming` shared naming rules, `LogAuditSessionInfo` session model, and the
  `$ log-sessions` session listing command.
- Network failure taxonomy: `NetworkRequestStage`, typed exception classification, and detailed
  stage/attempt/target/scope error reporting through `ProcessingResult`.
- Module factory and builder registries, fixed-root module keys, and the
  `io.github.dp3510.core.core` composition root (`ModuleManagerModule`, `CoreStarterModule`,
  `CoreBootstrapModule`, `TerminalModule`, `TerminalCommandControllerModule`,
  `ConsoleControllerModule`, `LogOutputModule`, `TerminalInputStreamModule`).
- Documentation under `docs/2.0.0/`: execution, performance, logging, network, conventions
  (command naming, module orientation, progress-vs-MESSAGE reporting), migration guide, and
  per-argument reference pages.
- Test-support hook `ModuleManager.resetForTests()` / `ModuleManagerModule.resetForTests()`:
  restores the shared module registry to its post-seed state (reusing the constructor's seed
  block) so tests do not fight static registry state left by earlier classes. Test/embedded
  use only — not part of `LxModuleRegistryInt` and not a production API.
- Configurable HTTP request retry policy via five new `ClientsModule` fields and env
  variables: `HTTP_REQUESTS_RETRY_DELAY_MS`, `HTTP_REQUESTS_RETRY_BACKOFF_BASE_MS`,
  `HTTP_REQUESTS_RETRY_BACKOFF_MAX_MS`, `HTTP_REQUESTS_RETRY_JITTER_MS` (all milliseconds,
  `>= 0`, default `0`) and `HTTP_REQUESTS_RETRYABLE_FAILURE_STAGES` (comma-separated
  `NetworkRequestStage` tags; empty means every classified failure stage stays retryable).
  `NetworkRequestSenderModule` resolves them per send from `ModuleManager.getClientsModule()`;
  a non-zero backoff base replaces the fixed delay with exponential backoff
  (`base * 2^(attempt-1)`, capped by the max), jitter adds a random offset, and a non-empty
  stage allowlist fails non-matching stages fast instead of retrying. All defaults reproduce
  the previous fixed-delay/retry-everything behavior exactly.
- Aggregate HTTP response-body budget (ur-15 / DEV-003, decision D-UR-4): new
  `HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES` env variable and
  `ClientsModule` field (long, `> 0`, default `1073741824` = 1 GiB) bounding
  the sum of concurrently buffered `InputStream` response bodies across **all**
  in-flight `HttpResponseBodyReaderModule` reads via the shared
  `HttpResponseBodyBudgetModule` reservation counter (per-chunk acquire before
  buffering, release on every exit path). The per-response
  `HTTP_RESPONSE_MAX_BODY_BYTES` cap is unchanged; an exhausted aggregate
  budget rejects the read at `[body-read]` with local cause
  `aggregate-body-budget` and WARNING status — the attempt stays retryable
  under the normal stage policy.
- Minimal OOM degraded mode (ki-10 / D4): `ModuleManager.isOutOfMemoryDetected()` flips on the
  first caught `OutOfMemoryError` (exposed via `CoreRuntimeStatus` /
  `$ runtime-status`); `RuntimeDegradedModeModule.reportOutOfMemory` emits exactly one bounded
  emergency report with a preallocated `System.err` fallback; `catch (OutOfMemoryError)` is
  wired ahead of the `Throwable`/`Exception` handlers on the execution and terminal hot paths
  so counters, permits and exactly-once claims still release; observability shed guards skip
  `ExecutionTaskLogSupport.emit*`, `PerfMetricsFacade.record*` and progress-session creation
  while degraded. Full degraded mode (memory reserve, admission freeze) remains future work.
- Opt-in cancellation abandon watchdog (ki-11 / D5): new
  `EXECUTION_MODULE_CANCELLATION_ABANDON_TIMEOUT_MS` env var and
  `ExecutionModule` field (long, default `0` = disabled — bit-identical
  status quo). When `> 0`, the lazily created daemon
  `execution-abandon-watchdog` thread force-finalizes runs that stay
  unresponsive past the timeout: interrupt escalation
  (`interruptThreads=true`) → 250 ms grace → the shared `forceFinalizeRun`
  path with reason `cancellation-abandoned`. Applies to every cooperative
  cancel entry point including `FAIL_FAST` sibling cancels; exactly-once
  notification guarantees are preserved (the zombie's late completion emits
  nothing). New `ExecutionModule` constructor overload keeps the previous
  12-argument signature source-compatible.
- Universal registry framework (`io.github.dp3510.core.registry` +
  `interfaces/registry`, ur-01..ur-08): `LxRegistryInt`, `LxRegistryEntryInt` and
  `LxRegistryManagerInt` contracts with `RegistryModule`/`RegistryManagerModule`
  implementations — typed+keyed entries under one monitor, immutable entry
  metadata, ACTIVE/REMOVED tombstones, UNLOCKED/LOCKED lock states, atomic
  `RegistryMutationBatch`/`mutateUnlocked`, a bootstrap phase driven by
  `RegistryBootstrapModule`, root-registry protection gated by the
  `RegistryUnlockToken` capability, and consumer-owned NON-ROOT stores that
  self-register through `ModuleManager.registerConsumerRegistryStore`.
  The module/builder/factory registries, the terminal command registry, the
  secret store, and the execution workload registry are now backed by dedicated
  registry stores; all pre-existing public contracts keep their signatures.
- Log event interception pipeline (`tools/debugging` + `interfaces/logging`,
  ur-10/ur-11): immutable `LogEvent<T>` model plus the four stage contracts
  `LxLogEventGeneratorInt`, `LxLogInterceptorInt`, `LxLogProcessorInt` and
  `LxLogRouterInt` with `LogEventGeneratorModule`/`LogEventProcessorModule`/
  `LogEventRouterModule`/`LogEventPipelineModule` implementations, hosted by
  `LogOutputModule` (`emitEvent`, `registerLogInterceptor`,
  `unregisterLogInterceptor`).
- Structured registry-operation log events (ur-13): every registry mutation
  emits one `RegistryOperationEvent` (`RegistryOperationKind`, 12 kinds)
  through the log pipeline; read paths, seed batches and test-support clears
  deliberately emit nothing.
- Root protection modes and token-based root mutation (core-2.0 stage 1,
  section 03): `RootProtectionMode` (`STRICT_PROTECTION` fail-safe default /
  `DYNAMIC_ACCESS`) is selected once inside `RegistryBootstrapModule.completeBootstrap()`
  and latched into `RegistryManagerModule` — same-mode re-selection is idempotent,
  different-mode and post-`COMPLETED` selection are rejected, and the mode only
  gates post-bootstrap token issuance (`isRootTokenIssuancePermitted`). Every
  `core-root` mutation now requires an `LxTokenInt` scoped to the registry id —
  `UNLOCK` for `requestUnlock(token)`, `WRITE` inside the atomic
  `mutateUnlocked(token, batch)` window — minted through
  `RegistryBootstrapModule.issueRootUnlockToken()` under the registered
  `registry-unlock` token type (`RegistryUnlockTokenTypeModule`, scope
  `{UNLOCK, WRITE}` on `core-root`, reusable until revoked, capped by
  `ROOT_PROTECTION_MAX_ACTIVE_TOKENS`, default `8`). The specialized
  `RegistryUnlockToken` class is removed in favor of the universal token
  infrastructure (`TokenManagerModule`, `LxTokenManagerInt`). New env vars:
  `ROOT_PROTECTION_MODE`, `ROOT_PROTECTION_MAX_ACTIVE_TOKENS`.
- CORE log-event category (core-2.0 stage 1, section 03): `LogEvent` carries a
  `LogEventCategory` (`ROUTINE`/`CORE`) orthogonal to `LogStatus` severity.
  CORE-category events — registry operations, protection-mode selection,
  module-registry management ops, lifecycle state changes, shutdown steps, and
  token lifecycle (`CoreOperationEventEmitter`, retagged
  `RegistryOperationEventEmitter`/`TokenOperationEventEmitter`) — are created
  regardless of display config, bypass the all-channels-off processor
  suppression, and route only through the dedicated toggles
  `DEBUGGING_MODULE_CORE_EVENT_OUT_PUT` (console) and
  `FILE_LOGGING_CORE_EVENT_OUT_PUT` / `FILE_LOGGING_CORE_EVENT_FILE_NAME`
  (dedicated `core-events.log` audit file in every `FILE_LOGGING_MODE`,
  immediate flush). `LxLogSinkInt` gained a 4-arg `print` overload carrying the
  category; existing sinks keep working through the default delegation.
- Universal module security contract and polymorphic token infrastructure
  (core-2.0 stage 1, section 02 / AUD-002): new `interfaces/security` package —
  `LxModuleSecInt` (opt-in protection contract: `ModuleProtectionState`,
  LOCK/UNLOCK/PROTECT/UNPROTECT transitions, the `checkPermission` pre-execution
  gate), `LxSecurityPolicyInt` decision SPI (`OpenSecurityPolicyModule` default,
  `TokenAuthorizationPolicyModule`, `RootRegistrySecurityPolicyModule`),
  `LxTokenInt`/`LxTokenManagerInt`/`LxTokenScopeInt`/`LxTokenSecretInt`/
  `LxTokenTypeInt` plus the `SecurityOperationKind`, `SecurityTokenState` and
  `ModuleProtectionState` enums. New `security/` implementations:
  `TokenManagerModule` (seeded typed module behind
  `ModuleManager.getTokenManager()`; atomic issue/validate/revoke under one
  `TOKEN_LOCK`, lazy expiry, per-type active-token limits, single-use consume,
  `char[]`-only secret handling with constant-time compare), `TokenModule`,
  `TokenRecordModule`, `TokenScopeModule`, `TokenSecretModule`,
  `RegistryUnlockTokenTypeModule` (`registry-unlock` type), and the
  `TokenOperationEvent`/`TokenOperationKind`/`TokenOperationEventEmitter`
  audit triple. `RegistryModule` and `ModuleManagerModule` expose their
  `LxModuleSecInt` surface through `getSecurityContract()` views
  (`ModuleManager.getModuleRegistrySecurity()`); the privileged registry
  paths (`requestUnlock(LxTokenInt)`, `mutateUnlocked(LxTokenInt, batch)`)
  now take universal tokens instead of the removed `RegistryUnlockToken`
  capability class. User-defined token types are first-class via
  `LxTokenManagerInt.registerTokenType`.
- Per-module custom-configuration switches: twelve new optional boolean
  environment variables (`MAIN_MODULE_IS_CUSTOM`, `DEBUGGING_MODULE_IS_CUSTOM`,
  `FILE_LOGGING_IS_CUSTOM`, `EXECUTION_MODULE_IS_CUSTOM`,
  `PERFORMANCE_MODULE_IS_CUSTOM`, `PERF_MODULE_IS_CUSTOM`,
  `ROOT_PROTECTION_IS_CUSTOM`, `SECURITY_MODULE_IS_CUSTOM`,
  `TERMINAL_PROGRESS_IS_CUSTOM`, `CLIENTS_MODULE_IS_CUSTOM`,
  `NETWORK_MODULE_IS_CUSTOM`, `VAULT_MODULE_IS_CUSTOM`) gate each env module
  builder. Absent or `true` preserves the existing behavior; `false` ignores
  every custom environment variable of that module and builds it with pure
  defaults; an invalid value fails the module build.
- Core bootstrap failsafe mode: new optional `MAIN_MODULE_FAILSAFE_MODE`
  boolean env variable (default `false`) and `MainModule.FAILSAFE_MODE` field.
  When `true`, any core bootstrap failure — both the `CoreStarterModule`
  error-result path and the `CoreBootstrapModule` exception path — engages the
  shared `TerminalKeepAliveModule.ensureNonDaemonTerminalAlive()` helper: the
  `TERMINAL` module is initialized non-daemon, or an existing inactive terminal
  is upgraded to non-daemon **in place** (preserving its command registry), and
  started regardless of the `startTerminal` flag, a `WARNING` is logged, and the
  original failure `ProcessingResult` is returned unchanged. The non-daemon
  input loop pins JVM exit, so the operator keeps a fully workable terminal
  while the core lifecycle stays `FAILED`. The flag is re-read from the
  environment at failure time inside `CoreBootstrapModule.tryFailsafeTerminalKeepAlive`,
  so it still applies when `MainModule` itself failed to build.
- Failsafe mode now also suppresses `ShutdownControllerModule.shutdown(status)`
  with `status != 0` while the bootstrap window is open — gated by the new
  one-way `ModuleManager` markers `KEEP_ALIVE_TERMINAL_ENGAGED` (set by the
  keep-alive helper before `start()`) and `NORMAL_TERMINAL_SESSION_ESTABLISHED`
  (set by a real `TerminalModule.start()` only while the keep-alive is not
  engaged). Once a normal terminal session exists the failsafe suppression is
  permanently inert; a survived keep-alive keeps it for the session. A
  suppressed call returns a `WARNING` result, never claims the shutdown latch,
  runs no teardown and no `SHUTDOWN_HANDLER`, and leaves `SHUTDOWN_RESULT` null
  so a later `shutdown(0)` still works; `status == 0` is never suppressed.
- Survivable never-terminate mode: new optional `MAIN_MODULE_NEVER_TERMINATE_MODE`
  boolean env variable (default `false`). When `true`, every
  `ShutdownControllerModule.shutdown(status != 0)` is suppressed for the app
  lifetime through the same keep-alive-gated path — no latch claim, no
  lifecycle marks, no teardown, no `System.exit` — while `status == 0`
  (`$ terminate`, `stop()`, `GracefulStop`) always runs the full sequence. The
  flag is read at shutdown-call time via `ModuleManager.getEnvironment()`;
  suppression additionally requires `TerminalKeepAliveModule`'s ensure to
  succeed, and `MAIN_MODULE_NEVER_TERMINATE_MODE` subsumes
  `MAIN_MODULE_FAILSAFE_MODE` when both are set.
- Default-preset fallback for module builds: new optional
  `CORE_DEFAULT_PRESET_FALLBACK` boolean env variable (default `false`) and a
  new `LxBuildableInt.buildDefaultPreset()` default method (returns an
  "unsupported" error; BC-safe). When enabled, a failed `build()` inside the
  core module groups (`buildBasicModules`/`buildAdditionalModules`) falls back
  to the builder's factory-default preset — all twelve env builders override
  `buildDefaultPreset()` with an empty-environment rebuild — placing the module
  with a `WARNING` naming its key while the original failure keeps its `ERROR`
  logs. **No module is excluded**: a `main-module` fallback produces
  `CORE_AUTO_START=false` and skips the full bootstrap, and security-posture
  defaults can weaken `vault-module` (`VAULT_MODULE_USE=false`) and `network-module`
  (`NETWORK_MODULE_SSL_ENABLED=false`/`NETWORK_MODULE_MTLS_ENABLED=false`). Builders without preset support
  (e.g. the HTTP client builders) keep the original failure; scope is the L0
  core groups only.
- `TerminalModule.ensureNonDaemon()`: new synchronized pre-start API that
  flips the daemon flag in place (rejected while the terminal thread is alive,
  idempotent) so an existing terminal — including its command registry — can be
  upgraded to non-daemon instead of replaced; `daemonThread` is now `volatile`.
- File-logging file names now own the `.log` suffix: `FileLoggingModule`
  normalizes `FILE_LOGGING_ALL_IN_ONE_FILE_NAME`,
  `FILE_LOGGING_CORE_EVENT_FILE_NAME` and
  `FILE_LOGGING_TERMINAL_SESSION_FILE_NAME` through
  `FileLoggingModule.ensureLogFileSuffix`, appending `.log` when the
  configured value lacks it (any letter case). The env builder validates the
  raw name but runs the differ-checks on the normalized names, so `core` and
  `core.log` collide as before. Extensionless values previously produced files
  the `*.log`-based audit and session scanners could not see; they now resolve
  to the suffixed file. Note: an existing extensionless configuration starts
  writing to the new `*.log` file name on the next run — old extensionless
  files are left untouched.

- Survivable-liveness hardening (`core-survivable-liveness`): when
  `MAIN_MODULE_FAILSAFE_MODE` or `MAIN_MODULE_NEVER_TERMINATE_MODE` is set,
  `CoreStarterModule` engages the new `JvmLivenessSentinelModule` right after
  `BASIC_STARTED` — a single-flight non-daemon `jvm-liveness-sentinel` thread
  that pins the JVM for the app lifetime so a `main()`-return cannot exit the
  process while a survivable mode demands it stays alive. The sentinel never
  initiates an exit (invisible to `shutdown(0)`, `terminate()`, `$ g-stop`,
  `Runtime.halt`) and exits on interrupt or `SHUTTING_DOWN`/`TERMINATED`;
  `ModuleManager.resetForTests()` stops it for test isolation.
  `MAIN_MODULE_NEVER_TERMINATE_MODE` now also engages the non-daemon terminal
  keep-alive at bootstrap so the operator terminal actually works after
  `main()`-return (a keep-alive failure logs `WARNING` and never fails
  bootstrap), and `ShutdownControllerModule` gained the additive
  `terminate()` bypass — the named intentional-terminate entry used by `$ terminate`
  and `stop()` — which skips survivable-mode flag verification unconditionally
  (`shutdown(0)` keeps its immediate-claim behavior for BC). Suppression
  semantics are otherwise unchanged: NEVER_TERMINATE still suppresses every
  `status != 0` shutdown for the app lifetime and FAILSAFE only during the
  bootstrap window; an already-engaged keep-alive keeps NEVER_TERMINATE
  suppressing even when a fresh ensure re-invoke fails (the engaged marker is
  an engagement latch, not a liveness check), while FAILSAFE still requires a
  fresh keep-alive success per suppressed call. `TerminalModule.start()` now
  latches `NORMAL_TERMINAL_SESSION_ESTABLISHED` only for non-daemon sessions,
  so a daemon start can no longer close the failsafe suppression window early.
- `--opt` terminal meta flag: `<command> --opt` prints a compact argument table
  (name + description) as a short alternative to `--help`.
- New env knobs: `TERMINAL_MAX_CONCURRENT_COMMANDS` (default 32, fail-fast permit
  gate for command threads), `EXECUTION_MODULE_BATCH_QUEUE_CAPACITY` (1024) and
  `EXECUTION_MODULE_BATCH_OFFER_TIMEOUT_MS` (30000) bounding the workload batch
  distributor (block-with-timeout then fail-fast), `MODULE_BUILDING_IS_CUSTOM`.
- New stats commands `$ tok-stats`, `$ root-stats`, `$ filelog-stats`;
  `$ exe-stats` gained an execution-configuration section; `$ all-stats` now
  includes the terminal configuration section.
- `ConsoleControllerModule.refreshTerminalWidth()` /
  `TerminalInputStreamModule.refreshTerminalWidth()` for on-demand terminal
  width re-probe; the footer hierarchy invariant (metrics → progress →
  completion → input) is codified by byte-level tests.
- Five new jcstress scenario classes covering the terminal command controller,
  command input stream, progress display coalescing, metrics registry eviction,
  and file-log sink close/overflow races.

### Changed

- Relicensed from GPLv2 to the Apache License, Version 2.0.
- Progress reporting convention: progress-style output renders as nested progress bars;
  `LogStatus.MESSAGE` is reserved for genuine milestones. Documented in
  `docs/2.0.0/usage/progress-and-messages.md`.
- `NetworkRequestSenderModule` retry notices now log at `WARNING` instead of `MESSAGE`.
- `ModuleManager` is a thin static facade over `ModuleManagerModule`; module accessors use the
  `getXModule`/`setXModule`/`initXModule` naming.
- `CommandSetter` is now `CommandSetterModule` with grouped command registration; new commands
  include `$ exe-stats`, `$ exe-status`, `$ log-sessions` and the interactive `$ log-audit`.
- `EXECUTION_MODULE_MAX_WORKLOADS` ceiling semantics are now enforced atomically: a positive
  value is a hard ceiling (overshooting `runWorkload` calls are rejected), and `<= 0` in a
  programmatically built `ExecutionModule` means unlimited concurrent workloads — previously
  `0` rejected every run. The env builder still requires `>= 1`, so unlimited is reachable only
  programmatically.
- Cancellation interrupt escalation is now functional: engine task-run worker threads register on
  their cancellation token, so `requestCancellation(reason)` and the shutdown escalation phase
  actually interrupt tracked threads. Previously the tracking machinery was never wired and
  escalation was inert. Cooperative polling remains the primary mechanism; tasks ignoring
  interrupts are unaffected.
- Closed perf metric scopes are evicted from `PerfMetricsRegistryModule` on `closeScope` after
  the scope-summary is persisted — closed scopes are no longer queryable via
  `fetchSeriesSnapshot`/`fetchAllSeriesSnapshots` (they previously stayed queryable until
  unregistered). This bounds registry growth for per-task scope keys.
- Fixed-root module registry is hardened: `storeFixedRootModule` validates fixed-root
  type/key pairs and rejects `null` modules instead of clearing fixed-root entries;
  `LxProgressControllerInt` is now a fixed-root type whose typed and keyed
  `terminal-progress-controller` entries are written atomically. Consumer calls that previously
  mutated or cleared fixed roots through the registry are now rejected with `WARNING`.
- Remote Vault secret loading (`NetworkSecretsLoaderModule.fetchSecrets`) now honors three new
  per-client fallback flags — `CUSTOM_HTTP_CLIENT_FALLBACK_ENABLED` and
  `DEFAULT_HTTP_CLIENT_FALLBACK_ENABLED` (default `true`), and
  `TRUST_EVERY_ONE_HTTP_CLIENT_FALLBACK_ENABLED` (default `false`, secure opt-in). Setting a
  flag to `false` excludes that client from the fallback chain. Behavior change: the insecure
  trust-everything client is no longer an implicit fallback — it is only tried when
  `TRUST_EVERY_ONE_HTTP_CLIENT_FALLBACK_ENABLED=true` is set explicitly; an unconfigured
  deployment (missing or non-`ARE_SET` `CLIENTS_MODULE`) also excludes it.
- Execution run state is now single-sourced (ki-12 / D6): `WorkloadRun.getState()` and
  `TaskRun.getState()` derive from the bound `LifecycleControllerInt` instead of a volatile
  mirror field. `setState` was removed from both engine-internal models and
  `TaskRun.trySetTerminalOutcome` no longer takes a lifecycle-state argument; unbound instances
  (tests, hand-built descriptors) fall back to the recorded outcome. The scheduler's
  `taskRunStates` bookkeeping (`ExecutionSchedulerInt.fetch*`/`mark*`) is formally a
  diagnostic-only projection — lifecycle truth remains `fetchWorkloadStates()` plus listener
  events.
- File logging writes are now asynchronous: `FileLoggingControllerModule` installs
  `AsyncFileLogSinkModule`, an ordered bounded-queue wrapper (capacity 8192, blocking-put
  backpressure) drained by a dedicated daemon writer thread, so blocking file I/O no longer
  runs inside `LogOutputModule`'s output lock. Per-file line order is unchanged; orderly
  shutdown still drains the queue before the run directory is renamed, while a hard JVM kill
  can now lose the queued-but-unwritten tail.
- `ProcessingResult` emission is rewired through the log event pipeline
  (ur-11): the constructor builds a `LogEvent` carrying its own `createdAt`
  and routes it through interceptors → processor → router inside
  `LogOutputModule`. Console/file output stays byte-identical and all
  `*_OUT_PUT`/`FILE_LOGGING_*` toggles keep their semantics; `*WithoutOutput`
  factories still emit nothing. Interceptor errors drop the event and
  processor errors suppress it — new failure modes that did not exist when
  emission was a direct `print` call.
- Registry stores expose concrete `getRegistryStore()` accessors on
  `ModuleManagerModule`, `TerminalModule`, `SecretManagerModule`,
  `ExecutionManagerModule`, `BuilderRegistry` and `ModuleFactoryRegistry`
  for inspection/test use — they bypass facade guards and secret-lock
  discipline; production code should use the `Lx*Int` contracts instead.
- `SecretManagerModule.put("", secret)` is now rejected with an `ERROR`
  result: the universal keyed store refuses empty keys, where the previous
  `ConcurrentHashMap` silently stored them (ur-07).
- `storeFixedRootModule` now validates declared fixed-root type↔key pairs
  atomically (ur-06, DEV-002): mismatched or undeclared pairs that were
  previously accepted are rejected with `WARNING`, and the typed+keyed
  write is a single all-or-nothing `RegistryMutationBatch`.
- Registry mutations emit one structured `RegistryOperationEvent` log
  record each (ur-13): routed line text and volume are unchanged, but the
  event payload type is new for custom `LxLogSinkInt` consumers.
- Registry-backed stores add log volume on existing paths: terminal
  command registration now emits the store's `register()` result per
  `placeCommand` (~30 extra INFO lines at startup), and a duplicate
  workload registration emits the store's WARNING plus the module's ERROR
  (two lines where the CHM path emitted one).
- `SecretManagerModule` mutations now propagate the backing store's
  result honestly (ur-07): under a LOCKED consumer store `put`/`remove`/
  `clear` fail with an error and keep the secret ACTIVE (the displaced
  array is not zeroed), and `useAndClear` on a rejected removal skips the
  action entirely — previously CHM mutations always reported success.
  Unreachable through the public API today (consumers cannot lock the
  store); documented for completeness.
- `LxSecretStoreInt` Javadoc and the secrets-management docs now state the
  actual copy semantics — `put` stores a defensive copy of the caller's
  input array (never retained) and `get` returns a defensive copy — replacing
  the earlier reference-semantics claim (BUG-003).

### Fixed

- `ExecutionCancellationToken.checkpointVersion` increments are now atomic — `awaitCheckpoint`
  waiters can no longer miss a checkpoint under concurrent `checkpoint()` bursts.
- `ExecutionManagerModule` run admission is atomic and post-registration escapes roll back the
  capacity slot, `activeRuns` entry, and completion latch without leaking slots or firing consumer
  notifications.
- `SecretManagerModule.put` zeroes the previously stored secret on rotation, and all
  fetch/mutate paths are serialized so `get`/`use`/`useAndClear` can never return a partially
  zeroed array.
- HTTP response bodies are bounded by the new `HTTP_RESPONSE_MAX_BODY_BYTES` env variable
  (`ClientsModule`, default 1 GiB). Exceeding the cap fails the request with a `body-read`-stage
  `response-body-size-limit` error; the partial body is discarded and never returned as success.
- `GcControllerModule` rate-limit check-and-record (cooldown, window size, allow-time recording)
  now runs inside one lock — concurrent `evaluateGcRequest` callers can no longer exceed
  `PERF_GC_REQUEST_MAX_PER_WINDOW` or bypass `PERF_GC_REQUEST_COOLDOWN_MS`.
- Terminal command dispatch and the terminal input loop now catch `Throwable`: an `Error` thrown
  by a command's `processing()` is logged and cleaned up on the command thread instead of killing
  it unlogged, and an `Error` in input routing can no longer kill `terminal-thread`. No
  `ProcessingResult` is constructed inside `COMMAND_LOCK`.
- `GcMonitorModule` and `MemoryCaptureModule` now resolve platform MXBeans (and the default
  allocation probe) when an injectable dependency is `null` — "not provided" yields a functional
  module instead of an empty collector/capture list, while an explicit empty collection stays
  respected as the intentional "absent" degrade. This fixes the production path where
  `GcControllerModule`'s convenience constructors forwarded `null` GC beans and every
  `buildSnapshot()`/notification registration saw zero collectors.
- `ShutdownControllerModule.shutdown` isolates every step (execution drain, performance monitor,
  perf module, file logging, shutdown handler): a failing step can no longer skip the remaining
  cleanup or JVM exit, and the aggregate result reports the failure. `WARNING`-level step results
  stay non-fatal.
- `LogEventRouterModule` console gating: `LogEventCategory.CORE` events now require **both**
  `DEBUGGING_MODULE_CORE_EVENT_OUT_PUT` **and** the per-status `*_OUT_PUT` toggle for their
  `LogStatus` — previously the dedicated toggle alone decided console output, so
  `DEBUGGING_MODULE_INFO_OUT_PUT=false` still printed `[INFO]`-prefixed management lines
  (registry stores, module sets, lifecycle marks). The dedicated file channel is unchanged:
  CORE-category events still route to `FILE_LOGGING_CORE_EVENT_FILE_NAME` gated only by
  `FILE_LOGGING_CORE_EVENT_OUT_PUT`.
- The trust-everything `HttpClient` (`TrustEveryOneHttpClientBuilder`) now genuinely bypasses
  **both** TLS chain-of-trust **and** hostname/SAN verification: the builder constructs the new
  `TrustEveryOneHttpClientImpl` (`tools/network`), a `java.net.http.HttpClient` subclass backed
  by OkHttp whose trust-all `X509TrustManager` and always-true `HostnameVerifier` replace the
  previous JDK client — which always enforced HTTPS SAN/hostname verification even with endpoint
  identification disabled, so the old build was never actually trust-all. The SEC-001 double
  opt-in (`BUILD_TRUST_EVERY_ONE_HTTP_CLIENT` + `TRUST_EVERY_ONE_HTTP_CLIENT_OVERRIDE`), the
  `SECURITY`-level build/use logs, the configured TLS version pin (now via the OkHttp
  `ConnectionSpec`), and the `DEFAULT`/`CUSTOM` clients (unaffected plain JDK clients) are
  unchanged. Documented adapter limitations: response bodies are fully buffered before the
  caller's `BodyHandler` sees them, `HttpResponse.sslSession()` returns empty, HTTP/2 push
  promises are unsupported, the returned `CookieManager` is not wired into the transport, and
  redirects are never followed (`Redirect.NEVER` parity). New compile dependency
  `com.squareup.okhttp3:okhttp-jvm:5.5.1`.
- Terminal session capture can no longer persist secrets: every capture kind
  (command, continuation, command-answer, invalid, approval-answer) passes
  spec-aware masking plus `SecretScrubber`; parser error echoes are scrubbed;
  approval answers get the same sensitive-flag masking as command lines.
- Unbounded resident state eliminated: progress `FINALIZED_SESSION_IDS`,
  workload batch queue, per-scope metric names, registry REMOVED tombstones,
  cancellation-token checkpoint hooks, stream-failure queue, and continuation
  line length are all bounded with declared overflow policies.
- Lock discipline: consumer progress-renderer callbacks and `ProcessingResult`
  construction moved out of `DISPLAY_LOCK`/`COMMAND_LOCK`/`INPUT_LOCK`;
  file-log sink declares per-category overflow (CORE blocks, ROUTINE
  drop-oldest) instead of blocking console output under `OUTPUT_LOCK`.
- `FILE_LOGGING_ENABLED=true` with unset `FILE_LOGGING_BASE_DIRECTORY` now
  fails with a clear error instead of creating a `not-set/` directory.
- Stale `clearFooterBlock()` after teardown `commitFinal` eliminated
  (`footerBlockVisible` guard in the progress display coalescer).
- Command thread creation is capped by `TERMINAL_MAX_CONCURRENT_COMMANDS`;
  slot claim, scanner install, and stream clear no longer run inside
  `COMMAND_LOCK`.

### Security

- Token scope is now an immutable snapshot (AUD-SEC-001): `issueToken`
  normalizes any caller-supplied `LxTokenScopeInt` into a built-in
  `TokenScopeModule` shared by the record and the handle, so mutating a
  foreign scope object after issuance can no longer alter the token's
  effective privileges; a normalized scope with a null/empty target id or
  operation set now rejects issuance with `scope-rejected`.
- All user-defined token SPI now runs outside `TOKEN_LOCK` (AUD-SEC-003):
  issuance callbacks (`validateScope`, the per-call `getMaxActiveTokens`,
  scope getters) execute in a lock-free phase, the cheap type scalars
  (secret length, default TTL, single-use) are bound once at
  `registerTokenType`, and `validateToken` splits into a lock-free preview —
  `authorizeUse`, `getSecret()`/`useSecret`, and the secret compare — followed
  by a `TOKEN_LOCK` commit that re-verifies record identity, the new record
  `VERSION` epoch, and `ACTIVE` state. Any interleaved revoke/consume/expiry
  transition now denies validation with the new `state-changed` audit detail
  (transitions caught by the `ACTIVE`/lazy-expiry rechecks deny `not-active`);
  revocation-vs-validation and consume-vs-validation linearization are
  preserved, and a blocking callback stalls only its own call.
- Documented the token trusted-identity boundary (AUD-SEC-002): the `owner`
  argument of `LxTokenManagerInt.issueToken` and the `revoker` argument of
  `revokeToken`, `revokeTokensForTarget`, and the impl-only
  `registerPrivilegedRevoker` are unauthenticated claims verified only for
  internal consistency (owner equality or privileged-set membership);
  supplying truthful identities is the composition root's responsibility and
  `TokenManagerModule` stays identity-provider-independent.
- Closed the generic-mint path to root unlock (FINAL-SEC-004, hybrid
  disposition): `LxTokenTypeInt` gained the `isPubliclyIssuable()` default
  method (bound once at registration); public `issueToken` now rejects
  non-publicly-issuable types with `type-not-issuable`, and public
  `registerTokenType` rejects the reserved `registry-unlock` id with
  `reserved-type-id` (anti-squat). Privileged issuance and registration are
  impl-only (`issuePrivilegedToken`, `registerPrivilegedTokenType`) and bind
  a `PRIVILEGED_TYPE_TOKEN` stamp onto issued `TokenModule` handles; on ROOT
  registries, `UNLOCK`/`WRITE` now additionally requires that stamp, so a
  publicly registered permissive type can no longer mint a root-capable
  credential regardless of its declared scope. Custom token types keep every
  non-root capability. Module replacement (`ModuleManager.replaceModule`)
  remains a documented trusted-JVM operation — `STRICT_PROTECTION` is not a
  sandbox against hostile in-process code.
- Moved registry token applicability resolution before `MUTATION_LOCK`
  (FINAL-SEC-002): `requestUnlock(token)`, `mutateUnlocked`, and
  `applySeedBatch` now evaluate `isUnlockTokenApplicable` (scope binding
  plus the ROOT privileged-type stamp check) before acquiring the registry
  monitor, so foreign `LxTokenInt`/`LxTokenScopeInt` implementations never
  run user code inside the critical section; deny details are unchanged.
- Recorded the FINAL-SEC-003 Model A disposition for token identity trust:
  `owner`/`revoker` strings are trusted claims — recorded and compared
  verbatim, never independently authenticated — and the privileged channel
  (`registerPrivilegedRevoker`, `registerPrivilegedTokenType`,
  `issuePrivilegedToken`) stays impl-only on the concrete
  `TokenManagerModule`, reachable only by an in-process cast.
  `RegistryBootstrapModule.issueRootUnlockToken` is documented as the
  authorized production caller for privileged token operations and the
  designated composition-root site for privileged-revoker registration.
  Contract tests now pin the impl-only surface (`SecurityContractsTest`) and
  the verbatim-claim revocation semantics (`TokenManagerModuleValidationTest`).
  No behavior change — documentation and test coverage only.
- Session-capture and approval-answer paths scrub/mask secret material before
  persistence (invalid lines, continuation fragments, interactive answers);
  comments document framework-forced String residuals (Spring `Ssl`, Vault
  response bodies) and the trust-every-one TLS fallback risk.

## [1.5.1] - Unreleased

### Added

- Reusable terminal progress output in `io.github.dp3510.core.tools.progress`: percent- and
  step-based sessions with immutable `TerminalProgressState`, interchangeable interactive,
  pre-terminal, and simple renderers selected by environment, a process-wide
  `TerminalProgressControllerModule` registered in `ModuleManager`, `TerminalProgressRunnerModule` for
  synchronous compositions, and `TerminalProgressCommandAdapter` for interruption-aware `$`
  commands. Running progress lines render yellow, completion green, and
  interrupted or failed states red; the final state is emitted exactly once as a colored
  `ProcessingResult` line while file logs keep the plain-text form.
- Terminal progress sessions gained an optional description and richer live/final output:
  `startProgress(name, description)` and `startStepProgress(name, totalSteps, description)`
  overloads on `LxProgressControllerInt` (the original signatures delegate with `null`,
  so existing callers are unaffected), the description renders inside the `DESC` column of the
  same strict progress line and appears in the start and final log messages, a fixed 9-character
  ETA column shows `~HH:MM:SS` while running — computed from the velocity between the last two
  progress samples combined with the since-start average, taking the larger estimate so the ETA
  never underestimates the long-run pace (`~--:--:--` at 0% or 100%, on final or interrupted
  states, and when under a second remains) — and final messages now report
  the elapsed duration (`completed in ...`, `interrupted after ...`, `failed after ...`).
  `TerminalProgressRunnerModule.processing(name, steps, description, task)` gained a matching
  description overload.
- Strict fixed-width terminal progress lines: every live and final progress row renders as one
  `NAME(24) [BAR] PCT(13)% ETA(9) DESC(D)` line — the percent always shows exactly 9 decimals
  (`0.000000000%` … `100.000000000%`), the ETA column is always reserved, names are capped at 24
  characters and descriptions at 48 with a trailing `~` truncation marker, the effective line
  width is clamped to `[71, 120]`, and nested sessions render as flat strict rows root→leaf with
  the collapsed `… +N more` summary emitted as a valid strict line. The former caption row, the
  ` · ~HH:MM:SS left` suffix, and the one-third-width bar cap were removed.
- New terminal commands: `$ env` lists the environment variables visible to core as a strict
  table (`EnvListCommand`), `$ env-var` inspects one variable in detail (`EnvVarInspectCommand`
  plus `terminal/tools/EnvironmentInspectorTool`), `$ env-edit` edits an existing runtime
  environment variable and then prints the same detail view
  (`EditEnvironmentVariableCommand`), and `$ log-audit` audits the core log files of the current
  or latest run (`LogsAuditCommand` plus `tools/debugging/audit/` — log line parser, streaming
  file reader, per-file and aggregate audit statistics, and `LogAuditTargetResolverModule` for active
  and archived run-folder selection). `$ env` implements
  `LxNonInteractiveCommandInt`; `$ log-audit`, `$ env-var`, and `$ env-edit` stay interactive
  `LxCommandInt` implementations (`quit` cancels).
- `CoreStarterModule` bootstrap progress through `CoreBootstrapProgressModule`: a 14-unit
  `core-bootstrap` step-mode session with aggregate skipped-step accounting when
  `CORE_AUTO_START=false`, finalized exactly once without changing bootstrap results or terminal
  startup order.
- Live btop-style performance metrics in the terminal footer through the new
  `io.github.dp3510.core.tools.performance` package: `PerformanceMetrics` captures an
  immutable `java.lang.management` MXBean snapshot (heap, non-heap, garbage collection,
  threads, uptime, process and system CPU, and load), `PerformanceLineBuilderModule` renders it
  as a width-aware `TerminalFooterLine` whose segments are load-colored green, yellow, or
  red at `<0.50`, `0.50-0.80`, and `>=0.80` utilization ratios, and `PerformanceMonitorModule`
  refreshes the row on a 1-second daemon that self-stops when the console streams
  uninstall. `ConsoleControllerModule` gained an independent metrics-line slot with its own
  owner lease, composed above the existing progress row and the editable input row; the
  monitor is exposed through `interfaces/LxPerformanceMonitorInt` and the typed
  `ModuleManager` module `PERFORMANCE_MONITOR`. `$ prf-stats` toggles the live row,
  prints a one-shot `Output.printSection` summary in
  non-interactive mode, and is included in `$ all-stats` and `$ help`.
- Periodic file-log persistence of the live performance stats line: while the monitor is
  active, `PerformanceMonitorModule` emits the trimmed plain-text metrics line once on activation
  and then at most every `PERF_STATS_LOG_INTERVAL_MS` milliseconds. Entries are emitted as
  `LogStatus.INFO` through `ProcessingResult`, so they carry the standard timestamped log
  prefix, reach the file only when `FILE_LOGGING_ENABLED` plus `FILE_LOGGING_INFO_OUT_PUT`
  are enabled, and also reach the console when `INFO_OUT_PUT` is enabled. The new
  `PerformanceModule` is built from `PERF_STATS_LOG_ENABLED` (default
  `true`) and `PERF_STATS_LOG_INTERVAL_MS` (default `60000`, must be greater than `0` when
  enabled) by `PerformanceModuleBuilder`, held as the typed `ModuleManager` module
  `PERFORMANCE_MODULE`, and the monitor falls back to the defaults when the module
  is absent. Entries are emitted as `LogStatus.INFO` file lines, so they follow file
  logging being enabled and the `FILE_LOGGING_INFO_OUT_PUT` toggle like any other `INFO`
  file entry.
- `$ gc` terminal command: invokes `System.gc()`, waits briefly
  for the collection to settle, and reports the before/after heap usage, the freed heap, and the
  cumulative garbage-collection counters as an `Output.printSection("Garbage collection", ...)`
  block followed by a `MESSAGE` summary. It implements `LxNonInteractiveCommandInt`, so it stays
  available while an interactive command is active.
- Strict table rendering in `io.github.dp3510.core.tools.Output`: `formatTable(...)` and
  `printTable(...)` (with a `redactSensitiveCells` overload) render aligned rows through the
  shared output boundary, and `terminal/tools/AnsiText` gained `padLeft`, `padRight`, `truncate`,
  and `repeatChars` helpers used by the progress line builder, the performance line builder, and
  the help/env command tables.
- Runtime-environment override tracking in `EnvironmentModule`: `isOverridden(key)` reports whether a
  variable was supplied through `with(...)`/`setEnvironmentVariable` rather than read from the
  underlying source, and `fetchOverriddenKeys()` returns the overridden key set — used by `$ env`
  and `$ env-var` to mark edited variables.
- Quiet `ProcessingResult` factories `successWithoutOutput(...)` and
  `errorWithoutOutput(...)`: the constructed result skips console/file emission entirely, for
  callers that must report status without producing a log record (used per scanned line by the
  `$ log-audit` engine).

### Changed

- Performance stats file entries are emitted through `ProcessingResult.success(LogStatus.INFO, ...)`
  instead of a raw `LogOutput.print(...)`, so each persisted metrics line carries the standard
  `[yyyy-MM-dd] [HH:mm:ss.SSS] [INFO]` log prefix and follows the same toggles as any other `INFO`
  entry: console output under `INFO_OUT_PUT`, file output under `FILE_LOGGING_INFO_OUT_PUT`.
- `FileLogSinkModule` batches writer flushes: file writers flush after every `FLUSH_EVERY_LINES` (10)
  written entries instead of after every entry, while `ERROR`, `EXCEPTION`, and `SECURITY` entries
  still flush immediately. In `MIXED` mode each target file is written under its own try/catch, so a
  failing file no longer loses the entry in the remaining files, and the ANSI-stripping pattern is
  compiled once instead of per entry.
- Console footer repaints are emitted as one batched write — cursor-up erase, footer rows, and the
  cursor restore reach the console in a single print+flush — instead of several writes per repaint.
  `TerminalSessionCaptureControllerModule.captureDirectWrite(...)` returns early while capture is
  inactive, and a manual `ConsoleControllerModule.restoreConsole()` now unregisters its JVM restore
  shutdown hook so the hook cannot restore the console a second time at process exit.
- The three `ModuleBuilderControllerModule` HTTP-client build methods were collapsed into one
  parameterized `buildHttpClient(HttpClientKind)` path, and the duplicated ANSI helpers (colors,
  padding, visible length, repeated characters) across the progress and performance line builders
  moved into the shared `terminal/tools/AnsiText` utility.
- Terminal command names were normalized to the final canonical `<verb>-<noun>` surface and all
  hidden aliases were removed. New canonical names: `$ rtm-stats` (was `$ runtime-stats`),
  `$ dbg-stats` (was `$ debugging-stats`), `$ ntw-stats` (was `$ network-stats`), `$ vlt-stats`
  (was `$ vault-stats`), `$ cli-stats` (was `$ clients-stats`, `$ clnts-stats`, `$ clnt-stats`),
  `$ sec-stats` and `$ allsec-stats` (were `$ secrets-stats` and `$ all-secrets-stats`),
  `$ prf-stats` (was `$ perf-stats`), `$ mod-stats` (was `$ modules-stats`, `$ add-modules-stats`),
  `$ env`, `$ env-var`, `$ env-edit` (was `$ edit-env-var`, `$ edit-env`), `$ rb-tools` (was
  `$ rebuild-tools`), `$ rb-config` (was `$ rebuild-config`, `$ rebuild-conf`), `$ ld-ntw-sec`
  (was `$ load-network-secrets`, `$ load-ntw-secrets`), `$ rm-sec` (was `$ remove-secrets`), and
  `$ log-audit` (new). Every spelling outside the canonical list — including the hidden aliases
  `$ gc-collect`, `$ stats`, `$ clnts-stats`, `$ clnt-stats`, `$ edit-env`, `$ rebuild-conf`,
  `$ add-modules-stats`, `$ load-ntw-secrets`, `$ all-secrets-stats`, and the earlier-removed
  `$ run-stats`/`$ src-stats` — is no longer registered; no hidden aliases remain. `$ help` and
  the documentation list canonical names only.
- The coordinated development artifact advanced from `1.5.0-beta-01-SNAPSHOT` to
  `1.5.1-beta-01-SNAPSHOT` on the same unreleased 1.5.x line. The `docs/1.5.0` documentation tree
  continues to document the line, including the progress API.
- The progress line format changed from `<[bar] NN%>` to the strict
  `NAME(24) [BAR] PCT(13)% ETA(9) DESC(D)` grammar described above; final lines keep the same
  columns and color only the filled cells and the percent number (green on success, red on
  failure/interruption).
- The file-logging active run folder was renamed from the literal `<run>` to `current-run`
  (collision variants `current-run-2`, `current-run-3`, ...). Startup recovery recognizes both the
  new names and legacy `<run>`/`<run>-N` directories, migrating leftover interrupted runs to the
  `!yyyy.MM.dd-NN` archive format; graceful-shutdown archive names are unchanged. The portable
  name also removes the Windows reserved-character caveat for file logging.

### Fixed

- Pre-terminal progress frames no longer corrupt application logs: a
  `TransientProgressFooterControllerModule` wraps `System.out` for the session, erases the bottom-row
  footer before app writes and redraws it after newline-terminated writes, and restores the
  original stream on commit before the enhanced console installs.
- `TerminalModule.stop()` now genuinely unblocks the terminal read loop: the scanner source is
  interruptible — plain input streams are wrapped into `terminal/tools/InterruptibleInputStream`
  and `TerminalInputStreamModule` internally delegates to one — so `close()` wakes the blocked read, the
  loop exits, and `stop()`/`stopAndWait(...)` terminate the `terminal-thread` deterministically
  instead of leaving it parked inside a console read.
- Footer and metrics owner leases are liveness-checked through the new
  `interfaces/LxTerminalLeaseOwnerInt` contract (`isLeaseOwnerAlive()`): a recorded owner that is
  provably dead has its stale lease reclaimed automatically with a `WARNING`, so a dead progress
  renderer or performance monitor can no longer wedge the console footer.
- `ShutdownControllerModule.shutdown(...)` stops an active `PerformanceMonitorModule` before finishing file
  logging and invoking the shutdown handler, so the 1-second refresh daemon no longer lingers
  during process shutdown.
- `NetworkRequestSenderModule` no longer dereferences a null request: the `request` null check runs before
  `request.uri()` is read, and the one-argument timeout overload returns an error result when the
  `CLIENTS_MODULE` module is absent instead of throwing a `NullPointerException`.
- ABBA deadlock between the console/output write lock and the terminal-session capture lock is
  fixed: stream-failure reporting now goes through `LogOutput.printStreamFailure(...)`, direct
  capture writes use the non-blocking `captureDirectWriteQuietly(...)` path, and
  `ProcessingResult` construction was moved outside the `WRITE_LOCK`/`INSTALL_LOCK` critical
  sections in `TransientProgressFooterControllerModule`, eliminating the lock-ordering cycle that could
  wedge footer repaints and session capture.

## [1.5.0] - Unreleased

### Breaking

- Changed the Maven group ID from `DP-3510-frameworks` to `io.github.dp-3510`. Maven treats the old
  and new coordinates as different artifacts rather than versions of one artifact.
- Renamed every Java package from `core.*` to `io.github.dp3510.core.*`. This is source and binary
  incompatible: old imports must be rewritten and all consumers must be recompiled.
- Migrated the optional Spring integration surface to the Spring Boot `4.2.0` generation and the
  optional `spring-boot-starter-webmvc` dependency. Consumers using `SslSetterModule` must align with a
  compatible Boot 4 line; Boot 3 compatibility is not claimed.
- Migrated public Jackson-bearing types to Jackson 3 through `tools.jackson.core:jackson-databind`,
  resolved as Boot-managed `3.1.8`. Consumers using `ObjectMapper`, `JsonNode`, Vault parsing, or
  module-builder APIs must align with Jackson 3 rather than Jackson 2.
- Moved core's own tests to Boot-managed JUnit `6.1.3` by removing the stale explicit JUnit 5 pin.
- The coordinated development artifact for this line was `1.5.0-beta-01-SNAPSHOT`; development
  continued as `1.5.1-beta-01-SNAPSHOT` (see the 1.5.1 section). The maintainer treats the line as
  pre-first-public development; this is a documented
  semantic-versioning tension, not a claim of compatibility for old consumers. No non-SNAPSHOT release
  date or Maven Central publication is recorded here.

### Added

- `$ edit-env` / `$ edit-env-var` interactive terminal commands for editing existing runtime
  environment variables; secret-like values are redacted when the current value is shown.
- `$ interrupt` terminal command and the `LxInterruptibleCommandInt` cooperative interruption
  contract for stopping active command processing without stopping the application.
- `TerminalCommandControllerModule` and `TerminalModule.invokeCommand(...)` as the programmatic command
  invocation boundary for future REST/control-plane integrations.
- `LxNonInteractiveCommandInt` for commands that do not consume terminal input and can run while
  an interactive command is active.
- Runtime environment storage in `ModuleManager`, including `setEnvironmentVariable(...)`; core
  builders and loaders now consume the runtime environment by default, so `$ rebuild-conf` and
  secret reload commands observe terminal edits.
- Built-in compact exception diagnostics in `ProcessingResult`: reported-caller location, direct
  root-cause type/message/location, bounded cause chains, cycle detection, truncation notes, and
  suppressed-exception counts.
- Optional file logging with explicit base-directory configuration, independent per-status file
  output toggles, `ALL_IN_ONE`/`PER_TYPE`/`MIXED` file modes, and runtime reload through `$ rebuild-conf`.
- Run-specific file-logging folders: active runs use the literal `<run>` folder name, graceful
  shutdown renames them to `yyyy.MM.dd-NN` using their start date, and interrupted runs recovered on
  the next startup are marked as `!yyyy.MM.dd-NN`.
- Strict reusable terminal section formatting in `Output`, including fixed-width topic lines,
  nested `[block]` groups, compact empty-value summaries, and synchronized atomic command-block
  printing through the console output boundary.
- Semantic colored module-status summaries through `Output.OutputStatus`, rendered as
  `[MODULE] => [STATUS]`; loaded/active states are green, fallback/failed/missing states are red,
  and disabled/inactive/skipped states are yellow.
- Strict output now uses tab-character indentation and deterministic fixed-width column alignment for
  key/value rows and module-status arrows, so output forms stable tables independent of terminal tab width.

### Changed

- Terminal commands now execute on separate command threads instead of blocking the terminal
  input loop. The `> ` prompt remains active while commands and application output are running.
- Interactive command input is routed through an interruption-aware command input stream, so
  `$ interrupt` can unblock commands waiting in `Scanner.nextLine()`.
- Terminal history is limited to `$ ...` commands, so interactive input values are not stored for
  history recall.
- Core operational log and terminal messages were reviewed and normalized for clearer English,
  consistent HTTP/URI terminology, punctuation, articles, and sentence structure.
- Core stats, help, business-activity, rebuild, runtime, network, vault, client, debugging, and
  additional-module commands now use the centralized strict output blocks and module-integration
  summaries instead of manually formatted or type-noisy output.

### Fixed

- `CoreBootstrapModule` no longer emits a duplicate `Core bootstrap completed successfully.` message after
  `CoreStarterModule` has already reported the same successful startup.
- Human-readable help labels such as `$ secrets-stats` and `Configurations & secrets management` are
  no longer redacted merely because they contain descriptive plural secret-related words.
- `SslSetterModule` now maps `NETWORK_MODULE_MTLS_ENABLED=true` to Tomcat `ClientAuth.NEED`, so Spring Boot servers
  actually require a client certificate instead of only configuring one-way TLS with a truststore.
- Added a regression test covering the server-side mutual-TLS client authentication mapping.
- `$ rebuild-conf` now applies a successfully rebuilt file-logging configuration even when an
  unrelated configuration module fails, so the runtime emission gate and the active file sink cannot
  keep different output toggles.

## [1.4.5] - Unreleased

### Compatibility

The notes in this section record the historical pre-migration compatibility design. They do not
describe compatibility of the current renamed `1.5.1-beta-01-SNAPSHOT` artifact.

- Kept the `DP-3510-frameworks` Maven group ID used by the `1.3.x` line.
- Kept all Java packages under `core.*`; the reverse-DNS package migration was reserved for a
  future breaking release line in that pre-migration design.
- Kept the legacy `VaultServerAddapter` and `Command_Setter` class names as compatibility types.
- Kept the legacy `builBasicConfigModules` method name beside the corrected `buildBasicConfigModules`.
- Kept legacy no-argument `void` startup, builder, loader, and module-registration signatures.
- Marked all legacy-only compatibility members as `@Deprecated(since = "1.4.5", forRemoval = true)`:
  the misspelled adapter/setter types and builder method, and the legacy `void` methods that discard
  operation status. Deprecation is a compile-time warning only; the members stay fully functional
  through the `1.4.x` line.
- Migrated core internals and terminal commands to the result-returning API so the library itself
  uses only the non-deprecated surface.
- Added result-returning overloads and explicit `...WithResult` methods for callers that need the
  hardened `1.5.0`-style programmatic startup status.
- Added status-returning singular module methods `addAdditionalModule`, `replaceAdditionalModule`,
  and `removeAdditionalModule` while the legacy plural methods keep their original `void` signatures.
- Documentation moved from `core/src/main/description` into versioned `docs/<version>` trees.

### Added

- `CoreBootstrap` fluent bootstrap facade for upper layers.
- Injectable immutable `Environment` configuration source with overlay support.
- Typed `Environment` parsing methods for strings, character arrays, integers, ports, longs, and booleans.
- Type-safe module registration through `ModuleManager.addModule(Class<T>, T)` and
  `ModuleManager.getModule(Class<T>)`.
- Required module access through `ModuleManager.requireModule` and
  `ModuleManager.requireAdditionalModule`.
- `CoreRuntimeStatus` operational snapshots and `$ runtime-stats` / `$ run-stats` terminal commands.
- `CoreLifecycleStatus` and observable lifecycle states.
- Synchronized replaceable `LogOutput` boundary; error/security entries use standard error by default.
- `@Sensitive` output redaction and automatic redaction of secret-like variable, field, map-key, and
  section names.
- Replaceable `ShutdownController` lifecycle boundary.
- Optional HTTP retry delay and corrected remaining-attempt reporting.
- Daemon-terminal creation through `ModuleManager.initTerminal(true)` and terminal stop-and-wait API.
- Human-readable `Output` formatter for scalars, arrays, collections, maps, and objects.
- `ProcessingResult` data-output factories for explicit payload printing.
- Maven test infrastructure, JaCoCo coverage, compiler warnings as errors, and build enforcement.
- Maven publishing metadata and release build profile.
- Open-source project governance, security, contribution, and community documentation.
- Reflection-based backward-compatibility tests for the public `1.3.0` API surface.

### Changed

- Environment configuration now has safe defaults; only feature-specific values are required when
  a feature is enabled.
- Core configuration builders now consume the typed `Environment` parsing API directly instead of
  repeating raw environment reads and parse calls.
- Core startup stops clearly when configuration, secret loading, or required client construction
  fails, and startup results are propagated programmatically.
- HTTP clients validate TLS versions and use hostname verification for secure clients.
- Vault secret loading tries the custom and default HTTP clients first; the insecure trust-all client
  is an explicit opt-in final fallback when it is enabled.
- Secret storage uses defensive copies, thread-safe storage, and explicit clearing.
- Terminal startup is idempotent, command registration is thread-safe, and command names are
  normalized case-insensitively.
- Processing loops now respond correctly to interruption.
- Copyright and developer metadata use the full author name Dmytro Pylypenko.

### Fixed

- `SecretManager.get(null)` no longer returns an unexpected non-empty array.
- `CallerUtil` no longer reports its own frame.
- `CUSTOM_HTTP_CLIENT_TLS_VERSION` and `DEFAULT_HTTP_CLIENT_TLS_VERSION` are honored.
- `MESSAGE_OUT_PUT` and `SECURITY_OUT_PUT` are validated correctly.
- `$ rebuild-tools` no longer discards the terminal input stream scanner.
- Retry logging no longer reports a retry when no attempts remain.
