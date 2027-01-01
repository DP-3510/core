package io.github.dp3510.core.terminal.available_commands.main;
// java
import java.util.ArrayList;
import java.util.List;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
// core
// sdk
// own
import io.github.dp3510.core.interfaces.execution.LxExecutionManagerInt;
import io.github.dp3510.core.interfaces.performance.LxPerformanceMonitorInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.lifecycle.CoreLifecycleState;
import io.github.dp3510.core.lifecycle.CoreLifecycleStatus;
import io.github.dp3510.core.lifecycle.ShutdownControllerModule;
import io.github.dp3510.core.lifecycle.ShutdownHandler;
import io.github.dp3510.core.modules.ExecutionModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.debugging.FileLoggingControllerModule;

public class TerminateCommandTest {

    private final LxExecutionManagerInt originalExecutionManager = ModuleManager.getModule(LxExecutionManagerInt.class);
    private final LxPerformanceMonitorInt originalPerformanceMonitor = ModuleManager.getPerformanceMonitor();
    private final FileLoggingControllerModule originalFileLoggingController = ModuleManager.getFileLoggingControllerModule();
    private final CoreLifecycleStatus originalLifecycleStatus = ModuleManager.getCoreLifecycleStatus();

    // the execution-manager slot is shared JVM state — remove it before
    // every test so the shutdown sequence does not drain a real manager
    // registered by an earlier test class, then restore it afterwards
    @BeforeEach
    public void detachExecutionManager() {
        ModuleManager.removeModule(LxExecutionManagerInt.class);
    }

    @AfterEach
    public void restoreRuntimeState() {
        ShutdownControllerModule.resetToDefault();

        // the real shutdown sequence's teardown walk stops EVERY
        // registered LxTeardownInt/LxStoppableInt module — including the
        // seeded shared SecretManagerModule whose stop() is irreversible
        // (STOPPED latches forever, and the TERMINATED lifecycle mark
        // denies later module mutations). Without this reseed a later
        // class (e.g. SslSetterModuleTest) would observe a dead secret
        // store; resetForTests restores the post-seed baseline before the
        // per-slot restores below re-apply the originals
        ModuleManager.resetForTests();

        ModuleManager.removeModule(LxExecutionManagerInt.class);
        if (this.originalExecutionManager != null)
            ModuleManager.getModuleRegistry().storeModule(LxExecutionManagerInt.class, this.originalExecutionManager);

        ModuleManager.setPerformanceMonitor(this.originalPerformanceMonitor);
        ModuleManager.setFileLoggingControllerModule(this.originalFileLoggingController);

        if (this.originalLifecycleStatus != null)
            ModuleManager.setCoreLifecycleStatusForTests(this.originalLifecycleStatus.getState(), this.originalLifecycleStatus.getMessage());
        else
            ModuleManager.setCoreLifecycleStatusForTests(CoreLifecycleState.NOT_STARTED, "Core was not started.");
    }

    // SUPPORT
    private void isolateShutdownSequence() {
        // keep the shutdown steps deterministic: no perf monitor, no file
        // logging controller and no execution drain inside the sequence
        ModuleManager.setPerformanceMonitor(null);
        ModuleManager.setFileLoggingControllerModule(null);
        ModuleManager.getModuleRegistry().storeModule(ExecutionModule.class, null);
    }

    // TESTS
    @Test
    public void testProcessingRunsShutdownSequenceWithStatusZero() {
        isolateShutdownSequence();

        RecordingShutdownHandler handler = new RecordingShutdownHandler();
        ShutdownControllerModule.setShutdownHandler(handler);

        new TerminateCommand().processing(TerminalCommandInvocation.EMPTY);

        assertEquals(1, handler.shutdownCalls);
        assertEquals(0, handler.receivedStatus);
    }

    @Test
    public void testRepeatedProcessingDoesNotReenterShutdownSequence() {
        isolateShutdownSequence();

        RecordingShutdownHandler handler = new RecordingShutdownHandler();
        ShutdownControllerModule.setShutdownHandler(handler);

        new TerminateCommand().processing(TerminalCommandInvocation.EMPTY);
        new TerminateCommand().processing(TerminalCommandInvocation.EMPTY);

        // the completed-result latch returns the stored result: the
        // shutdown steps — including the JVM-exit handler — run exactly once
        assertEquals(1, handler.shutdownCalls);
        assertEquals(0, handler.receivedStatus);
    }

    @Test
    public void testProcessingDoesNotPropagateShutdownHandlerException() {
        isolateShutdownSequence();

        ShutdownControllerModule.setShutdownHandler(new ShutdownHandler() {
            @Override
            public void shutdown(
                int status
            ) {
                throw new RuntimeException("Injected shutdown handler failure.");
            }
        });

        // the handler failure is isolated inside the shutdown sequence and
        // aggregated into its result; the command itself must not throw
        assertDoesNotThrow(new org.junit.jupiter.api.function.Executable() {
            @Override
            public void execute() {
                new TerminateCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });
    }

    @Test
    public void testCommandContractDeclaresMainDocs() {
        TerminateCommand command = new TerminateCommand();

        assertFalse(command.fetchInteractiveInput());
        assertNotNull(command.fetchCommandDocs());
        assertEquals("stops application.", command.fetchCommandDocs().fetchShortDescription());
        assertEquals("Main", command.fetchCommandDocs().fetchGroup());
        assertTrue(command.fetchCommandDocs().fetchArgs().isEmpty());
    }

    // INTERNAL TYPES
    private static class RecordingShutdownHandler implements ShutdownHandler {

        public int shutdownCalls = 0;
        public int receivedStatus = -1;

        @Override
        public void shutdown(
            int status
        ) {
            this.shutdownCalls++;
            this.receivedStatus = status;
        }
    }
}
