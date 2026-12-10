package io.github.dp3510.core.terminal;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.interfaces.LxCommandInt;
import io.github.dp3510.core.main.ModuleManager;
import java.io.InputStream;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Scanner;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

public class TerminalTest {

    @AfterEach
    public void resetRuntimeState() {
        ModuleManager.setScanner(new Scanner(System.in));
    }

    @Test
    public void testBuiltInCommandsAreRegistered() {
        Terminal terminal = new Terminal();

        assertNotNull(terminal.fetchCommand("$ help"));
        assertNotNull(terminal.fetchCommand("$ all-stats"));
        assertNotNull(terminal.fetchCommand("$ runtime-stats"));
        assertNotNull(terminal.fetchCommand("$ run-stats"));
        assertNotNull(terminal.fetchCommand("$ edit-env"));
        assertNotNull(terminal.fetchCommand("$ edit-env-var"));
        assertNotNull(terminal.fetchCommand("$ interrupt"));
    }

    @Test
    public void testPlaceCommandDoesNotReplaceExistingCommand() {
        Terminal terminal = new Terminal();
        LxCommandInt firstCommand = new LxCommandInt() {
            @Override
            public void processing() {

            }
        };
        LxCommandInt secondCommand = new LxCommandInt() {
            @Override
            public void processing() {

            }
        };

        terminal.placeCommand("$ test-command", firstCommand);
        terminal.placeCommand("$ test-command", secondCommand);

        assertSame(firstCommand, terminal.fetchCommand("$ test-command"));
    }

    @Test
    public void testReplaceCommandReplacesExistingCommand() {
        Terminal terminal = new Terminal();
        LxCommandInt firstCommand = new LxCommandInt() {
            @Override
            public void processing() {

            }
        };
        LxCommandInt secondCommand = new LxCommandInt() {
            @Override
            public void processing() {

            }
        };

        terminal.placeCommand("$ test-command", firstCommand);
        terminal.replaceCommand("$ test-command", secondCommand);

        assertSame(secondCommand, terminal.fetchCommand("$ test-command"));
    }

    @Test
    public void testCommandNamesAreNormalized() {
        Terminal terminal = new Terminal();
        LxCommandInt command = new LxCommandInt() {
            @Override
            public void processing() {

            }
        };

        terminal.placeCommand("$ Mixed-Case-Command ", command);

        assertSame(command, terminal.fetchCommand("$ mixed-case-command"));
        assertSame(command, terminal.fetchCommand("$ MIXED-CASE-COMMAND"));
    }

    @Test
    public void testInvokeCommandStartsCommandAsynchronously() throws Exception {
        Terminal terminal = new Terminal();
        final CountDownLatch commandFinished = new CountDownLatch(1);

        terminal.placeCommand("$ async-test-command", new LxCommandInt() {
            @Override
            public void processing() {
                commandFinished.countDown();
            }
        });

        assertTrue(terminal.invokeCommand("$ async-test-command").getSuccess());
        assertTrue(commandFinished.await(2, TimeUnit.SECONDS));
    }

    @Test
    public void testInterruptCommandInterruptsActiveCommand() throws Exception {
        Terminal terminal = new Terminal();
        final CountDownLatch commandStarted = new CountDownLatch(1);
        final CountDownLatch commandInterrupted = new CountDownLatch(1);

        terminal.placeCommand("$ interrupt-target-test-command", new LxCommandInt() {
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

        assertTrue(terminal.invokeCommand("$ interrupt-target-test-command").getSuccess());
        assertTrue(commandStarted.await(2, TimeUnit.SECONDS));
        assertTrue(terminal.invokeCommand("$ interrupt").getSuccess());
        assertTrue(commandInterrupted.await(2, TimeUnit.SECONDS));
        assertTrue(terminal.fetchCommandController().waitForActiveCommand(2000));
    }

    @Test
    public void testStartedTerminalRoutesInputIntoActiveCommand() throws Exception {
        InputStream originalInput = System.in;
        PipedInputStream terminalInput = new PipedInputStream();
        PipedOutputStream terminalOutput = new PipedOutputStream(terminalInput);

        try {
            System.setIn(terminalInput);

            Terminal terminal = new Terminal(true);
            final CountDownLatch commandStarted = new CountDownLatch(1);
            final CountDownLatch inputReceived = new CountDownLatch(1);
            final AtomicReference<String> receivedInput = new AtomicReference<>();

            terminal.placeCommand("$ input-routing-test-command", new LxCommandInt() {
                @Override
                public void processing() {
                    commandStarted.countDown();
                    receivedInput.set(ModuleManager.getScanner().nextLine());
                    inputReceived.countDown();
                }
            });

            terminal.start();

            terminalOutput.write("$ input-routing-test-command\n".getBytes(StandardCharsets.UTF_8));
            terminalOutput.flush();
            assertTrue(commandStarted.await(3, TimeUnit.SECONDS));

            terminalOutput.write("routed-value\n".getBytes(StandardCharsets.UTF_8));
            terminalOutput.flush();

            assertTrue(inputReceived.await(3, TimeUnit.SECONDS));
            assertEquals("routed-value", receivedInput.get());

            terminal.stop();
            terminalOutput.close();
            assertTrue(terminal.stopAndWait(2000));
        }
        finally {
            System.setIn(originalInput);
            terminalOutput.close();
        }
    }

    @Test
    public void testInvokeUnknownCommandFails() {
        Terminal terminal = new Terminal();

        assertFalse(terminal.invokeCommand("$ missing-test-command").getSuccess());
    }

}
