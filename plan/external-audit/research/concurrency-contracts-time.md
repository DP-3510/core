# Research: concurrency contracts, locking, thread lifecycle, config & time, API surface, tests/CI/docs

Verified against `DP-3510/core` on current tree (pom version `2.0.0-beta-01-SNAPSHOT`, groupId `io.github.dp-3510`, artifactId `core`, jar — `core/pom.xml:8-11`). Paths below relative to `core/src/main/java/io/github/dp3510/core/`.

## Prior-audit item: CAPTURE_LOCK ABBA — VERIFIED FIXED (NOT A DEFECT)

`TerminalSessionCaptureControllerModule` (`tools/debugging/`) computes outcomes inside `synchronized (CAPTURE_LOCK)` but constructs every `ProcessingResult` only after release — documented at lines 180-190, 251-262, 333-342, 373-382, 483-502, 550-555, 575-580, 856-858. Decode failures stored in `this.decodeException` and reported post-lock (`:854-861`). Same pattern in `FileLogSinkModule:225` and `TaskLogSessionControllerModule:785-809` (deferred-failure queue → `emitDeferredFailure` outside `TASK_LOG_LOCK`). Regression test exists: `src/test/.../tools/debugging/TerminalSessionCaptureDeadlockTest.java`.

## CLAIM R — concurrency sweep

Verdict: **PARTIALLY CONFIRMED — mostly hardened, with concrete residual sites below.** Engine shared mutable state is generally well-guarded (volatile + AtomicBoolean exactly-once guards, CopyOnWriteArrayList listeners, ConcurrentHashMap registries, defensive char[] copies, DCL lazy init under ModuleManager monitor).

**Suspicious sites (concrete):**

| # | Site | Verdict | Evidence |
|---|------|---------|----------|
| R1 | `ExecutionCancellationToken.checkpointVersion` — `volatile long` incremented with `++` from `checkpoint()` called by multiple worker threads | **POTENTIAL RISK** — lost updates → `awaitCheckpoint` waiter may observe an already-consumed version; `lastCheckpointLocation` write unsynchronized (benign) | `execution/ExecutionCancellationToken.java:35,122-123` |
| R2 | `ExecutionManagerModule.inFlightRuns` ceiling check | **CONFIRMED DEFECT (minor)** — check-then-act: `inFlightRuns.get() >= MAX_WORKLOADS` at `:257` then `incrementAndGet()` at `:412`; two concurrent `runWorkload` calls can both pass the check and overshoot | `execution/ExecutionManagerModule.java:257-258 vs 412` |
| R3 | `TerminalModule.consoleController`, `terminalThread`, `terminalScanner` — non-volatile, written under `synchronized(this)` in `start()` but read unsynchronized in `stopAndWait()` (`:289`) and by the terminal thread (`:319,328`); `setConsoleController` (`:78-82`) not synchronized | **POTENTIAL RISK** — unsafe publication of `consoleController`/`terminalScanner` to terminal thread (mitigated by `Thread.start()` happens-before for scanner, but `setConsoleController` after start is a real visibility hole) | `terminal/TerminalModule.java:33-37,78-82,240-248,289,319,328` |
| R4 | `TerminalProgressModule` mutable render fields | **NOT A DEFECT** — single-writer volatile + locked multi-field state | `tools/progress/TerminalProgressModule.java` |
| R5 | `WorkloadMetricSeries` — non-volatile fields but every mutation under `SERIES_LOCK` | **NOT A DEFECT** assuming all read paths lock — planner spot-check getters | `modules/perf/WorkloadMetricSeries.java:63-98,191,235,253,282,307` |
| R6 | `MainModule.IS_APP_ACTIVE` — `public volatile` | **NOT A DEFECT** | `modules/MainModule.java:13` |
| R7 | `ExecutionMetricsRegistryModule.seriesByScope` ConcurrentHashMap whose values (`ExecutionMetricSeries`) contain mutable counters — verify per-series locking | **POTENTIAL RISK** — open verification item: `execution/ExecutionMetricsRegistryModule.java:454,519-547` | same |
| R8 | `AppActivityControllerModule` — CHM listener map, dedupe under `NOTIFICATION_LOCK`, dispatch outside lock | **NOT A DEFECT** | `:33,265-279` |
| R9 | `LogOutputModule` — singleton DCL, `SINK`/`FILE_SINK` volatile; `clearFileSink` check-then-act on volatile | **NOT A DEFECT** (single-writer assumption) | `tools/debugging/LogOutputModule.java:29-30,42-55,83-85` |
| R10 | `InterruptibleInputStreamModule.SHARED_STATES` — static `Collections.synchronizedMap(IdentityHashMap)`; all access locked; pump-thread field guarded | **NOT A DEFECT**; but static map permanently retains every wrapped stream (minor leak, POTENTIAL RISK) | `terminal/tools/InterruptibleInputStreamModule.java:29,159-186` |
| R11 | `FileLoggingControllerModule.SHUTDOWN_HOOK`/`ACTIVE_CONTROLLER` — `volatile static`, hook under `LIFECYCLE_LOCK` | **NOT A DEFECT** | `tools/debugging/FileLoggingControllerModule.java:26-27` |
| R12 | `ModuleManager.APP_VERSION` — `volatile static` | **NOT A DEFECT** | `core/ModuleManager.java:240` |
| R13 | `TerminalProgressCommandAdapter` — `taskFailed` written by worker, read by caller after `join()`; `processingStarted` under `TASK_LOCK` | **POTENTIAL RISK** — `taskFailed` not volatile; visibility relies on join happens-before; verify all readers join first | `terminal/tools/TerminalProgressCommandAdapter.java:156-189` |
| R14 | `ExecutionSchedulerModule.taskRunStates` — CHM but `markTaskRunRunning` does get→check→put (`:148-160`); `releaseWorkload` removes while `markTaskRunFinished` can `put` stale entry back | **POTENTIAL RISK** — bookkeeping may resurrect released entry (diagnostic-only, low impact) | `execution/ExecutionSchedulerModule.java:339,447,473` |

## CLAIM S — locking / deadlocks

Verdict: **POTENTIAL RISK — lock discipline deliberate and documented, but `OUTPUT_LOCK` held across blocking I/O by design, and two residual ProcessingResult-inside-lock violations exist.**

*Lock-ordering architecture (CONFIRMED FACT):* `OUTPUT_LOCK` (LogOutputModule) is the lowest tier; `CAPTURE_LOCK`, `TASK_LOG_LOCK`, `DISPLAY_LOCK`, `RENDER_LOCK`, `STATE_LOCK`, `LIFECYCLE_LOCK`, `MONITOR_LOCK`, `transitionLock`, `permitGate`, `COMMAND_LOCK`, `FOOTER_LEASE_LOCK`, `WATCHDOG_LOCK`, `NOTIFICATION_LOCK` all document "no ProcessingResult inside the lock".

| # | Site | Verdict | Evidence |
|---|------|---------|----------|
| S1 | `LogOutputModule.print` holds `OUTPUT_LOCK` while calling `SINK.print` (console I/O) **and** `fileSink.print` (file I/O) | **POTENTIAL RISK (by design)** — every log line serializes on `OUTPUT_LOCK` incl. blocking file writes (`tools/debugging/LogOutputModule.java:192-206`); mitigations exist (dedicated failure-reporter thread). Root of every documented ABBA risk |
| S2 | `TerminalCommandControllerModule.startCommand` constructs `ProcessingResult.error` **inside** `synchronized (COMMAND_LOCK)` | **CONFIRMED DEFECT (style-rule violation, low deadlock likelihood)** — `:99-101`; printing acquires OUTPUT_LOCK while holding COMMAND_LOCK → order COMMAND_LOCK→OUTPUT_LOCK. No observed counter-path → latent not live — but violates the project's own T-0002 rule |
| S3 | `FileLoggingControllerModule.start()` constructs `ProcessingResult` inside `synchronized (LIFECYCLE_LOCK)` | **POTENTIAL RISK** — `:103-162`; LIFECYCLE_LOCK→OUTPUT_LOCK ordering; no ABBA observed but long critical section does directory scanning + capture install under the lock; `stop()`/`finishFromShutdownHook` same (`:166-178,430-438`) |
| S4 | `ConsoleControllerModule` nested `synchronized(this) → synchronized(FOOTER_LEASE_LOCK)` in ~8 places | **POTENTIAL RISK** — consistent order everywhere found; `TerminalInputStreamModule` never acquires FOOTER_LEASE_LOCK → no inversion found |
| S5 | `TerminalProgressModule` STATE_LOCK/RENDER_LOCK never nest; renderer callbacks run outside the lock | **NOT A DEFECT** |
| S6 | `ExecutionWorkerPoolModule.acquirePermitUnits` — `permitGate` holds only ceiling-read + `tryAcquire(0)`; blocking waits outside the gate | **NOT A DEFECT** — textbook short critical section |
| S7 | `ExecutionManagerModule.onAppActivityChanged` — iterates `activeRuns` calling transitions/cancellation with NO manager lock | **NOT A DEFECT** — user listener code always runs lock-free |
| S8 | `InterruptibleInputStreamModule` — `waitForInput()` does `STATE.LOCK.wait(50ms)`; pump thread blocks on underlying `InputStream.read()` uninterruptibly | **POTENTIAL RISK** — permanently-blocking underlying stream parks daemon pump forever (documented intentional) |
| S9 | `ModuleManager.initX` — construction outside `synchronized(ModuleManager.class)` | **NOT A DEFECT** — explicitly avoids logging under global monitor |

## CLAIM T — thread lifecycle

| Thread | Site | Name / daemon | Shutdown path | Verdict |
|---|---|---|---|---|
| `execution-worker-<poolId>-<n>` | `execution/ExecutionWorkerPoolModule.java:86-93,528-575` | named, **daemon**, UncaughtExceptionHandler (`:548`) | `shutdown(timeout)` → shutdown → awaitTermination → shutdownNow (`:230-260`) | **NOT A DEFECT** |
| `app-activity-watchdog` | `execution/AppActivityControllerModule.java:187-198` | named, daemon | `stop()` clears flag + interrupt (`:213-223`); **no join** | **POTENTIAL RISK** (minor) |
| `execution-shutdown-hook` | `execution/ExecutionManagerModule.java:1193-1207` | named, daemon | JVM hook; re-arms on IllegalStateException | **NOT A DEFECT** |
| `terminal-thread` | `terminal/TerminalModule.java:240-248` | named, daemon only if `daemonThread=true` (default **non-daemon**) | `stop()` flag+close+interrupt; `stopAndWait` joins | **POTENTIAL RISK** — non-daemon default pins JVM; has join API |
| `terminal-command-<name>` | `terminal/TerminalCommandControllerModule.java:104-111` | named, daemon iff configured | interrupt + join APIs; thread self-clears in finally; **no uncaught handler — `executeCommand` catches `Exception` not `Throwable`** | **POTENTIAL RISK** — an `Error` escapes `executeCommand`'s catch (`:229`) though finally cleans state |
| `interruptible-input-reader` | `terminal/tools/InterruptibleInputStreamModule.java:177-185` | named, daemon | exits only on EOF/read failure; no session-level kill | **POTENTIAL RISK** — leaked pump per stream (bounded by dedup) |
| `console-restore-hook` | `terminal/tools/ConsoleControllerModule.java:186-194` | named, non-daemon JVM hook | removes hook on restore | **NOT A DEFECT** |
| `log-output-stream-failure-reporter` | `tools/debugging/LogOutputModule.java:115-123` | named, daemon | self-terminates on drained queue; CAS single instance | **NOT A DEFECT** — minor: flag set before `new Thread`; failed start leaves flag stuck (`:112-122`) |
| `file-logging-shutdown-hook` | `tools/debugging/FileLoggingControllerModule.java:417-426` | named JVM hook | one-shot | **NOT A DEFECT** |
| `http-body-reader-thread` | `tools/network/NetworkRequestSenderModule.java:637-640` | named, daemon | join(timeout) stall → close+interrupt; caller interrupt closes reader | **NOT A DEFECT** |
| `terminal-progress-blink-<id>` | `tools/progress/TerminalProgressModule.java:551-559` | named, daemon | exits on final/dead/interrupt | **NOT A DEFECT** |
| `terminal-progress-task-<name>` | `terminal/tools/TerminalProgressCommandAdapter.java:167-169` | named, **non-daemon** | caller joins; interrupt forwarded | **POTENTIAL RISK** — non-daemon worker pins JVM if task ignores interrupts |
| perf samplers (5) | `modules/perf/*Module.java` + `tools/performance/PerformanceMonitorModule.java` | named daemon via ThreadFactory | `stop()` → `shutdown()` only, **no awaitTermination/shutdownNow** | **POTENTIAL RISK** — hung tick survives stop() (minor) |

Interrupt handling consistently correct (restore flag + break/return).

## CLAIM U — config atomicity + wall/monotonic time

**Config updates — mostly NOT A DEFECT.** `EnvironmentModule` immutable (`unmodifiableMap`, `with()` returns new instance; `ModuleManager.setEnvironmentVariable` swaps whole module under synchronized — atomic). Module objects swapped wholesale; config classes expose `public final` fields. Caveat: consumer holding old module reference keeps old config indefinitely (no versioning) — POTENTIAL RISK, matches "rebuild tools" design.

**Time — NOT A DEFECT for elapsed math; nanoTime used correctly throughout** (worker durations, permit/await deadlines, retry backoff, cycle intervals, progress elapsed, metric series). Wall clock only as epoch stamps/throttle windows; two negligible-throttle exceptions noted (`ExecutionMetricsRegistryModule.maybeWriteMetricsFileLine:478-484`, `GcControllerModule` window bookkeeping). No scheduling-drift accumulators.

## CLAIM V — ProcessingResult contract + public API surface

Contract observations:
- Construction is a **hidden side effect**: ctor prints to console+file sinks unless `outputSuppressed` (`tools/debugging/ProcessingResult.java:84-89`) — the whole lock discipline exists because of it. POTENTIAL RISK as API-contract trap.
- `success(...)` without data → `getData()==null` — widespread legitimate usage; callers null-check consistently. NOT A DEFECT, contract implicit.
- `success(WARNING,...)` vs `error(WARNING,...)` inconsistency (`AppActivityControllerModule.unsubscribe:146` vs `ExecutionManagerModule.java:225-226,510`) — POTENTIAL RISK for consumers branching on `getSuccess()`. Recommend documenting convention, not changing semantics (public API).
- `getLog()` lazily builds non-volatile — benign.
- Unguarded collection returns: `WorkloadRun.getTaskRuns()`/`getListeners()` return live CopyOnWriteArrayList — safe-by-type; registry/secret key sets return copies. NOT A DEFECT.
- Blocking APIs explicitly blocking by contract. NOT A DEFECT.
- `ModuleManager.getX()` lazy-init getters have initialization side effects on read path — documented; POTENTIAL RISK as hidden side effect.

**Public API surface inventory for japicmp/revapi scoping:**
- `interfaces/` — **83 files**, all public contracts (`Lx*Int` + `Processing.java`).
- `execution/spi/` — 11 SPI interfaces (`BatchDistributorInt`, `ConfigurationResolverInt`, `CycleControllerInt`, `DatasetPartitionerInt`, `ExecutionPermitInt`, `ExecutionSchedulerInt`, `ExecutionStrategyInt`, `LifecycleControllerInt`, `LifecycleListenerInt`, `TaskSchedulerInt`, `WorkerPoolInt`).
- `core/` — `ModuleManager` (large static facade), `ModuleManagerModule`, `BuilderRegistry`, `ModuleFactoryRegistry`, `CoreBootstrapModule`, `CoreStarterModule`, `CoreRuntimeStatus`, `CoreVersion`.
- `tools/` — `ProcessingResult`, `LogOutputModule`, `EnvironmentModule`, `Output`, `Parse`, network/debugging/progress/performance modules.
- `execution/` — engine modules + `models/*`.
- `secrets/` — `SecretManagerModule`; `modules/*` config POJOs.
- Coordinates: `io.github.dp-3510:core:2.0.0-beta-01-SNAPSHOT`; CHANGELOG declares **no backward compatibility from 1.5.x** for this line (`CHANGELOG.md:8-11`) — japicmp baseline should compare beta-to-beta only.

## CLAIM W — tests / CI / docs

**Tests** (`core/src/test/java`, ~95 files): broad coverage — bootstrap, builders, execution engine (incl. real pool/concurrency assertions, `ExecutionWorkerPoolAndSchedulerTest` with CountDownLatch/Atomic*, `LifecycleControllerModuleTest` concurrent transitions, `ExecutionCancellationTokenModuleTest`), perf engines, terminal/commands, debugging (incl. `TerminalSessionCaptureDeadlockTest`), secrets, lifecycle. Concurrency tests exist but localized; no stress/race harness (no jcstress); no `ModuleManager` concurrent-access test.

**CI** (`.github/workflows/ci.yml`): single job `verify` on ubuntu-latest for main+dev: `git diff --check`, Temurin JDK 21, `mvn -B -ntp -f core/pom.xml clean verify` (compile `-Xlint:all -Werror` + surefire + enforcer), jacoco upload (no gate). No static analysis, no API-compat check, no separate concurrency stage — **quality gates = compile+unit tests only.**

**Docs**: `docs/2.0.0/` matches current naming — NOT A DEFECT.

## Confirmed defects (summary)

1. **S2** — `ProcessingResult` constructed inside `COMMAND_LOCK`: `terminal/TerminalCommandControllerModule.java:99-101`.
2. **R2** — `inFlightRuns` check-then-act allows exceeding `EXECUTION_MODULE_MAX_WORKLOADS`: `execution/ExecutionManagerModule.java:257 vs 412`.
3. **R1** — non-atomic `checkpointVersion++` on volatile long under multi-threaded `checkpoint()`: `execution/ExecutionCancellationToken.java:123` (lost checkpoint notifications).

## Risks / open questions for the planner

- `ExecutionMetricSeries` locking not fully traced — verify record paths guard mutable maps (R7).
- `SHARED_STATES` static IdentityHashMap retains every wrapped stream forever (R10).
- `OUTPUT_LOCK` held over blocking sink I/O (S1) is architectural.
- `TerminalModule` non-daemon default + unsafe publication (R3); `TerminalProgressCommandAdapter` non-daemon worker.
- Success-WARNING vs error-WARNING inconsistency — document convention.
- Scheduler `stop()` paths use `shutdown()` without `awaitTermination` (minor).
