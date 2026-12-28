package io.github.dp3510.core.lifecycle;
// java
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;
// mvn
// own
import io.github.dp3510.core.interfaces.execution.LxExecutionManagerInt;
import io.github.dp3510.core.interfaces.performance.LxPerfModuleInt;
import io.github.dp3510.core.interfaces.performance.LxPerformanceMonitorInt;
import io.github.dp3510.core.interfaces.lifecycle.LxStoppableInt;
import io.github.dp3510.core.interfaces.registry.LxRegistryManagerInt;
import io.github.dp3510.core.registry.RegistryManagerModule;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.modules.ExecutionModule;
import io.github.dp3510.core.modules.MainModule;
import io.github.dp3510.core.tools.debugging.CoreOperationEvent;
import io.github.dp3510.core.tools.debugging.CoreOperationEventEmitter;
import io.github.dp3510.core.tools.debugging.CoreOperationKind;
import io.github.dp3510.core.tools.debugging.FileLoggingControllerModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

/**
 * Shutdown sequence owner (lifecycle-hardening b-02).
 *
 * <p>The claimed shutdown runs an explicit ordered step list built by
 * {@link #buildShutdownSteps(int)} — position is contract, not
 * convention (orchestrator ruling, plan/lifecycle-hardening):
 * <ol>
 *   <li>{@code execution-drain} — workload drain while perf monitoring
 *       and file logging are still alive;</li>
 *   <li>{@code teardown-walk} — registry-driven
 *       {@code LxTeardownInt}/{@code LxStoppableInt} walk
 *       ({@link TeardownWalkModule}): APP candidates before CORE_INFRA,
 *       {@code teardownOrder()} ascending, reverse registration order
 *       (LIFO) within a class; EXTERNAL never invoked;</li>
 *   <li>{@code registry-freeze} — AREA-3 FREEZE SLOT (a-05 landed):
 *       planner-A's registry freeze
 *       ({@code RegistryManagerModule.terminateRegistryManagement}
 *       via {@link #freezeRegistryManagementSlot()}), deny-mutation
 *       only — reads stay live;</li>
 *   <li>{@code performance-monitor-stop};</li>
 *   <li>{@code perf-module-stop};</li>
 *   <li>{@code file-logging-stop} — stays after every other teardown so
 *       their final log lines flush;</li>
 *   <li>{@code shutdown-handler} — unconditional JVM exit, always
 *       last; the default handler arms the exit watchdog
 *       ({@link #armShutdownWatchdog(int)}) before System.exit so a
 *       wedged JVM shutdown hook can never freeze the process — the
 *       watchdog halts with the same status after a bounded delay.</li>
 * </ol>
 * Every step is failure-isolated: a step reports failure by returning
 * {@code true} or throwing {@code Exception}; the sequence aggregates
 * into {@code stepsFailed} and the exit handler still runs.
 *
 * @since 2.0.0
 */
public class ShutdownControllerModule implements LxStoppableInt {

    // shutdown re-entry guard (D9 minimal option b): SHUTDOWN_LOCK is
    // held only for the check-and-set claim and the completed-result
    // store — never across the shutdown steps themselves, so no
    // ProcessingResult is constructed inside the monitor (T-0002) and
    // the shutdown path adds no long-held lock to the lock ordering.
    // A call that arrives while a shutdown is in progress returns an
    // in-progress result, and a call after completion returns the
    // stored result — the cleanup steps never execute twice. Both
    // fields are only accessed while holding SHUTDOWN_LOCK.
    private static final Object SHUTDOWN_LOCK = new Object();
    private static boolean SHUTDOWN_IN_PROGRESS = false;
    private static ProcessingResult<Boolean> SHUTDOWN_RESULT = null;

    // EXIT WATCHDOG (frozen-"wait or force quit" fix): once
    // System.exit begins, the JVM runs its shutdown hooks CONCURRENTLY
    // — a lower layer registering a hook that wedges in native code
    // (a glfwTerminate deadlock in gpu-sdk is the audited case) makes
    // exit wait on that hook forever and the whole app freezes. The
    // watchdog below is armed by the DEFAULT shutdown handler
    // immediately before System.exit: after SHUTDOWN_WATCHDOG_DELAY_MS
    // it calls Runtime.halt(status), which terminates the process
    // WITHOUT running (or waiting on) shutdown hooks, so a stuck hook
    // can never pin the JVM. The delay is a bounded grace period —
    // long enough for honest hooks (native teardown, handle flushes)
    // to finish, short enough that a wedged hook cannot freeze the app
    // indefinitely. SHUTDOWN_WATCHDOG_DELAY_MS /
    // SHUTDOWN_WATCHDOG_HALTER are package-private test seams;
    // SHUTDOWN_WATCHDOG_THREAD is guarded by SHUTDOWN_LOCK like the
    // latch fields above (never held across the sleep or the halt).
    static final long SHUTDOWN_WATCHDOG_DEFAULT_DELAY_MS = 8000L;
    private static final String SHUTDOWN_WATCHDOG_THREAD_NAME = "shutdown-watchdog";
    private static final IntConsumer DEFAULT_SHUTDOWN_WATCHDOG_HALTER = new IntConsumer() {
        @Override
        public void accept(
            int status
        ) {
            Runtime.getRuntime().halt(status);
        }
    };
    private static Thread SHUTDOWN_WATCHDOG_THREAD = null;
    static volatile long SHUTDOWN_WATCHDOG_DELAY_MS = SHUTDOWN_WATCHDOG_DEFAULT_DELAY_MS;
    static volatile IntConsumer SHUTDOWN_WATCHDOG_HALTER = DEFAULT_SHUTDOWN_WATCHDOG_HALTER;

    private volatile static ShutdownHandler SHUTDOWN_HANDLER = new ShutdownHandler() {
        @Override
        public void shutdown(
            int status
        ) {
            // arm BEFORE System.exit so the halt fallback is already in
            // place while the JVM shutdown hooks run; a custom
            // ShutdownHandler owns its own exit path and is never
            // disarmed by this module
            armShutdownWatchdog(status);
            System.exit(status);
        }
    };

    public static void setShutdownHandler(
        ShutdownHandler shutdownHandler
    ) {
        if (shutdownHandler == null)
            return;

        SHUTDOWN_HANDLER = shutdownHandler;
    }

    public static void resetToDefault() {
        synchronized (SHUTDOWN_LOCK) {
            SHUTDOWN_HANDLER = new ShutdownHandler() {
                @Override
                public void shutdown(
                    int status
                ) {
                    // same exit-watchdog contract as the field
                    // initializer above — armed before System.exit
                    armShutdownWatchdog(status);
                    System.exit(status);
                }
            };

            // test-support reset: a fresh shutdown sequence must be able
            // to run again after the latch was claimed by an earlier call
            SHUTDOWN_IN_PROGRESS = false;
            SHUTDOWN_RESULT = null;

            // test-support reset of the exit watchdog: the armed thread
            // reference is dropped so a later test can arm again (an
            // already-started watchdog thread is left to finish — tests
            // inject a recording halter, never Runtime.halt)
            SHUTDOWN_WATCHDOG_THREAD = null;
            SHUTDOWN_WATCHDOG_DELAY_MS = SHUTDOWN_WATCHDOG_DEFAULT_DELAY_MS;
            SHUTDOWN_WATCHDOG_HALTER = DEFAULT_SHUTDOWN_WATCHDOG_HALTER;
        }
    }

    // arms the exit watchdog exactly once per claimed sequence — the
    // SHUTDOWN_WATCHDOG_THREAD non-null check under SHUTDOWN_LOCK is
    // the double-arm guard. The daemon thread sleeps the bounded delay
    // and then halts with the SAME exit status via the (test-seamed)
    // halter; Runtime.halt skips JVM shutdown hooks entirely, which is
    // exactly what guarantees the process dies even when a hook wedges.
    // If System.exit completes normally the process dies first and the
    // daemon thread dies with the JVM — the watchdog never fires on a
    // healthy exit. Package-private so hermetic tests can arm it with
    // a short delay and a recording halter.
    static Thread armShutdownWatchdog(
        int status
    ) {
        Thread watchdog;

        // snapshot the tunables at arm time — a later resetToDefault()
        // (test support) must never swap a sleeping watchdog onto the
        // real Runtime.halt halter
        final long haltDelayMillis = SHUTDOWN_WATCHDOG_DELAY_MS;
        final IntConsumer haltAction = SHUTDOWN_WATCHDOG_HALTER;

        synchronized (SHUTDOWN_LOCK) {
            if (SHUTDOWN_WATCHDOG_THREAD != null)
                return SHUTDOWN_WATCHDOG_THREAD;

            watchdog = new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        Thread.sleep(haltDelayMillis);
                    }
                    catch (InterruptedException e) {
                        // an interrupt must NOT disarm the watchdog —
                        // the whole point is guaranteed death, so the
                        // halt still runs after the interrupted sleep
                        Thread.currentThread().interrupt();
                    }

                    haltAction.accept(status);
                }
            }, SHUTDOWN_WATCHDOG_THREAD_NAME);
            watchdog.setDaemon(true);

            SHUTDOWN_WATCHDOG_THREAD = watchdog;
            watchdog.start();
        }

        // best-effort audit line — emitted OUTSIDE SHUTDOWN_LOCK because
        // no ProcessingResult may be constructed inside the monitor
        // (T-0002), and failure-isolated because a logging escape must
        // never skip the System.exit that follows the arming
        try {
            emitShutdownResult(true, LogStatus.INFO, "The shutdown exit watchdog was armed for status [" + status + "] with a halt delay of [" + haltDelayMillis + "] ms.", null, null, "shutdown-watchdog", "armed");
        }
        catch (Exception e) {
            // watchdog arming is already durable — a logging failure
            // here is swallowed rather than risk the exit path
        }

        return watchdog;
    }

    public ProcessingResult<Boolean> stop() {
        // LxStoppableInt.stop() is an intentional terminate — it routes
        // through the explicit bypass so survivable-mode flags can never
        // suppress it regardless of the status semantics
        return terminate();
    }

    // intentional-terminate bypass (core-survivable-liveness): an
    // explicit, named entry for callers that DELIBERATELY end the
    // process ($ terminate via TerminateCommand, stop() above). It runs
    // the exact same claim-and-sequence logic as shutdown(0) — which
    // already bypassed suppression for BC — but skips the
    // survivable-mode flag evaluation unconditionally, so the bypass
    // stays correct even if the status-0 shortcut ever changes. Every
    // other caller keeps shutdown(status) with full flag verification:
    // status == 0 still claims immediately (BC), status != 0 still goes
    // through evaluateShutdownSuppression.
    public static ProcessingResult<Boolean> terminate() {
        ProcessingResult.success(LogStatus.INFO, "The intentional terminate bypasses survivable-mode shutdown suppression.");
        return runShutdown(0, true);
    }

    public static ProcessingResult<Boolean> shutdown(
        int status
    ) {
        return runShutdown(status, false);
    }

    private static ProcessingResult<Boolean> runShutdown(
        int status,
        boolean intentionalTerminate
    ) {
        // re-entry guard (D9 minimal option b): the first caller claims
        // the shutdown under SHUTDOWN_LOCK and runs the sequence; a
        // second caller while one is in progress gets an in-progress
        // result, and a caller after completion gets the stored result —
        // the cleanup steps below never execute twice
        boolean shutdownClaimed = false;
        boolean suppressionCheckRequired = false;

        synchronized (SHUTDOWN_LOCK) {
            if (SHUTDOWN_RESULT != null)
                return SHUTDOWN_RESULT;

            if (SHUTDOWN_IN_PROGRESS) {
                // another caller owns the latch — the in-progress result
                // below is returned and the suppression path is never
                // evaluated: the latch state is always checked FIRST
            }
            else if (status == 0 || intentionalTerminate) {
                // intentional terminate ($ terminate, stop(),
                // GracefulStop, terminate()) is NEVER suppressed — claim
                // immediately; status == 0 keeps the same bypass for BC
                SHUTDOWN_IN_PROGRESS = true;
                shutdownClaimed = true;
            }
            else {
                // failure-status shutdown: the latch is deliberately NOT
                // claimed yet — the survivable-mode flags are evaluated
                // outside the lock because the env parse and the
                // keep-alive ensure may log and allocate, and no
                // ProcessingResult may be constructed inside
                // SHUTDOWN_LOCK (T-0002)
                suppressionCheckRequired = true;
            }
        }

        if (suppressionCheckRequired) {
            ProcessingResult<Boolean> suppressedResult = evaluateShutdownSuppression(status);

            if (suppressedResult != null)
                return suppressedResult;

            // suppression declined — flags off, the failsafe bootstrap
            // window already closed, or the keep-alive failed: re-acquire
            // the lock and re-verify because another caller may have
            // claimed or completed a shutdown while the flags were read
            synchronized (SHUTDOWN_LOCK) {
                if (SHUTDOWN_RESULT != null)
                    return SHUTDOWN_RESULT;

                if (SHUTDOWN_IN_PROGRESS) {
                    shutdownClaimed = false;
                }
                else {
                    SHUTDOWN_IN_PROGRESS = true;
                    shutdownClaimed = true;
                }
            }
        }

        if (!shutdownClaimed)
            return ProcessingResult.success(LogStatus.WARNING, "The shutdown sequence is already in progress for status [" + status + "].", true);

        markLifecycleStatus(CoreLifecycleState.SHUTTING_DOWN, "Core shutdown sequence started for status [" + status + "].");

        ProcessingResult<Boolean> shutdownResult;

        try {
            shutdownResult = executeShutdownSequence(status);
        }
        catch (Throwable t) {
            // an escaped Error must still release the latch so later
            // shutdown calls are not stuck on "in progress" forever
            shutdownResult = emitShutdownResult(false, LogStatus.EXCEPTION, "Exception while executing the shutdown sequence.", null, t, "shutdown-sequence", null);
        }

        // claim release + completed-result store are atomic under the
        // lock; the result itself was constructed outside the monitor
        synchronized (SHUTDOWN_LOCK) {
            SHUTDOWN_RESULT = shutdownResult;
            SHUTDOWN_IN_PROGRESS = false;
        }

        // TERMINATED is reported regardless of step failures — the
        // sequence itself ran to completion
        markLifecycleStatus(CoreLifecycleState.TERMINATED, "Core shutdown sequence completed for status [" + status + "].");

        return shutdownResult;
    }

    // survivable-mode suppression (failsafe-survivable-modes, plan B/C):
    // decides OUTSIDE SHUTDOWN_LOCK whether a failure-status shutdown
    // (status != 0) must be suppressed so the process stays alive for
    // operator access. Returns the WARNING suppression result, or null
    // when the shutdown must proceed normally. A suppressed call never
    // touches the latch, the lifecycle marks, the teardown steps or the
    // SHUTDOWN_HANDLER — SHUTDOWN_RESULT stays null so a later
    // shutdown(0) still runs the full sequence.
    private static ProcessingResult<Boolean> evaluateShutdownSuppression(
        int status
    ) {
        try {
            String suppressedByFlag = null;
            // survivable-mode flags are build-time configuration on
            // MainModule (parsed once by MainModuleBuilder, audit B6a) —
            // an absent module reads as off, matching the previous
            // unset/unparsable env fallback
            MainModule mainModule = ModuleManager.getMainModule();
            boolean neverTerminateMode = mainModule != null && mainModule.NEVER_TERMINATE_MODE;

            // MAIN_MODULE_NEVER_TERMINATE_MODE suppresses every
            // failure-status shutdown for the app lifetime; it is
            // evaluated FIRST because it subsumes
            // MAIN_MODULE_FAILSAFE_MODE for status != 0 — when both
            // flags are set the never-terminate mode names itself in
            // the suppression message
            if (neverTerminateMode)
                suppressedByFlag = "MAIN_MODULE_NEVER_TERMINATE_MODE=true";
            // failsafe mode suppresses only while the bootstrap window
            // is still open: either the keep-alive already engaged a
            // terminal or no normal terminal session was ever
            // established; once a normal TerminalModule.start() session
            // exists the failsafe is permanently inert for the session
            else if (mainModule != null && mainModule.FAILSAFE_MODE &&
                (ModuleManager.isKeepAliveTerminalEngaged() || !ModuleManager.isNormalTerminalSessionEstablished()))
                suppressedByFlag = "MAIN_MODULE_FAILSAFE_MODE=true";

            if (suppressedByFlag == null)
                return null;

            // every suppressed call re-invokes the keep-alive ensure as
            // belt-and-braces — NEVER_TERMINATE engages one at bootstrap
            // so the operator terminal works for the app lifetime, and
            // the re-invoke re-arms it if the session died. The engaged
            // marker is snapshotted BEFORE the re-invoke: the helper
            // latches it ahead of start(), so reading it afterwards
            // could not tell an already-engaged session apart from a
            // first-attempt failure. A fresh ensure failure vetoes
            // suppression ONLY when no keep-alive terminal was already
            // engaged: an ALREADY-engaged session is still pinning the
            // JVM for the operator, so NEVER_TERMINATE keeps suppressing
            // even then. FAILSAFE semantics are unchanged — its window
            // still requires a fresh keep-alive success on every
            // suppressed call
            boolean keepAliveAlreadyEngaged = ModuleManager.isKeepAliveTerminalEngaged();
            ProcessingResult<Boolean> keepAliveResult = TerminalKeepAliveModule.ensureNonDaemonTerminalAlive();

            if (keepAliveResult == null || !keepAliveResult.getSuccess()) {
                if (neverTerminateMode && keepAliveAlreadyEngaged)
                    return ProcessingResult.success(LogStatus.WARNING, "Shutdown for status [" + status + "] was suppressed by mode [" + suppressedByFlag + "]; the already-engaged keep-alive terminal keeps the JVM alive for operator access.", true);

                return null;
            }

            return ProcessingResult.success(LogStatus.WARNING, "Shutdown for status [" + status + "] was suppressed by mode [" + suppressedByFlag + "]; the terminal was kept alive for operator access.", true);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while evaluating the shutdown suppression mode.", e);
            return null;
        }
    }

    // ORDERED SHUTDOWN STEP (lifecycle-hardening b-02): one element of
    // the sequence built by buildShutdownSteps — name() is the stable
    // identity used by audit events and the ordering tests; run()
    // returns true when the step contributed a failure. Steps are
    // expected to isolate their own Exceptions (mirroring the
    // pre-refactor inline steps); the sequence loop's catch is the
    // defensive net so an escape still cannot skip later steps or the
    // JVM exit. Package-private so the ordering test and planner-A's
    // freeze step (a-05) share the contract.
    interface ShutdownStep {
        String name();
        boolean run();
    }

    // the actual shutdown steps; runs exactly once per claimed latch —
    // the caller stores the returned result as the re-entry result.
    // The sequence is an explicit ordered list (see the class javadoc
    // for the pinned positions); every element gets the same
    // failure isolation the pre-refactor inline steps had — a
    // RuntimeException from one step must never skip the remaining
    // steps or the JVM exit itself (registry-lifecycle-shutdown
    // claim Q); a step that returns a WARNING result is
    // expected-but-unusual and does not count as a failure (D16)
    private static ProcessingResult<Boolean> executeShutdownSequence(
        int status
    ) {
        List<ShutdownStep> steps = buildShutdownSteps(status);
        boolean stepsFailed = false;

        for (ShutdownStep step : steps) {
            try {
                if (step.run())
                    stepsFailed = true;
            }
            catch (Exception e) {
                stepsFailed = true;
                emitShutdownResult(false, LogStatus.EXCEPTION, "Exception while executing shutdown step [" + step.name() + "] for status [" + status + "].", null, e, "shutdown-step", step.name());
            }
        }

        if (stepsFailed)
            return emitShutdownResult(false, LogStatus.ERROR, "The shutdown sequence was completed with failures for status [" + status + "].", true, null, "shutdown-sequence", "steps-failed");

        return ProcessingResult.success(LogStatus.INFO, "The shutdown sequence was completed for status [" + status + "].", true);
    }

    // builds the pinned shutdown step list once per sequence — see the
    // class javadoc for the position contract; package-private so the
    // ordering test can assert the exact step names/order and planner-A
    // (a-05) hooks the freeze into position 3 of THIS list
    static List<ShutdownStep> buildShutdownSteps(
        int status
    ) {
        List<ShutdownStep> steps = new ArrayList<ShutdownStep>();

        // 1 — execution drain FIRST (sections/05 §5.8): active workload
        // runs get STOP_REQUESTED -> cooperative token cancel ->
        // bounded await -> interrupt escalation -> pool shutdown
        // while perf monitoring and file logging are still alive to
        // record the finalization. Best-effort — a drain failure
        // must never block JVM exit.
        steps.add(new ShutdownStep() {
            @Override
            public String name() { return "execution-drain"; }

            @Override
            public boolean run() {
                return drainExecutionWorkloads();
            }
        });

        // 2 — registry-driven teardown walk (b-02): every registered
        // module that participates in teardown, ordered APP before
        // CORE_INFRA, LIFO within a class — AFTER the drain (workers
        // still need engine modules alive while force-finalizing) and
        // BEFORE perf/file-logging stop (teardown steps log through
        // the still-live pipeline) and BEFORE the freeze slot
        steps.add(new ShutdownStep() {
            @Override
            public String name() { return "teardown-walk"; }

            @Override
            public boolean run() {
                return runTeardownWalk();
            }
        });

        // 3 — AREA-3 FREEZE SLOT (orchestrator ruling, plan
        // /lifecycle-hardening a-04/a-05 seam): the registry freeze
        // (RegistryManagerModule.terminateRegistryManagement ->
        // RegistryModule.terminateMutations on every store,
        // deny-mutation-only so reads stay live) MUST occupy THIS
        // position — after the drain and the teardown walk, before the
        // perf/file-logging stops and the SHUTDOWN_HANDLER exit.
        // Freeze-first is ruled out: the drain legitimately mutates
        // registry-backed state, and the a-02 lifecycle gate already
        // denies module-domain mutations from the SHUTTING_DOWN mark.
        // a-05 landed: freezeRegistryManagementSlot() now invokes
        // RegistryManagerModule.terminateRegistryManagement() through
        // the impl-cast trust model, failure-isolated like every other
        // step (return true on failure; emit via emitShutdownResult
        // with detail "registry-freeze"). The a-04 MUTATIONS_TERMINATED
        // freeze carries the CoreLifecycleStatus whitelist so the
        // post-sequence TERMINATED mark is never denied — b-02/b-03
        // perform zero registry mutations in the shutdown path, so no
        // exemption is needed from this side.
        steps.add(new ShutdownStep() {
            @Override
            public String name() { return "registry-freeze"; }

            @Override
            public boolean run() {
                return freezeRegistryManagementSlot();
            }
        });

        // 4 — performance monitor stops before the perf umbrella so
        // in-flight perf summaries can still be flushed to the log
        // pipeline (sections/07 §5, sections/09 §2 ordering)
        steps.add(new ShutdownStep() {
            @Override
            public String name() { return "performance-monitor-stop"; }

            @Override
            public boolean run() {
                try {
                    LxPerformanceMonitorInt performanceMonitor = ModuleManager.getPerformanceMonitor();
                    if (performanceMonitor != null) {
                        ProcessingResult<Boolean> monitorStopResult = performanceMonitor.stop();
                        if (isFailedStep(monitorStopResult))
                            return true;
                    }
                }
                catch (Exception e) {
                    emitShutdownResult(false, LogStatus.EXCEPTION, "Exception while stopping the performance monitor during shutdown.", null, e, "shutdown-step", "performance-monitor-stop");
                    return true;
                }

                return false;
            }
        });

        // 5 — perf umbrella stops before file logging so in-flight perf
        // summaries can still be flushed to the log pipeline
        steps.add(new ShutdownStep() {
            @Override
            public String name() { return "perf-module-stop"; }

            @Override
            public boolean run() {
                try {
                    LxPerfModuleInt perfModule = ModuleManager.getPerfModule();
                    if (perfModule != null) {
                        ProcessingResult<Boolean> perfStopResult = perfModule.stop();
                        if (isFailedStep(perfStopResult))
                            return true;
                    }
                }
                catch (Exception e) {
                    emitShutdownResult(false, LogStatus.EXCEPTION, "Exception while stopping the perf module during shutdown.", null, e, "shutdown-step", "perf-module-stop");
                    return true;
                }

                return false;
            }
        });

        // 6 — file logging stays after everything that logs: it
        // orchestrates session-capture/task-log/file-sink teardown and
        // must run last among the teardown steps so their final lines
        // flush
        steps.add(new ShutdownStep() {
            @Override
            public String name() { return "file-logging-stop"; }

            @Override
            public boolean run() {
                try {
                    FileLoggingControllerModule fileLoggingController = ModuleManager.getFileLoggingControllerModule();
                    if (fileLoggingController != null) {
                        ProcessingResult<Boolean> fileLoggingStopResult = fileLoggingController.stop();
                        if (isFailedStep(fileLoggingStopResult))
                            return true;
                    }
                }
                catch (Exception e) {
                    emitShutdownResult(false, LogStatus.EXCEPTION, "Exception while stopping file logging during shutdown.", null, e, "shutdown-step", "file-logging-stop");
                    return true;
                }

                return false;
            }
        });

        // 7 — the exit handler runs unconditionally as the last step —
        // JVM exit is never blocked by an earlier step's failure
        steps.add(new ShutdownStep() {
            @Override
            public String name() { return "shutdown-handler"; }

            @Override
            public boolean run() {
                try {
                    SHUTDOWN_HANDLER.shutdown(status);
                }
                catch (Exception e) {
                    emitShutdownResult(false, LogStatus.EXCEPTION, "Exception while executing the shutdown handler.", null, e, "shutdown-step", "shutdown-handler");
                    return true;
                }

                return false;
            }
        });

        return steps;
    }

    // AREA-3 FREEZE SLOT — LANDED a-05 (plan/lifecycle-hardening
    // a-04/a-05, orchestrator ruling): the registry freeze
    // (RegistryManagerModule.terminateRegistryManagement ->
    // RegistryModule.terminateMutations on every store,
    // deny-mutation-only — reads stay live) is invoked from THIS
    // method so it occupies step position 3 of buildShutdownSteps —
    // after the execution drain and the teardown walk, before the
    // performance-monitor/perf-module/file-logging stops and the
    // SHUTDOWN_HANDLER exit. Freeze-first is ruled out: the drain
    // legitimately mutates registry-backed state (workload final
    // writes, metrics flush), and the a-02 lifecycle gate already
    // denies module-domain mutations from the SHUTTING_DOWN mark, so
    // the freeze buys protection for the post-drain window only.
    // Failure-isolated like every other step: return true on failure
    // and emit via emitShutdownResult with detail "registry-freeze";
    // the a-04 MUTATIONS_TERMINATED freeze carries the
    // CoreLifecycleStatus whitelist so the post-sequence
    // markLifecycleStatus(TERMINATED) is never denied.
    // SEAM CONTRACT for planner-B (b-02 owns the step list): preserve
    // THIS position and the deny-only semantics — do not clear, lock,
    // or unregister anything here (area-4 owns memory cleanup).
    // TRUST MODEL (same as selectProtectionMode /
    // issueRootUnlockToken): the freeze path exists only on the
    // concrete RegistryManagerModule — an absent manager (bare
    // ModuleManager usage, pre-bootstrap shutdown) or a foreign
    // LxRegistryManagerInt implementation is skipped quietly because
    // it cannot prove the terminate path; nothing is lazily created
    // during JVM exit.
    private static boolean freezeRegistryManagementSlot() {
        try {
            LxRegistryManagerInt registryManager = ModuleManager.getRegistryManager();

            if (!(registryManager instanceof RegistryManagerModule))
                return false;

            ProcessingResult<Boolean> freezeResult = ((RegistryManagerModule) registryManager).terminateRegistryManagement();

            return isFailedStep(freezeResult);
        }
        catch (Exception e) {
            emitShutdownResult(false, LogStatus.EXCEPTION, "Exception while freezing registry management during shutdown.", null, e, "shutdown-step", "registry-freeze");
            return true;
        }
    }

    // registry-driven teardown walk (b-02): snapshot -> classify ->
    // order (APP before CORE_INFRA, teardownOrder asc, registration
    // LIFO) -> invoke outside registry monitors; per-module failure
    // isolation lives in TeardownWalkModule. This wrapper only maps a
    // walk-level escape to the step-failure contract — the walk itself
    // already emits its own audit events and summary line
    private static boolean runTeardownWalk() {
        try {
            return TeardownWalkModule.run();
        }
        catch (Exception e) {
            emitShutdownResult(false, LogStatus.EXCEPTION, "Exception while running the teardown walk during shutdown.", null, e, "shutdown-step", "teardown-walk");
            return true;
        }
    }

    // lifecycle status writes are best-effort telemetry — a registry
    // failure during JVM exit must never mask the shutdown result
    private static void markLifecycleStatus(
        CoreLifecycleState state,
        String message
    ) {
        try {
            ModuleManager.setCoreLifecycleStatus(state, message);

            // SHUTTING_DOWN/TERMINATED are the two irreversible shutdown
            // boundaries — milestone-grade CORE events, emitted once per
            // claimed shutdown sequence
            ProcessingResult.success(LogStatus.CORE, message);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while updating the core lifecycle status during shutdown.", e);
        }
    }

    // quiet typed fetch on purpose — getExecutionManager() would lazily
    // build the whole engine during JVM exit; an app that never ran
    // workloads has nothing to drain and must not pay the init cost.
    // returns true when the drain itself failed — the failure is logged
    // here and only aggregated into the shutdown result by the caller
    private static boolean drainExecutionWorkloads() {
        try {
            LxExecutionManagerInt executionManager = ModuleManager.getModule(LxExecutionManagerInt.class);

            if (executionManager == null)
                return false;

            // drain budget = EXECUTION_MODULE_SHUTDOWN_DRAIN_MS; a null
            // module falls back to the manager's own default resolution
            ExecutionModule executionModule = ModuleManager.getExecutionModule();
            long drainMillis = executionModule == null ? 0L : executionModule.EXECUTION_MODULE_SHUTDOWN_DRAIN_MS;

            ProcessingResult<Boolean> drainResult = executionManager.requestGlobalShutdown(drainMillis);

            return isFailedStep(drainResult);
        }
        catch (Exception e) {
            emitShutdownResult(false, LogStatus.EXCEPTION, "Exception while draining execution workloads during shutdown.", null, e, "shutdown-step", "execution-drain");

            return true;
        }
    }

    // CORE-3 (section 03 D7): shutdown step failures and the failed
    // sequence outcome are management events — emitted as CORE-category
    // pipeline events via CoreOperationEventEmitter; the returned quiet
    // *WithoutOutput result preserves message, severity and stack trace
    // byte-for-byte while the event carries the structured
    // CoreOperationEvent payload (one event per outcome, no duplicate
    // lines). message, logStatus, success, data payload and cause mirror
    // the pre-migration ProcessingResult.error call exactly
    // package-private (not private): TeardownWalkModule reuses the
    // exact same emission pattern for per-candidate audit/failure
    // events so walk outcomes share the SHUTDOWN_STEP event shape
    static ProcessingResult<Boolean> emitShutdownResult(
        boolean success,
        LogStatus logStatus,
        String message,
        Boolean data,
        Throwable cause,
        String subject,
        String detail
    ) {
        return CoreOperationEventEmitter.emit(
            success,
            logStatus,
            message,
            data,
            cause,
            new CoreOperationEvent(CoreOperationKind.SHUTDOWN_STEP, subject, detail, success, logStatus)
        );
    }

    // a shutdown step failed when it threw (handled by the caller's
    // catch), returned no result, or returned a non-WARNING failure —
    // WARNING results are expected-but-unusual and stay non-fatal
    // package-private (not private): TeardownWalkModule applies the
    // identical WARNING-is-non-fatal rule to candidate stop() results
    static boolean isFailedStep(
        ProcessingResult<Boolean> stepResult
    ) {
        if (stepResult == null)
            return true;

        if (stepResult.getSuccess())
            return false;

        return stepResult.getLogStatus() != LogStatus.WARNING;
    }
}
