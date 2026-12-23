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
import io.github.dp3510.core.execution.ExecutionManagerModule;
import io.github.dp3510.core.execution.spi.WorkerPoolInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionManagerInt;
import io.github.dp3510.core.interfaces.execution.LxTaskInt;
import io.github.dp3510.core.interfaces.configuration.LxWorkloadConfigurationInt;
import io.github.dp3510.core.interfaces.execution.LxWorkloadInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public class ExecutionStatusCommandTest {

    private final LxExecutionManagerInt originalExecutionManager = ModuleManager.getModule(LxExecutionManagerInt.class);
    private final WorkerPoolInt originalWorkerPool = ModuleManager.getModule(WorkerPoolInt.class);

    @AfterEach
    public void restoreRuntimeState() {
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
        ExecutionStatusCommand command = new ExecutionStatusCommand();

        assertFalse(command.fetchInteractiveInput());
        assertNotNull(command.fetchCommandDocs());
        assertEquals("outputs live execution workload states.", command.fetchCommandDocs().fetchShortDescription());
        assertEquals("Status", command.fetchCommandDocs().fetchGroup());
        assertTrue(command.fetchCommandDocs().fetchArgs().isEmpty());
    }

    @Test
    public void testProcessingPrintsSectionsWithoutEngine() {
        ModuleManager.removeModule(LxExecutionManagerInt.class);
        ModuleManager.removeModule(WorkerPoolInt.class);

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new ExecutionStatusCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        // graceful empty-state rendering: no NPE, MISSING/UNAVAILABLE rows
        assertTrue(output.contains("=== Execution"));
        assertTrue(output.contains("MISSING"));
        assertTrue(output.contains("Workload runs"));
        assertTrue(output.contains("UNAVAILABLE"));
    }

    @Test
    public void testProcessingShowsManagerAndEmptyRuns() {
        // registration-only manager: null engine deps are never touched by
        // registerWorkload/fetchWorkloadStates (run orchestration is what
        // needs the pool/scheduler/resolver)
        ExecutionManagerModule manager = new ExecutionManagerModule(null, null, null, null);
        ModuleManager.getModuleRegistry().storeModule(LxExecutionManagerInt.class, manager);

        assertTrue(manager.registerWorkload(fakeWorkload("wl-status")).getSuccess());

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new ExecutionStatusCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertTrue(output.contains("=== Execution"));
        assertTrue(output.contains("ACTIVE"));
        assertTrue(output.contains("REGISTERED_WORKLOADS"));
        assertTrue(output.contains("ACTIVE_RUNS"));
        assertTrue(output.contains("Workload runs"));
        // no runs were ever dispatched — empty-state row, no NPE
        assertTrue(output.contains("NONE"));
    }
}
