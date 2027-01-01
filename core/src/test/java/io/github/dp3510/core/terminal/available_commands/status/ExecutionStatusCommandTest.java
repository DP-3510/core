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
import io.github.dp3510.core.modules.TerminalConfigurationsModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.LayerOutput;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public class ExecutionStatusCommandTest {

    private final LxExecutionManagerInt originalExecutionManager = ModuleManager.getModule(LxExecutionManagerInt.class);
    private final WorkerPoolInt originalWorkerPool = ModuleManager.getModule(WorkerPoolInt.class);

    private final TerminalConfigurationsModule originalTerminalConfigurations =
        ModuleManager.getModule(TerminalConfigurationsModule.class);

    @AfterEach
    public void restoreRuntimeState() {
        restoreTyped(LxExecutionManagerInt.class, this.originalExecutionManager);
        restoreTyped(WorkerPoolInt.class, this.originalWorkerPool);
        restoreModule(TerminalConfigurationsModule.class, this.originalTerminalConfigurations);
    }

    private <T> void restoreModule(
        Class<T> type,
        T module
    ) {
        // typed addModule is putIfAbsent and typed replaceModule is
        // update-only, so a faithful restore is remove-then-add
        ModuleManager.removeModule(type);

        if (module != null)
            ModuleManager.addModule(type, module);
    }

    private <T> void installModule(
        Class<T> type,
        T module
    ) {
        ModuleManager.removeModule(type);
        ModuleManager.addModule(type, module);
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
        assertTrue(output.contains("=== " + LayerOutput.applyStyle("core", "Execution")));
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

        assertTrue(output.contains("=== " + LayerOutput.applyStyle("core", "Execution")));
        assertTrue(output.contains("ACTIVE"));
        assertTrue(output.contains("REGISTERED_WORKLOADS"));
        assertTrue(output.contains("ACTIVE_RUNS"));
        assertTrue(output.contains("Workload runs"));
        // no runs were ever dispatched — empty-state row, no NPE
        assertTrue(output.contains("NONE"));
    }

    // ==================== layer-colored output (s11) ====================

    @Test
    public void testSectionAndTableTitlesCarryCommandLayerStyle() {
        // explicit default module: styling enabled, "core=cyan" —
        // deterministic regardless of what other test classes latched
        installModule(TerminalConfigurationsModule.class,
            new TerminalConfigurationsModule());

        // no execution engine latched -> the "Workload runs" fallback
        // renders as a SECTION; both titles still carry the layer style
        ModuleManager.removeModule(LxExecutionManagerInt.class);
        ModuleManager.removeModule(WorkerPoolInt.class);

        ExecutionStatusCommand command = new ExecutionStatusCommand();
        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                command.processing(TerminalCommandInvocation.EMPTY);
            }
        });

        // every title resolves through LayerOutput.resolveCommand(this) —
        // the command lives in io.github.dp3510.core.* so the expected
        // layer is "core"; applyStyle computes the effective SGR so the
        // assertion stays honest under any TERMINAL_OUTPUT_* config
        String commandLayer = LayerOutput.resolveCommand(command);
        assertEquals("core", commandLayer);
        assertTrue(output.contains("=== "
            + LayerOutput.applyStyle(commandLayer, "Execution")), output);
        assertTrue(output.contains("=== "
            + LayerOutput.applyStyle(commandLayer, "Workload runs")), output);
    }

    @Test
    public void testSectionAndTableTitlesPlainWhenStylingDisabled() {
        installModule(TerminalConfigurationsModule.class,
            new TerminalConfigurationsModule(
                100, 8, 64, 100, 16, 64, 3, 300000, 64, 32,
                false, 2000,
                false, "core=cyan", "gray"));

        ModuleManager.removeModule(LxExecutionManagerInt.class);
        ModuleManager.removeModule(WorkerPoolInt.class);

        ExecutionStatusCommand command = new ExecutionStatusCommand();
        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                command.processing(TerminalCommandInvocation.EMPTY);
            }
        });

        // plain fallback intact: both titles render without any layer
        // SGR — OutputStatus row colors are a separate, unchanged path
        assertTrue(output.contains("=== Execution"), output);
        assertTrue(output.contains("=== Workload runs"), output);
        assertFalse(output.contains("\u001B[36mExecution"), output);
        assertFalse(output.contains("\u001B[36mWorkload runs"), output);
    }
}
