package io.github.dp3510.core.terminal;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.interfaces.commands.LxInterruptibleCommandInt;
import io.github.dp3510.core.interfaces.commands.LxNonInteractiveCommandInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.terminal.available_commands.modules_secrets_management.EditEnvironmentVariableCommand;
import io.github.dp3510.core.interfaces.environment.LxEnvironmentInt;
import io.github.dp3510.core.tools.EnvironmentModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import java.util.HashMap;
import java.util.Scanner;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

public class TerminalCommandControllerModuleTest {

    @AfterEach
    public void resetRuntimeState() {
        ModuleManager.setEnvironment(EnvironmentModule.system());
        ModuleManager.setScanner(new Scanner(System.in));
    }

    @Test
    public void testExclusiveCommandRunsAsynchronouslyAndRejectsSecondExclusiveCommand() throws Exception {
        TerminalCommandControllerModule controller = new TerminalCommandControllerModule(true);
        final CountDownLatch started = new CountDownLatch(1);
        final CountDownLatch finish = new CountDownLatch(1);

        LxCommandInt waitingCommand = new LxCommandInt() {
            @Override
            public void processing() {
                started.countDown();
                try {
                    finish.await(2, TimeUnit.SECONDS);
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        };

        assertTrue(controller.startCommand("$ waiting-command", waitingCommand).getSuccess());
        assertTrue(started.await(2, TimeUnit.SECONDS));
        assertTrue(controller.hasActiveInputCommand());

        ProcessingResult<Boolean> secondStartResult = controller.startCommand("$ second-command", new LxCommandInt() {
            @Override
            public void processing() {

            }
        });

        assertFalse(secondStartResult.getSuccess());

        finish.countDown();

        assertTrue(controller.waitForActiveCommand(2000));
        assertFalse(controller.hasActiveInputCommand());
    }

    @Test
    public void testNonInteractiveCommandCanRunWhileExclusiveCommandIsActive() throws Exception {
        TerminalCommandControllerModule controller = new TerminalCommandControllerModule(true);
        final CountDownLatch finishExclusive = new CountDownLatch(1);
        final CountDownLatch nonInteractiveFinished = new CountDownLatch(1);

        LxCommandInt exclusiveCommand = new LxCommandInt() {
            @Override
            public void processing() {
                try {
                    finishExclusive.await(2, TimeUnit.SECONDS);
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        };
        LxNonInteractiveCommandInt nonInteractiveCommand = new LxNonInteractiveCommandInt() {
            @Override
            public void processing() {
                nonInteractiveFinished.countDown();
            }
        };

        assertTrue(controller.startCommand("$ exclusive-command", exclusiveCommand).getSuccess());
        assertTrue(controller.startCommand("$ stats-command", nonInteractiveCommand).getSuccess());
        assertTrue(nonInteractiveFinished.await(2, TimeUnit.SECONDS));

        finishExclusive.countDown();
        assertTrue(controller.waitForActiveCommand(2000));
    }

    @Test
    public void testInterruptActiveCommandInterruptsThreadAndInvokesHook() throws Exception {
        TerminalCommandControllerModule controller = new TerminalCommandControllerModule(true);
        final CountDownLatch started = new CountDownLatch(1);
        final CountDownLatch interruptHookCalled = new CountDownLatch(1);
        final CountDownLatch threadInterrupted = new CountDownLatch(1);

        LxInterruptibleCommandInt interruptibleCommand = new LxInterruptibleCommandInt() {
            @Override
            public void processing() {
                started.countDown();
                try {
                    Thread.sleep(10000);
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    threadInterrupted.countDown();
                }
            }

            @Override
            public ProcessingResult<Boolean> interrupt() {
                interruptHookCalled.countDown();
                return ProcessingResult.success(LogStatus.MESSAGE, "Interrupt hook was executed.", true);
            }
        };

        assertTrue(controller.startCommand("$ interruptible-command", interruptibleCommand).getSuccess());
        assertTrue(started.await(2, TimeUnit.SECONDS));
        assertTrue(controller.interruptActiveCommand().getSuccess());
        assertTrue(controller.waitForActiveCommand(2000));
        assertTrue(threadInterrupted.await(2, TimeUnit.SECONDS));
        assertTrue(interruptHookCalled.await(2, TimeUnit.SECONDS));
    }

    @Test
    public void testWriteCommandInputFailsWithoutActiveCommand() {
        TerminalCommandControllerModule controller = new TerminalCommandControllerModule(true);

        assertFalse(controller.writeCommandInput("input").getSuccess());
    }

    @Test
    public void testInterruptUnblocksScannerInput() throws Exception {
        TerminalCommandControllerModule controller = new TerminalCommandControllerModule(true);
        final CountDownLatch inputFinished = new CountDownLatch(1);

        LxCommandInt inputCommand = new LxCommandInt() {
            @Override
            public void processing() {
                try {
                    ModuleManager.getScanner().nextLine();
                }
                catch (Exception e) {
                    inputFinished.countDown();
                }
            }
        };

        assertTrue(controller.startCommand("$ input-command", inputCommand).getSuccess());
        assertTrue(controller.interruptActiveCommand().getSuccess());
        assertTrue(controller.waitForActiveCommand(2000));
        assertTrue(inputFinished.await(2, TimeUnit.SECONDS));
    }

    @Test
    public void testCommandThreadSurvivesErrorThrownByCommandProcessing() throws Exception {
        TerminalCommandControllerModule controller = new TerminalCommandControllerModule(true);
        final CountDownLatch nextCommandRan = new CountDownLatch(1);

        // an Error escaping executeCommand would reach the thread's
        // uncaught exception handler; post-fix it is caught and logged
        // inside executeCommand instead
        Thread.UncaughtExceptionHandler previousHandler = Thread.getDefaultUncaughtExceptionHandler();
        final AtomicReference<Throwable> uncaughtFromCommandThread = new AtomicReference<>();
        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            @Override
            public void uncaughtException(
                Thread thread,
                Throwable throwable
            ) {
                if (thread.getName().startsWith("terminal-command-"))
                    uncaughtFromCommandThread.compareAndSet(null, throwable);
            }
        });

        try {
            assertTrue(controller.startCommand("$ error-command", new LxCommandInt() {
                @Override
                public void processing() {
                    throw new InjectedCommandError("injected command processing error");
                }
            }).getSuccess());

            // the command thread terminates cleanly and the finally block
            // clears the active-command state
            assertTrue(controller.waitForActiveCommand(2000));
            assertNull(uncaughtFromCommandThread.get());
            assertFalse(controller.hasActiveInputCommand());

            // a subsequent command still executes on a fresh command thread
            assertTrue(controller.startCommand("$ next-command", new LxCommandInt() {
                @Override
                public void processing() {
                    nextCommandRan.countDown();
                }
            }).getSuccess());
            assertTrue(nextCommandRan.await(2, TimeUnit.SECONDS));
        }
        finally {
            Thread.setDefaultUncaughtExceptionHandler(previousHandler);
        }
    }

    @Test
    public void testEditEnvironmentVariableCommandReadsInputAndUpdatesRuntimeEnvironment() {
        LxEnvironmentInt environment = EnvironmentModule.of(new HashMap<String, String>()).with("TEST_EDIT_ENV", "old-value");
        ModuleManager.setEnvironment(environment);

        TerminalCommandControllerModule controller = new TerminalCommandControllerModule(true);

        assertTrue(controller.startCommand("$ env-edit", new EditEnvironmentVariableCommand()).getSuccess());
        assertTrue(controller.writeCommandInput("TEST_EDIT_ENV").getSuccess());
        assertTrue(controller.writeCommandInput("new-value").getSuccess());
        assertTrue(controller.waitForActiveCommand(2000));

        assertEquals("new-value", ModuleManager.getEnvironment().get("TEST_EDIT_ENV"));
    }

    // TOOLS
    private static class InjectedCommandError extends Error {

        private static final long serialVersionUID = 1L;

        InjectedCommandError(
            String message
        ) {
            super(message);
        }
    }
}
