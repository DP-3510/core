package io.github.dp3510.core.lifecycle;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.LxExecutionManagerInt;
import io.github.dp3510.core.interfaces.LxPerfModuleInt;
import io.github.dp3510.core.interfaces.LxPerformanceMonitorInt;
import io.github.dp3510.core.interfaces.LxStoppableInt;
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
        try {
            // execution drain FIRST (sections/05 §5.8): active workload
            // runs get STOP_REQUESTED -> cooperative token cancel ->
            // bounded await -> interrupt escalation -> pool shutdown
            // while perf monitoring and file logging are still alive to
            // record the finalization. Best-effort — a drain failure
            // must never block JVM exit.
            drainExecutionWorkloads();

            LxPerformanceMonitorInt performanceMonitor = ModuleManager.getPerformanceMonitor();
            if (performanceMonitor != null)
                performanceMonitor.stop();

            // perf umbrella stops before file logging so in-flight perf
            // summaries can still be flushed to the log pipeline
            // (sections/07 §5, sections/09 §2 ordering)
            LxPerfModuleInt perfModule = ModuleManager.getPerfModule();
            if (perfModule != null)
                perfModule.stop();

            FileLoggingControllerModule fileLoggingController = ModuleManager.getFileLoggingControllerModule();
            if (fileLoggingController != null)
                fileLoggingController.stop();

            SHUTDOWN_HANDLER.shutdown(status);

            return ProcessingResult.success(LogStatus.INFO, "The shutdown sequence was completed for status [" + status + "].", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while executing the shutdown sequence.", e);
        }
    }

    // quiet typed fetch on purpose — getExecutionManager() would lazily
    // build the whole engine during JVM exit; an app that never ran
    // workloads has nothing to drain and must not pay the init cost
    private static void drainExecutionWorkloads() {
        try {
            LxExecutionManagerInt executionManager = ModuleManager.getModule(LxExecutionManagerInt.class);

            if (executionManager == null)
                return;

            // drain budget = EXECUTION_MODULE_SHUTDOWN_DRAIN_MS; a null
            // module falls back to the manager's own default resolution
            ExecutionModule executionModule = ModuleManager.getExecutionModule();
            long drainMillis = executionModule == null ? 0L : executionModule.EXECUTION_MODULE_SHUTDOWN_DRAIN_MS;

            executionManager.requestGlobalShutdown(drainMillis);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while draining execution workloads during shutdown.", e);
        }
    }
}
