package io.github.dp3510.core.lifecycle;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.execution.LxExecutionManagerInt;
import io.github.dp3510.core.interfaces.performance.LxPerfModuleInt;
import io.github.dp3510.core.interfaces.performance.LxPerformanceMonitorInt;
import io.github.dp3510.core.interfaces.lifecycle.LxStoppableInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.modules.ExecutionModule;
import io.github.dp3510.core.tools.debugging.FileLoggingControllerModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class ShutdownControllerModule implements LxStoppableInt {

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
        SHUTDOWN_HANDLER = new ShutdownHandler() {
            @Override
            public void shutdown(
                int status
            ) {
                System.exit(status);
            }
        };
    }

    public ProcessingResult<Boolean> stop() {
        return shutdown(0);
    }

    public static ProcessingResult<Boolean> shutdown(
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
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while stopping the performance monitor during shutdown.", e);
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
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while stopping the perf module during shutdown.", e);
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
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while stopping file logging during shutdown.", e);
        }

        // the exit handler runs unconditionally as the last isolated
        // step — JVM exit is never blocked by an earlier step's failure
        try {
            SHUTDOWN_HANDLER.shutdown(status);
        }
        catch (Exception e) {
            stepsFailed = true;
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while executing the shutdown handler.", e);
        }

        if (stepsFailed)
            return ProcessingResult.error(LogStatus.ERROR, "The shutdown sequence was completed with failures for status [" + status + "].", true);

        return ProcessingResult.success(LogStatus.INFO, "The shutdown sequence was completed for status [" + status + "].", true);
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
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while draining execution workloads during shutdown.", e);

            return true;
        }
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
