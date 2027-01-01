package io.github.dp3510.core.terminal.available_commands.status;
// java
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
// mvn
// own
import io.github.dp3510.core.interfaces.performance.LxAdaptivePolicyInt;
import io.github.dp3510.core.interfaces.performance.LxGcMonitoringInt;
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.interfaces.performance.LxPerfMetricsInt;
import io.github.dp3510.core.interfaces.performance.LxPerformanceMonitorInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.modules.PerformanceTuningModule;
import io.github.dp3510.core.modules.perf.PerfMetricsRegistryModule;
import io.github.dp3510.core.modules.perf.models.AdaptiveDirective;
import io.github.dp3510.core.modules.perf.models.BufferPoolSample;
import io.github.dp3510.core.modules.perf.models.GcStatsSnapshot;
import io.github.dp3510.core.modules.perf.models.MemoryPoolSample;
import io.github.dp3510.core.modules.perf.models.MemorySample;
import io.github.dp3510.core.modules.perf.models.PerfSample;
import io.github.dp3510.core.modules.perf.models.WorkloadMetricSnapshot;
import io.github.dp3510.core.terminal.TerminalModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.terminal.tools.ConsoleControllerModule;
import io.github.dp3510.core.tools.LayerOutput;
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.tools.performance.PerformanceMetrics;

// "$ prf-stats" — with an interactive console installed it TOGGLES the
// live performance metrics row (start/stop the performance monitor);
// without one it prints the static performance stats sections via
// printStatsSection(). Pure arg-map command: no declared args, never
// reads stdin, so it explicitly overrides fetchInteractiveInput() to
// false (the LxCommandInt default is false since 2.0.0). AllStatusCommand calls printStatsSection() directly
// so "$ all-stats" always prints instead of toggling.
public class PerfStatsCommand implements LxCommandInt {

    // VARIABLES
    private static final int MAX_WORKLOAD_TABLE_ROWS = 25;
    private static final int MAX_DIRECTIVE_ROWS = 10;

    @Override
    public ProcessingResult<Boolean> processing(
        TerminalCommandInvocation invocation
    ) {
        try {
            if (!checkInteractiveConsoleInstalled()) {
                printStatsSection();
                return fetchPrintedResult();
            }

            ModuleManager.initPerformanceMonitor();
            LxPerformanceMonitorInt performanceMonitor = ModuleManager.getPerformanceMonitor();

            if (performanceMonitor == null)
                return ProcessingResult.error(LogStatus.ERROR, "Variable [performanceMonitor] is null.");

            if (!performanceMonitor.isActive()) {
                ProcessingResult<Boolean> startResult = performanceMonitor.start();
                if (!startResult.getSuccess())
                    return ProcessingResult.error(LogStatus.ERROR, "Cannot proceed, failed to start the performance monitor.");

                return ProcessingResult.success(LogStatus.MESSAGE, "Performance monitor was enabled.", true);
            }

            ProcessingResult<Boolean> stopResult = performanceMonitor.stop();
            if (!stopResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR, "Cannot proceed, failed to stop the performance monitor.");

            return ProcessingResult.success(LogStatus.MESSAGE, "Performance monitor was disabled.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing [PerfStatsCommand].", e);
        }
    }

    // the single interactive-input slot is for commands that read stdin;
    // prf-stats only inspects console-stream state and must not occupy it
    @Override
    public boolean fetchInteractiveInput() {
        return false;
    }

    @Override
    public TerminalCommandDocs fetchCommandDocs() {
        return TerminalCommandDocs.of(
            "Status",
            "toggles the live performance metrics row.",
            "With an interactive console installed, toggles the live performance metrics row (starts or stops the performance monitor). Without one, prints the static performance stats sections (memory, GC, threads, runtime, system, perf-module engines, the effective PERF_* tuning configuration and the workload metrics table). Every section and table title is styled by the owning layer.",
            null,
            null,
            null
        );
    }

    private ProcessingResult<Boolean> fetchPrintedResult() {
        return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The performance stats were printed.", true);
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
            memoryRows.put("DIRECT_BUFFER_USED_BYTES", metrics.DIRECT_BUFFER_USED_BYTES);
            memoryRows.put("ALLOCATION_RATE_BYTES_PER_SEC", metrics.ALLOCATION_RATE_BYTES_PER_SEC);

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
            // -1 (non-HotSpot JVM / read failure) renders n/a
            systemRows.put("PROCESS_RSS_BYTES", formatBytesText(metrics.PROCESS_RSS_BYTES));

            LinkedHashMap<String, Object> outputRows = new LinkedHashMap<>();
            outputRows.put("Memory", memoryRows);
            outputRows.put("Garbage collection", garbageCollectionRows);
            outputRows.put("Threads", threadRows);
            outputRows.put("Runtime", runtimeRows);
            outputRows.put("System", systemRows);

            Output.printSection(LayerOutput.resolveCommand(this), "Performance", outputRows);

            // PERF-09 — perf-module display: registry snapshot, sibling
            // engine readings and the per-workload metric table; every
            // lookup degrades to MISSING/INACTIVE rows when an engine is
            // not assembled, so the section works headless and with the
            // perf plane absent
            printPerfModuleSection();
            // s6 — §7 gap fix: dump EVERY effective PERF_* tuning value
            // so prf-stats finally shows the configured knobs (explicit
            // rows, mirrors the exe-stats configuration section style)
            printPerformanceTuningSection();
            printWorkloadMetricsTable();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while printing the performance stats section.", e);
        }
    }

    // PERF-09 — "Perf module" section: metrics-registry state + latest
    // PerfSample rows, live GC snapshot and active adaptive directives
    private void printPerfModuleSection() {
        try {
            LinkedHashMap<String, Object> perfModuleRows = new LinkedHashMap<>();

            perfModuleRows.put("Metrics registry", buildMetricsRegistryRows());
            perfModuleRows.put("Gc monitoring", buildGcMonitoringRows());
            perfModuleRows.put("Adaptive policy", buildAdaptivePolicyRows());

            Output.printSection(LayerOutput.resolveCommand(this), "Perf module", perfModuleRows);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while printing the perf module stats section.", e);
        }
    }

    // s6 — "Performance tuning (effective)" section: every public final
    // PERF_* field of the registered PerformanceTuningModule as explicit
    // rows (no reflection — a new knob must be added here consciously,
    // same discipline as ExecutionStatsCommand.printExecutionConfigurationSection).
    // Absent module or failed lookup falls back to a fresh default
    // instance — the same absent-module-defaults contract the perf
    // engines' DEFAULT_TUNING_MODULE fallbacks use, so the printed
    // values always match what an unconfigured build would get. The
    // values are build-time latches: a var edit reaches this output
    // only after a $ rb-modules rebuild
    private void printPerformanceTuningSection() {
        try {
            LinkedHashMap<String, Object> tuningRows = new LinkedHashMap<>();

            PerformanceTuningModule tuningModule = resolvePerformanceTuningModule();

            tuningRows.put("PERF_MODULE_ARE_SET", tuningModule.ARE_SET);

            // CPU / worker ceilings
            tuningRows.put("PERF_MAX_REAL_CORES", tuningModule.PERF_MAX_REAL_CORES);
            tuningRows.put("PERF_RESERVED_CORES", tuningModule.PERF_RESERVED_CORES);
            tuningRows.put("PERF_MAX_WORKER_THREADS", tuningModule.PERF_MAX_WORKER_THREADS);
            tuningRows.put("PERF_DEFAULT_WORKER_PRIORITY", tuningModule.PERF_DEFAULT_WORKER_PRIORITY);

            // memory thresholds & pressure
            tuningRows.put("PERF_HEAP_WARNING_PERCENT", tuningModule.PERF_HEAP_WARNING_PERCENT);
            tuningRows.put("PERF_HEAP_CRITICAL_PERCENT", tuningModule.PERF_HEAP_CRITICAL_PERCENT);
            tuningRows.put("PERF_NON_HEAP_WARNING_BYTES", tuningModule.PERF_NON_HEAP_WARNING_BYTES);
            tuningRows.put("PERF_DIRECT_MEMORY_WARNING_BYTES", tuningModule.PERF_DIRECT_MEMORY_WARNING_BYTES);
            tuningRows.put("PERF_MEMORY_PRESSURE_CHECK_INTERVAL_MS", tuningModule.PERF_MEMORY_PRESSURE_CHECK_INTERVAL_MS);
            tuningRows.put("PERF_ALLOCATION_RATE_WARNING_BYTES_PER_SEC", tuningModule.PERF_ALLOCATION_RATE_WARNING_BYTES_PER_SEC);

            // cleanup policy
            tuningRows.put("PERF_CLEANUP_AFTER_BATCH", tuningModule.PERF_CLEANUP_AFTER_BATCH);
            tuningRows.put("PERF_CLEANUP_AFTER_TASK", tuningModule.PERF_CLEANUP_AFTER_TASK);
            tuningRows.put("PERF_CLEANUP_AFTER_CYCLE", tuningModule.PERF_CLEANUP_AFTER_CYCLE);
            tuningRows.put("PERF_CLEANUP_HEAP_PERCENT_THRESHOLD", tuningModule.PERF_CLEANUP_HEAP_PERCENT_THRESHOLD);
            tuningRows.put("PERF_EXPLICIT_GC_ENABLED", tuningModule.PERF_EXPLICIT_GC_ENABLED);
            tuningRows.put("PERF_TEMP_RESOURCE_SWEEP_ENABLED", tuningModule.PERF_TEMP_RESOURCE_SWEEP_ENABLED);

            // gc policy
            tuningRows.put("PERF_GC_MONITOR_ENABLED", tuningModule.PERF_GC_MONITOR_ENABLED);
            tuningRows.put("PERF_GC_NOTIFICATION_ENABLED", tuningModule.PERF_GC_NOTIFICATION_ENABLED);
            tuningRows.put("PERF_GC_AUTO_REQUEST_ENABLED", tuningModule.PERF_GC_AUTO_REQUEST_ENABLED);
            tuningRows.put("PERF_GC_AUTO_REQUEST_HEAP_PERCENT", tuningModule.PERF_GC_AUTO_REQUEST_HEAP_PERCENT);
            tuningRows.put("PERF_GC_REQUEST_COOLDOWN_MS", tuningModule.PERF_GC_REQUEST_COOLDOWN_MS);
            tuningRows.put("PERF_GC_REQUEST_MAX_PER_WINDOW", tuningModule.PERF_GC_REQUEST_MAX_PER_WINDOW);
            tuningRows.put("PERF_GC_PAUSE_WARNING_MS", tuningModule.PERF_GC_PAUSE_WARNING_MS);

            // adaptive policy engine (incl. s6 K2 ceiling)
            tuningRows.put("PERF_ADAPTIVE_ENABLED", tuningModule.PERF_ADAPTIVE_ENABLED);
            tuningRows.put("PERF_ADAPTIVE_CHECK_INTERVAL_MS", tuningModule.PERF_ADAPTIVE_CHECK_INTERVAL_MS);
            tuningRows.put("PERF_ADAPTIVE_HEAP_HIGH_PERCENT", tuningModule.PERF_ADAPTIVE_HEAP_HIGH_PERCENT);
            tuningRows.put("PERF_ADAPTIVE_HEAP_LOW_PERCENT", tuningModule.PERF_ADAPTIVE_HEAP_LOW_PERCENT);
            tuningRows.put("PERF_ADAPTIVE_MAX_STEP_PERCENT", tuningModule.PERF_ADAPTIVE_MAX_STEP_PERCENT);
            tuningRows.put("PERF_ADAPTIVE_COOLDOWN_MS", tuningModule.PERF_ADAPTIVE_COOLDOWN_MS);
            tuningRows.put("PERF_ADAPTIVE_STABILIZATION_SAMPLES", tuningModule.PERF_ADAPTIVE_STABILIZATION_SAMPLES);
            tuningRows.put("PERF_ADAPTIVE_MAX_SCHEDULING_DELAY_MILLIS", tuningModule.PERF_ADAPTIVE_MAX_SCHEDULING_DELAY_MILLIS);

            // monitoring / metrics persistence
            tuningRows.put("PERF_MONITOR_INTERVAL_MS", tuningModule.PERF_MONITOR_INTERVAL_MS);
            tuningRows.put("PERF_METRICS_HISTORY_WINDOW", tuningModule.PERF_METRICS_HISTORY_WINDOW);
            tuningRows.put("PERF_WORKLOAD_METRICS_ENABLED", tuningModule.PERF_WORKLOAD_METRICS_ENABLED);
            tuningRows.put("PERF_WORKLOAD_METRICS_FILE_LOG_ENABLED", tuningModule.PERF_WORKLOAD_METRICS_FILE_LOG_ENABLED);
            tuningRows.put("PERF_WORKLOAD_METRICS_FILE_LOG_INTERVAL_MS", tuningModule.PERF_WORKLOAD_METRICS_FILE_LOG_INTERVAL_MS);

            Output.printSection(LayerOutput.resolveCommand(this), "Performance tuning (effective)", tuningRows);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while printing the performance tuning section.", e);
        }
    }

    private static PerformanceTuningModule resolvePerformanceTuningModule() {
        try {
            PerformanceTuningModule registered = ModuleManager.getPerformanceTuningModule();

            if (registered != null)
                return registered;

            return new PerformanceTuningModule();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving the performance tuning module for stats; using defaults.", e);
            return new PerformanceTuningModule();
        }
    }

    // the snapshot query API is module-class public on
    // PerfMetricsRegistryModule (PERF-07), not part of the frozen
    // LxPerfMetricsInt contract — resolves the registered engine or null
    private PerfMetricsRegistryModule resolveMetricsRegistry() {
        try {
            LxPerfMetricsInt perfMetrics = ModuleManager.getModule(LxPerfMetricsInt.class);

            if (!(perfMetrics instanceof PerfMetricsRegistryModule))
                return null;

            return (PerfMetricsRegistryModule) perfMetrics;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving the perf metrics registry module.", e);
            return null;
        }
    }

    private LinkedHashMap<String, Object> buildMetricsRegistryRows() {
        LinkedHashMap<String, Object> registryRows = new LinkedHashMap<>();

        LxPerfMetricsInt perfMetrics = ModuleManager.getModule(LxPerfMetricsInt.class);
        PerfMetricsRegistryModule metricsRegistry = resolveMetricsRegistry();

        if (perfMetrics == null) {
            registryRows.put("REGISTRY", "MISSING");
            return registryRows;
        }

        registryRows.put("REGISTRY", perfMetrics.isActive() ? "ACTIVE" : "INACTIVE");

        if (!perfMetrics.isActive())
            return registryRows;

        if (metricsRegistry == null) {
            registryRows.put("LATEST_SAMPLE", "UNSUPPORTED");
            return registryRows;
        }

        ProcessingResult<PerfSample> sampleResult = metricsRegistry.fetchLatestSample();
        PerfSample sample = sampleResult != null && sampleResult.getSuccess() ? sampleResult.getData() : null;

        if (sample == null) {
            registryRows.put("LATEST_SAMPLE", "NONE");
            return registryRows;
        }

        registryRows.put("SAMPLE_AGE_MS", Math.max(0L, System.currentTimeMillis() - sample.getCapturedAtEpochMilli()));

        registryRows.put("MEMORY_PRESSURE_STATE",
            sample.getMemoryPressureState() == null ? "n/a" : sample.getMemoryPressureState().name());

        MemorySample memorySample = sample.getMemorySample();

        if (memorySample == null) {
            registryRows.put("MEMORY_SAMPLE", "MISSING");
        }
        else {
            registryRows.put("DIRECT_BUFFER_USED", formatBytesText(memorySample.getDirectBufferUsedBytes()));
            registryRows.put("DIRECT_BUFFER_CAPACITY", formatBytesText(memorySample.getDirectBufferTotalCapacityBytes()));
            registryRows.put("DIRECT_BUFFER_COUNT", memorySample.getDirectBufferCount());
            registryRows.put("ALLOCATION_RATE", formatRateText(memorySample.getAllocationRateBytesPerSec()));
            registryRows.put("ALLOCATED_TOTAL", formatBytesText(memorySample.getAllocatedTotalBytes()));
            registryRows.put("MEMORY_POOLS", buildMemoryPoolRows(memorySample));
            registryRows.put("BUFFER_POOLS", buildBufferPoolRows(memorySample));
        }

        registryRows.put("GC_COLLECTIONS_TOTAL", sample.getGcCollectionCount());
        registryRows.put("GC_TIME_TOTAL_MS", sample.getGcCollectionTimeMillis());
        registryRows.put("GC_WINDOW_COLLECTIONS", sample.getGcCollectionCountDelta());
        registryRows.put("GC_WINDOW_TIME_MS", sample.getGcCollectionTimeMillisDelta());
        registryRows.put("GC_AVERAGE_PAUSE_MS", sample.getGcAveragePauseMillis());
        registryRows.put("GC_MAX_PAUSE_MS", sample.getGcMaxPauseMillis());
        registryRows.put("GC_RECENT_EVENTS", sample.getGcRecentEventCount());
        registryRows.put("PROCESS_RSS", formatBytesText(sample.getProcessRssBytes()));
        registryRows.put("ACTIVE_ADAPTIVE_DIRECTIVES", sample.getActiveAdaptiveDirectiveCount());

        ProcessingResult<List<PerfSample>> historyResult = metricsRegistry.fetchSampleHistory();
        registryRows.put("HISTORY_SAMPLES",
            historyResult != null && historyResult.getSuccess() && historyResult.getData() != null ?
                historyResult.getData().size() : "n/a");

        return registryRows;
    }

    private LinkedHashMap<String, Object> buildGcMonitoringRows() {
        LinkedHashMap<String, Object> gcRows = new LinkedHashMap<>();

        LxGcMonitoringInt gcMonitoring = ModuleManager.getModule(LxGcMonitoringInt.class);

        if (gcMonitoring == null) {
            gcRows.put("STATE", "MISSING");
            return gcRows;
        }

        gcRows.put("STATE", gcMonitoring.isActive() ? "ACTIVE" : "INACTIVE");

        if (!gcMonitoring.isActive())
            return gcRows;

        ProcessingResult<GcStatsSnapshot> snapshotResult = gcMonitoring.fetchGcStatsSnapshot();
        GcStatsSnapshot snapshot = snapshotResult != null && snapshotResult.getSuccess() ? snapshotResult.getData() : null;

        if (snapshot == null) {
            gcRows.put("SNAPSHOT", "UNAVAILABLE");
            return gcRows;
        }

        gcRows.put("TOTAL_COLLECTIONS", snapshot.getTotalCollections());
        gcRows.put("TOTAL_COLLECTION_TIME_MS", snapshot.getTotalCollectionTimeMillis());
        gcRows.put("COLLECTIONS_PER_MINUTE", snapshot.getCollectionsPerMinute());
        gcRows.put("AVERAGE_PAUSE_MS", snapshot.getAveragePauseMillis());
        gcRows.put("MAX_PAUSE_MS", snapshot.getMaxPauseMillis());
        gcRows.put("RECLAIMED_BYTES_ESTIMATE", formatBytesText(snapshot.getReclaimedBytesEstimate()));
        gcRows.put("GC_TIME_SHARE", snapshot.getGcTimeShare());
        gcRows.put("RECENT_EVENTS", snapshot.getRecentEvents().size());
        gcRows.put("COLLECTIONS_BY_COLLECTOR", new LinkedHashMap<>(snapshot.getCollectionsByCollector()));
        gcRows.put("TIME_BY_COLLECTOR_MS", new LinkedHashMap<>(snapshot.getCollectionTimeMillisByCollector()));

        return gcRows;
    }

    private LinkedHashMap<String, Object> buildAdaptivePolicyRows() {
        LinkedHashMap<String, Object> adaptiveRows = new LinkedHashMap<>();

        LxAdaptivePolicyInt adaptivePolicy = ModuleManager.getModule(LxAdaptivePolicyInt.class);

        if (adaptivePolicy == null) {
            adaptiveRows.put("STATE", "MISSING");
            return adaptiveRows;
        }

        adaptiveRows.put("STATE", adaptivePolicy.isActive() ? "ACTIVE" : "INACTIVE");

        if (!adaptivePolicy.isActive())
            return adaptiveRows;

        // null scopeId selects global-scope directives per the contract
        ProcessingResult<List<AdaptiveDirective>> directivesResult =
            adaptivePolicy.fetchActiveDirectives(null);
        List<AdaptiveDirective> directives =
            directivesResult != null && directivesResult.getSuccess() && directivesResult.getData() != null ?
                directivesResult.getData() : null;

        if (directives == null) {
            adaptiveRows.put("DIRECTIVES", "UNAVAILABLE");
            return adaptiveRows;
        }

        adaptiveRows.put("DIRECTIVE_COUNT", directives.size());

        int directiveRows = Math.min(directives.size(), MAX_DIRECTIVE_ROWS);
        for (int i = 0; i < directiveRows; i++) {
            AdaptiveDirective directive = directives.get(i);

            adaptiveRows.put("DIRECTIVE_" + (i + 1),
                "target [" + directive.getTarget() + "], scope [" + directive.getScopeId() +
                "], value [" + directive.getSuggestedValue() + "], priority [" + directive.getPriority() +
                "], reason [" + directive.getReason() + "]");
        }

        if (directives.size() > directiveRows)
            adaptiveRows.put("DIRECTIVES_MORE", directives.size() - directiveRows);

        return adaptiveRows;
    }

    // PERF-09 — per-workload metric table from the registry's snapshot query
    // API; a missing/inactive registry or an empty series store degrades to
    // a one-row section instead of an empty table
    private void printWorkloadMetricsTable() {
        try {
            LxPerfMetricsInt perfMetrics = ModuleManager.getModule(LxPerfMetricsInt.class);
            PerfMetricsRegistryModule metricsRegistry = resolveMetricsRegistry();

            if (perfMetrics == null || !perfMetrics.isActive() || metricsRegistry == null) {
                LinkedHashMap<String, Object> unavailableRows = new LinkedHashMap<>();
                unavailableRows.put("SERIES", "UNAVAILABLE");
                Output.printSection(LayerOutput.resolveCommand(this), "Workload metrics", unavailableRows);
                return;
            }

            ProcessingResult<List<WorkloadMetricSnapshot>> snapshotsResult = metricsRegistry.fetchAllSeriesSnapshots();
            List<WorkloadMetricSnapshot> snapshots =
                snapshotsResult != null && snapshotsResult.getSuccess() && snapshotsResult.getData() != null ?
                    snapshotsResult.getData() : null;

            if (snapshots == null || snapshots.isEmpty()) {
                LinkedHashMap<String, Object> emptyRows = new LinkedHashMap<>();
                emptyRows.put("SERIES", "NONE");
                Output.printSection(LayerOutput.resolveCommand(this), "Workload metrics", emptyRows);
                return;
            }

            ArrayList<String> headers = new ArrayList<>();
            headers.add("SCOPE");
            headers.add("TASK");
            headers.add("ELEMENTS");
            headers.add("IN_FLIGHT");
            headers.add("WORKERS");
            headers.add("TASKS_DONE");
            headers.add("AVG_TASK_MS");
            headers.add("LAST_TASK_MS");
            headers.add("ELEM_PER_SEC");
            headers.add("TASKS_PER_MIN");
            headers.add("GC_PAUSES");
            headers.add("STATE");

            ArrayList<ArrayList<String>> rows = new ArrayList<>();
            int rowCount = Math.min(snapshots.size(), MAX_WORKLOAD_TABLE_ROWS);

            for (int i = 0; i < rowCount; i++)
                rows.add(buildWorkloadRow(snapshots.get(i)));

            if (snapshots.size() > rowCount) {
                ArrayList<String> truncatedRow = new ArrayList<>();
                truncatedRow.add("...");
                for (int i = 1; i < headers.size(); i++)
                    truncatedRow.add("");
                truncatedRow.set(headers.size() - 1, "+" + (snapshots.size() - rowCount) + " more");
                rows.add(truncatedRow);
            }

            Output.printTable(LayerOutput.resolveCommand(this), "Workload metrics", headers, rows);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while printing the workload metrics table.", e);
        }
    }

    private ArrayList<String> buildWorkloadRow(
        WorkloadMetricSnapshot snapshot
    ) {
        ArrayList<String> row = new ArrayList<>();

        row.add(snapshot.getScopeKey());
        row.add(snapshot.getTaskId() == null || snapshot.getTaskId().trim().isEmpty() ? "-" : snapshot.getTaskId());
        row.add(String.valueOf(snapshot.getElementsProcessed()));
        row.add(String.valueOf(snapshot.getInFlightTasks()));
        row.add(snapshot.getActiveWorkers() + "/" + snapshot.getAllocatedWorkers());
        row.add(String.valueOf(fetchTasksDoneCount(snapshot)));
        row.add(formatNanosAsMillisText(snapshot.getTaskDurationEwmaNanos(), snapshot.getTaskDurationCount() > 0));
        row.add(formatNanosAsMillisText(snapshot.getLastTaskDurationNanos(), snapshot.getLastTaskDurationNanos() >= 0L));
        row.add(formatRateText(snapshot.getLastWindowElementsPerSecond()));
        row.add(formatTasksPerMinuteText(snapshot.getLastWindowTasksPerMinute()));
        row.add(String.valueOf(snapshot.getGcCorrelatedPauseCount()));
        row.add(snapshot.isClosed() ? "CLOSED" : "OPEN");

        return row;
    }

    // terminal outcomes live in the outcome-keyed counter map; their values
    // sum to the completed/failed/interrupted task total
    private long fetchTasksDoneCount(
        WorkloadMetricSnapshot snapshot
    ) {
        long tasksDone = 0L;
        Map<String, Long> outcomeCounts = snapshot.getOutcomeCounts();
        List<String> outcomeKeys = new ArrayList<>(outcomeCounts.keySet());

        for (int i = 0; i < outcomeKeys.size(); i++) {
            Long outcomeCount = outcomeCounts.get(outcomeKeys.get(i));

            if (outcomeCount != null)
                tasksDone += outcomeCount;
        }

        return tasksDone;
    }

    private LinkedHashMap<String, Object> buildMemoryPoolRows(
        MemorySample memorySample
    ) {
        LinkedHashMap<String, Object> poolRows = new LinkedHashMap<>();
        List<MemoryPoolSample> memoryPools = memorySample.getMemoryPools();

        for (int i = 0; i < memoryPools.size(); i++) {
            MemoryPoolSample pool = memoryPools.get(i);
            poolRows.put(pool.getName() + " [" + pool.getType() + "]",
                formatBytesText(pool.getUsedBytes()) + " / " + formatBytesText(pool.getMaxBytes()));
        }

        return poolRows;
    }

    private LinkedHashMap<String, Object> buildBufferPoolRows(
        MemorySample memorySample
    ) {
        LinkedHashMap<String, Object> bufferPoolRows = new LinkedHashMap<>();

        for (int i = 0; i < memorySample.getBufferPools().size(); i++) {
            BufferPoolSample pool = memorySample.getBufferPools().get(i);
            bufferPoolRows.put(pool.getName(),
                "count [" + pool.getCount() + "], used [" + formatBytesText(pool.getMemoryUsedBytes()) +
                "], capacity [" + formatBytesText(pool.getTotalCapacityBytes()) + "]");
        }

        return bufferPoolRows;
    }

    // TOOLS
    private boolean checkInteractiveConsoleInstalled() {
        try {
            TerminalModule terminal = ModuleManager.fetchTerminal();
            if (terminal == null)
                return false;

            ConsoleControllerModule consoleController = terminal.fetchConsoleController();
            if (consoleController == null)
                return false;

            return consoleController.fetchConsoleStreamsInstalled();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while checking the interactive console availability.", e);
            return false;
        }
    }

    private String formatBytesText(
        long bytes
    ) {
        if (bytes < 0)
            return "n/a";

        if (bytes >= 1073741824L)
            return String.format(Locale.ROOT, "%.1fG", bytes / 1073741824.0);

        if (bytes >= 1048576L)
            return bytes / 1048576L + "M";

        if (bytes >= 1024L)
            return bytes / 1024L + "K";

        return bytes + "B";
    }

    private String formatRateText(
        double bytesPerSecond
    ) {
        if (bytesPerSecond < 0.0 || Double.isNaN(bytesPerSecond))
            return "n/a";

        if (bytesPerSecond >= 1073741824.0)
            return String.format(Locale.ROOT, "%.1fG/s", bytesPerSecond / 1073741824.0);

        if (bytesPerSecond >= 1048576.0)
            return String.format(Locale.ROOT, "%.1fM/s", bytesPerSecond / 1048576.0);

        if (bytesPerSecond >= 1024.0)
            return String.format(Locale.ROOT, "%.1fK/s", bytesPerSecond / 1024.0);

        return String.format(Locale.ROOT, "%.0fB/s", bytesPerSecond);
    }

    private String formatNanosAsMillisText(
        double nanos,
        boolean available
    ) {
        if (!available || nanos < 0.0 || Double.isNaN(nanos))
            return "n/a";

        return String.format(Locale.ROOT, "%.1f", nanos / 1000000.0);
    }

    private String formatTasksPerMinuteText(
        double tasksPerMinute
    ) {
        if (tasksPerMinute < 0.0 || Double.isNaN(tasksPerMinute))
            return "n/a";

        return String.format(Locale.ROOT, "%.1f", tasksPerMinute);
    }
}
