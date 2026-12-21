# Stage-1 inventory — Universal Registry spec (Core 2.0)

Audited against `dev` working tree @ HEAD `4645419` + in-flight uncommitted
external-audit (ki-*) changes. In-flight deltas are flagged where they affect a
finding. Package root: `core/src/main/java/io/github/dp3510/core/` (abbreviated
`…/core/` below). All paths relative to repo root unless noted.

## 1. Registry / storage mechanisms

### 1.1 ModuleManager facade — `core/ModuleManager.java` (879 lines)

- Static volatile singleton holder: `private static volatile ModuleManagerModule
  REGISTRY` (:59) with DCL `registry()` under `synchronized
  (ModuleManager.class)` (:61-74).
- ~30 typed getters/setters (`getMainModule`, `setEnvironment`,
  `setTerminalProgressController`, …) delegating to `registry().getModule(type)`
  / private `storeModule(type, module)` (:873-878) →
  `ModuleManagerModule.storeModule`.
- Fixed-root writes go through `registry().storeFixedRootModule(type, key,
  module)`: `setNetworkClient` (:373), `initNetworkClient` (:387),
  `setTerminalProgressController` (:477), `initTerminalProgressController`
  (:490), `setTerminal` (:848), `initTerminal` (:867).
- Lazy init pattern: `getX()` → null-check → `initX()` which re-checks and
  constructs OUTSIDE `synchronized (ModuleManager.class)`, then stores inside
  the monitor (:378-394, :482-497, :512-526, :547-564, :576-604, :618-636,
  :689-833, :853-870). Comment at :638-646 documents the "construct outside the
  monitor" rule (T-0002).
- Scalar state kept as fields, NOT registry entries: `APP_VERSION` volatile
  static (:248-260); `resetForTests()` test hook (:92-94, in-flight).
- Lifecycle: process-static; no explicit shutdown of the registry itself.

### 1.2 ModuleManagerModule — `core/ModuleManagerModule.java` (517 lines)

- `TYPED_MODULES`: `ConcurrentHashMap<Class<?>, Object>` (:38);
  `ADDITIONAL_MODULES`: `ConcurrentHashMap<String, Object>` (:39);
  `BUILDER_REGISTRY`, `MODULE_FACTORY_REGISTRY` composed (:40-41).
- `FIXED_ROOT_KEYS` = `Set.of("module-registry","terminal",
  "terminal-progress-controller","network-request-sender")` (:26-36);
  `isFixedRootType` whitelist = ModuleManagerModule, TerminalModule,
  LxNetworkClientInt, LxProgressControllerInt (:70-80).
- Typed ops `addModule/replaceModule/getModule/removeModule/existModule/
  getTypedModuleTypes/requireModule` (:129-237): CHM `putIfAbsent`/`replace`/
  `remove`; fixed-root types rejected for replace/remove with WARNING
  (:153-156, :192-195). No explicit lock — CHM atomicity only.
- Keyed ops mirror (:240-357); fixed-root keys rejected for add/replace/remove
  (:248-251, :269-272, :309-312).
- `storeFixedRootModule(Class,String,T)` (:363-388): validates BOTH members of
  the fixed-root sets and non-null module, then does TWO separate puts
  (`TYPED_MODULES.put` :382 + `ADDITIONAL_MODULES.put` :383) — **not atomic
  across the two maps**; a concurrent reader can observe typed-without-keyed.
  **No type↔key correspondence check** (see DEV-002).
- `storeFixedRootModule(String,Object)` keyed-only overload (:393-413):
  rejects `MODULE_REGISTRY_KEY`, writes keyed map only.
- `storeModule(Class,T)` (:416-432): silent no-op on fixed-root type or null
  type; null module REMOVES the typed entry.
- `requireModule(String,Class)` (:434-457): type-checks fetched object.
- `seedDefaults()` (:483-500, in-flight refactor): seeds 9 typed defaults
  (EnvironmentModule.system, MainModule, DebuggingModule, FileLoggingModule,
  PerformanceModule, ExecutionModule, CoreLifecycleStatus,
  LxSecretStoreInt→SecretManagerModule, HttpClientModules) + self-registration
  under typed class and `module-registry` key.
- `resetForTests()` (:465-477, IN-FLIGHT uncommitted): clears both maps and
  re-seeds; test-scoped only.
- Nested `HttpClientModules` (:503-515): three volatile HttpClient fields.
- Implements `LxModuleRegistryInt` (`interfaces/modules/LxModuleRegistryInt.java`,
  86 lines: typed+keyed CRUD, requireModule x3, getBuilderRegistry,
  getModuleFactoryRegistry, storeModule).

### 1.3 BuilderRegistry — `core/BuilderRegistry.java` (163 lines)

- `BUILDERS`: `ConcurrentHashMap<String, LxBuildableInt<?>>` (:15).
- add/replace/remove/get/exist/requireBuilder (:46-162); `putIfAbsent`/`replace`
  per-key atomicity; replace requires existing key (WARNING :80-83).
- Lifecycle: owned by ModuleManagerModule; lives as long as the registry.

### 1.4 ModuleFactoryRegistry — `core/ModuleFactoryRegistry.java` (163 lines)

- Identical shape to BuilderRegistry over `LxModuleFactoryInt<?>` (`FACTORIES`
  CHM :15; ops :46-162).

### 1.5 Terminal command registry — `terminal/TerminalModule.java` (404 lines)

- `COMMAND_PER_CLASS_MAP`: `ConcurrentHashMap<String, LxCommandInt>` (:29,
  :57); `placeCommand` (:113) / `replaceCommand` (:132) return
  `ProcessingResult<Boolean>`; `synchronized start()` (:205); daemon
  `terminalThread` (:35); delegates dispatch to `TerminalCommandControllerModule`.
- Registration call sites: every `*Setter`/`LxCommandSetter` in
  `terminal/available_commands/**`.
- Lifecycle: fixed-root module (TerminalModule.class + "terminal" key);
  started/stopped via LxStartableInt/LxStoppableInt.

### 1.6 Progress sessions — `tools/progress/`

- `TerminalProgressControllerModule`: `SESSIONS` ordered list under
  `CONTROLLER_LOCK` (:17,:51); start/attach/finish paths all
  `synchronized (CONTROLLER_LOCK)` (:252,:260,:275,:288,:336,:397); lazy purge
  of final sessions (:285-); implicit-parent resolution = innermost live
  session (:342-350); display session registered before first frame (:356-363).
- `TerminalProgressModule` (per-session): `STATE_LOCK` for state transitions
  (:157,:198,:250,:298,:340,:430,:544) and `RENDER_LOCK` for frame writes
  (:589,:765,:807,:837,:865,:884,:903,:957); volatile `state`,
  `frontierCellFilled`.
- `TerminalProgressState` (immutable-ish state object), renderer chain:
  `TerminalProgressRendererResolverModule` → Nested/PreTerminal/Interactive/
  Simple renderers + `TransientProgressFooterControllerModule` +
  `TerminalProgressDisplayControllerModule`.
- Registry of sessions = the controller's SESSIONS list (not a named-key
  registry).

### 1.7 Performance metrics

- `modules/perf/PerfMetricsRegistryModule.java` (952 lines): `SERIES` =
  `LinkedHashMap<String, WorkloadMetricSeries>` guarded by `SERIES_LOCK`
  (:72,:81,:116,:126); `HISTORY_LOCK` for history; all mutations under
  `synchronized (SERIES_LOCK)` (:152,:263-270,:457-458,:527-528,:650-651);
  closed series evicted on scope close (commit bce099b). `PerfMetricsFacade`
  is the consumer façade (:357+).
- `execution/ExecutionMetricsRegistryModule.java` (681 lines):
  `seriesByScope` `ConcurrentHashMap` (:69,:88); volatile
  `metricsEnabled`/`metricsLogIntervalMs`/`lastMetricsFileWriteAtMs`
  (:73-75); `throttleLock` for throttled file writes (:479); seeded from
  ExecutionModule knobs at init (ModuleManager.java:576-604).
- `modules/perf/MemoryScopeRegistry.java`, `TempResourceRegistry.java`,
  `AdaptivePolicyEngine(Module)`, `GcMonitorModule`, `MemoryManagerModule`,
  `PerfCoordinatorModule`, `PerformanceConstraintsModule` — perf subsystem
  modules registered as typed modules.

### 1.8 Secrets stores

- `secrets/SecretManagerModule.java`: `SECRETS`
  `ConcurrentHashMap<String,char[]>` (:17); ALL accesses serialized on
  `synchronized (this.SECRETS)` map monitor so stored arrays are copied on
  put and zeroed on replace (:~40-46, comment documents the discipline);
  implements `LxSecretStoreInt` (`interfaces/environment/LxSecretStoreInt.java`:
  put/exist/get/remove/keySet/clear/use/useAndClear + SecretAction callback).
- Seeded as typed default `LxSecretStoreInt` (ModuleManagerModule:492).
- Env/remote secret loaders: `loaders/env/secrets/{Network,Vault}
  SecretsEnvLoaderModule`, `loaders/remote/secrets/NetworkSecretsLoaderModule`
  (in-flight ki changes present).

### 1.9 Execution registries

- `execution/ExecutionManagerModule.java` (1823 lines):
  `registeredWorkloads` + `activeRuns` `ConcurrentHashMap`s (:84-85,:103-104);
  `inFlightRuns` admission counter + CAS `tryReserveInFlightSlot` (:~420-430);
  `ActiveWorkloadRun` per-run object holds task lifecycles/progress/latches;
  `RunAggregationListener` per run; rollback paths `discardUnadmittedRun`/
  `rollbackEscapedRun` (:~430,:~476-486). In-flight ki-02 D1/D2 adds
  `taskRun.trySetTerminalOutcome` forced-FAILED claims in shutdown-drain path
  (uncommitted diff ~:897-945).
- `execution/ExecutionSchedulerModule.java`: ctor-injected
  `List<ExecutionStrategyInt>` + `List<TaskSchedulerInt>` (:40-41,:48-52);
  bookkeeping CHMs `taskRunStates`/`taskRunWorkloads`/`scheduledRuns`
  (:42-44,:53-55); strategy selection via `ExecutionStrategySelector` +
  `resolveRunStrategyType` (:123-133).
- `execution/ExecutionWorkerPoolModule.java`: `ThreadPoolExecutor` core==max
  over bounded `LinkedBlockingQueue` (:27-28,:86-92); `ownerTokens`
  `ConcurrentHashMap<String,LxCancellationTokenInt>` (:54,:95);
  `AtomicBoolean shutdownFlag`, `AtomicLong permitSequence` (:55-56,:96-97);
  `synchronized (this.permitGate)` permit acquisition (:343) with
  `PERMIT_WAIT_SLICE_MILLIS` sleep slices (:386); custom ThreadFactory +
  UncaughtExceptionHandler (:528-570); LIVE ceiling resolution
  min(pool, perf maxWorkerThreads, …) (:432-466).
- `execution/ExecutionCancellationTokenModule` + `ExecutionCancellationToken`
  (global root token; per-scope children).
- Strategy/scheduler modules themselves (`BatchDistributionStrategyModule`,
  `PartitioningStrategyModule`, `Sequential/ParallelTaskSchedulerModule`,
  `SharedReadOnly/SharedMutable/CopyPerTask/ReloadPerTaskDataStrategyModule`,
  `CycleControllerModule`, `ExecutionProfileResolverModule`,
  `AppActivityControllerModule`) are ctor-injected LIST members — multi-impl
  SPI roles, NOT singleton registry slots (ModuleManager.java:638-646 comment).

### 1.10 Lifecycle state

- `lifecycle/CoreLifecycleStatus.java`: immutable value object stored as TYPED
  module `CoreLifecycleStatus.class` (seeded :491; replaced via
  `ModuleManager.setCoreLifecycleStatus` :240-245 → `storeModule` put).
- `lifecycle/CoreLifecycleState.java`: enum.
- `lifecycle/ShutdownControllerModule.java`: static `SHUTDOWN_LOCK`
  (:26) serializing the whole shutdown sequence (:49,:80,:108); in-flight
  lifecycle shutdown guard changes present.

### 1.11 Log audit (read-side pipeline, NOT live interception)

- `tools/debugging/audit/`: `LogAuditTargetResolverModule`,
  `LogAuditStatisticsModule`, `LogAuditSessionInfo`, `LogEntry`,
  `LogFileReaderModule`, `LogLineParserModule`, `LxLogAuditTargetResolverInt`,
  `LxLogAuditVisitorInt`, `LxLogFileReaderInt`, `LxLogLineParserInt`
  (`interfaces/logging/`). Post-hoc parsing of log FILES for `$ logs-audit`.

### 1.12 Environment module

- `tools/EnvironmentModule.java`: `LxEnvironmentInt` typed module seeded via
  `EnvironmentModule.system()`; `with(key,value)` returns updated instance
  (ModuleManager.setEnvironmentVariable :125-148 re-stores typed module).

## 2. Log event channels actually used

### 2.1 Primary channel — ProcessingResult → LogOutputModule

- `tools/debugging/ProcessingResult.java` (311 lines): every static fabric
  constructs the object; constructor calls `tryOutPut()` /
  `tryOutPutWithStackTrace()` (:84-89) unless `outputSuppressed`
  (`successWithoutOutput`/`errorWithoutOutput` :144-150,:201-214).
- Output gating: `isOutPutEnabled()` (:240-251) reads `DebuggingModule`
  per-status `*_OUT_PUT` flags (INFO/MESSAGE/SECURITY/WARNING/ERROR/EXCEPTION);
  `isFileOutPutEnabled()` (:279-293) reads `FileLoggingModule`
  `FILE_LOGGING_*` flags. **WARNING gating = `WARNING_OUT_PUT`** — the spec's
  "WARNING events ONLY via ProcessingResult respecting WARNING_OUTPUT" maps
  directly onto this.
- `printOutput` (:295-310) → `LogOutputModule.getInstance().print(output,
  errorStream, logStatus, consoleOutput)` — THE single funnel for all
  ProcessingResult traffic. `dataOutput` appends `Output.format("data",…)`.
- Scale: ~2,218 `ProcessingResult.success|error` call sites across 140 files
  in `core/src/main/java`.

### 2.2 LogOutputModule — `tools/debugging/LogOutputModule.java` (208 lines)

- Singleton `INSTANCE` DCL (:42-55); `OUTPUT_LOCK` serializes ALL sink writes
  (:33,:163,:192); volatile `SINK` (default `ConsoleLogSinkModule` :38) and
  `FILE_SINK` (:30,:73-85).
- `print(...)` (:186-207): under OUTPUT_LOCK → `SINK.print` (console) then
  `FILE_SINK.print` (file); file-sink failure → `printStreamFailure`.
- `printCommandOutput` (:160-166): `System.out.print` under OUTPUT_LOCK —
  console-only by design (never reaches file sink).
- `printStreamFailure` (:88-105): queues to `STREAM_FAILURE_QUEUE`, drained by
  dedicated daemon `log-output-stream-failure-reporter` thread → `System.err`
  (:115-157) — explicitly bypasses ProcessingResult/LogOutputModule to avoid
  lock-order deadlock (documented :15-23); `ThreadLocal` reentrancy guard.
- `LxLoggerInt`/`LxLogSinkInt` contracts (`interfaces/logging/`): sink =
  `print(output, errorStream[, logStatus])`; logger adds file-sink management +
  `printCommandOutput` + `printStreamFailure`.

### 2.3 Sinks / stream wrappers

- `ConsoleLogSinkModule`: `System.out.println` / `System.err.println` by
  errorStream flag (whole file, 20 lines).
- `FileLogSinkModule` (file sink): `synchronized (this)` on writes (:59,:72,
  :236,:252); volatile `module` config ref (:26).
- `FileLoggingControllerModule`: `ACTIVE_CONTROLLER`/`SHUTDOWN_HOOK` volatile
  statics (:26-27); `LIFECYCLE_LOCK` (:103,:166,:430); owns file sink
  lifecycle + shutdown hook.
- `TaskLogSessionControllerModule`: `TASK_LOG_LOCK` (:151…:801) around all
  task-log session mutations; volatile `module` (:56).
- `TerminalSessionCaptureControllerModule`: wraps `System.out`/`System.err`
  via `System.setOut/setErr` with `SessionCapturePrintStream` (:44-47,
  :201-205,:279-282); `CAPTURE_LOCK` (:190…:689); captures EVERYTHING written
  to the streams while active — including the 41 direct System.* sites and
  third-party output.
- `terminal/tools/ConsoleControllerModule`, progress renderers
  (`TransientProgressFooterControllerModule` uses System.* for footer
  redraws).

### 2.4 Direct System.out / System.err usage (bypasses LogOutputModule sinks)

> SUPERSEDED by `log-channel-inventory.md` §2 (ur-10 canonical catalog):
> the `System\.out\.|System\.err` grep was inconsistent and counted
> stream-wrap machinery/comments — canonical re-enumeration finds
> **29 emission sites / 10 files** plus a separate stream-reference
> machinery class. The table below is kept as stage-1 evidence only.

41 occurrences across 13 files (grep `System\.out\.|System\.err`):

| count | file |
|---|---|
| 10 | terminal/available_commands/modules_secrets_management/EditEnvironmentVariableCommand.java |
| 5 | tools/progress/TransientProgressFooterControllerModule.java |
| 4 | tools/debugging/TerminalSessionCaptureControllerModule.java |
| 4 | tools/debugging/LogOutputModule.java |
| 4 | terminal/TerminalModule.java |
| 4 | terminal/available_commands/modules_secrets_management/EnvVarInspectCommand.java |
| 2 | tools/debugging/ConsoleLogSinkModule.java |
| 2 | terminal/available_commands/status/LogsAuditCommand.java |
| 2 | terminal/available_commands/main/ClearCommand.java |
| 1 | tools/progress/TerminalProgressModule.java |
| 1 | tools/debugging/FileLogSinkModule.java |
| 1 | terminal/tools/ConsoleControllerModule.java |
| 1 | terminal/available_commands/modules_secrets_management/LoadNetworkSecretsCommand.java |

Categories: (a) intentional interactive-prompt output (secret-edit commands —
style rule allows System.out for Scanner prompts); (b) progress footer/ANSI
redraw (must stay stream-level, ANSI would be escaped by Output.format);
(c) sink/stream-wrapper internals (LogOutputModule, ConsoleLogSinkModule,
FileLogSinkModule, capture controller — these ARE the channel); (d) terminal
clear/audit display. None reach file sink except through capture.

### 2.5 External logging frameworks

- pom (`core/pom.xml` :70-88): `spring-boot-starter-webmvc` (optional),
  `jackson-databind`, `junit-jupiter` (test). Spring Boot 4.2.0 BOM managed.
- ZERO `org.slf4j`/`java.util.logging`/log4j imports in `core/src/main/java`.
  Logback may sit transitively via spring-boot-starter (optional dep) but is
  unused — no facade to intercept.
- `printStackTrace` / `System.exit` usage: none found in main sources.

### 2.6 Interceptability today

- ProcessingResult traffic: YES, centrally — `LogOutputModule.print` is the
  single funnel; sinks swappable via `setSink`/`setFileSink`/`resetSink`
  (LxLoggerInt). But sink API carries only `(output, errorStream, logStatus)`
  — the structured fields (success, createdAt, data, stackTrace) are flattened
  to a formatted string BEFORE the sink (:298-309), so a router cannot
  re-dispatch on metadata today.
- printCommandOutput: console-only, bypasses sinks by design.
- Direct System.* sites: interceptable ONLY while
  TerminalSessionCaptureControllerModule has wrapped the streams (capture is
  session-scoped, not permanent) — otherwise not interceptable without editing
  call sites or permanently wrapping System streams.
- Stream-failure reports: deliberately NOT interceptable (deadlock-avoidance
  design, LogOutputModule:15-23).

## 3. Concurrency-relevant operations per level

| Level | Mechanism | Evidence |
|---|---|---|
| Registry creation | DCL on `ModuleManager.class` monitor | ModuleManager.java:61-74 |
| Registry init (lazy modules) | construct outside monitor, store inside `synchronized (ModuleManager.class)` | :383,:487,:517,:553,:595,:624,:698,:734,:761,:780,:823,:863 |
| Typed/keyed module CRUD | ConcurrentHashMap atomic ops only; NO registry-wide lock | ModuleManagerModule.java:38-39,:137,:158,:197,:253,:279,:317 |
| Fixed-root store | two separate CHM puts — NOT atomic across maps | :382-383 |
| Builder/factory registries | CHM per-key atomicity only | BuilderRegistry.java:15,:59,:85; ModuleFactoryRegistry.java:15,:59,:85 |
| Terminal commands | CHM `COMMAND_PER_CLASS_MAP`; synchronized start() | TerminalModule.java:57,:205 |
| Invocation / execution admission | AtomicInteger inFlightRuns + CAS reserve; CHM activeRuns/registeredWorkloads | ExecutionManagerModule.java:84-85,:103-104,:~420-430 |
| Worker pool | ThreadPoolExecutor + bounded queue; `synchronized(permitGate)`; AtomicBoolean/Long; ownerTokens CHM | ExecutionWorkerPoolModule.java:86-97,:343,:386 |
| Scheduler bookkeeping | 3 CHMs (taskRunStates/taskRunWorkloads/scheduledRuns) | ExecutionSchedulerModule.java:42-44,:53-55 |
| Task outcome claims | atomic first-wins claims on TaskRun (tryClaimTerminalNotification committed; trySetTerminalOutcome IN-FLIGHT) | TaskRun.java:82; ExecutionManagerModule in-flight diff |
| Lifecycle | static `SHUTDOWN_LOCK` serializes shutdown; CoreLifecycleStatus immutable typed-module replace | ShutdownControllerModule.java:26,:49,:80,:108; ModuleManager.java:240-245 |
| Logging | `OUTPUT_LOCK` serializes all sink writes; volatile SINK/FILE_SINK; FAILURE_REPORTER_LOCK + daemon reporter; ThreadLocal reentrancy guard | LogOutputModule.java:33-39,:108,:136,:163,:192 |
| File sink | `synchronized(this)` per write | FileLogSinkModule.java:59,:72,:236,:252 |
| Task log sessions | `TASK_LOG_LOCK` | TaskLogSessionControllerModule.java:151…:801 |
| Session capture | `CAPTURE_LOCK`; stream wrap/restore | TerminalSessionCaptureControllerModule.java:190…:689,:201-205,:279-282 |
| Progress sessions | `CONTROLLER_LOCK` (registry), `STATE_LOCK`+`RENDER_LOCK` (per session) | TerminalProgressControllerModule.java:51; TerminalProgressModule.java:157,:589 |
| Perf metrics | `SERIES_LOCK`, `HISTORY_LOCK`, `throttleLock`; CHM seriesByScope | PerfMetricsRegistryModule.java:72,:116,:152; ExecutionMetricsRegistryModule.java:69,:479 |
| Secrets | `synchronized(this.SECRETS)` map monitor for copy/zero discipline | SecretManagerModule.java:17,:~40-46 |
| Environment | immutable `with()` + typed re-store | ModuleManager.java:125-148 |

**Gap notes for the spec:** (a) no registry-wide mutation lock exists —
per-map CHM atomicity only, and fixed-root writes span two maps non-atomically;
(b) `ModuleManager.class` monitor is used ad-hoc for init, not as a defined
registry lock; (c) LogOutputModule sink swap (`setSink`) is a bare volatile
write — no happens-before contract beyond volatile; (d) bootstrap vs runtime
mutation is not distinguished anywhere — every public add/replace/remove is
always legal (except fixed-root guards).
