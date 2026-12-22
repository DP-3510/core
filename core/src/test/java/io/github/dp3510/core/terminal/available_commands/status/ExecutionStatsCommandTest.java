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
import io.github.dp3510.core.terminal.TerminalModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public class ExecutionStatsCommandTest {

    private final LxExecutionMetricsInt originalExecutionMetrics = ModuleManager.getModule(LxExecutionMetricsInt.class);
    private final LxExecutionManagerInt originalExecutionManager = ModuleManager.getModule(LxExecutionManagerInt.class);
    private final WorkerPoolInt originalWorkerPool = ModuleManager.getModule(WorkerPoolInt.class);

    @AfterEach
    public void restoreRuntimeState() {
        restoreTyped(LxExecutionMetricsInt.class, this.originalExecutionMetrics);
        restoreTyped(LxExecutionManagerInt.class, this.originalExecutionManager);
        restoreTyped(WorkerPoolInt.class, this.originalWorkerPool);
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
}
