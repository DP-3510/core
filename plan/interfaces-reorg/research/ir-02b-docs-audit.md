# ir-02b — docs actuality audit findings (execution / performance / terminal / network / logging / architecture / known-issues)

Scope: `docs/2.0.0/{execution,performance,terminal,network,logging,architecture}/**` +
`docs/2.0.0/known-issues.md`. Audited against `dev` HEAD (384e1b9, interfaces split into 11
role subpackages; fix-01..fix-13 behavior commits 12ef508…0f5e592 + docs commit c15fb6a).

Method: every file read in full; every factual claim (class/method names, env vars and
defaults, command names, behavior semantics, counts, links/anchors, version numbers)
verified against source under `core/src/main/java/io/github/dp3510/core/`.

## Per-file results

### execution/README.md — audited, no changes
- Interface names in the mental model all exist in `interfaces/execution/`.
- `registerWorkload`/`runWorkload`/`runWorkloadSync`/`fetchTasks`-once-per-run claims match
  `LxExecutionManagerInt`/`LxWorkloadInt`.
- All relative links resolve (`contracts.md`, `configuration.md`,
  `batch-and-data-strategies.md`, `multi-task-and-cancellation.md`, `observability.md`,
  `examples/*`, `../usage/execution-quickstart.md`, `../components/ModuleManager.md`,
  `../arguments/execution/`, `../components/TaskLogging.md`,
  `../logging/per-task-logs.md`, anchor `observability.md#terminal-surfaces` exists).

### execution/contracts.md — audited, FIXED
- Verified every signature against `interfaces/{execution,configuration,lifecycle,
  performance,progress}/`: `LxWorkloadInt`, `LxTaskInt`, `LxSubtaskInt`,
  `LxTaskProcessorInt`, `LxCycleProcessorInt`, `LxCycleTerminationConditionInt`,
  `LxDataSourceInt`, `LxDataHandleInt`, `LxBatchGeneratorInt`,
  `LxCancellationTokenInt` (incl. `awaitCheckpoint` result contract — matches
  `ExecutionCancellationToken.awaitCheckpoint` pinned semantics),
  `LxExecutionMetricsInt`, `LxExecutionCheckpointInt`, `LxExecutionListenerInt`,
  `LxExecutionManagerInt` (all 8 methods incl. run-id-or-workload-id listener target),
  `LxAppActivityInt`, `WorkloadStateSnapshot`/`TaskRunResult`/`WorkloadRunResult` getters,
  `TaskRunOutcome`/`WorkloadOutcome` enums, `ExecutionTaskProcessorAdapter` cycle-preference.
- Issue 1 (fixed): line ~4 claimed contracts live in flat
  `io.github.dp3510.core.interfaces` — stale after the subpackage split. Now says "under
  `io.github.dp3510.core.interfaces` in a role subpackage (…)".
- Issue 2 (fixed, pre-existing inaccuracy): engine SPIs were described as "no `Int`
  suffix" — every `execution/spi/` contract actually ends in `Int` (they lack the `Lx`
  prefix instead). Corrected to "`...Int` without the `Lx` prefix".
- Verified: shutdown-drained runs claim `onWorkloadFinished` without firing —
  `ExecutionManagerModule.forceFinalizeRun` claims the notification via
  `tryClaimFinishedNotification()` without invoking listeners (fix-09 area, still true).
- Verified: "state fields on WorkloadRun/TaskRun are volatile diagnostic tracks" —
  consistent with known-issues divergent-state-tracks entry.

### execution/configuration.md — audited, no changes
- All 12 `EXECUTION_MODULE_*` vars verified against `ExecutionModuleBuilder`
  (names, types, defaults, min constraints: MAX_WORKLOADS/QUEUE_CAPACITY/MAX_CONCURRENCY ≥1,
  SHUTDOWN_DRAIN_MS/ACTIVITY_WATCH_INTERVAL_MS/METRICS_LOG_INTERVAL_MS ≥0/≥50,
  FAILURE_POLICY enum).
- Core-defaults table verified cell-by-cell against `ExecutionDefaults` (all 22 keys,
  incl. `maxCycles=1`, `shutdownTimeoutMillis=5000`, `cancellationEnabled` override
  semantics, `maxParallelTasks=1`).
- Resolution chain, composed concurrency ceiling, per-workload path all match
  `ExecutionProfileResolverModule`/`ExecutionWorkerPoolModule` (tighten-only live re-read).

### execution/batch-and-data-strategies.md — audited, FIXED
- Verified `DataStrategyType` (4 values), strategy module names
  (`SharedReadOnly/SharedMutable/CopyPerTask/ReloadPerTaskDataStrategyModule` via
  `AbstractDataStrategyModule`), `LxDataStrategyInt` signatures, scope rule,
  `reloadPerCycle` shared-data WARNING path, `ExecutionStrategyType` (3 values) +
  selection rule vs `ExecutionStrategySelector`, `TaskSchedulingMode` (SEQUENTIAL/PARALLEL,
  MIXED reserved — no dedicated module), `TaskSchedulerInt.scheduleTasks(List<TaskRun>,
  LxWorkloadContextInt)`, `BatchDistributorInt` offer/take/finish contract,
  `BatchDistributionMode`, `ExecutionFailurePolicy` (3 values; RETRY_ONCE = exactly once,
  250 ms backoff in 50 ms slices — `ExecutionTaskProcessorAdapter.RETRY_BACKOFF_MILLIS`).
- Fix: `interfaces/` → `interfaces/execution/` for `LxBatchGeneratorInt` row.
- Fix: clarified SPI sentence — spi contracts DO end in `Int`; they lack the `Lx` prefix.

### execution/multi-task-and-cancellation.md — audited, no changes
- `ExecutionLifecycleState` enum (8 states) and terminal set match.
- Checkpoint location strings verified verbatim in code: `before-task-run`,
  `after-task-run`, `worker-pool-acquire-permit`, `before-cycle-N`, `after-cycle-N`,
  `before-data-reload-cycle-N`, `after-data-reload-cycle-N`,
  `cycle-interval-<taskRunId>-<N>` (re-checked per ≤100 ms slice —
  `INTERVAL_SLEEP_SLICE_MILLIS=100`), `before-cycle-finalize`.
- Token hierarchy, single-arg `requestCancellation` = `interruptThreads=true`
  (`ExecutionCancellationToken` line ~155), tracked engine worker threads,
  foreign-token cooperative-only caveat, `awaitCheckpoint` contract — all verified.
- `IS_APP_ACTIVE` watchdog (`app-activity-watchdog`, 250 ms default/50 ms min),
  `requestWorkloadCancellation` gated by `EXECUTION_MODULE_CANCELLATION_ENABLED`
  (verified in `ExecutionManagerModule` ~line 535), shutdown sequence
  (STOP_REQUESTED → cooperative cancel → bounded wait → interrupt escalation →
  pool shutdown; per-step failure isolation per fix-11 — doc already updated),
  `execution-shutdown-hook` JVM hook, daemon `execution-worker-<poolId>-<n>`
  threads, silent workload-level force-finalize — all verified.

### execution/observability.md — audited, no changes
- `$ exe-stats` 25-row cap (`MAX_SCOPE_TABLE_ROWS=25`), `$ exe-status` 50-row cap
  (`MAX_RUN_TABLE_ROWS=50`), per-cycle progress shapes (STEPS bounded / PERCENT with
  duration budget / STEPS sliding window 100 = `UNBOUNDED_CYCLE_PROGRESS_WINDOW`,
  ~250 ms throttle = `PROGRESS_UPDATE_MIN_INTERVAL_NANOS`), exactly-once session
  finalization, metrics gating vars — all verified.

### execution/examples/{minimal,batched,multi-task,cancelling}-workload.md — audited, no changes
- All imports already rewritten to the new subpackages by ir-01
  (`interfaces.lifecycle`, `interfaces.execution`, `interfaces.configuration`) —
  spot-verified every FQN compiles against the new tree.
- Example code verified against contracts: `LxExecutionConfigurationInt` aspect
  getters (`getBatch/getConcurrency/getData/getCycle/getResource/getCancellation` +
  `validate()`), `LxTaskConfigurationInt.getRequestedExecutionStrategy()`,
  `LxProgressSessionInt.advanceStep()`, `ProcessingResult.successWithoutOutput`,
  `TaskRunResult`/`WorkloadRunResult` getters, `WorkloadStateSnapshot` getters,
  token-cancel → `CANCELLED` outcome mapping (`TaskRunExecutionSupport` ~lines
  211/231/234), `PerfMetricsFacade` no-arg ctor + `WorkloadPerformanceProfile`
  9-arg ctor order, `LxDataSourceInt` signatures.
- Defaults cited in examples (`maxCycles=1`, `SHARED_READ_ONLY`,
  `maxParallelTasks=1` → `SEQUENTIAL_SINGLE`, `cancellationEnabled=true`) match
  `ExecutionDefaults`.

### performance/README.md — audited, no changes
- "35 `PERF_*` variables" verified: exactly 35 distinct `PERF_*` names parsed in
  `PerformanceTuningModuleBuilder`; `arguments/perf-module/` has 35 var pages + README.
- Module/surface split (`modules/perf` vs `tools/performance` +
  `PERFORMANCE_MODULE_*`) verified.

### performance/perf-module.md — audited, FIXED
- Module table verified: all 7 engines exist under `modules/perf/` with the stated
  contracts; daemon thread names (`perf-metrics-registry`, `perf-memory-manager`,
  `perf-gc-controller`, `perf-adaptive-engine`) verified; start order
  metrics → memory → GC → adaptive; `LxPerfModuleInt` accessor names verified.
- Composed clamp `min(execution, perf, request)` + `applyComposedClamp` verified in
  `WorkloadPerformanceProfile`; resolver/pool enforcement split verified.
- Fix (cosmetic): "contracts from `core/interfaces/`" → "from the
  `core/interfaces/` role subpackages".

### performance/configuration.md — audited, no changes
- All 35 env vars re-verified against `PerformanceTuningModuleBuilder`: every name,
  type, default, and range rule matches (incl. heap 75<90, adaptive band 60<85,
  `PERF_EXPLICIT_GC_ENABLED=false`, `PERF_GC_AUTO_REQUEST_ENABLED=false`,
  `PERF_WORKLOAD_METRICS_FILE_LOG_ENABLED=false`, interval/cooldown >0 gates).
- Builder validation summary matches `validateInputArgs` exactly (6 rejection rules).
- All 35 per-var doc links resolve to existing `arguments/perf-module/*.md` pages.

### performance/memory-management.md — audited, no changes
- `MemoryManagerModule` no-enable-flag claim, thread name/cadence, capture sources
  (MemoryMXBean/BufferPoolMXBean/MemoryPoolMXBean/ThreadMXBean allocated bytes/
  OperatingSystemMXBean), pressure machine (WARNING inputs, CRITICAL = heap % only,
  hysteresis 5 pp / 5 % — `PRESSURE_HYSTERESIS_PERCENT=5.0`,
  `BYTE_INPUT_HYSTERESIS_RATIO=0.05`), scope registry (allocation-not-retention
  honesty), temp-resource registry (estimate-only, TTL overload, sweep gating),
  cleanup-point gate order (point flag → heap threshold → actions; MANUAL/PRESSURE
  bypass flag; PRESSURE bypasses heap threshold), `CleanupPoint` enum
  (AFTER_BATCH/AFTER_TASK/AFTER_CYCLE/MANUAL/PRESSURE) — all verified.

### performance/gc-control.md — audited, no changes
- fix-05 verified landed in docs: cooldown check + window prune + trigger verdict +
  allow-time recording all inside one `POLICY_LOCK` critical section — confirmed in
  `GcControllerModule`; doc's atomicity claim is accurate.
- Thread name `perf-gc-controller`, `PERF_GC_MONITOR_ENABLED` gate, bounded
  `GcEventSummary` ring (default 100), `GcStatsSnapshot` fields, five-gate
  `evaluateGcRequest` order, `-XX:+DisableExplicitGC` detection via
  `RuntimeMXBean.getInputArguments()`, `$ gc` unconditional override
  (`terminal/available_commands/main/GcCommand.java` calls `System.gc()` directly)
  — all verified.

### performance/adaptive-policy.md — audited, no changes
- Default OFF (`PERF_ADAPTIVE_ENABLED=false`), thread/cadence, hysteresis band
  60–85 %, stabilization 3 (`<1` clamps to 1), REDUCE/RELAX directions,
  oscillation guard (>3 reversals / 5-min window → freeze one window, WARNING),
  directive model (`AdaptiveDirectiveTarget` enum has 5 values; shipped targets
  CONCURRENCY + BATCH_SIZE only), priorities 10/20 (CRITICAL), batch baseline
  1024, multiplicative steps ≤ `PERF_ADAPTIVE_MAX_STEP_PERCENT`=25 %, per-target
  cooldown 30000, expiry/lazy purge, global `scopeId=null` — all verified in
  `AdaptivePolicyEngine(Module)`.

### performance/metrics-and-persistence.md — audited, no changes
- fix-06 verified landed: `closeScope` evicts the series after `recordScopeClosed`
  persists the summary; closed scopes non-queryable; `remove(key, series)`
  semantics; doc's retention section is accurate.
- `PerfSample` fields, history window 300, quiet-path recording,
  `PerfMetricsFacade`/`NullPerfMetrics` degradation, persistence line formats
  (`[perf-metrics]`/`[perf-workload]` key=value, `PERF_WORKLOAD_METRICS_FILE_LOG_*`
  gating, no dedicated `perf-metrics.log`), `$ prf-stats` sections (Perf module /
  Workload metrics, 25-row cap, MISSING/INACTIVE/UNAVAILABLE degradation),
  canonical metric keys — verified against `PerfMetricsRegistryModule`,
  `PerfMetricsPersistenceModule`, `PerfStatsCommand`, `PerfMetricsFacade`.

### performance/workload-profiles.md — audited, no changes
- `WorkloadPerformanceProfile` 9 fields + `defaults(...)` factories, resolution
  order, `applyComposedClamp` overloads, `LxPerfMetricsInt.registerWorkloadProfile`/
  `unregisterWorkloadProfile`, scope-key `workloadId[/taskId]` first-`/` split —
  verified.

### performance/examples/{environment,workload-profile}.md — audited, no changes
- Env block uses only real `PERF_*` names; constraints (warning<critical etc.)
  consistent with builder. Profile example ctor arg order matches
  `WorkloadPerformanceProfile`; `new PerfMetricsFacade()` valid (no-arg ctor).

### terminal/README.md — audited, no changes
- Verified: `terminal-thread` name, initial 500 ms sleep, `initTerminal()`/
  `initTerminal(true)` idempotent daemon variant, `stop()`/`stopAndWait(timeoutMs)`
  semantics, `CoreBootstrapModule.builder().appVersion().startTerminal(true)`,
  all 30 command registrations in `setters/CommandSetterModule` match the three
  tables (main/status/management) — including `$ exe-stats`, `$ exe-status`,
  `$ log-sessions`, `$ log-audit`.
- Exact input-routing messages verified verbatim (`Input is empty.`,
  `Input must start with [$] to invoke a terminal command.`, unknown-command
  warning text).
- `LxCommandInt`/`LxNonInteractiveCommandInt`/`LxInterruptibleCommandInt` now
  imported from `interfaces.commands` in code; doc names only — accurate.
- `TerminalProgressCommandAdapter`, `invokeCommand`/`interruptActiveCommand`/
  `fetchCommandController`/`writeCommandInput`, `terminal-command-<name>` threads,
  `Output`/`CoreRuntimeStatus.capture()`, progress grammar constants
  (name 24 / desc 48 / pct width 13 / eta width 9 / `~HH:MM:SS` / `~--:--:--`),
  history 100, `$ interrupt` cooperative semantics, `Throwable`-hardening claims
  (fix-08 terminal dispatch) — all verified.
- Observation (not a doc error): `$ sec-stats` and `$ allsec-stats` both dispatch
  to `AllSecretsStatusCommand` ("Loaded secrets"), while `$ help` and this doc
  describe `sec-stats` as "outputs secrets status". Doc mirrors the shipped help
  text, so left as-is — see Open questions.

### network/README.md — audited, FIXED
- Verified: `tools/network/` package contents, fixed-root
  `network-request-sender` (`LxNetworkClientInt`), `ModuleManager.getNetworkClient()`
  lazy init + `setNetworkClient`, two `trySend` overloads, `HTTP_REQUESTS_TIME_OUT_MS`
  default 30000, retry defaults (maxAttempts=5, retryDelayMs=0), progress session
  `http-request-<host>` with maxAttempts steps, URI sanitization, stage vocabulary
  (10 enum values + kebab tags), timeout/stall semantics (headers vs body windows;
  stall aborts only after a full timeout window with zero new bytes —
  `readStreamBody` join-loop), body buffering into `BufferedHttpResponse`.
- Fix: added missing `HTTP_RESPONSE_MAX_BODY_BYTES` row to the configuration
  table (env → `CLIENTS_MODULE`, default 1 GiB, body-read failure) — the var is
  read by the sender (`resolveMaxResponseBodyBytes`) and documented at
  `arguments/clients/HTTP_RESPONSE_MAX_BODY_BYTES.md` but was absent from this
  table (fix-08 surface).

### network/error-model.md — audited, no changes
- Stage inference limits (no JDK phase hooks, cause-chain depth cap 8,
  send-window vs body-window fallback), exception taxonomy table, message grammar
  (stage/attempt/target lines, three retry notes, body-stall and
  response-body-size-limit synthetic causes with exact byte formats),
  per-attempt quiet results + single consolidated final result, stack-trace rules
  (body-read carries none), LogStatus mapping, validation-failure messages,
  interrupt-during-sleep message, defensive exhaustion message, progress
  finalization table — all verified line-by-line against
  `NetworkRequestSenderModule`/`HttpResponseBodyReaderModule`/
  `NetworkRequestStage`.

### logging/README.md — audited, no changes
- Two-level tree, `current-run` → `yyyy.MM.dd-NN` / `!yyyy.MM.dd-NN`, per-type file
  names, `tasks/` dir — consistent with `FileLoggingControllerModule`/
  `LogSessionDirectoryNaming`; all links/anchors resolve.

### logging/file-logging.md — audited, no changes
- All 14 `FILE_LOGGING_*` vars verified against `FileLoggingModuleBuilder`
  (names, defaults: ENABLED=false, MODE=ALL_IN_ONE, ALL_IN_ONE_FILE_NAME=core.log,
  TERMINAL_CAPTURE=true, TERMINAL_SESSION_FILE_NAME=terminal-session.log,
  TASKS_DIRECTORY_NAME=tasks, TASK_LOGS_ENABLED=true, INFO_OUT_PUT=false, others
  true). Three modes, lifecycle/rebuild claims, links — verified.

### logging/per-task-logs.md — audited, no changes
- Slug sanitization, lazy CREATE+APPEND, `#<seq>` pairing, gating
  (ENABLED + TASK_LOGS_ENABLED default true + active controller), marker grammar
  (`[task-run <id> #<seq> started|finished|abandoned …]`, `status=` ∈
  COMPLETED/FAILED/CANCELLED/INTERRUPTED via `TaskLogFinishStatus`,
  `status=UNFINISHED` abandoned), perf.log key=value records, audit recursion +
  `terminal-session.log` exclusion, 10-line flush claim — verified against
  `TaskLogSessionControllerModule`.

### logging/audit.md — audited, no changes
- `$ log-sessions` table columns, newest-first, `current-run[-N]` ACTIVE detection,
  10 000-file cap (`MAX_SESSION_FILE_COUNT=10000` in `LogAuditTargetResolverModule`),
  app-session naming rules (flat pre-2.0.0 folders excluded), `$ log-audit` flow
  (auto-select single session, numbered picker, `Select log session [1-N] or
  'cancel':`, second date-session picker, `cancel`/`quit`, `MAX_SELECTION_ATTEMPTS=3`),
  five report sections, per-file progress bar, mode-dependent file selection,
  recursive subdirectory scan — verified against `LogSessionsCommand`,
  `LogsAuditCommand`, `LogAuditTargetResolverModule`.

### architecture/README.md — audited, FIXED
- Verified: package layout (all listed packages exist), `CoreBootstrapModule`
  builder API, boot phases (14-step `core-bootstrap` session =
  `TOTAL_STEPS=14`; module keys `debugging/file-logging/main/performance/
  performance-tuning/execution/vault/network/clients-module` verified in
  `ModuleBuilderControllerModule`), `ModuleManager` facade API
  (`addModule`/`replaceModule`/`removeModule` boolean, `requireModule`/
  `requireAdditionalModule` ProcessingResult, `addAdditionalModule`),
  four fixed-root keys, `CoreRuntimeStatus.capture()`, env API surface
  (`system()`/`of()`/`with`/`withAll`/`isOverridden`/`fetchOverriddenKeys`/`asMap`/
  `parse*` incl. `parseCharArray`/`parsePort`), `LogOutputModule` sink model,
  `Output` redaction, `SecretManagerModule` ops (`exist`/`get`/`put`/`remove`/
  `use`/`useAndClear`), Vault fallback order, terminal model, shutdown handler,
  `CoreLifecycleState` 4 states, version sources.
- Fix: package-layout line for `io.github.dp3510.core.interfaces` now lists the 11
  role subpackages (was a single flat entry — stale after ir-01).

### architecture/module-orientation.md — audited, FIXED
- Verified counts: 78 files under `interfaces/` (all interfaces, 11 subpackages),
  11 `execution/spi/` interfaces (+package-info), `lifecycle/ShutdownHandler`,
  `modules/perf/MemoryAllocationProbeInt` → 91 total; role-catalog implementor
  claims spot-verified (`ExecutionWorkloadContext`, `ExecutionTaskContext`,
  `ExecutionCycle`, `ExecutionCheckpoint`, `DataHandle`, `ExecutionProfile`,
  `ExecutionCancellationToken(Module)`, `NullPerfMetrics`,
  `BufferedHttpResponse implements HttpResponse<T>`, `ExecutionTask implements
  Runnable`, `ExecutionTaskProcessorAdapter implements LxTaskInt+LxTaskProcessorInt`,
  4 data strategies via `AbstractDataStrategyModule`, spi implementors
  `ExecutionWorkerPoolModule`/`ExecutionSchedulerModule`/`*TaskSchedulerModule`/
  `*StrategyModule`/`CycleControllerModule`/`LifecycleControllerModule`/
  `ExecutionProfileResolverModule`).
- `LxProcessingInt`/`Processing` and `LxAppStarterInt` "no implementor" claims
  verified (only `ProcessingControllerModule` holds an `LxProcessingInt` field).
- Four fixed roots + `storeFixedRootModule` guards (fixed type/key pairs only,
  null rejected, MODULE_REGISTRY_KEY excluded from keyed store) verified —
  matches fix-10 hardening.
- Fixes: intro now names the 11 role subpackages; execution-engine section heading
  generalized to "`interfaces/` role subpackages"; audit count line notes the
  subpackages.

### known-issues.md — audited, FIXED
- Verified still-true claims: compatibility API removal, process-wide registry,
  flat-layout orphan folders, cooperative interruption, terminal progress
  limitations (8-row display cap etc.), trust-all fallback, secret strings,
  `SslSetterModule` in core, OUTPUT_LOCK serialization, WARNING inconsistency,
  no OOM degraded mode, no CI API-compat gate.
- fix-01..fix-13 items re-verified: task-run outcome last-writer-wins (public
  setters retained), straggler `onTaskRunFinished` after force-finalize +
  silent `onWorkloadFinished`, cooperative-only cancellation, divergent state
  tracks, `MAX_WORKLOADS<=0` unlimited only programmatically, seeded-modules
  removable, no lifecycle gating, static retention, fixed retry policy incl.
  body-size-limit retries, Vault trust-all, terminal/command `Error` survival.
- Fix: seeded-modules list was incomplete — added `FileLoggingModule`,
  `PerformanceModule`, `ExecutionModule` (all seeded in
  `ModuleManagerModule` constructor alongside the listed ones).

## Issues found / fixed

| # | File | Issue | Fix |
|---|------|-------|-----|
| 1 | execution/contracts.md | Flat `io.github.dp3510.core.interfaces` claim stale post-split | Reworded to role subpackages |
| 2 | execution/contracts.md | SPIs wrongly described as "no `Int` suffix" (they all end in `Int`) | Corrected to "no `Lx` prefix" |
| 3 | execution/batch-and-data-strategies.md | `interfaces/` → `interfaces/execution/`; same SPI suffix confusion | Both fixed |
| 4 | performance/perf-module.md | `core/interfaces/` → role subpackages | Reworded |
| 5 | architecture/README.md | Package layout showed flat `interfaces` entry | Lists the 11 subpackages |
| 6 | architecture/module-orientation.md | Flat-package claims ×3 (intro, section heading, audit count) | Updated to subpackages |
| 7 | network/README.md | `HTTP_RESPONSE_MAX_BODY_BYTES` missing from sender config table | Row added |
| 8 | known-issues.md | Seeded-modules enumeration incomplete (3 config POJOs missing) | Added FileLogging/Performance/ExecutionModule |

## Open questions

1. `$ sec-stats` vs `$ allsec-stats`: both dispatch to `AllSecretsStatusCommand`
   (prints all loaded secret keys), yet `$ help` and terminal/README.md describe
   `sec-stats` as "outputs secrets status". The doc faithfully mirrors shipped
   help text, so no doc change was made — flag for product decision: either the
   command descriptions/help are stale, or a distinct secrets-status command was
   intended. Out of docs-audit scope to change code.
2. module-orientation.md places `LxMetricsRowProviderInt`/`LxMetricsLineBuilderInt`
   (now in `interfaces/terminal/`) under the "Performance & adaptive" catalog
   group. Categorization is a judgment call, not an error — left as-is.

## Files changed by this audit

- docs/2.0.0/execution/contracts.md
- docs/2.0.0/execution/batch-and-data-strategies.md
- docs/2.0.0/performance/perf-module.md
- docs/2.0.0/architecture/README.md
- docs/2.0.0/architecture/module-orientation.md
- docs/2.0.0/network/README.md
- docs/2.0.0/known-issues.md

Verification: `git diff --check` clean; every edited doc re-read after editing.
No code edits, no commits.
