package io.github.dp3510.core.terminal.available_commands.main;
// java
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
// core
// sdk
// own
import io.github.dp3510.core.TestSupport;
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.interfaces.commands.LxTerminalMetaFlagInt;
import io.github.dp3510.core.interfaces.terminal.LxTerminalInt;
import io.github.dp3510.core.terminal.TerminalModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.debugging.LogOutputModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class InterruptCommandTest {

    // SUPPORT
    private String runWithCapturedOutput(
        Runnable commandRun
    ) {
        return runWithCapturedOutput(commandRun, false);
    }

    private String runWithCapturedOutput(
        Runnable commandRun,
        boolean captureErr
    ) {
        PrintStream realOut = System.out;
        PrintStream realErr = System.err;
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        ByteArrayOutputStream errorCapture = new ByteArrayOutputStream();

        try {
            System.setOut(new PrintStream(outputCapture));
            if (captureErr)
                System.setErr(new PrintStream(errorCapture));
            commandRun.run();
        }
        finally {
            System.setOut(realOut);
            if (captureErr)
                System.setErr(realErr);
        }

        String capturedText = outputCapture.toString(StandardCharsets.UTF_8);
        if (captureErr)
            capturedText += errorCapture.toString(StandardCharsets.UTF_8);

        return capturedText;
    }

    // TESTS
    @Test
    public void testProcessingWithNullTerminalReportsErrorAndDoesNotThrow() {
        // ERROR-status log events route to the console sink; the built-in
        // sink is the bounded ASYNC channel (RUNTIME_RESILIENCE_CONSOLE_
        // ASYNC_ENABLED defaults on), so a System.err swap races the
        // daemon writer. A custom capture sink takes the synchronous
        // dispatch path and makes the assertion deterministic.
        LogOutputModule logOutput = LogOutputModule.getInstance();
        StringBuilder captured = new StringBuilder();
        logOutput.resetSink();
        TestSupport.installCaptureSink(captured);
        try {
            // the null guard logs an error result instead of dereferencing
            new InterruptCommand(null).processing(TerminalCommandInvocation.EMPTY);

            assertTrue(captured.toString().contains("Cannot interrupt the active terminal command"));
        }
        finally {
            logOutput.resetSink();
        }
    }

    @Test
    public void testProcessingDelegatesToTerminalInterrupt() {
        RecordingTerminal terminal = new RecordingTerminal();
        terminal.interruptResult = ProcessingResult.success(LogStatus.MESSAGE, "Interrupt requested.", true);

        new InterruptCommand(terminal).processing(TerminalCommandInvocation.EMPTY);

        assertEquals(1, terminal.interruptCalls);
    }

    @Test
    public void testProcessingDoesNotPropagateTerminalException() {
        RecordingTerminal terminal = new RecordingTerminal();
        terminal.interruptException = new RuntimeException("Injected terminal interrupt failure.");

        // the command catches Exception around the delegate call — the
        // failure is logged as an error result, never propagated
        new InterruptCommand(terminal).processing(TerminalCommandInvocation.EMPTY);

        assertEquals(1, terminal.interruptCalls);
    }

    @Test
    public void testProcessingWithNoActiveCommandIsSafeAndRepeatable() {
        TerminalModule terminal = new TerminalModule();

        // no interactive command is active: interruptActiveCommand reports
        // a WARNING result which the command ignores; repeated calls stay safe
        new InterruptCommand(terminal).processing(TerminalCommandInvocation.EMPTY);
        new InterruptCommand(terminal).processing(TerminalCommandInvocation.EMPTY);

        assertFalse(terminal.hasActiveInputCommand());
    }

    @Test
    public void testProcessingInterruptsActiveCommand() throws Exception {
        TerminalModule terminal = new TerminalModule();
        final CountDownLatch commandStarted = new CountDownLatch(1);
        final CountDownLatch commandInterrupted = new CountDownLatch(1);

        terminal.placeCommand("$ interrupt-dedicated-target", new LxCommandInt() {
            @Override
            public ProcessingResult<Boolean> processing(
                TerminalCommandInvocation invocation
            ) {
                commandStarted.countDown();
                try {
                    Thread.sleep(10000);
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    commandInterrupted.countDown();
                }

                return ProcessingResult.successWithoutOutput(LogStatus.INFO,
                    "The dedicated target finished.", true);
            }

            // explicit fetchInteractiveInput()=true keeps this command
            // on the interactive-input slot the interrupt targets
            // (the LxCommandInt default is false since 2.0.0 — interactive
            // commands must opt in)
            @Override
            public boolean fetchInteractiveInput() {
                return true;
            }
        });

        assertTrue(terminal.invokeCommand(new TerminalCommandInvocation(
            "test-invocation-interrupt-target",
            "interrupt-dedicated-target",
            null,
            true,
            "$ interrupt-dedicated-target")).getSuccess());
        assertTrue(commandStarted.await(2, TimeUnit.SECONDS));

        // direct synchronous dispatch of the command under test
        new InterruptCommand(terminal).processing(TerminalCommandInvocation.EMPTY);

        assertTrue(commandInterrupted.await(2, TimeUnit.SECONDS));
        assertTrue(terminal.fetchCommandController().waitForActiveCommand(2000));
    }

    @Test
    public void testCommandContractDeclaresMainDocs() {
        InterruptCommand command = new InterruptCommand(null);

        assertFalse(command.fetchInteractiveInput());
        assertNotNull(command.fetchCommandDocs());
        assertEquals("interrupts active terminal command processing.", command.fetchCommandDocs().fetchShortDescription());
        assertEquals("Main", command.fetchCommandDocs().fetchGroup());
        assertTrue(command.fetchCommandDocs().fetchArgs().isEmpty());
    }

    // INTERNAL TYPES
    private static class RecordingTerminal implements LxTerminalInt {

        public int interruptCalls = 0;
        public ProcessingResult<Boolean> interruptResult = ProcessingResult.error(LogStatus.WARNING, "No interrupt result configured.");
        public RuntimeException interruptException = null;

        @Override
        public LxCommandInt fetchCommand(
            String commandName
        ) {
            return null;
        }

        @Override
        public List<String> fetchCommandNames() {
            return Collections.emptyList();
        }

        @Override
        public ProcessingResult<Boolean> placeCommand(
            String commandName,
            LxCommandInt implementation
        ) {
            return ProcessingResult.success(LogStatus.INFO, "Command placed.", true);
        }

        @Override
        public ProcessingResult<Boolean> replaceCommand(
            String commandName,
            LxCommandInt implementation
        ) {
            return ProcessingResult.success(LogStatus.INFO, "Command replaced.", true);
        }

        @Override
        public ProcessingResult<Boolean> removeCommand(
            String commandName
        ) {
            return ProcessingResult.success(LogStatus.INFO, "Command removed.", true);
        }

        @Override
        public ProcessingResult<Boolean> invokeCommand(
            TerminalCommandInvocation invocation
        ) {
            return ProcessingResult.success(LogStatus.INFO, "Command invoked.", true);
        }

        @Override
        public ProcessingResult<Boolean> placeMetaFlag(
            LxTerminalMetaFlagInt metaFlag
        ) {
            return ProcessingResult.success(LogStatus.INFO, "Meta flag placed.", true);
        }

        @Override
        public List<LxTerminalMetaFlagInt> fetchMetaFlags() {
            return Collections.emptyList();
        }

        @Override
        public ProcessingResult<Boolean> interruptActiveCommand() {
            this.interruptCalls++;

            if (this.interruptException != null)
                throw this.interruptException;

            return this.interruptResult;
        }

        @Override
        public boolean hasActiveInputCommand() {
            return false;
        }

        @Override
        public boolean fetchTerminalEnabled() {
            return false;
        }
    }
}
