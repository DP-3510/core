# JVM liveness research — core-survivable-liveness

(Produced by research subagent; condensed — full evidence in git history of this file's origin session.)

## Headline finding

**Core ships zero non-daemon threads.** Every thread core creates is `setDaemon(true)` or inherits the caller-configured flag (terminal). A healthy QRE stays alive today ONLY by accident: the JDK `HttpClient`'s internal `HttpClient-N-SelectorManager` thread is non-daemon (spawned lazily on the first `send`). When remote-config fails before/at startup such that no selector thread ever materializes, `main()` returns with only daemon threads alive → JVM exits.

Observed production bug (QRE container, `MAIN_MODULE_FAILSAFE_MODE=true` + `MAIN_MODULE_NEVER_TERMINATE_MODE=true`): L2 remote-config fetch fails (TLS), L2 swallows the failure and returns SUCCESS, `Main` starts the DAEMON terminal (`ModuleManager.initTerminal()` → `initTerminal(true)`), `main` returns, JVM dies. `NEVER_TERMINATE` never engages because it only suppresses `ShutdownControllerModule.shutdown(status != 0)` — nobody calls shutdown on this path.

## Thread liveness map (all daemon unless noted)

- `terminal-thread`: daemon by default (`TerminalModule` ctor `this(true)`; `ModuleManager.initTerminal()` → `initTerminal(true)`); `setDaemon(daemonThread)` at TerminalModule.java:291. `ensureNonDaemon()` flips flag in place pre-start; only callers are `TerminalKeepAliveModule` + tests.
- `terminal-command-<name>`: inherits terminal flag.
- `app-activity-watchdog`, `execution-worker-*`, `execution-shutdown-hook`, all perf schedulers (PerfMetrics/MemoryManager/GcController/AdaptivePolicy/PerformanceMonitor), `AsyncFileLogSinkModule` writer, `LogOutputModule` reporter, `InterruptibleInputStreamModule` pump, `TerminalProgressModule` blink, `TerminalProgressCommandAdapter` worker, `NetworkRequestSenderModule` executor: ALL daemon.
- ConsoleControllerModule / FileLoggingControllerModule: no own thread; JVM shutdown hooks only (produce the "stopped" log lines on exit).
- `TerminalModule.start()` does NOT upgrade daemon→non-daemon on success path.

## Exit paths

- (a) main() return + all-daemon threads — THE bug path.
- (b) `ShutdownControllerModule.shutdown(status)`: status==0 always exits; status!=0 suppressed by NEVER_TERMINATE always, FAILSAFE only during bootstrap window. Callers: `TerminateCommand`, QRE `GracefulStopCommand`, `stop()`. **Nobody calls shutdown(status!=0) on bootstrap-failure paths** — CoreStarterModule/CoreBootstrapModule/L1AppStarter/L2AppStarter/ModuleBuilderControllerModule contain no System.exit/shutdown calls.
- (c) JVM shutdown hooks (file-logging, execution, console-restore).
- (d) Runtime.halt: unused.

## Existing mechanism inventory

- `TerminalKeepAliveModule.ensureNonDaemonTerminalAlive()` (lifecycle/TerminalKeepAliveModule.java:36-87): single-flight; initTerminal(false) if none; no-op on active session; stopAndWait(5000)+ensureNonDaemon on inactive; marks `setKeepAliveTerminalEngaged(true)` BEFORE start().
- Sticky markers (ModuleManager.java:220-252): KEEP_ALIVE_TERMINAL_ENGAGED, NORMAL_TERMINAL_SESSION_ESTABLISHED — one-way latches, cleared by resetForTests(). `TerminalModule.start()` marks normal session when keepAlive NOT engaged — **even for a DAEMON session** (TerminalModule.java:299-300 does not check daemonThread).
- FAILSAFE keep-alive triggers: `CoreBootstrapModule.tryFailsafeTerminalKeepAlive` (core bootstrap failure only) and SDK `L1AppStarter.tryFailsafeTerminalKeepAlive` (every L1 failure). **L2/QRE has NO equivalent.**
- L1 bypasses CoreBootstrapModule (uses CoreStarterModule directly) → sentinel install point must be CoreStarterModule to cover all paths.
- `CoreLifecycleState`: NOT_STARTED→BASIC_STARTED→STARTED, FAILED, SHUTTING_DOWN, TERMINATED; public read via `ModuleManager.getCoreLifecycleStatus().getState()`.

## Design inputs

- Install inside `CoreStarterModule.processing()` after `BASIC_STARTED` (~line 144) or before final STARTED (~line 280); env module exists there.
- Sentinel needs NO shutdown detection — every real exit goes through SHUTDOWN_HANDLER→System.exit which kills it anyway. Poll lifecycle only for cosmetic clean loop exit.
- If sentinel uses ensureNonDaemonTerminalAlive it latches KEEP_ALIVE_TERMINAL_ENGAGED → normal-session marker never sets → FAILSAFE suppression window stays open forever. Acceptable but conflates pin with UI; recommended: dedicated park thread, decoupled.
- Marker bug: daemon terminal.start() sets NORMAL_TERMINAL_SESSION_ESTABLISHED → closes FAILSAFE suppression window while pinning nothing. Must only mark for non-daemon sessions.
- Test safety: non-daemon sentinel MUST be stoppable via ModuleManager.resetForTests() or surefire JVM pins forever.

## Semantics decision (recommended)

- NEVER_TERMINATE_MODE=true → permanent liveness pin for app lifetime.
- FAILSAFE_MODE=true → also permanent pin when set (option A). Rationale: presets already ship it expecting "a live container"; the bootstrap-window concept provably fails (L2 returns success-with-dead-state). Difference between flags stays in shutdown suppression + keep-alive-on-failure behavior.
- Sentinel ≠ keep-alive terminal: keep-alive terminal's non-daemon thread still exits when stdin closes; dedicated park thread is strictly stronger. Keep tryFailsafeTerminalKeepAlive for operator UI unchanged.

## Test surface

- `lifecycle/ShutdownControllerModuleTest.java`, `lifecycle/ShutdownSuppressionModeTest.java` (env-install harness + fake ShutdownHandler, lines ~437-456), `lifecycle/TerminalKeepAliveModuleTest.java` (@AfterEach stopAndWait pattern :40-46), `core/CoreBootstrapFailsafeModeTest.java`, `terminal/TerminalModuleTest.java` (daemon default test :421).
- `ModuleManager.resetForTests()` (ModuleManager.java:165-172), `ShutdownControllerModule.resetToDefault()` (:52-68) — sentinel stop hook required.
