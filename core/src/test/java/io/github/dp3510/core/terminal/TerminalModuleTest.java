package io.github.dp3510.core.terminal;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.TestSupport;
import io.github.dp3510.core.modules.FileLoggingModule;
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.core.ModuleManagerModule;
import io.github.dp3510.core.terminal.tools.ConsoleControllerModule;
import io.github.dp3510.core.tools.debugging.FileLoggingControllerModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import java.io.ByteArrayInputStream;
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
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

public class TerminalModuleTest {

    @TempDir
    Path tempDir;

    @AfterEach
    public void resetRuntimeState() {
        ModuleManager.setScanner(new Scanner(System.in));

        FileLoggingControllerModule fileLoggingController = ModuleManager.getFileLoggingControllerModule();
        if (fileLoggingController != null)
            fileLoggingController.close();

        ModuleManager.setFileLoggingControllerModule(null);
        ModuleManager.setFileLoggingModule(new FileLoggingModule());
    }

    @Test
    public void testBuiltInCommandsAreRegistered() {
        TerminalModule terminal = new TerminalModule();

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
        assertNull(terminal.fetchCommand("$ allsec-stats"));
        assertNotNull(terminal.fetchCommand("$ prf-stats"));
        assertNotNull(terminal.fetchCommand("$ mod-stats"));
        assertNotNull(terminal.fetchCommand("$ log-sessions"));
        assertNotNull(terminal.fetchCommand("$ log-audit"));
        assertNotNull(terminal.fetchCommand("$ exe-stats"));
        assertNotNull(terminal.fetchCommand("$ exe-status"));

        // modules & secrets management
        assertNotNull(terminal.fetchCommand("$ env"));
        assertNotNull(terminal.fetchCommand("$ env-var"));
        assertNotNull(terminal.fetchCommand("$ env-edit"));
        assertNotNull(terminal.fetchCommand("$ rb-tools"));
        assertNotNull(terminal.fetchCommand("$ rb-modules"));
        assertNotNull(terminal.fetchCommand("$ ld-ntw-sec"));
        assertNotNull(terminal.fetchCommand("$ rm-sec"));
    }

    @Test
    public void testRemovedCommandNamesDoNotResolve() {
        TerminalModule terminal = new TerminalModule();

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
        TerminalModule terminal = new TerminalModule();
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
        TerminalModule terminal = new TerminalModule();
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
        TerminalModule terminal = new TerminalModule();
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
        TerminalModule terminal = new TerminalModule();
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
        TerminalModule terminal = new TerminalModule();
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

            TerminalModule terminal = new TerminalModule(true);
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

        FileLoggingModule fileLoggingModule = new FileLoggingModule(
            true,
            tempDir.toString(),
            FileLoggingModule.MODE_ALL_IN_ONE,
            "core.log",
            false,
            true,
            true,
            true,
            true,
            true,
            true,
            "terminal-session.log",
            "tasks",
            true
        );

        FileLoggingControllerModule fileLoggingController = new FileLoggingControllerModule(fileLoggingModule);
        assertTrue(fileLoggingController.start().getSuccess());
        ModuleManager.setFileLoggingControllerModule(fileLoggingController);

        TerminalModule terminal = new TerminalModule(true);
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
            Path sessionFile = fileLoggingController.getRunDirectory().resolve("terminal-session.log");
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

            TerminalModule terminal = new TerminalModule(true);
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
            ConsoleControllerModule consoleController = new ConsoleControllerModule(
                new PrintStream(consoleOutput),
                new PrintStream(consoleOutput),
                sourceInput
            );

            TerminalModule terminal = new TerminalModule(true);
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
    public void testTerminalThreadIsDaemonByDefaultAndHonorsExplicitOptOut() throws Exception {
        InputStream originalInput = System.in;
        PipedInputStream terminalInput = new PipedInputStream();
        PipedOutputStream terminalOutput = new PipedOutputStream(terminalInput);

        TerminalModule defaultTerminal = new TerminalModule();
        TerminalModule nonDaemonTerminal = new TerminalModule(false);

        try {
            System.setIn(terminalInput);

            // the default constructor must produce a daemon terminal thread:
            // an interactive input loop never pins JVM exit on its own
            assertTrue(defaultTerminal.start().getSuccess());
            Thread defaultThread = findThreadByName("terminal-thread");
            assertNotNull(defaultThread);
            assertTrue(defaultThread.isDaemon());
            assertTrue(defaultTerminal.stopAndWait(2000));

            // the explicit opt-out still produces a non-daemon thread for
            // hosts that want the terminal to keep the JVM alive
            assertTrue(nonDaemonTerminal.start().getSuccess());
            Thread nonDaemonThread = findThreadByName("terminal-thread");
            assertNotNull(nonDaemonThread);
            assertFalse(nonDaemonThread.isDaemon());
            assertTrue(nonDaemonTerminal.stopAndWait(2000));
        }
        finally {
            System.setIn(originalInput);
            defaultTerminal.stopAndWait(2000);
            nonDaemonTerminal.stopAndWait(2000);
            terminalOutput.close();
        }
    }

    @Test
    public void testInitTerminalRegistersFixedRootEntry() {
        TerminalModule originalTerminal = ModuleManager.fetchTerminal();

        try {
            TestSupport.uninstallFixedRootModule(TerminalModule.class, ModuleManagerModule.TERMINAL_KEY);
            assertNull(ModuleManager.fetchTerminal());
            assertFalse(ModuleManager.existAdditionalModules(ModuleManagerModule.TERMINAL_KEY));

            ModuleManager.initTerminal();

            TerminalModule terminal = ModuleManager.fetchTerminal();
            assertNotNull(terminal);
            assertSame(terminal, ModuleManager.getTerminal());
            assertSame(terminal, ModuleManager.getAdditionalModules(ModuleManagerModule.TERMINAL_KEY));

            // fixed root: keyed and typed replacement/removal are rejected
            assertFalse(ModuleManager.replaceAdditionalModule(ModuleManagerModule.TERMINAL_KEY, new Object()));
            assertFalse(ModuleManager.removeAdditionalModule(ModuleManagerModule.TERMINAL_KEY));
            assertFalse(ModuleManager.replaceModule(TerminalModule.class, new TerminalModule()));
            assertFalse(ModuleManager.removeModule(TerminalModule.class));

            assertSame(terminal, ModuleManager.fetchTerminal());
            assertSame(terminal, ModuleManager.getAdditionalModules(ModuleManagerModule.TERMINAL_KEY));
        }
        finally {
            if (originalTerminal != null)
                ModuleManager.setTerminal(originalTerminal);
            else
                TestSupport.uninstallFixedRootModule(TerminalModule.class, ModuleManagerModule.TERMINAL_KEY);
        }
    }

    @Test
    public void testSetConsoleControllerIsSafelyPublishedAcrossThreads() throws Exception {
        TerminalModule terminal = new TerminalModule(true);

        ConsoleControllerModule firstController = new ConsoleControllerModule(
            new PrintStream(new ByteArrayOutputStream()),
            new PrintStream(new ByteArrayOutputStream()),
            new ByteArrayInputStream(new byte[0])
        );
        ConsoleControllerModule secondController = new ConsoleControllerModule(
            new PrintStream(new ByteArrayOutputStream()),
            new PrintStream(new ByteArrayOutputStream()),
            new ByteArrayInputStream(new byte[0])
        );

        terminal.setConsoleController(firstController);

        final AtomicBoolean stopReading = new AtomicBoolean(false);
        final AtomicReference<Throwable> publicationFailure = new AtomicReference<>();

        // the terminal thread reads consoleController without synchronization,
        // so a concurrent reader must never observe a stale null after the
        // first publication
        Thread readerThread = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    while (!stopReading.get()) {
                        if (terminal.fetchConsoleController() == null) {
                            publicationFailure.set(new AssertionError("Console controller read back as null after publication."));
                            return;
                        }
                    }
                }
                catch (Throwable t) {
                    publicationFailure.set(t);
                }
            }
        });
        readerThread.start();

        for (int swap = 0; swap < 2000; swap++)
            terminal.setConsoleController(swap % 2 == 0 ? firstController : secondController);

        stopReading.set(true);
        readerThread.join(2000);

        assertNull(publicationFailure.get());
        assertNotNull(terminal.fetchConsoleController());
    }

    @Test
    public void testInvokeUnknownCommandFails() {
        TerminalModule terminal = new TerminalModule();

        assertFalse(terminal.invokeCommand("$ missing-test-command").getSuccess());
    }

    @Test
    public void testTerminalLoopSurvivesErrorThrownDuringInputProcessing() throws Exception {
        InputStream originalInput = System.in;
        PipedInputStream terminalInput = new PipedInputStream();
        PipedOutputStream terminalOutput = new PipedOutputStream(terminalInput);

        // the file-logging seam inside processTerminalInput throws an
        // Error once; the terminal loop must log it and keep reading input
        final AtomicBoolean failOnce = new AtomicBoolean(true);
        FileLoggingControllerModule failingController = new FileLoggingControllerModule(new FileLoggingModule()) {
            @Override
            public ProcessingResult<Boolean> recordTerminalSessionInput(
                String input,
                String inputKind
            ) {
                if (failOnce.compareAndSet(true, false))
                    throw new InjectedTerminalError("injected terminal session input error");

                return ProcessingResult.success(LogStatus.INFO, "Terminal session capture is not active.", false);
            }
        };
        ModuleManager.setFileLoggingControllerModule(failingController);

        TerminalModule terminal = new TerminalModule(true);
        final CountDownLatch commandRan = new CountDownLatch(1);

        try {
            terminal.placeCommand("$ survive-error-test-command", new LxCommandInt() {
                @Override
                public void processing() {
                    commandRan.countDown();
                }
            });

            System.setIn(terminalInput);
            terminal.start();

            // this line triggers the injected Error before command dispatch
            terminalOutput.write("junk-line\n".getBytes(StandardCharsets.UTF_8));
            terminalOutput.flush();

            // the loop must survive and still accept and dispatch the next command
            terminalOutput.write("$ survive-error-test-command\n".getBytes(StandardCharsets.UTF_8));
            terminalOutput.flush();

            assertTrue(commandRan.await(3, TimeUnit.SECONDS));

            terminal.stop();
            terminalOutput.close();
            assertTrue(terminal.stopAndWait(2000));
        }
        finally {
            System.setIn(originalInput);
            terminalOutput.close();
            terminal.stopAndWait(2000);
            ModuleManager.setFileLoggingControllerModule(null);
        }
    }

    // TOOLS
    private Thread findThreadByName(
        String threadName
    ) {
        for (Thread thread : Thread.getAllStackTraces().keySet()) {
            if (threadName.equals(thread.getName()) && thread.isAlive())
                return thread;
        }

        return null;
    }

    private static class InjectedTerminalError extends Error {

        private static final long serialVersionUID = 1L;

        InjectedTerminalError(
            String message
        ) {
            super(message);
        }
    }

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
