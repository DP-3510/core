package io.github.dp3510.core.terminal.available_commands.main;
// java
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
// core
// sdk
// own
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.interfaces.terminal.LxTerminalInt;
import io.github.dp3510.core.terminal.TerminalModule;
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
        // ERROR-status log events route to the error stream
        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new InterruptCommand(null).processing();
            }
        }, true);

        // the null guard logs an error result instead of dereferencing
        assertTrue(output.contains("Cannot interrupt the active terminal command"));
    }

    @Test
    public void testProcessingDelegatesToTerminalInterrupt() {
        RecordingTerminal terminal = new RecordingTerminal();
        terminal.interruptResult = ProcessingResult.success(LogStatus.MESSAGE, "Interrupt requested.", true);

        new InterruptCommand(terminal).processing();

        assertEquals(1, terminal.interruptCalls);
    }

    @Test
    public void testProcessingDoesNotPropagateTerminalException() {
        RecordingTerminal terminal = new RecordingTerminal();
        terminal.interruptException = new RuntimeException("Injected terminal interrupt failure.");

        // the command catches Exception around the delegate call — the
        // failure is logged as an error result, never propagated
        new InterruptCommand(terminal).processing();

        assertEquals(1, terminal.interruptCalls);
    }

    @Test
    public void testProcessingWithNoActiveCommandIsSafeAndRepeatable() {
        TerminalModule terminal = new TerminalModule();

        // no interactive command is active: interruptActiveCommand reports
        // a WARNING result which the command ignores; repeated calls stay safe
        new InterruptCommand(terminal).processing();
        new InterruptCommand(terminal).processing();

        assertFalse(terminal.hasActiveInputCommand());
    }

    @Test
    public void testProcessingInterruptsActiveCommand() throws Exception {
        TerminalModule terminal = new TerminalModule();
        final CountDownLatch commandStarted = new CountDownLatch(1);
        final CountDownLatch commandInterrupted = new CountDownLatch(1);

        terminal.placeCommand("$ interrupt-dedicated-target", new LxCommandInt() {
            @Override
            public void processing() {
                commandStarted.countDown();
                try {
                    Thread.sleep(10000);
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    commandInterrupted.countDown();
                }
            }
        });

        assertTrue(terminal.invokeCommand("$ interrupt-dedicated-target").getSuccess());
        assertTrue(commandStarted.await(2, TimeUnit.SECONDS));

        // direct synchronous dispatch of the command under test
        new InterruptCommand(terminal).processing();

        assertTrue(commandInterrupted.await(2, TimeUnit.SECONDS));
        assertTrue(terminal.fetchCommandController().waitForActiveCommand(2000));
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
            String commandName
        ) {
            return ProcessingResult.success(LogStatus.INFO, "Command invoked.", true);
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
