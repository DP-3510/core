package io.github.dp3510.core.terminal;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.configs.FileLoggingConfigurations;
import io.github.dp3510.core.interfaces.LxCommandInt;
import io.github.dp3510.core.main.ModuleManager;
import io.github.dp3510.core.terminal.tools.ConsoleController;
import io.github.dp3510.core.tools.debugging.FileLoggingController;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.PrintStream;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Scanner;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

public class TerminalTest {

    @TempDir
    Path tempDir;

    @AfterEach
    public void resetRuntimeState() {
        ModuleManager.setScanner(new Scanner(System.in));

        FileLoggingController fileLoggingController = ModuleManager.getFileLoggingController();
        if (fileLoggingController != null)
            fileLoggingController.close();

        ModuleManager.setFileLoggingController(null);
        ModuleManager.setFileLoggingConfigurations(new FileLoggingConfigurations());
    }

    @Test
    public void testBuiltInCommandsAreRegistered() {
        Terminal terminal = new Terminal();

        // main
        assertNotNull(terminal.fetchCommand("$ help"));
        assertNotNull(terminal.fetchCommand("$ clear"));
        assertNotNull(terminal.fetchCommand("$ gc"));
        assertNotNull(terminal.fetchCommand("$ start"));
        assertNotNull(terminal.fetchCommand("$ stop"));
        assertNotNull(terminal.fetchCommand("$ interrupt"));
        assertNotNull(terminal.fetchCommand("$ terminate"));

        // status
        assertNotNull(terminal.fetchCommand("$ all-stats"));
        assertNotNull(terminal.fetchCommand("$ main-stats"));
        assertNotNull(terminal.fetchCommand("$ rtm-stats"));
        assertNotNull(terminal.fetchCommand("$ dbg-stats"));
        assertNotNull(terminal.fetchCommand("$ ntw-stats"));
        assertNotNull(terminal.fetchCommand("$ vlt-stats"));
        assertNotNull(terminal.fetchCommand("$ cli-stats"));
        assertNotNull(terminal.fetchCommand("$ sec-stats"));
        assertNotNull(terminal.fetchCommand("$ allsec-stats"));
        assertNotNull(terminal.fetchCommand("$ prf-stats"));
        assertNotNull(terminal.fetchCommand("$ mod-stats"));
        assertNotNull(terminal.fetchCommand("$ log-audit"));

        // configurations & secrets management
        assertNotNull(terminal.fetchCommand("$ env"));
        assertNotNull(terminal.fetchCommand("$ env-var"));
        assertNotNull(terminal.fetchCommand("$ env-edit"));
        assertNotNull(terminal.fetchCommand("$ rb-tools"));
        assertNotNull(terminal.fetchCommand("$ rb-config"));
        assertNotNull(terminal.fetchCommand("$ ld-ntw-sec"));
        assertNotNull(terminal.fetchCommand("$ rm-sec"));
    }

    @Test
    public void testRemovedCommandNamesDoNotResolve() {
        Terminal terminal = new Terminal();

        // removed aliases and old names must not resolve
        assertNull(terminal.fetchCommand("$ gc-collect"));
        assertNull(terminal.fetchCommand("$ stats"));
        assertNull(terminal.fetchCommand("$ runtime-stats"));
        assertNull(terminal.fetchCommand("$ debugging-stats"));
        assertNull(terminal.fetchCommand("$ network-stats"));
        assertNull(terminal.fetchCommand("$ vault-stats"));
        assertNull(terminal.fetchCommand("$ clients-stats"));
        assertNull(terminal.fetchCommand("$ clnts-stats"));
        assertNull(terminal.fetchCommand("$ clnt-stats"));
        assertNull(terminal.fetchCommand("$ secrets-stats"));
        assertNull(terminal.fetchCommand("$ all-secrets-stats"));
        assertNull(terminal.fetchCommand("$ perf-stats"));
        assertNull(terminal.fetchCommand("$ modules-stats"));
        assertNull(terminal.fetchCommand("$ add-modules-stats"));
        assertNull(terminal.fetchCommand("$ edit-env-var"));
        assertNull(terminal.fetchCommand("$ edit-env"));
        assertNull(terminal.fetchCommand("$ rebuild-tools"));
        assertNull(terminal.fetchCommand("$ rebuild-config"));
        assertNull(terminal.fetchCommand("$ rebuild-conf"));
        assertNull(terminal.fetchCommand("$ load-network-secrets"));
        assertNull(terminal.fetchCommand("$ load-ntw-secrets"));
        assertNull(terminal.fetchCommand("$ remove-secrets"));

        // names that never existed must not resolve
        assertNull(terminal.fetchCommand("$ run-stats"));
        assertNull(terminal.fetchCommand("$ src-stats"));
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
    public void testSubmittedInputLinesAreRecordedIntoSessionCapture() throws Exception {
        InputStream originalInput = System.in;
        PipedInputStream terminalInput = new PipedInputStream();
        PipedOutputStream terminalOutput = new PipedOutputStream(terminalInput);

        FileLoggingConfigurations configurations = new FileLoggingConfigurations(
            true,
            tempDir.toString(),
            FileLoggingConfigurations.MODE_ALL_IN_ONE,
            "core.log",
            false,
            true,
            true,
            true,
            true,
            true,
            true,
            "terminal-session.log"
        );

        FileLoggingController fileLoggingController = new FileLoggingController(configurations);
        assertTrue(fileLoggingController.startWithResult().getSuccess());
        ModuleManager.setFileLoggingController(fileLoggingController);

        Terminal terminal = new Terminal(true);
        final CountDownLatch commandStarted = new CountDownLatch(1);
        final CountDownLatch commandFinished = new CountDownLatch(1);

        terminal.placeCommand("$ capture-input-test-command", new LxCommandInt() {
            @Override
            public void processing() {
                commandStarted.countDown();
                ModuleManager.getScanner().nextLine();
                commandFinished.countDown();
            }
        });

        try {
            System.setIn(terminalInput);
            terminal.start();

            // a $-command line is recorded with kind [command]
            terminalOutput.write("$ capture-input-test-command\n".getBytes(StandardCharsets.UTF_8));
            terminalOutput.flush();
            assertTrue(commandStarted.await(3, TimeUnit.SECONDS));

            // the interactive-command answer is recorded with kind [command-answer]
            terminalOutput.write("command-answer-value\n".getBytes(StandardCharsets.UTF_8));
            terminalOutput.flush();
            assertTrue(commandFinished.await(3, TimeUnit.SECONDS));

            // a line submitted while no command is active is recorded as [invalid];
            // retry because the command thread may still be finishing when the first
            // junk line is consumed, in which case it is recorded as a command-answer
            Path sessionFile = tempDir.resolve("current-run").resolve("terminal-session.log");
            boolean invalidRecorded = false;
            for (int attempt = 0; attempt < 6 && !invalidRecorded; attempt++) {
                terminalOutput.write("plain-junk-line\n".getBytes(StandardCharsets.UTF_8));
                terminalOutput.flush();
                invalidRecorded = waitForSessionContent(sessionFile, "[user-input:invalid] plain-junk-line", 1200);
            }
            assertTrue(invalidRecorded);

            terminal.stop();
            terminalOutput.close();
            assertTrue(terminal.stopAndWait(2000));
        }
        finally {
            System.setIn(originalInput);
            terminalOutput.close();
            terminal.stopAndWait(2000);
            fileLoggingController.close();
        }

        Path sessionFile = fileLoggingController.getRunDirectory().resolve("terminal-session.log");
        assertTrue(Files.exists(sessionFile));

        String content = new String(Files.readAllBytes(sessionFile), StandardCharsets.UTF_8);
        assertEquals(1, countOccurrences(content, "[user-input:command] $ capture-input-test-command"));
        assertEquals(1, countOccurrences(content, "[user-input:command-answer] command-answer-value"));
        assertEquals(1, countOccurrences(content, "[user-input:invalid] plain-junk-line"));
    }

    @Test
    public void testStopTerminatesBlockedReadLoopWithoutClosingInput() throws Exception {
        InputStream originalInput = System.in;
        PipedInputStream terminalInput = new PipedInputStream();
        PipedOutputStream terminalOutput = new PipedOutputStream(terminalInput);

        try {
            System.setIn(terminalInput);

            Terminal terminal = new Terminal(true);
            terminal.start();

            // give the read loop time to reach the blocking input read
            Thread.sleep(1200);

            // a half-typed line keeps the read blocked inside the input stream
            terminalOutput.write("partial".getBytes(StandardCharsets.UTF_8));
            terminalOutput.flush();
            Thread.sleep(300);

            // the input source stays open: stop() alone must terminate the loop
            assertTrue(terminal.stopAndWait(2000));
            assertFalse(terminal.fetchTerminalEnabled());
        }
        finally {
            System.setIn(originalInput);
            terminalOutput.close();
        }
    }

    @Test
    public void testStopTerminatesBlockedReadLoopInsideConsoleInputStream() throws Exception {
        PipedInputStream sourceInput = new PipedInputStream();
        PipedOutputStream sourceOutput = new PipedOutputStream(sourceInput);
        ByteArrayOutputStream consoleOutput = new ByteArrayOutputStream();

        try {
            ConsoleController consoleController = new ConsoleController(
                new PrintStream(consoleOutput),
                new PrintStream(consoleOutput),
                sourceInput
            );

            Terminal terminal = new Terminal(true);
            terminal.setConsoleController(consoleController);
            terminal.start();

            // give the read loop time to reach the blocking input read
            Thread.sleep(1200);

            // a half-typed line keeps the read blocked inside the input stream
            sourceOutput.write("partial".getBytes(StandardCharsets.UTF_8));
            sourceOutput.flush();
            Thread.sleep(300);

            // the input source stays open: stop() alone must terminate the loop
            assertTrue(terminal.stopAndWait(2000));
            assertFalse(terminal.fetchTerminalEnabled());
        }
        finally {
            sourceOutput.close();
        }
    }

    @Test
    public void testInvokeUnknownCommandFails() {
        Terminal terminal = new Terminal();

        assertFalse(terminal.invokeCommand("$ missing-test-command").getSuccess());
    }

    // TOOLS
    private boolean waitForSessionContent(
        Path sessionFile,
        String expectedContent,
        long timeoutMs
    ) throws Exception {
        long deadline = System.currentTimeMillis() + timeoutMs;

        while (System.currentTimeMillis() < deadline) {
            if (Files.exists(sessionFile)) {
                String content = new String(Files.readAllBytes(sessionFile), StandardCharsets.UTF_8);
                if (content.contains(expectedContent))
                    return true;
            }

            Thread.sleep(100);
        }

        return false;
    }

    private int countOccurrences(
        String text,
        String fragment
    ) {
        int count = 0;
        int index = 0;

        while (true) {
            index = text.indexOf(fragment, index);
            if (index < 0)
                return count;

            count++;
            index += fragment.length();
        }
    }

}
