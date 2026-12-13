package io.github.dp3510.core.terminal.available_commands.status;
// java
import java.util.LinkedHashMap;
// mvn
// own
import io.github.dp3510.core.interfaces.LxNonInteractiveCommandInt;
import io.github.dp3510.core.interfaces.LxPerformanceMonitorInt;
import io.github.dp3510.core.main.ModuleManager;
import io.github.dp3510.core.terminal.Terminal;
import io.github.dp3510.core.terminal.tools.ConsoleController;
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.tools.performance.PerformanceMetrics;

public class PerfStatsCommand implements LxNonInteractiveCommandInt {

    @Override
    public void processing() {
        try {
            if (!checkInteractiveConsoleInstalled()) {
                printStatsSection();
                return;
            }

            ModuleManager.initPerformanceMonitor();
            LxPerformanceMonitorInt performanceMonitor = ModuleManager.getPerformanceMonitor();

            if (performanceMonitor == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [performanceMonitor] is null.");
                return;
            }

            if (!performanceMonitor.isActive()) {
                ProcessingResult<LxPerformanceMonitorInt> startResult = performanceMonitor.processing();
                if (!startResult.getSuccess()) {
                    ProcessingResult.error(LogStatus.ERROR, "Cannot proceed, failed to start the performance monitor.");
                    return;
                }

                ProcessingResult.success(LogStatus.MESSAGE, "Performance monitor was enabled.", true);
                return;
            }

            ProcessingResult<Boolean> stopResult = performanceMonitor.stop();
            if (!stopResult.getSuccess()) {
                ProcessingResult.error(LogStatus.ERROR, "Cannot proceed, failed to stop the performance monitor.");
                return;
            }

            ProcessingResult.success(LogStatus.MESSAGE, "Performance monitor was disabled.", true);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing [PerfStatsCommand].", e);
        }
    }

    public void printStatsSection() {
        try {
            PerformanceMetrics metrics = PerformanceMetrics.capture();

            LinkedHashMap<String, Object> memoryRows = new LinkedHashMap<>();
            memoryRows.put("HEAP_USED_BYTES", metrics.HEAP_USED_BYTES);
            memoryRows.put("HEAP_COMMITTED_BYTES", metrics.HEAP_COMMITTED_BYTES);
            memoryRows.put("HEAP_MAX_BYTES", metrics.HEAP_MAX_BYTES);
            memoryRows.put("HEAP_USED_PERCENT", metrics.HEAP_USED_PERCENT);
            memoryRows.put("NON_HEAP_USED_BYTES", metrics.NON_HEAP_USED_BYTES);
            memoryRows.put("NON_HEAP_COMMITTED_BYTES", metrics.NON_HEAP_COMMITTED_BYTES);

            LinkedHashMap<String, Object> garbageCollectionRows = new LinkedHashMap<>();
            garbageCollectionRows.put("GC_COLLECTION_COUNT", metrics.GC_COLLECTION_COUNT);
            garbageCollectionRows.put("GC_COLLECTION_TIME_MS", metrics.GC_COLLECTION_TIME_MS);

            LinkedHashMap<String, Object> threadRows = new LinkedHashMap<>();
            threadRows.put("THREAD_COUNT", metrics.THREAD_COUNT);
            threadRows.put("DAEMON_THREAD_COUNT", metrics.DAEMON_THREAD_COUNT);
            threadRows.put("PEAK_THREAD_COUNT", metrics.PEAK_THREAD_COUNT);

            LinkedHashMap<String, Object> runtimeRows = new LinkedHashMap<>();
            runtimeRows.put("UPTIME_MS", metrics.UPTIME_MS);
            runtimeRows.put("START_TIME_MS", metrics.START_TIME_MS);
            runtimeRows.put("VM_NAME", metrics.VM_NAME);

            LinkedHashMap<String, Object> systemRows = new LinkedHashMap<>();
            systemRows.put("SYSTEM_LOAD_AVERAGE", metrics.SYSTEM_LOAD_AVERAGE);
            systemRows.put("AVAILABLE_PROCESSORS", metrics.AVAILABLE_PROCESSORS);
            systemRows.put("PROCESS_CPU_LOAD", metrics.PROCESS_CPU_LOAD);
            systemRows.put("SYSTEM_CPU_LOAD", metrics.SYSTEM_CPU_LOAD);

            LinkedHashMap<String, Object> outputRows = new LinkedHashMap<>();
            outputRows.put("Memory", memoryRows);
            outputRows.put("Garbage collection", garbageCollectionRows);
            outputRows.put("Threads", threadRows);
            outputRows.put("Runtime", runtimeRows);
            outputRows.put("System", systemRows);

            Output.printSection("Performance", outputRows);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while printing the performance stats section.", e);
        }
    }

    // TOOLS
    private boolean checkInteractiveConsoleInstalled() {
        try {
            Terminal terminal = ModuleManager.fetchTerminal();
            if (terminal == null)
                return false;

            ConsoleController consoleController = terminal.fetchConsoleController();
            if (consoleController == null)
                return false;

            return consoleController.fetchConsoleStreamsInstalled();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while checking the interactive console availability.", e);
            return false;
        }
    }
}
