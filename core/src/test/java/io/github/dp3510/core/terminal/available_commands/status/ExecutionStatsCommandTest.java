package io.github.dp3510.core.terminal.available_commands.status;
// java
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
// core
// sdk
// own
import io.github.dp3510.core.execution.ExecutionMetricsRegistryModule;
import io.github.dp3510.core.execution.models.TaskRun;
import io.github.dp3510.core.execution.models.TaskRunOutcome;
import io.github.dp3510.core.execution.models.WorkloadOutcome;
import io.github.dp3510.core.execution.models.WorkloadRun;
import io.github.dp3510.core.execution.models.WorkloadRunResult;
import io.github.dp3510.core.execution.spi.WorkerPoolInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionManagerInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionMetricsInt;
import io.github.dp3510.core.interfaces.configuration.LxTaskConfigurationInt;
import io.github.dp3510.core.interfaces.execution.LxTaskInt;
import io.github.dp3510.core.interfaces.configuration.LxWorkloadConfigurationInt;
import io.github.dp3510.core.interfaces.execution.LxWorkloadInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.execution.models.ExecutionFailurePolicy;
import io.github.dp3510.core.modules.ExecutionModule;
import io.github.dp3510.core.terminal.TerminalModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public class ExecutionStatsCommandTest {

    private final LxExecutionMetricsInt originalExecutionMetrics = ModuleManager.getModule(LxExecutionMetricsInt.class);
    private final LxExecutionManagerInt originalExecutionManager = ModuleManager.getModule(LxExecutionManagerInt.class);
    private final WorkerPoolInt originalWorkerPool = ModuleManager.getModule(WorkerPoolInt.class);
    private final ExecutionModule originalExecutionModule = ModuleManager.getExecutionModule();

    @AfterEach
    public void restoreRuntimeState() {
        restoreTyped(LxExecutionMetricsInt.class, this.originalExecutionMetrics);
        restoreTyped(LxExecutionManagerInt.class, this.originalExecutionManager);
        restoreTyped(WorkerPoolInt.class, this.originalWorkerPool);
        restoreTyped(ExecutionModule.class, this.originalExecutionModule);
    }

    private <T> void restoreTyped(
        Class<T> type,
        T module
    ) {
        if (module == null)
            ModuleManager.removeModule(type);
        else
            ModuleManager.getModuleRegistry().storeModule(type, module);
    }

    // SUPPORT
    private String runWithCapturedOutput(
        Runnable commandRun
    ) {
        PrintStream realOut = System.out;
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();

        try {
            System.setOut(new PrintStream(outputCapture));
            commandRun.run();
        }
        finally {
            System.setOut(realOut);
        }

        return outputCapture.toString(StandardCharsets.UTF_8);
    }

    private static LxTaskInt fakeTask(
        String taskId
    ) {
        return new LxTaskInt() {
            @Override
            public String getTaskId() { return taskId; }

            @Override
            public LxTaskConfigurationInt getConfiguration() { return null; }

            @Override
            public ProcessingResult<Boolean> validate() {
                return ProcessingResult.success(true);
            }
        };
    }

    private static LxWorkloadInt fakeWorkload(
        String workloadId
    ) {
        return new LxWorkloadInt() {
            @Override
            public String getWorkloadId() { return workloadId; }

            @Override
            public String getWorkloadName() { return workloadId; }

            @Override
            public ProcessingResult<List<LxTaskInt>> fetchTasks() {
                return ProcessingResult.success(List.of());
            }

            @Override
            public LxWorkloadConfigurationInt getConfiguration() { return null; }

            @Override
            public ProcessingResult<Boolean> validate() {
                return ProcessingResult.success(true);
            }
        };
    }

    // TESTS
    @Test
    public void testCommandContractDeclaresNonInteractiveDocs() {
        ExecutionStatsCommand command = new ExecutionStatsCommand();

        assertFalse(command.fetchInteractiveInput());
        assertNotNull(command.fetchCommandDocs());
        assertEquals("outputs execution metrics stats.", command.fetchCommandDocs().fetchShortDescription());
        assertEquals("Status", command.fetchCommandDocs().fetchGroup());
        assertTrue(command.fetchCommandDocs().fetchArgs().isEmpty());
    }

    @Test
    public void testExecutionCommandsAreRegistered() {
        TerminalModule terminal = new TerminalModule();

        assertTrue(terminal.fetchCommand("$ exe-stats") instanceof ExecutionStatsCommand);
        assertTrue(terminal.fetchCommand("$ exe-status") instanceof ExecutionStatusCommand);
    }

    @Test
    public void testProcessingPrintsSectionsWithoutEngines() {
        ModuleManager.removeModule(LxExecutionMetricsInt.class);
        ModuleManager.removeModule(LxExecutionManagerInt.class);
        ModuleManager.removeModule(WorkerPoolInt.class);

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new ExecutionStatsCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        // graceful empty-state rendering: no NPE, MISSING/NONE rows
        assertTrue(output.contains("=== Execution"));
        assertTrue(output.contains("MISSING"));
        assertTrue(output.contains("Metrics series"));
        assertTrue(output.contains("NONE"));
    }

    @Test
    public void testProcessingShowsRecordedMetrics() {
        ExecutionMetricsRegistryModule registry = new ExecutionMetricsRegistryModule();
        ModuleManager.getModuleRegistry().storeModule(LxExecutionMetricsInt.class, registry);

        WorkloadRun workloadRun = new WorkloadRun("run-alpha", fakeWorkload("wl-alpha"));
        TaskRun taskRun = new TaskRun("task-run-1", 0, fakeTask("task-0"), workloadRun);

        assertTrue(registry.recordTaskCompletion(taskRun, TaskRunOutcome.COMPLETED, 1_000_000L, 500L).getSuccess());
        assertTrue(registry.recordTaskCompletion(taskRun, TaskRunOutcome.FAILED, 2_000_000L, 250L).getSuccess());
        assertTrue(registry.recordWorkloadCompletion(new WorkloadRunResult(
            "run-alpha", "wl-alpha", WorkloadOutcome.COMPLETED,
            5_000_000L, 2, 1, 1, 0, 750L, null
        )).getSuccess());

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new ExecutionStatsCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        // registry state + totals
        assertTrue(output.contains("=== Execution"));
        assertTrue(output.contains("ACTIVE"));
        assertTrue(output.contains("TRACKED_SCOPES"));
        assertTrue(output.contains("TASKS_TOTAL"));
        assertTrue(output.contains("WORKLOADS_COMPLETED"));
        assertTrue(output.contains("ITEMS_PROCESSED"));

        // per-scope series table rows (task scope + workload scope)
        assertTrue(output.contains("=== Metrics series"));
        assertTrue(output.contains("run-alpha/task-run-1"));
        assertTrue(output.contains("run-alpha"));
        assertTrue(output.contains("ITEMS_PER_SEC"));
    }

    @Test
    public void testProcessingPrintsBatchConfigurationDefaultsWithoutModule() {
        ModuleManager.removeModule(ExecutionModule.class);

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new ExecutionStatsCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        // absent ExecutionModule -> the same defaults the batch
        // distributor itself falls back to (absent-module-defaults contract)
        assertTrue(output.contains("=== Execution configuration"));
        assertTrue(output.contains("EXECUTION_MODULE_ARE_SET"));
        assertTrue(output.contains("EXECUTION_MODULE_BATCH_QUEUE_CAPACITY"));
        assertTrue(output.contains("EXECUTION_MODULE_BATCH_OFFER_TIMEOUT_MS"));
        assertTrue(output.contains("EXECUTION_MODULE_PRIORITY_AGING_STEP_MILLIS"));
        assertTrue(output.contains("1024"));
        assertTrue(output.contains("30000"));
        assertTrue(output.contains("500"));
    }

    @Test
    public void testProcessingPrintsConfiguredBatchBounds() {
        ExecutionModule configured = new ExecutionModule(
            true,                       // EXECUTION_MODULE_ENABLED
            8,                          // EXECUTION_MODULE_MAX_CONCURRENCY
            8,                          // EXECUTION_MODULE_MAX_WORKLOADS
            4,                          // EXECUTION_MODULE_MAX_PARALLEL_TASKS_PER_WORKLOAD
            -1L,                        // EXECUTION_MODULE_MAX_CYCLES
            1024,                       // EXECUTION_MODULE_QUEUE_CAPACITY
            5000L,                      // EXECUTION_MODULE_SHUTDOWN_DRAIN_MS
            ExecutionFailurePolicy.FAIL_FAST.ordinal(),

            true,                       // EXECUTION_MODULE_CANCELLATION_ENABLED
            0L,                         // EXECUTION_MODULE_CANCELLATION_ABANDON_TIMEOUT_MS
            250L,                       // EXECUTION_MODULE_ACTIVITY_WATCH_INTERVAL_MS
            true,                       // EXECUTION_MODULE_METRICS_ENABLED
            60000L,                     // EXECUTION_MODULE_METRICS_LOG_INTERVAL_MS
            false,                      // EXECUTION_MODULE_PERMIT_WAIT_ENABLED
            30000L,                     // EXECUTION_MODULE_PERMIT_WAIT_MILLIS
            777,                        // EXECUTION_MODULE_BATCH_QUEUE_CAPACITY
            1234L,                      // EXECUTION_MODULE_BATCH_OFFER_TIMEOUT_MS
            555,                        // EXECUTION_MODULE_ABANDONED_RUNS_MAX
            250L                        // EXECUTION_MODULE_PRIORITY_AGING_STEP_MILLIS (s6)
        );
        ModuleManager.setExecutionModule(configured);

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new ExecutionStatsCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        // the latched build-time values are printed verbatim — an env edit
        // only reaches this output after a $ rb-modules rebuild
        assertTrue(output.contains("=== Execution configuration"));
        assertTrue(output.contains("777"));
        assertTrue(output.contains("1234"));
        assertTrue(output.contains("250"));
    }

    @Test
    public void testProcessingPrintsAdaptiveDelayCounterRows() {
        // s5/s6 — the SCHEDULING_DELAY observability counters render as
        // MISSING rows when no worker pool is registered (same
        // degradation style as the other pool readings)
        ModuleManager.removeModule(WorkerPoolInt.class);

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new ExecutionStatsCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertTrue(output.contains("ADAPTIVE_DELAYED_TASKS"));
        assertTrue(output.contains("ADAPTIVE_DELAY_NANOS"));
        assertTrue(output.contains("MISSING"));
    }
}
