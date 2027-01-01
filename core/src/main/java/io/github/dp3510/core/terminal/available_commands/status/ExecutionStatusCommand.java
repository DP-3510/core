package io.github.dp3510.core.terminal.available_commands.status;
// java
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
// mvn
// own
import io.github.dp3510.core.execution.ExecutionManagerModule;
import io.github.dp3510.core.execution.models.WorkloadStateSnapshot;
import io.github.dp3510.core.execution.spi.WorkerPoolInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionManagerInt;
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.LayerOutput;
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// `$ exe-status` (EXE-18, NMT-01 registry) — LIVE execution state: engine
// manager readings (registered/active runs, shutdown hook) + worker pool
// counters + one row per currently tracked workload run from
// LxExecutionManagerInt.fetchWorkloadStates(). Reads the manager through
// the quiet ModuleManager.getModule lookup — never the lazy
// getExecutionManager() getter, which would construct the whole engine
// just to print status. Degrades to MISSING/NONE rows when the engine was
// never assembled
public class ExecutionStatusCommand implements LxCommandInt {

    // VARIABLES
    private static final int MAX_RUN_TABLE_ROWS = 50;

    @Override
    public ProcessingResult<Boolean> processing(
        TerminalCommandInvocation invocation
    ) {
        printStatusSection();

        return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The execution status was printed.", true);
    }

    // the single interactive-input slot is for commands that read stdin;
    // a status dump must not occupy it
    @Override
    public boolean fetchInteractiveInput() {
        return false;
    }

    @Override
    public TerminalCommandDocs fetchCommandDocs() {
        return TerminalCommandDocs.of(
            "Status",
            "outputs live execution workload states.",
            "Prints live execution state: manager and worker-pool counters plus one row per currently tracked workload run. Every section and table title is styled by the owning layer.",
            null,
            null,
            null
        );
    }

    public void printStatusSection() {
        try {
            printExecutionSection();
            printWorkloadRunsTable();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while printing the execution status section.", e);
        }
    }

    // "Execution" section: manager + worker-pool live readings
    private void printExecutionSection() {
        try {
            LinkedHashMap<String, Object> executionRows = new LinkedHashMap<>();

            executionRows.put("Manager", buildManagerRows());
            executionRows.put("Worker pool", buildWorkerPoolRows());

            Output.printSection(LayerOutput.resolveCommand(this), "Execution", executionRows);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while printing the execution status section.", e);
        }
    }

    private LinkedHashMap<String, Object> buildManagerRows() {
        LinkedHashMap<String, Object> managerRows = new LinkedHashMap<>();

        LxExecutionManagerInt executionManager = ModuleManager.getModule(LxExecutionManagerInt.class);

        if (executionManager == null) {
            managerRows.put("MANAGER", "MISSING");
            return managerRows;
        }

        managerRows.put("MANAGER", "ACTIVE");

        // the diagnostic counters are class-public on ExecutionManagerModule
        // (EXE-11/EXE-13), not part of the LxExecutionManagerInt contract
        if (executionManager instanceof ExecutionManagerModule) {
            ExecutionManagerModule managerModule = (ExecutionManagerModule) executionManager;
            managerRows.put("REGISTERED_WORKLOADS", managerModule.getRegisteredWorkloadCount());
            managerRows.put("ACTIVE_RUNS", managerModule.getActiveRunCount());
            managerRows.put("SHUTDOWN_HOOK", managerModule.isShutdownHookRegistered());
        }
        else {
            managerRows.put("REGISTERED_WORKLOADS", "n/a");
            managerRows.put("ACTIVE_RUNS", fetchWorkloadStates().size());
            managerRows.put("SHUTDOWN_HOOK", "n/a");
        }

        return managerRows;
    }

    private LinkedHashMap<String, Object> buildWorkerPoolRows() {
        LinkedHashMap<String, Object> poolRows = new LinkedHashMap<>();

        WorkerPoolInt workerPool = ModuleManager.getModule(WorkerPoolInt.class);

        if (workerPool == null) {
            poolRows.put("STATE", "MISSING");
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

        return poolRows;
    }

    // live workload-run table from fetchWorkloadStates(); snapshots arrive
    // in map order so they are sorted by run id for deterministic output.
    // Ages derive from System.nanoTime() timestamps (LifecycleController
    // stamps createdAtNanos/stateChangedAtNanos with nanoTime)
    private void printWorkloadRunsTable() {
        try {
            LxExecutionManagerInt executionManager = ModuleManager.getModule(LxExecutionManagerInt.class);

            if (executionManager == null) {
                LinkedHashMap<String, Object> unavailableRows = new LinkedHashMap<>();
                unavailableRows.put("RUNS", "UNAVAILABLE");
                Output.printSection(LayerOutput.resolveCommand(this), "Workload runs", unavailableRows);
                return;
            }

            List<WorkloadStateSnapshot> snapshots = fetchWorkloadStates();

            if (snapshots == null || snapshots.isEmpty()) {
                LinkedHashMap<String, Object> emptyRows = new LinkedHashMap<>();
                emptyRows.put("RUNS", "NONE");
                Output.printSection(LayerOutput.resolveCommand(this), "Workload runs", emptyRows);
                return;
            }

            ArrayList<String> headers = new ArrayList<>();
            headers.add("RUN_ID");
            headers.add("STATE");
            headers.add("REASON");
            headers.add("AGE_MS");
            headers.add("STATE_AGE_MS");
            headers.add("TERMINAL");

            ArrayList<ArrayList<String>> rows = new ArrayList<>();
            int rowCount = Math.min(snapshots.size(), MAX_RUN_TABLE_ROWS);

            for (int i = 0; i < rowCount; i++)
                rows.add(buildRunRow(snapshots.get(i)));

            if (snapshots.size() > rowCount) {
                ArrayList<String> truncatedRow = new ArrayList<>();
                truncatedRow.add("...");
                for (int i = 1; i < headers.size(); i++)
                    truncatedRow.add("");
                truncatedRow.set(headers.size() - 1, "+" + (snapshots.size() - rowCount) + " more");
                rows.add(truncatedRow);
            }

            Output.printTable(LayerOutput.resolveCommand(this), "Workload runs", headers, rows);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while printing the workload runs table.", e);
        }
    }

    private List<WorkloadStateSnapshot> fetchWorkloadStates() {
        try {
            LxExecutionManagerInt executionManager = ModuleManager.getModule(LxExecutionManagerInt.class);

            if (executionManager == null)
                return new ArrayList<>();

            ProcessingResult<List<WorkloadStateSnapshot>> statesResult = executionManager.fetchWorkloadStates();

            if (statesResult == null || !statesResult.getSuccess() || statesResult.getData() == null)
                return new ArrayList<>();

            List<WorkloadStateSnapshot> snapshots = new ArrayList<>(statesResult.getData());
            Collections.sort(snapshots, new SnapshotRunIdComparator());

            return snapshots;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching workload states.", e);
            return new ArrayList<>();
        }
    }

    private ArrayList<String> buildRunRow(
        WorkloadStateSnapshot snapshot
    ) {
        ArrayList<String> row = new ArrayList<>();

        if (snapshot == null) {
            for (int i = 0; i < 6; i++)
                row.add("-");
            return row;
        }

        long nowNanos = System.nanoTime();

        row.add(snapshot.getRunId());
        row.add(snapshot.getState() == null ? "n/a" : snapshot.getState().name());
        row.add(snapshot.getReason() == null || snapshot.getReason().isEmpty() ? "-" : snapshot.getReason());
        row.add(String.valueOf(Math.max(0L, nowNanos - snapshot.getCreatedAtNanos()) / 1_000_000L));
        row.add(String.valueOf(Math.max(0L, nowNanos - snapshot.getStateChangedAtNanos()) / 1_000_000L));
        row.add(snapshot.isTerminal() ? "YES" : "NO");

        return row;
    }

    // deterministic run-id ordering for the live-runs table
    private static final class SnapshotRunIdComparator implements Comparator<WorkloadStateSnapshot> {
        @Override
        public int compare(
            WorkloadStateSnapshot left,
            WorkloadStateSnapshot right
        ) {
            String leftId = left == null || left.getRunId() == null ? "" : left.getRunId();
            String rightId = right == null || right.getRunId() == null ? "" : right.getRunId();

            return leftId.compareTo(rightId);
        }
    }
}
