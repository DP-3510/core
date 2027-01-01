package io.github.dp3510.core.terminal.available_commands.status;
// java
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
// mvn
// own
import io.github.dp3510.core.execution.ExecutionMetricsRegistryModule;
import io.github.dp3510.core.execution.ExecutionWorkerPoolModule;
import io.github.dp3510.core.execution.models.AbandonedRunRecord;
import io.github.dp3510.core.execution.models.ExecutionMetricsSnapshot;
import io.github.dp3510.core.execution.models.ExecutionTimerSnapshot;
import io.github.dp3510.core.execution.spi.WorkerPoolInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionManagerInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionMetricsInt;
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.modules.ExecutionModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.LayerOutput;
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// `$ exe-stats` (EXE-18, NMT-01 registry) — point-in-time SNAPSHOT of the
// execution metrics registry: per-scope series table plus engine-wide
// totals. Reads ExecutionMetricsRegistryModule through the quiet
// ModuleManager.getModule lookup (never the lazy getter — a stats command
// must not construct the engine just to print). Degrades to MISSING/NONE
// rows when the registry or the worker pool is absent, so it renders
// correctly before the first workload ever ran. The "Execution
// configuration" section prints the effective batch-distributor bounds
// latched on the registered ExecutionModule (build-time knobs — a var
// edit takes effect on the next $ rb-modules rebuild); an absent module
// prints the same defaults the distributor itself would fall back to
public class ExecutionStatsCommand implements LxCommandInt {

    // VARIABLES
    private static final int MAX_SCOPE_TABLE_ROWS = 25;

    @Override
    public ProcessingResult<Boolean> processing(
        TerminalCommandInvocation invocation
    ) {
        printStatsSection();

        return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The execution stats were printed.", true);
    }

    // the single interactive-input slot is for commands that read stdin;
    // a stats dump must not occupy it
    @Override
    public boolean fetchInteractiveInput() {
        return false;
    }

    @Override
    public TerminalCommandDocs fetchCommandDocs() {
        return TerminalCommandDocs.of(
            "Status",
            "outputs execution metrics stats.",
            "Prints a point-in-time snapshot of the execution metrics registry: engine-wide deduplicated totals, the effective EXECUTION_MODULE_BATCH_* / EXECUTION_MODULE_ABANDONED_RUNS_MAX configuration bounds, live worker-pool and abandoned-run audit gauges (leaked permit units, tracked abandoned runs, oldest abandon age, observed late outcomes), the requested/acknowledged/unacknowledged cancellation split, plus the per-scope metrics series table. Degrades to MISSING/NONE rows when the engine was never assembled. Every section and table title is styled by the owning layer.",
            null,
            null,
            null
        );
    }

    public void printStatsSection() {
        try {
            printExecutionSection();
            printExecutionConfigurationSection();
            printMetricsSeriesTable();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while printing the execution stats section.", e);
        }
    }

    // "Execution" section: registry state + worker-pool readings + the
    // deduplicated engine totals aggregated across all metric scopes
    private void printExecutionSection() {
        try {
            LinkedHashMap<String, Object> executionRows = new LinkedHashMap<>();
            List<ExecutionMetricsSnapshot> snapshots = fetchMetricsSnapshots();

            executionRows.put("Registry", buildRegistryRows(snapshots.size()));
            executionRows.put("Worker pool", buildWorkerPoolRows());
            executionRows.put("Abandoned audit", buildAbandonedRows());
            executionRows.put("Cancellation", buildCancellationRows());
            executionRows.put("Totals", buildTotalsRows(snapshots));

            Output.printSection(LayerOutput.resolveCommand(this), "Execution", executionRows);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while printing the execution stats section.", e);
        }
    }

    // "Execution configuration" section: the effective batch-distributor
    // bounds latched on the registered ExecutionModule at build time.
    // Absent module or failed lookup falls back to a fresh default
    // instance — the same absent-module-defaults contract
    // BatchDistributionStrategyModule.resolveExecutionModule() uses, so
    // the printed values always match what the next distributor would
    // actually get
    private void printExecutionConfigurationSection() {
        try {
            LinkedHashMap<String, Object> configurationRows = new LinkedHashMap<>();

            ExecutionModule executionModule = resolveExecutionModule();

            configurationRows.put("EXECUTION_MODULE_ARE_SET", executionModule.ARE_SET);
            configurationRows.put("EXECUTION_MODULE_BATCH_QUEUE_CAPACITY", executionModule.EXECUTION_MODULE_BATCH_QUEUE_CAPACITY);
            configurationRows.put("EXECUTION_MODULE_BATCH_OFFER_TIMEOUT_MS", executionModule.EXECUTION_MODULE_BATCH_OFFER_TIMEOUT_MS);
            // b-05 — effective abandoned-run audit bound; -1 = unlimited
            // (operator-accepted unbounded residency), 0 = disabled
            configurationRows.put("EXECUTION_MODULE_ABANDONED_RUNS_MAX", executionModule.EXECUTION_MODULE_ABANDONED_RUNS_MAX);
            // s6 K1 — worker-queue starvation aging step; latched into
            // the PriorityAwareWorkerQueue at pool construction
            configurationRows.put("EXECUTION_MODULE_PRIORITY_AGING_STEP_MILLIS", executionModule.EXECUTION_MODULE_PRIORITY_AGING_STEP_MILLIS);

            Output.printSection(LayerOutput.resolveCommand(this), "Execution configuration", configurationRows);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while printing the execution configuration section.", e);
        }
    }

    private static ExecutionModule resolveExecutionModule() {
        try {
            ExecutionModule registered = ModuleManager.getExecutionModule();

            if (registered != null)
                return registered;

            return new ExecutionModule();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving the execution module for stats; using defaults.", e);
            return new ExecutionModule();
        }
    }

    // the snapshot query API is module-class public on
    // ExecutionMetricsRegistryModule (EXE-12), not part of the frozen
    // LxExecutionMetricsInt contract — resolves the registered engine or
    // an empty list when absent
    private List<ExecutionMetricsSnapshot> fetchMetricsSnapshots() {
        try {
            LxExecutionMetricsInt executionMetrics = ModuleManager.getModule(LxExecutionMetricsInt.class);

            if (!(executionMetrics instanceof ExecutionMetricsRegistryModule))
                return new ArrayList<>();

            ProcessingResult<List<ExecutionMetricsSnapshot>> snapshotsResult =
                ((ExecutionMetricsRegistryModule) executionMetrics).fetchAllMetricsSnapshots();

            if (snapshotsResult == null || !snapshotsResult.getSuccess() || snapshotsResult.getData() == null)
                return new ArrayList<>();

            return snapshotsResult.getData();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching execution metrics snapshots.", e);
            return new ArrayList<>();
        }
    }

    private LinkedHashMap<String, Object> buildRegistryRows(
        int trackedScopes
    ) {
        LinkedHashMap<String, Object> registryRows = new LinkedHashMap<>();

        LxExecutionMetricsInt executionMetrics = ModuleManager.getModule(LxExecutionMetricsInt.class);

        if (!(executionMetrics instanceof ExecutionMetricsRegistryModule)) {
            registryRows.put("REGISTRY", "MISSING");
            return registryRows;
        }

        ExecutionMetricsRegistryModule metricsRegistry = (ExecutionMetricsRegistryModule) executionMetrics;

        registryRows.put("REGISTRY", metricsRegistry.isMetricsEnabled() ? "ACTIVE" : "INACTIVE");
        registryRows.put("METRICS_ENABLED", metricsRegistry.isMetricsEnabled());
        registryRows.put("METRICS_LOG_INTERVAL_MS", metricsRegistry.getMetricsLogIntervalMs());
        registryRows.put("TRACKED_SCOPES", trackedScopes);

        return registryRows;
    }

    private LinkedHashMap<String, Object> buildWorkerPoolRows() {
        LinkedHashMap<String, Object> poolRows = new LinkedHashMap<>();

        WorkerPoolInt workerPool = ModuleManager.getModule(WorkerPoolInt.class);

        if (workerPool == null) {
            poolRows.put("STATE", "MISSING");
            // s5/s6 delay counters degrade the same way — no pool, no
            // delay accounting to report
            poolRows.put("ADAPTIVE_DELAYED_TASKS", "MISSING");
            poolRows.put("ADAPTIVE_DELAY_NANOS", "MISSING");
            return poolRows;
        }

        ProcessingResult<Boolean> shutdownResult = workerPool.isShutdown();
        boolean shutdown = shutdownResult != null && shutdownResult.getSuccess() && Boolean.TRUE.equals(shutdownResult.getData());

        poolRows.put("STATE", shutdown ? "SHUTDOWN" : "ACTIVE");

        ProcessingResult<Integer> activeWorkersResult = workerPool.getActiveWorkerCount();
        poolRows.put("ACTIVE_WORKERS",
            activeWorkersResult != null && activeWorkersResult.getSuccess() && activeWorkersResult.getData() != null ?
                activeWorkersResult.getData() : "n/a");

        ProcessingResult<Integer> queuedResult = workerPool.getQueuedCount();
        poolRows.put("QUEUED_TASKS",
            queuedResult != null && queuedResult.getSuccess() && queuedResult.getData() != null ?
                queuedResult.getData() : "n/a");

        // b-05 — leaked-permit gauges are concrete-engine readings; a
        // foreign WorkerPoolInt simply has no such accounting
        ExecutionWorkerPoolModule enginePool = workerPool instanceof ExecutionWorkerPoolModule
            ? (ExecutionWorkerPoolModule) workerPool : null;

        if (enginePool != null) {
            poolRows.put("LEAKED_PERMIT_UNITS", enginePool.getLeakedPermitUnits());
            poolRows.put("ABANDONED_OWNERS", enginePool.getTrackedAbandonedOwnerCount());
        }

        // adaptive-policy-targets s5/s6 — SCHEDULING_DELAY observability
        // counters (delayed-task count + summed delay wall-clock nanos);
        // absent pool or a foreign WorkerPoolInt degrades to MISSING,
        // same style as the LEAKED_PERMIT_UNITS rows above
        poolRows.put("ADAPTIVE_DELAYED_TASKS",
            enginePool != null ? enginePool.fetchAdaptiveDelayedTaskCount() : "MISSING");
        poolRows.put("ADAPTIVE_DELAY_NANOS",
            enginePool != null ? enginePool.fetchAdaptiveDelayNanos() : "MISSING");

        return poolRows;
    }

    // b-05 "Abandoned audit" rows — live abandoned-run registry readings:
    // record count, total declared open worker-bound slots, observed
    // late task outcomes so far, and runs whose zombies are fully
    // observed complete. The manager is resolved QUIETLY through
    // ModuleManager.getModule — never getExecutionManager(), which
    // would construct the whole engine just to print stats; a missing
    // manager or a foreign LxExecutionManagerInt (default fetchAbandonedRuns
    // returns an empty list) degrades to NONE
    private LinkedHashMap<String, Object> buildAbandonedRows() {
        LinkedHashMap<String, Object> abandonedRows = new LinkedHashMap<>();

        LxExecutionManagerInt executionManager = ModuleManager.getModule(LxExecutionManagerInt.class);

        if (executionManager == null) {
            abandonedRows.put("RUNS", "NONE");
            return abandonedRows;
        }

        ProcessingResult<java.util.List<AbandonedRunRecord>> abandonedResult = executionManager.fetchAbandonedRuns();

        if (abandonedResult == null || !abandonedResult.getSuccess() || abandonedResult.getData() == null) {
            abandonedRows.put("RUNS", "n/a");
            return abandonedRows;
        }

        java.util.List<AbandonedRunRecord> records = abandonedResult.getData();
        long declaredOpenSlots = 0;
        long lateArrivals = 0;
        long workerCompleteRuns = 0;
        long oldestAbandonAgeMillis = 0;
        long nowNanos = System.nanoTime();

        for (int i = 0; i < records.size(); i++) {
            AbandonedRunRecord record = records.get(i);

            if (record == null)
                continue;

            declaredOpenSlots += record.getDeclaredOpenTaskSlots();
            lateArrivals += record.getLateArrivalCount();

            if (record.isWorkerObservedComplete())
                workerCompleteRuns++;

            // b-06 — oldest abandon age: how long the longest-tracked
            // zombie has been declared terminal-but-unverified
            if (record.getAbandonedAtNanos() > 0L) {
                long ageMillis = java.util.concurrent.TimeUnit.NANOSECONDS.toMillis(nowNanos - record.getAbandonedAtNanos());

                if (ageMillis > oldestAbandonAgeMillis)
                    oldestAbandonAgeMillis = ageMillis;
            }
        }

        abandonedRows.put("RUNS", records.size());
        abandonedRows.put("DECLARED_OPEN_SLOTS", declaredOpenSlots);
        abandonedRows.put("LATE_OUTCOMES_OBSERVED", lateArrivals);
        abandonedRows.put("WORKER_OBSERVED_COMPLETE", workerCompleteRuns);
        abandonedRows.put("OLDEST_ABANDON_AGE_MS", records.isEmpty() ? "NONE" : oldestAbandonAgeMillis);

        return abandonedRows;
    }

    // b-06 "Cancellation" rows — requested/acknowledged split read off
    // fetchWorkloadStates snapshots: CANCEL_UNACKNOWLEDGED counts runs
    // whose cancel was requested but never observed through an engine
    // checkpoint (STOP_REQUESTED stragglers, foreign-token runs, workers
    // parked before their first checkpoint). The manager is resolved
    // QUIETLY through ModuleManager.getModule — never
    // getExecutionManager(), which would construct the engine just to
    // print stats; a missing manager or a foreign
    // LxExecutionManagerInt degrades to NONE
    private LinkedHashMap<String, Object> buildCancellationRows() {
        LinkedHashMap<String, Object> cancellationRows = new LinkedHashMap<>();

        LxExecutionManagerInt executionManager = ModuleManager.getModule(LxExecutionManagerInt.class);

        if (executionManager == null) {
            cancellationRows.put("RUNS", "NONE");
            return cancellationRows;
        }

        ProcessingResult<List<io.github.dp3510.core.execution.models.WorkloadStateSnapshot>> statesResult = executionManager.fetchWorkloadStates();

        if (statesResult == null || !statesResult.getSuccess() || statesResult.getData() == null) {
            cancellationRows.put("RUNS", "n/a");
            return cancellationRows;
        }

        long requested = 0;
        long acknowledged = 0;
        long unacknowledged = 0;

        for (int i = 0; i < statesResult.getData().size(); i++) {
            io.github.dp3510.core.execution.models.WorkloadStateSnapshot snapshot = statesResult.getData().get(i);

            if (snapshot == null || snapshot.getCancelRequestedAtNanos() <= 0L)
                continue;

            requested++;

            if (snapshot.getCancelAcknowledgedAtNanos() > 0L)
                acknowledged++;
            else
                unacknowledged++;
        }

        cancellationRows.put("REQUESTED", requested);
        cancellationRows.put("ACKNOWLEDGED", acknowledged);
        cancellationRows.put("UNACKNOWLEDGED", unacknowledged);

        return cancellationRows;
    }

    // engine-wide totals — task counters/timers are recorded on BOTH task
    // scope and workload scope (see recordTaskCompletion), so task-side
    // figures are summed over task scopes only (scope key contains the
    // "/" task separator) and workload-side figures over the remaining
    // scopes; this mirrors the dedup rule of the registry file line
    private LinkedHashMap<String, Object> buildTotalsRows(
        List<ExecutionMetricsSnapshot> snapshots
    ) {
        LinkedHashMap<String, Object> totalsRows = new LinkedHashMap<>();

        if (snapshots == null || snapshots.isEmpty()) {
            totalsRows.put("RUNS", "NONE");
            return totalsRows;
        }

        long tasksTotal = 0;
        long tasksCompleted = 0;
        long tasksFailed = 0;
        long tasksCancelled = 0;
        long tasksTerminated = 0;
        long workloadsTotal = 0;
        long workloadsCompleted = 0;
        long workloadsFailed = 0;
        long workloadsCancelled = 0;
        long workloadsTerminated = 0;
        long itemsProcessed = 0;
        long taskDurationNanos = 0;
        long workloadDurationNanos = 0;

        for (int i = 0; i < snapshots.size(); i++) {
            ExecutionMetricsSnapshot snapshot = snapshots.get(i);

            if (snapshot == null || snapshot.getScopeKey() == null)
                continue;

            Map<String, Long> counters = snapshot.getCounters();
            Map<String, ExecutionTimerSnapshot> timers = snapshot.getTimers();
            boolean isTaskScope = snapshot.getScopeKey().indexOf('/') >= 0;

            if (isTaskScope) {
                tasksTotal += fetchCounterValue(counters, ExecutionMetricsRegistryModule.METRIC_TASKS_TOTAL);
                tasksCompleted += fetchCounterValue(counters, "tasks.completed");
                tasksFailed += fetchCounterValue(counters, "tasks.failed");
                tasksCancelled += fetchCounterValue(counters, "tasks.cancelled");
                tasksTerminated += fetchCounterValue(counters, "tasks.terminated");
                itemsProcessed += fetchCounterValue(counters, ExecutionMetricsRegistryModule.METRIC_ITEMS_PROCESSED);
                taskDurationNanos += fetchTimerTotalNanos(timers, ExecutionMetricsRegistryModule.METRIC_TASK_DURATION_NANOS);
            }
            else {
                workloadsTotal += fetchCounterValue(counters, ExecutionMetricsRegistryModule.METRIC_WORKLOADS_TOTAL);
                workloadsCompleted += fetchCounterValue(counters, "workloads.completed");
                workloadsFailed += fetchCounterValue(counters, "workloads.failed");
                workloadsCancelled += fetchCounterValue(counters, "workloads.cancelled");
                workloadsTerminated += fetchCounterValue(counters, "workloads.terminated");
                workloadDurationNanos += fetchTimerTotalNanos(timers, ExecutionMetricsRegistryModule.METRIC_WORKLOAD_DURATION_NANOS);
            }
        }

        totalsRows.put("TASKS_TOTAL", tasksTotal);
        totalsRows.put("TASKS_COMPLETED", tasksCompleted);
        totalsRows.put("TASKS_FAILED", tasksFailed);
        totalsRows.put("TASKS_CANCELLED", tasksCancelled);
        totalsRows.put("TASKS_TERMINATED", tasksTerminated);
        totalsRows.put("WORKLOADS_TOTAL", workloadsTotal);
        totalsRows.put("WORKLOADS_COMPLETED", workloadsCompleted);
        totalsRows.put("WORKLOADS_FAILED", workloadsFailed);
        totalsRows.put("WORKLOADS_CANCELLED", workloadsCancelled);
        totalsRows.put("WORKLOADS_TERMINATED", workloadsTerminated);
        totalsRows.put("ITEMS_PROCESSED", itemsProcessed);
        totalsRows.put("TASK_DURATION_TOTAL_MS", nanosToMillisText(taskDurationNanos));
        totalsRows.put("WORKLOAD_DURATION_TOTAL_MS", nanosToMillisText(workloadDurationNanos));

        double throughput = taskDurationNanos > 0 ? itemsProcessed * 1_000_000_000.0 / taskDurationNanos : 0.0;
        totalsRows.put("THROUGHPUT_ITEMS_PER_SECOND", String.format(Locale.ROOT, "%.2f", throughput));

        return totalsRows;
    }

    // per-scope metrics series table; a missing/empty registry degrades to
    // a one-row section instead of an empty table
    private void printMetricsSeriesTable() {
        try {
            LxExecutionMetricsInt executionMetrics = ModuleManager.getModule(LxExecutionMetricsInt.class);
            List<ExecutionMetricsSnapshot> snapshots = fetchMetricsSnapshots();

            if (!(executionMetrics instanceof ExecutionMetricsRegistryModule) || snapshots.isEmpty()) {
                LinkedHashMap<String, Object> unavailableRows = new LinkedHashMap<>();
                unavailableRows.put("SERIES", "NONE");
                Output.printSection(LayerOutput.resolveCommand(this), "Metrics series", unavailableRows);
                return;
            }

            ArrayList<String> headers = new ArrayList<>();
            headers.add("SCOPE");
            headers.add("RUNS");
            headers.add("ITEMS");
            headers.add("TOTAL_DURATION_MS");
            headers.add("ITEMS_PER_SEC");
            headers.add("TASKS");
            headers.add("WORKLOADS");
            headers.add("TIMERS");
            headers.add("GAUGES");

            ArrayList<ArrayList<String>> rows = new ArrayList<>();
            int rowCount = Math.min(snapshots.size(), MAX_SCOPE_TABLE_ROWS);

            for (int i = 0; i < rowCount; i++)
                rows.add(buildScopeRow(snapshots.get(i)));

            if (snapshots.size() > rowCount) {
                ArrayList<String> truncatedRow = new ArrayList<>();
                truncatedRow.add("...");
                for (int i = 1; i < headers.size(); i++)
                    truncatedRow.add("");
                truncatedRow.set(headers.size() - 1, "+" + (snapshots.size() - rowCount) + " more");
                rows.add(truncatedRow);
            }

            Output.printTable(LayerOutput.resolveCommand(this), "Metrics series", headers, rows);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while printing the execution metrics series table.", e);
        }
    }

    private ArrayList<String> buildScopeRow(
        ExecutionMetricsSnapshot snapshot
    ) {
        ArrayList<String> row = new ArrayList<>();

        if (snapshot == null) {
            for (int i = 0; i < 9; i++)
                row.add("-");
            return row;
        }

        row.add(snapshot.getScopeKey());
        row.add(String.valueOf(snapshot.getRunsRecorded()));
        row.add(String.valueOf(snapshot.getItemsProcessedTotal()));
        row.add(nanosToMillisText(snapshot.getTotalDurationNanos()));
        row.add(String.format(Locale.ROOT, "%.2f", snapshot.getThroughputItemsPerSecond()));
        row.add(String.valueOf(fetchCounterValue(snapshot.getCounters(), ExecutionMetricsRegistryModule.METRIC_TASKS_TOTAL)));
        row.add(String.valueOf(fetchCounterValue(snapshot.getCounters(), ExecutionMetricsRegistryModule.METRIC_WORKLOADS_TOTAL)));
        row.add(String.valueOf(snapshot.getTimers().size()));
        row.add(String.valueOf(snapshot.getGauges().size()));

        return row;
    }

    // TOOLS — null-safe snapshot lookups; absent metric = 0 / no timer
    private static long fetchCounterValue(
        Map<String, Long> counters,
        String metricName
    ) {
        if (counters == null)
            return 0;

        Long value = counters.get(metricName);

        return value == null ? 0 : value;
    }

    private static long fetchTimerTotalNanos(
        Map<String, ExecutionTimerSnapshot> timers,
        String metricName
    ) {
        if (timers == null)
            return 0;

        ExecutionTimerSnapshot timer = timers.get(metricName);

        return timer == null ? 0 : timer.getTotalNanos();
    }

    private static String nanosToMillisText(
        long nanos
    ) {
        return String.valueOf(Math.max(0L, nanos) / 1_000_000L);
    }
}
