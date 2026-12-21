# Research — Core execution/lifecycle/threading surface

Repo root: `/home/main/Projects/Repositories/own/sdks/core`; code under `core/core/src/main/java/io/github/dp3510/core`, artifact `io.github.dp-3510:core:1.5.1-beta-01-SNAPSHOT`, Java 21 (`pom.xml:46`, enforcer `[21,22)` at `pom.xml:111-113`).

## 1. ModuleManager — `core/main/ModuleManager.java`

Two registries, both `static final ConcurrentHashMap` — no `volatile` fields for modules themselves:

- `ADDITIONAL_MODULES` — `ConcurrentHashMap<String, Object>` (line 27), string-keyed (kebab-case convention), for upper layers.
- `TYPED_MODULES` — `ConcurrentHashMap<Class<?>, Object>` (line 28), type-keyed, used for all built-ins.

Pre-registered in static initializer (lines 30-39): `Environment` (`Environment.system()`), `MainConfigurations`, `DebuggingConfigurations`, `FileLoggingConfigurations`, `PerformanceConfigurations`, `CoreLifecycleStatus(NOT_STARTED, "Core was not started.")`, `SecretManager`, `HttpClientModules` (private inner holder, lines 515-521, with three `volatile HttpClient` fields: `customHttpClient`, `defaultHttpClient`, `trustEveryOneHttpClient`).

Typed-module API: `addModule` (190), `replaceModule` (197), `getModule` (204), `removeModule` (215), `existModule` (222), `getTypedModuleTypes` (226), `requireModule` → `ProcessingResult<T>` (230), private `storeModule` (505).

Additional-module API: `addAdditionalModule` (285, putIfAbsent, returns boolean), `replaceAdditionalModule` (303), `removeAdditionalModule` (321), `existAdditionalModules` (260), `getAdditionalModules` (273), `getAdditionalModulesKeySet` (269), `requireAdditionalModule` (241); plural variants deprecated since 1.4.5 (`forRemoval`), e.g. line 280. **No additional modules are registered inside core itself** — the map is populated only by upper layers (docs show keys like `"example-adapter"`, `"market-data-client"`).

Only `volatile` field: `private volatile static String APP_VERSION = "not-set"` (175).

Double-checked lazy init patterns (all `synchronized (ModuleManager.class)`):
- `initTerminalProgressController()` (423-437) → `new TerminalProgressController()` under key `LxTerminalProgressControllerInt.class`.
- `initPerformanceMonitor()` (452-466) → `new PerformanceMonitor()` under `LxPerformanceMonitorInt.class`.
- `initTerminal(boolean daemonThread)` (486-502) → `new Terminal(daemonThread)` under `Terminal.class`. `initTerminal()` defaults `daemonThread=false`.

Convenience getters/setters for: configs (97-160), `CoreLifecycleStatus` (163-172), `SecretManager` (335), `ObjectMapper` (341), `Scanner` (344), HTTP clients (348-408), `LxTerminalProgressControllerInt` (411-437), `LxPerformanceMonitorInt` (440-466), `Terminal` (470-502). Note `setEnvironment` is `synchronized` (46) but most setters are not — `ConcurrentHashMap` provides the safety.

## 2. Startup path

- `CoreBootstrap` (`main/CoreBootstrap.java`): builder (`builder()`, 23; `appVersion`/`environment`/`property`/`startTerminal`). `start()` (27-49): `new CoreStarter(appVersion, environment)` → `processingWithResult()`; then `ModuleManager.initTerminal()` + `terminal.start()` when `startTerminal` (35-42). Single caller thread; no threads spawned here.
- `CoreStarter` (`main/CoreStarter.java`): `processing(Environment)` (55-194). Order, each step `bootstrapProgressController.advance()`:
  1. `ModuleManager.initTerminalProgressController()` (62); `CoreBootstrapProgressController.start()` (64).
  2. `setEnvironment` (66).
  3. `ModuleBuilderController.buildBasicConfigModules` (71): Debugging → FileLogging → Main → Performance (`ModuleBuilderController.java:39-86`).
  4. `buildBasicToolsWithResult` (74): `ObjectMapper`, `Scanner(System.in)` if absent, `initTerminalProgressController` (`ModuleBuilderController.java:145-159`).
  5. `FileLoggingController.startWithResult()` (83-91), `setFileLoggingController`.
  6. `setCoreLifecycleStatus(BASIC_STARTED)` (94); `"<=== L0 CORE STARTED ===>"` (96).
  7. Gate on `MainConfigurations.CORE_AUTO_START` (99); if false → `skipFullBootstrapUnits`, `completeNormally`, return (102-106).
  8. `buildAdditionalConfigModules` (108): Vault → Network → Clients (`ModuleBuilderController.java:97-138`).
  9. `DataLoadController.loadEnvSecretsWithResult` (117-118).
  10. `buildDefaultHttpClient` (127), `buildTrustEveryOneHttpClient` (136), opportunistic `buildCustomHttpClient` (145-160).
  11. `loadRemoteSecretsWithResult` (162), `buildHttpClientsWithResult` (171).
  12. `setCoreLifecycleStatus(STARTED)` (180); `"<=== L0 CORE LAYER LOGS ENDS HERE ===>"` (182).
  Every failure → `setCoreLifecycleStatus(FAILED, ...)` + `bootstrapProgressController.completeFailed()` + `ProcessingResult.error`.
- `CoreBootstrapProgressController` (`main/CoreBootstrapProgressController.java`): name `"core-bootstrap"`, `TOTAL_STEPS=13`, `FULL_BOOTSTRAP_SKIPPED_STEPS=6` (16-18). Guards: `startWasAttempted`, `completionWasFinalized` under `PROGRESS_LOCK` (29-34, 53-66, 135-142). Completion modes NORMAL/INTERRUPTED/FAILED (25-27, 115-125); uses `LxTerminalProgressContextualCompletionInt` when available (150-160). No thread of its own — pure progress bookkeeping.

**Threads created during startup:** none by CoreStarter itself; Terminal thread only when `CoreBootstrap.startTerminal=true` or an upper layer calls `initTerminal().start()`.

## 3. ProcessingController + interfaces — `processing/ProcessingController.java`

- Holds a `Processing` (`interfaces/Processing.java:6-8`, single `void processing()`). Constructor injection (17-19).
- `waitForActivation()` (21-37): outer loop `while (!Thread.currentThread().isInterrupted())`; if `!ModuleManager.getMainConfigurations().IS_APP_ACTIVE` → `sleep(100)` and `continue` (29-33); else `runServiceLoop()`.
- `runServiceLoop()` (39-46): `while (IS_APP_ACTIVE && !interrupted)` → `executeDomainLogic()` then `sleep(500)` — a hardcoded 500 ms poll, not a scheduler.
- `executeDomainLogic()` (48-55): calls `processingClass.processing()` wrapped in try/catch → `ProcessingResult.error(LogStatus.EXCEPTION, ...)`.
- `sleep(ms)` (57-66): `Thread.sleep`; on `InterruptedException` re-sets the interrupt flag and returns false to break loops.
- **No thread is spawned inside ProcessingController** — the caller must run `waitForActivation()` on its own thread. Nothing in core instantiates it (only `ProcessingControllerTest` and docs `docs/1.5.0/arguments/main/IS_APP_ACTIVE.md`).

Interfaces (`interfaces/`):
- `LxAppStarterInt` (6-8): `void processing()` — identical shape to `Processing`.
- `LxCommandInt` (6-8): `void processing()`.
- `LxNonInteractiveCommandInt` (6-8): marker interface extending `LxCommandInt`.
- `LxInterruptibleCommandInt` (7-9): adds `ProcessingResult<Boolean> interrupt()` — the only cooperative-cancellation contract in core.
- `LxCommandControllerInt` (8-30): `fetchCommandInputStream`, `startCommand(name, cmd)`, `interruptActiveCommand`, `writeCommandInput`, `hasActiveInputCommand`, `fetchActiveInputCommandName`, `waitForActiveCommand(timeoutMs)`.

## 4. Lifecycle package — `lifecycle/`

- `CoreLifecycleState` (enum, 6-10): `NOT_STARTED, BASIC_STARTED, STARTED, FAILED` — **startup states only; no STOPPING/STOPPED/TERMINATED**.
- `CoreLifecycleStatus` (7-25): immutable `STATE`, `MESSAGE`, `CREATED_AT`; stored/replaced via `ModuleManager.setCoreLifecycleStatus` (ModuleManager.java:167-172). Writers: only `CoreStarter`.
- `ShutdownController` (9-53): `volatile static ShutdownHandler SHUTDOWN_HANDLER` defaulting to `System.exit(status)` (11-18); `setShutdownHandler` (20), `resetToDefault` (29); `shutdown(status)` (40-52): stops `LxPerformanceMonitorInt` (43-45), then `FileLoggingController.stopWithResult()` (47-49), then `SHUTDOWN_HANDLER.shutdown(status)`. No drain/quiesce of commands or processing loop.
- `ShutdownHandler` (6-11): `void shutdown(int status)`.
- Other shutdown paths: `Runtime.addShutdownHook` in `FileLoggingController.ensureShutdownHook` (`FileLoggingController.java:362-375`, thread `"file-logging-shutdown-hook"`, calls `finishFromShutdownHook` → `stopInternal` under `LIFECYCLE_LOCK`, 378-413) and `ConsoleController` console-restore hook (`ConsoleController.java:186-193`, removed at 903).
- **No `$ graceful-stop` in core.** Grep: the command exists only in consumer apps (e.g. quant-research-engine, referenced in `core/orch/inbox/T-0002.md` and `orch/outbox/R-0002.md` — relevant history: a fixed ABBA deadlock in `TerminalSessionCaptureController` that blocked `System.exit` after graceful-stop).

## 5. All threading primitives in `core/src/main`

`new Thread` sites:
- `terminal/Terminal.java:197` — `"terminal-thread"`, daemon flag configurable, runs read loop `processing()` (248-289) gated by `volatile boolean terminalEnabled` (31); `stop()` closes input stream + `interrupt()` (208-225); `stopAndWait(timeoutMs)` joins (227-245); initial `Thread.sleep(500)` (250).
- `terminal/TerminalCommandController.java:104` — `"terminal-command-<name>"` per command inside `synchronized (COMMAND_LOCK)` (99-134); interactive commands tracked via `activeInputCommandThread/Name/Command` (22-24); `interruptActiveCommand` → `thread.interrupt()` + `LxInterruptibleCommandInt.interrupt()` hook (150-168); `waitForActiveCommand` joins (194-218); `executeCommand` catches exceptions, WARNING when interrupted (221-248).
- `terminal/tools/InterruptibleInputStream.java:177` — shared daemon pump `"interruptible-input-reader"` per underlying stream (`SHARED_STATES` IdentityHashMap guarded by synchronized map, 29; `STATE.LOCK` wait/notify ring buffer, 135-267).
- `terminal/tools/TerminalProgressCommandAdapter.java:167` — `"terminal-progress-task-<name>"` worker; command thread joins worker in interrupt-tolerant loop (177-188), propagates interruption via `interrupt()` impl (233-251), `volatile` flags `interruptionRequested/taskFailed/processingStarted/taskThread/progress` (23-27).
- `tools/progress/TerminalProgress.java:551` — blink thread `Thread.sleep(BLINK_PERIOD_MILLIS)` (572) inside RENDER_LOCK-guarded renderer; heavy `STATE_LOCK`/`RENDER_LOCK` synchronized use (157-971).
- `tools/performance/PerformanceMonitor.java:274` — **the only `ExecutorService` in core**: `Executors.newSingleThreadScheduledExecutor` with named daemon `"perf-monitor-refresh"` (273-285); `scheduleAtFixedRate(..., 0, 1000ms)` (108-113); `stopMonitorInternal` shuts scheduler down under `MONITOR_LOCK` (247-271).
- `tools/debugging/FileLoggingController.java:366` — JVM shutdown hook thread (above).
- `tools/debugging/LogOutput.java:100` — reporter thread for stream-failure output; `ThreadLocal<Boolean> STREAM_FAILURE_REPORT_GUARD` (35).
- `tools/other/HttpRequestSender.java:118` — `client.sendAsync` → `CompletableFuture.get(timeout)` with `cancel(true)` on timeout/interrupt (135-155); `Thread.sleep(retryDelayMs)` retry (174-175); `:217` daemon `"http-body-reader-thread"` joined with stall detection (217-234).
- `terminal/tools/ConsoleController.java:186` — `addShutdownHook` restore thread; many `synchronized (this)` + `FOOTER_LEASE_LOCK` blocks; `volatile` fields `consoleStreamsInstalled`, `waitingForCommand`, `consoleRestoreHook` (45-47).

`volatile` flags: `MainConfigurations.IS_APP_ACTIVE` + `CORE_AUTO_START` (`configs/MainConfigurations.java:11-12`); `Terminal.terminalEnabled`; `TerminalProgressCommandAdapter` set; `PerformanceMonitor.refreshScheduler/active/consoleController`; `ShutdownController.SHUTDOWN_HANDLER`; `ModuleManager.APP_VERSION`; `HttpClientModules` clients; `FileLoggingController.ACTIVE_CONTROLLER/SHUTDOWN_HOOK` (26-27); `CoreBootstrapProgressController` fields (32-34).

No `ForkJoin`, no virtual threads, no `ReentrantLock`, no semaphores, no thread pools other than the perf-monitor single-scheduled-thread.

## 6. Terminal command infrastructure

- Registration: `setters/CommandSetter.setBuildInCommands(Terminal)` (`setters/CommandSetter.java:12-78`) called from `Terminal` constructor (Terminal.java:64-65). `placeCommand` = putIfAbsent (Terminal.java:106-112), `replaceCommand` (114-120), `removeCommand` (122-128), names normalized lower-case (335-346). Deprecated alias `Command_Setter` (`setters/Command_Setter.java:7-20`).
- Built-in commands: `$ help`, `$ clear`, `$ gc`, `$ start`, `$ stop`, `$ interrupt`, `$ terminate` (24-30); status: `$ all-stats`, `$ main-stats`, `$ rtm-stats`, `$ dbg-stats`, `$ ntw-stats`, `$ vlt-stats`, `$ cli-stats`, `$ sec-stats`/`$ allsec-stats`, `$ prf-stats`, `$ mod-stats`, `$ log-audit` (35-66); config/secrets: `$ env`, `$ env-var`, `$ env-edit`, `$ rb-tools`, `$ rb-config`, `$ ld-ntw-sec`, `$ rm-sec` (70-76).
- `$ start`/`$ stop` literally flip `IS_APP_ACTIVE` (`StartCommand.java:18`, `StopCommand.java:18`). `$ interrupt` → `terminal.interruptActiveCommand()` (`InterruptCommand.java:30`). `$ terminate` → `ShutdownController.shutdown(0)` (`TerminateCommand.java:11`).
- Input model: terminal read loop on `terminalScanner` (Terminal.java:193, 269-288); interactive commands get a separate `CommandInputStream` and `ModuleManager.setScanner(new Scanner(COMMAND_INPUT_STREAM))` (TerminalCommandController.java:114-115); only one interactive command at a time (100-102); `LxNonInteractiveCommandInt` bypasses that lock (97, 113).
- No "session" abstraction beyond `ConsoleController` + `TerminalSessionCaptureController` (log capture, not execution).

## 7. Existing workload/task/batch/cycle/execution concepts

- `Task` means only progress-task: `LxTerminalProgressTaskInt.processing(LxTerminalProgressInt)` (`interfaces/LxTerminalProgressTaskInt.java:9`), executed by `TerminalProgressRunner` (`tools/progress/TerminalProgressRunner.java:64-111`, synchronous, caller thread) or `TerminalProgressCommandAdapter` (worker thread, above).
- `TerminalProgressState` has lifecycle-ish flags (`getInterrupted()`, `isFinal()` — TerminalProgressRunner.java:137-150) but it's per-render-session, not per workload.
- `batch`: only incidental (file-logging batch writes; FileLogSink.java:245 area).
- `execution`/`Execution`: only `ExecutionException` in HttpRequestSender and doc prose. **No Workload/Executor/Scheduler/Job/Queue types exist.**

## 8. Test conventions

- Location mirrors packages: `core/src/test/java/io/github/dp3510/core/...`, names `XxxTest`; JUnit 5 (`junit-jupiter`, pom.xml:84-87; surefire 3.6.1, `useModulePath=false`, pom.xml:146-152).
- Style: static `Assertions.*`, `@AfterEach` restore of global `ModuleManager` state — e.g. `ProcessingControllerTest` saves/restores `MainConfigurations` (ProcessingControllerTest.java:14-36); `ModuleManagerRuntimeTest` removes test modules (ModuleManagerRuntimeTest.java:18-22); `ShutdownControllerTest` restores handler + modules (ShutdownControllerTest.java:18-26).
- Direct `new` instantiation of the unit under test (`new ProcessingController(...)`, `new TerminalCommandController()`, recording fakes implementing `LxPerformanceMonitorInt`/`ShutdownHandler`). Raw `Thread` + `sleep`/`join` for async assertions (ProcessingControllerTest.java:26-30).
- `TestSupport` (`TestSupport.java`): shared helpers — `installCaptureSink` via `LogOutput.setSink` (34-49), reflective field injection for `ConsoleController`/`Terminal`/`PerformanceMonitor` (99-169). No mocking framework, no DI in tests.

## Gaps vs the proposed execution framework

- **No executor abstraction**: only raw `new Thread` and one private `ScheduledExecutorService` (perf monitor). No `LxExecutorInt`/`Executor` module, no thread-pool config.
- **No workload/task registry**: nothing models workload→task→subtask; `ADDITIONAL_MODULES` could store such a registry but nothing registers one.
- **No scheduling service**: only hardcoded `Thread.sleep` polls (ProcessingController 100/500 ms) and one `scheduleAtFixedRate` for metrics.
- **Lifecycle enum has no stopping/shutdown states** — only NOT_STARTED/BASIC_STARTED/STARTED/FAILED (`CoreLifecycleState.java:6-10`); status is write-only by CoreStarter, never transitioned at shutdown.
- **IS_APP_ACTIVE is a bare volatile boolean** mutated directly by commands (`StartCommand.java:18`, `StopCommand.java:18`); no coordination API, no listeners, no concept of "quiesce in-flight work".
- **Cancellation is ad-hoc**: thread `interrupt()` + optional `LxInterruptibleCommandInt.interrupt()` hook; no CancellationToken/timeout/deadline model; ProcessingController relies on interrupt but isn't hooked to `$ interrupt` (which only targets terminal commands).
- **ShutdownController doesn't coordinate execution**: stops perf monitor + file logging, then exits — no command drain, no ProcessingController stop, no join (`ShutdownController.java:40-52`).
- **No metrics/counters framework for executions** — `PerformanceMonitor` renders JVM metrics only; `LxPerformanceMonitorInt` has no task counters. Terminal progress (`LxTerminalProgressInt`/`startStepProgress`) is the existing per-action progress channel the framework should reuse.
- **Concurrency limits absent**: the only gate is "one interactive command at a time" (`TerminalCommandController.java:100-102`); no semaphore/permit model for workloads.
- **Non-daemon thread risk**: `Terminal`/`TerminalCommandController` threads default to non-daemon (constructor `daemonThread` flags), so unmanaged threads can block JVM exit — consistent with the graceful-stop bug history in `orch/inbox/T-0002.md`.
- **Deprecated APIs to avoid building on**: plural `addAdditionalModules`/`replaceAdditionalModules`/`removeAdditionalModules`, `CoreStarter.processing()`, `Command_Setter`, several `ModuleBuilderController` `buil*` methods — all `@Deprecated(since="1.4.5", forRemoval=true)`.

Suggested extension points already in place: register an execution controller as a typed module (`ModuleManager.addModule`) or additional module; new commands via a layer-level `LxCommandSetter` calling `terminal.placeCommand`/`replaceCommand`; `Processing`/`LxAppStarterInt` as the workload entry-point contract; `ProcessingResult<T>` + `validateInputArgs` + `LogStatus` conventions per DP-3510 style.
