package io.github.dp3510.core.lifecycle;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.environment.LxEnvironmentInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionManagerInt;
import io.github.dp3510.core.interfaces.performance.LxPerfModuleInt;
import io.github.dp3510.core.interfaces.performance.LxPerformanceMonitorInt;
import io.github.dp3510.core.interfaces.lifecycle.LxStoppableInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.modules.ExecutionModule;
import io.github.dp3510.core.tools.debugging.CoreOperationEvent;
import io.github.dp3510.core.tools.debugging.CoreOperationEventEmitter;
import io.github.dp3510.core.tools.debugging.CoreOperationKind;
import io.github.dp3510.core.tools.debugging.FileLoggingControllerModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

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

    private volatile static ShutdownHandler SHUTDOWN_HANDLER = new ShutdownHandler() {
        @Override
        public void shutdown(
            int status
        ) {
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
                    System.exit(status);
                }
            };

            // test-support reset: a fresh shutdown sequence must be able
            // to run again after the latch was claimed by an earlier call
            SHUTDOWN_IN_PROGRESS = false;
            SHUTDOWN_RESULT = null;
        }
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
            boolean neverTerminateMode = isShutdownModeFlagEnabled("MAIN_MODULE_NEVER_TERMINATE_MODE");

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
            else if (isShutdownModeFlagEnabled("MAIN_MODULE_FAILSAFE_MODE") &&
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

    // env flags are read at CALL TIME through ModuleManager.getEnvironment()
    // (null-guarded — the module is seeded by default but a registry reset
    // may leave it absent); an unset or unparsable flag falls back to the
    // default (off), matching the failsafe-mode parse contract in
    // CoreBootstrapModule
    private static boolean isShutdownModeFlagEnabled(
        String flagName
    ) {
        try {
            LxEnvironmentInt environment = ModuleManager.getEnvironment();

            if (environment == null)
                return false;

            ProcessingResult<Boolean> flagResult = environment.parseBoolean(flagName, false);

            if (flagResult == null ||
                !flagResult.getSuccess() ||
                flagResult.getData() == null)
                return false;

            return flagResult.getData();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while reading the shutdown mode flag [" + flagName + "].", e);
            return false;
        }
    }

    // the actual shutdown steps; runs exactly once per claimed latch —
    // the caller stores the returned result as the re-entry result
    private static ProcessingResult<Boolean> executeShutdownSequence(
        int status
    ) {
        // every cleanup step gets its own failure isolation — a
        // RuntimeException from one step must never skip the remaining
        // steps or the JVM exit itself (registry-lifecycle-shutdown
        // claim Q); a step that returns a WARNING result is
        // expected-but-unusual and does not count as a failure (D16)

        // execution drain FIRST (sections/05 §5.8): active workload
        // runs get STOP_REQUESTED -> cooperative token cancel ->
        // bounded await -> interrupt escalation -> pool shutdown
        // while perf monitoring and file logging are still alive to
        // record the finalization. Best-effort — a drain failure
        // must never block JVM exit.
        boolean stepsFailed = drainExecutionWorkloads();

        try {
            LxPerformanceMonitorInt performanceMonitor = ModuleManager.getPerformanceMonitor();
            if (performanceMonitor != null) {
                ProcessingResult<Boolean> monitorStopResult = performanceMonitor.stop();
                if (isFailedStep(monitorStopResult))
                    stepsFailed = true;
            }
        }
        catch (Exception e) {
            stepsFailed = true;
            emitShutdownResult(false, LogStatus.EXCEPTION, "Exception while stopping the performance monitor during shutdown.", null, e, "shutdown-step", "performance-monitor-stop");
        }

        // perf umbrella stops before file logging so in-flight perf
        // summaries can still be flushed to the log pipeline
        // (sections/07 §5, sections/09 §2 ordering)
        try {
            LxPerfModuleInt perfModule = ModuleManager.getPerfModule();
            if (perfModule != null) {
                ProcessingResult<Boolean> perfStopResult = perfModule.stop();
                if (isFailedStep(perfStopResult))
                    stepsFailed = true;
            }
        }
        catch (Exception e) {
            stepsFailed = true;
            emitShutdownResult(false, LogStatus.EXCEPTION, "Exception while stopping the perf module during shutdown.", null, e, "shutdown-step", "perf-module-stop");
        }

        try {
            FileLoggingControllerModule fileLoggingController = ModuleManager.getFileLoggingControllerModule();
            if (fileLoggingController != null) {
                ProcessingResult<Boolean> fileLoggingStopResult = fileLoggingController.stop();
                if (isFailedStep(fileLoggingStopResult))
                    stepsFailed = true;
            }
        }
        catch (Exception e) {
            stepsFailed = true;
            emitShutdownResult(false, LogStatus.EXCEPTION, "Exception while stopping file logging during shutdown.", null, e, "shutdown-step", "file-logging-stop");
        }

        // the exit handler runs unconditionally as the last isolated
        // step — JVM exit is never blocked by an earlier step's failure
        try {
            SHUTDOWN_HANDLER.shutdown(status);
        }
        catch (Exception e) {
            stepsFailed = true;
            emitShutdownResult(false, LogStatus.EXCEPTION, "Exception while executing the shutdown handler.", null, e, "shutdown-step", "shutdown-handler");
        }

        if (stepsFailed)
            return emitShutdownResult(false, LogStatus.ERROR, "The shutdown sequence was completed with failures for status [" + status + "].", true, null, "shutdown-sequence", "steps-failed");

        return ProcessingResult.success(LogStatus.INFO, "The shutdown sequence was completed for status [" + status + "].", true);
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
    private static ProcessingResult<Boolean> emitShutdownResult(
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
    private static boolean isFailedStep(
        ProcessingResult<Boolean> stepResult
    ) {
        if (stepResult == null)
            return true;

        if (stepResult.getSuccess())
            return false;

        return stepResult.getLogStatus() != LogStatus.WARNING;
    }
}
