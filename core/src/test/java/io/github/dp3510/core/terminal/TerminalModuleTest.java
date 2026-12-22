package io.github.dp3510.core.terminal;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.TestSupport;
import io.github.dp3510.core.modules.FileLoggingModule;
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.interfaces.commands.LxTerminalMetaFlagInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.core.ModuleManagerModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandArgSpec;
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.terminal.invocation.TerminalMetaFlagContext;
import io.github.dp3510.core.terminal.invocation.TerminalMetaFlagOutcome;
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
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Scanner;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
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

    // =====================================================================
    // REGISTRY / COMMAND PLACEMENT
    // =====================================================================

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
    public void testFetchCommandNamesReturnsSortedImmutableSnapshot() {
        TerminalModule terminal = new TerminalModule();
        LxCommandInt command = nonInteractiveCommand(new CommandBody() {
            @Override
            public void run(TerminalCommandInvocation invocation) {
            }
        });

        terminal.placeCommand("$ zeta-test-command", command);
        terminal.placeCommand("$ alpha-test-command", command);

        List<String> names = terminal.fetchCommandNames();

        assertNotNull(names);
        assertTrue(names.contains("alpha-test-command"));
        assertTrue(names.contains("zeta-test-command"));
        assertTrue(names.contains("help"));
        assertTrue(names.contains("interrupt"));

        // sorted ascending, bare kebab canonical names (no "$" prefix)
        int alphaIndex = names.indexOf("alpha-test-command");
        int helpIndex = names.indexOf("help");
        int zetaIndex = names.indexOf("zeta-test-command");
        assertTrue(alphaIndex < helpIndex);
        assertTrue(helpIndex < zetaIndex);
        for (String name : names)
            assertFalse(name.startsWith("$"));

        // immutable snapshot
        assertThrows(UnsupportedOperationException.class,
            () -> names.add("injected-command"));

        // snapshot semantics: a later registration does not mutate it
        terminal.placeCommand("$ mid-test-command", command);
        assertFalse(names.contains("mid-test-command"));
        assertTrue(terminal.fetchCommandNames().contains("mid-test-command"));
    }

    @Test
    public void testPlaceCommandDoesNotReplaceExistingCommand() {
        TerminalModule terminal = new TerminalModule();
        LxCommandInt firstCommand = nonInteractiveCommand(new CommandBody() {
            @Override
            public void run(TerminalCommandInvocation invocation) {
            }
        });
        LxCommandInt secondCommand = nonInteractiveCommand(new CommandBody() {
            @Override
            public void run(TerminalCommandInvocation invocation) {
            }
        });

        terminal.placeCommand("$ test-command", firstCommand);
        terminal.placeCommand("$ test-command", secondCommand);

        assertSame(firstCommand, terminal.fetchCommand("$ test-command"));
    }

    @Test
    public void testReplaceCommandReplacesExistingCommand() {
        TerminalModule terminal = new TerminalModule();
        LxCommandInt firstCommand = nonInteractiveCommand(new CommandBody() {
            @Override
            public void run(TerminalCommandInvocation invocation) {
            }
        });
        LxCommandInt secondCommand = nonInteractiveCommand(new CommandBody() {
            @Override
            public void run(TerminalCommandInvocation invocation) {
            }
        });

        terminal.placeCommand("$ test-command", firstCommand);
        terminal.replaceCommand("$ test-command", secondCommand);

        assertSame(secondCommand, terminal.fetchCommand("$ test-command"));
    }

    @Test
    public void testCommandNamesAreNormalized() {
        TerminalModule terminal = new TerminalModule();
        LxCommandInt command = nonInteractiveCommand(new CommandBody() {
            @Override
            public void run(TerminalCommandInvocation invocation) {
            }
        });

        terminal.placeCommand("$ Mixed-Case-Command ", command);

        assertSame(command, terminal.fetchCommand("$ mixed-case-command"));
        assertSame(command, terminal.fetchCommand("$ MIXED-CASE-COMMAND"));
        // bare kebab name resolves identically — "$" is a cosmetic alias
        assertSame(command, terminal.fetchCommand("mixed-case-command"));
    }

    @Test
    public void testPlaceCommandRejectsNonKebabNames() {
        TerminalModule terminal = new TerminalModule();
        LxCommandInt command = nonInteractiveCommand(new CommandBody() {
            @Override
            public void run(TerminalCommandInvocation invocation) {
            }
        });

        // spaces / underscores / leading dash / uppercase-after-strip are
        // all outside [a-z0-9][a-z0-9-]*
        assertFalse(terminal.placeCommand("$ bad name!", command).getSuccess());
        assertFalse(terminal.placeCommand("$ bad_name", command).getSuccess());
        assertFalse(terminal.placeCommand("$ -leading-dash", command).getSuccess());
        assertFalse(terminal.placeCommand("$ under_score-ok", command).getSuccess());
        assertNull(terminal.fetchCommand("bad name!"));
        assertNull(terminal.fetchCommand("bad_name"));

        // a valid kebab name still registers
        assertTrue(terminal.placeCommand("$ valid-kebab-name", command).getSuccess());
        assertSame(command, terminal.fetchCommand("$ valid-kebab-name"));
    }

    @Test
    public void testDollarAliasEquivalenceForms() {
        TerminalModule terminal = new TerminalModule();
        LxCommandInt command = nonInteractiveCommand(new CommandBody() {
            @Override
            public void run(TerminalCommandInvocation invocation) {
            }
        });

        // "$ help", "$help", " help ", "HELP" all normalize to the same
        // canonical bare key (command-contract.md §1.1)
        assertTrue(terminal.placeCommand("$ alias-equiv-command", command).getSuccess());

        assertSame(command, terminal.fetchCommand("alias-equiv-command"));
        assertSame(command, terminal.fetchCommand("$alias-equiv-command"));
        assertSame(command, terminal.fetchCommand("$ alias-equiv-command"));
        assertSame(command, terminal.fetchCommand(" alias-equiv-command "));
        assertSame(command, terminal.fetchCommand("ALIAS-EQUIV-COMMAND"));
        assertSame(command, terminal.fetchCommand("$ALIAS-EQUIV-COMMAND"));

        // registering through the bare name resolves through every alias
        // form identically (place is keep-existing: same instance kept)
        assertTrue(terminal.placeCommand("bare-equiv-command", command).getSuccess());
        assertSame(command, terminal.fetchCommand("$ bare-equiv-command"));
        assertSame(command, terminal.fetchCommand("BARE-EQUIV-COMMAND"));
        assertTrue(terminal.fetchCommandNames().contains("bare-equiv-command"));
        assertFalse(terminal.fetchCommandNames().contains("$ bare-equiv-command"));
    }

    @Test
    public void testDollarSigilEdgeCases() {
        TerminalModule terminal = new TerminalModule();
        LxCommandInt command = nonInteractiveCommand(new CommandBody() {
            @Override
            public void run(TerminalCommandInvocation invocation) {
            }
        });

        // a lone sigil, empty and null names normalize to nothing
        assertNull(terminal.fetchCommand("$"));
        assertNull(terminal.fetchCommand("$ "));
        assertNull(terminal.fetchCommand(""));
        assertNull(terminal.fetchCommand(null));
        assertFalse(terminal.placeCommand("$", command).getSuccess());
        assertFalse(terminal.placeCommand("", command).getSuccess());
        assertFalse(terminal.placeCommand(null, command).getSuccess());

        // only ONE leading "$" is stripped — "$$name" keeps a literal
        // "$" and fails kebab validation / misses the registry
        assertFalse(terminal.placeCommand("$$ double-sigil", command).getSuccess());
        assertNull(terminal.fetchCommand("$$ double-sigil"));
    }

    @Test
    public void testReplaceAndRemoveHonorNormalizationAndKebabRule() {
        TerminalModule terminal = new TerminalModule();
        LxCommandInt firstCommand = nonInteractiveCommand(new CommandBody() {
            @Override
            public void run(TerminalCommandInvocation invocation) {
            }
        });
        LxCommandInt secondCommand = nonInteractiveCommand(new CommandBody() {
            @Override
            public void run(TerminalCommandInvocation invocation) {
            }
        });

        assertTrue(terminal.placeCommand("$ norm-lifecycle-command", firstCommand).getSuccess());

        // replaceCommand applies the same normalization + kebab
        // enforcement as placeCommand
        assertFalse(terminal.replaceCommand("$ bad_name", secondCommand).getSuccess());
        assertTrue(terminal.replaceCommand("$ Norm-Lifecycle-Command", secondCommand).getSuccess());
        assertSame(secondCommand, terminal.fetchCommand("norm-lifecycle-command"));

        // removeCommand resolves through the "$" alias and the canonical
        // bare name identically
        assertTrue(terminal.removeCommand("$ norm-lifecycle-command").getSuccess());
        assertNull(terminal.fetchCommand("norm-lifecycle-command"));
        assertNull(terminal.fetchCommand("$ norm-lifecycle-command"));
    }

    @Test
    public void testCommandNameCollidingWithMetaFlagTokenIsRejected() {
        TerminalModule terminal = new TerminalModule();
        LxCommandInt command = nonInteractiveCommand(new CommandBody() {
            @Override
            public void run(TerminalCommandInvocation invocation) {
            }
        });

        // a consumer meta flag may claim a bare kebab token; command
        // registration must then reject that name (reserved-name rule,
        // command-contract.md §1.1)
        assertTrue(terminal.placeMetaFlag(new StubMetaFlag("custom-reserved-name")).getSuccess());

        assertFalse(terminal.placeCommand("$ custom-reserved-name", command).getSuccess());
        assertFalse(terminal.replaceCommand("custom-reserved-name", command).getSuccess());
        assertNull(terminal.fetchCommand("custom-reserved-name"));

        // a non-colliding kebab name still registers
        assertTrue(terminal.placeCommand("$ still-allowed-name", command).getSuccess());
        assertSame(command, terminal.fetchCommand("still-allowed-name"));
    }

    // =====================================================================
    // META FLAGS
    // =====================================================================

    @Test
    public void testCoreMetaFlagsAreRegistered() {
        TerminalModule terminal = new TerminalModule();

        List<LxTerminalMetaFlagInt> metaFlags = terminal.fetchMetaFlags();
        assertNotNull(metaFlags);
        assertEquals(4, metaFlags.size());

        List<String> tokens = new ArrayList<>();
        for (LxTerminalMetaFlagInt metaFlag : metaFlags) {
            assertNotNull(metaFlag);
            List<String> flagTokens = metaFlag.fetchMetaFlagTokens();
            assertNotNull(flagTokens);
            tokens.addAll(flagTokens);
        }

        assertTrue(tokens.contains("-y"));
        assertTrue(tokens.contains("--help"));
        assertTrue(tokens.contains("--opt"));
        assertTrue(tokens.contains("--change-args"));
    }

    @Test
    public void testPlaceMetaFlagKeepsExistingTokenOwner() {
        TerminalModule terminal = new TerminalModule();

        LxTerminalMetaFlagInt duplicateFlag = new StubMetaFlag("-y");
        LxTerminalMetaFlagInt freshFlag = new StubMetaFlag("--custom-flag");

        // token collision keeps the existing flag and still reports success
        assertTrue(terminal.placeMetaFlag(duplicateFlag).getSuccess());
        assertEquals(4, terminal.fetchMetaFlags().size());

        // a fresh token registers
        assertTrue(terminal.placeMetaFlag(freshFlag).getSuccess());
        assertEquals(5, terminal.fetchMetaFlags().size());
        assertTrue(terminal.fetchMetaFlags().contains(freshFlag));

        // null / tokenless flags are rejected
        assertFalse(terminal.placeMetaFlag(null).getSuccess());
        assertFalse(terminal.placeMetaFlag(new StubMetaFlag()).getSuccess());
    }

    @Test
    public void testCoreMetaFlagArgumentSemantics() {
        TerminalModule terminal = new TerminalModule();

        // the meta-flag contract surface (command-contract.md §1.5):
        // -y, --help and --opt consume no following tokens;
        // --change-args takes the flag-argument tail ("--arg value"
        // pairs)
        boolean foundApproval = false;
        boolean foundHelp = false;
        boolean foundOpt = false;
        boolean foundChangeArgs = false;

        for (LxTerminalMetaFlagInt metaFlag : terminal.fetchMetaFlags()) {
            assertNotNull(metaFlag);
            List<String> flagTokens = metaFlag.fetchMetaFlagTokens();
            assertNotNull(flagTokens);
            assertFalse(flagTokens.isEmpty());

            for (String token : flagTokens) {
                if ("-y".equals(token)) {
                    foundApproval = true;
                    assertFalse(metaFlag.fetchMetaFlagTakesArguments(),
                        "-y must not consume flag arguments");
                }
                else if ("--help".equals(token)) {
                    foundHelp = true;
                    assertFalse(metaFlag.fetchMetaFlagTakesArguments(),
                        "--help must not consume flag arguments");
                }
                else if ("--opt".equals(token)) {
                    foundOpt = true;
                    assertFalse(metaFlag.fetchMetaFlagTakesArguments(),
                        "--opt must not consume flag arguments");
                }
                else if ("--change-args".equals(token)) {
                    foundChangeArgs = true;
                    assertTrue(metaFlag.fetchMetaFlagTakesArguments(),
                        "--change-args consumes the flag-argument tail");
                }
            }

            // every flag declares syntax + description metadata
            assertNotNull(metaFlag.fetchMetaFlagSyntax());
            assertNotNull(metaFlag.fetchMetaFlagDescription());
        }

        assertTrue(foundApproval, "the -y approval meta flag must be registered");
        assertTrue(foundHelp, "the --help meta flag must be registered");
        assertTrue(foundOpt, "the --opt meta flag must be registered");
        assertTrue(foundChangeArgs, "the --change-args meta flag must be registered");
    }

    // =====================================================================
    // INVOKE (trusted programmatic path — no parse, no approval)
    // =====================================================================

    @Test
    public void testInvokeCommandStartsCommandAsynchronously() throws Exception {
        TerminalModule terminal = new TerminalModule();
        final CountDownLatch commandFinished = new CountDownLatch(1);

        terminal.placeCommand("$ async-test-command", nonInteractiveCommand(new CommandBody() {
            @Override
            public void run(TerminalCommandInvocation invocation) {
                commandFinished.countDown();
            }
        }));

        assertTrue(terminal.invokeCommand(
            invocationFor("async-test-inv-1", "async-test-command")).getSuccess());
        assertTrue(commandFinished.await(2, TimeUnit.SECONDS));
    }

    @Test
    public void testInvokeUnknownCommandFails() {
        TerminalModule terminal = new TerminalModule();

        assertFalse(terminal.invokeCommand(
            invocationFor("missing-inv-1", "missing-test-command")).getSuccess());
        assertFalse(terminal.invokeCommand(null).getSuccess());
    }

    @Test
    public void testInterruptCommandInterruptsActiveCommand() throws Exception {
        TerminalModule terminal = new TerminalModule();
        final CountDownLatch commandStarted = new CountDownLatch(1);
        final CountDownLatch commandInterrupted = new CountDownLatch(1);

        terminal.placeCommand("$ interrupt-target-test-command", interactiveCommand(new CommandBody() {
            @Override
            public void run(TerminalCommandInvocation invocation) {
                commandStarted.countDown();
                try {
                    Thread.sleep(10000);
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    commandInterrupted.countDown();
                }
            }
        }));

        assertTrue(terminal.invokeCommand(
            invocationFor("interrupt-target-inv-1", "interrupt-target-test-command")).getSuccess());
        assertTrue(commandStarted.await(2, TimeUnit.SECONDS));
        assertTrue(terminal.invokeCommand(
            invocationFor("interrupt-inv-1", "interrupt")).getSuccess());
        assertTrue(commandInterrupted.await(2, TimeUnit.SECONDS));
        assertTrue(terminal.fetchCommandController().waitForActiveCommand(2000));
    }

    // =====================================================================
    // INPUT LOOP ROUTING (terminal-loop.md §1.4)
    // =====================================================================

    @Test
    public void testBareCommandDispatchesWithoutDollarPrefix() throws Exception {
        InputStream originalInput = System.in;
        PipedInputStream terminalInput = new PipedInputStream();
        PipedOutputStream terminalOutput = new PipedOutputStream(terminalInput);

        TerminalModule terminal = new TerminalModule(true);
        final AtomicInteger dispatchCount = new AtomicInteger(0);

        try {
            terminal.placeCommand("bare-dispatch-command", nonInteractiveCommand(new CommandBody() {
                @Override
                public void run(TerminalCommandInvocation invocation) {
                    dispatchCount.incrementAndGet();
                }
            }));

            System.setIn(terminalInput);
            terminal.start();

            // the "$" sigil is now OPTIONAL — a bare kebab name dispatches
            terminalOutput.write("bare-dispatch-command\n".getBytes(StandardCharsets.UTF_8));
            terminalOutput.write("$ bare-dispatch-command\n".getBytes(StandardCharsets.UTF_8));
            terminalOutput.flush();

            long deadline = System.currentTimeMillis() + 4000;
            while (dispatchCount.get() < 2 && System.currentTimeMillis() < deadline)
                Thread.sleep(50);

            assertEquals(2, dispatchCount.get());

            terminal.stop();
            terminalOutput.close();
            assertTrue(terminal.stopAndWait(2000));
        }
        finally {
            System.setIn(originalInput);
            terminalOutput.close();
            terminal.stopAndWait(2000);
        }
    }

    @Test
    public void testNonDollarLineRoutesToActiveCommandBeforeParse() throws Exception {
        InputStream originalInput = System.in;
        PipedInputStream terminalInput = new PipedInputStream();
        PipedOutputStream terminalOutput = new PipedOutputStream(terminalInput);

        TerminalModule terminal = new TerminalModule(true);
        final BlockingQueue<String> receivedLines = new LinkedBlockingQueue<>();
        final CountDownLatch interactiveStarted = new CountDownLatch(1);
        final CountDownLatch interactiveFinished = new CountDownLatch(1);
        final CountDownLatch targetRan = new CountDownLatch(1);

        try {
            // interactive blocker: occupies the interactive slot and echoes
            // every routed line into the queue until "finish"
            terminal.placeCommand("interactive-blocker", interactiveCommand(new CommandBody() {
                @Override
                public void run(TerminalCommandInvocation invocation) {
                    interactiveStarted.countDown();
                    try {
                        Scanner commandScanner = ModuleManager.getScanner();
                        while (true) {
                            String line = commandScanner.nextLine();
                            receivedLines.add(line);
                            if ("finish".equals(line))
                                break;
                        }
                    }
                    catch (Exception e) {
                        // input stream closed during shutdown — exit quietly
                    }
                    interactiveFinished.countDown();
                }
            }));

            // a REGISTERED command name — if the guard ran after dispatch
            // resolution this line would hijack and run instead of
            // reaching the interactive command's input
            terminal.placeCommand("guard-target-command", nonInteractiveCommand(new CommandBody() {
                @Override
                public void run(TerminalCommandInvocation invocation) {
                    targetRan.countDown();
                }
            }));

            System.setIn(terminalInput);
            terminal.start();

            terminalOutput.write("interactive-blocker\n".getBytes(StandardCharsets.UTF_8));
            terminalOutput.flush();
            assertTrue(interactiveStarted.await(3, TimeUnit.SECONDS));

            // C1r2-N1: a line that would FAIL parsing must still reach the
            // interactive command verbatim — the guard precedes parse
            terminalOutput.write("&& bogus-unparseable\n".getBytes(StandardCharsets.UTF_8));
            terminalOutput.flush();
            assertEquals("&& bogus-unparseable",
                receivedLines.poll(3, TimeUnit.SECONDS));

            // and a line matching a registered command name is routed as
            // input too — never hijacked into dispatch
            terminalOutput.write("guard-target-command\n".getBytes(StandardCharsets.UTF_8));
            terminalOutput.flush();
            assertEquals("guard-target-command",
                receivedLines.poll(3, TimeUnit.SECONDS));
            assertFalse(targetRan.await(500, TimeUnit.MILLISECONDS));

            // release the interactive command
            terminalOutput.write("finish\n".getBytes(StandardCharsets.UTF_8));
            terminalOutput.flush();
            assertTrue(interactiveFinished.await(3, TimeUnit.SECONDS));

            terminal.stop();
            terminalOutput.close();
            assertTrue(terminal.stopAndWait(2000));
        }
        finally {
            System.setIn(originalInput);
            terminalOutput.close();
            terminal.stopAndWait(2000);
        }
    }

    @Test
    public void testDollarPrefixedLineBypassesInteractiveGuard() throws Exception {
        InputStream originalInput = System.in;
        PipedInputStream terminalInput = new PipedInputStream();
        PipedOutputStream terminalOutput = new PipedOutputStream(terminalInput);

        TerminalModule terminal = new TerminalModule(true);
        final BlockingQueue<String> receivedLines = new LinkedBlockingQueue<>();
        final CountDownLatch interactiveStarted = new CountDownLatch(1);
        final CountDownLatch interactiveFinished = new CountDownLatch(1);
        final CountDownLatch escapeRan = new CountDownLatch(1);

        try {
            terminal.placeCommand("escape-blocker", interactiveCommand(new CommandBody() {
                @Override
                public void run(TerminalCommandInvocation invocation) {
                    interactiveStarted.countDown();
                    try {
                        Scanner commandScanner = ModuleManager.getScanner();
                        while (true) {
                            String line = commandScanner.nextLine();
                            receivedLines.add(line);
                            if ("finish".equals(line))
                                break;
                        }
                    }
                    catch (Exception e) {
                        // input stream closed during shutdown — exit quietly
                    }
                    interactiveFinished.countDown();
                }
            }));

            terminal.placeCommand("escape-target-command", nonInteractiveCommand(new CommandBody() {
                @Override
                public void run(TerminalCommandInvocation invocation) {
                    escapeRan.countDown();
                }
            }));

            System.setIn(terminalInput);
            terminal.start();

            terminalOutput.write("escape-blocker\n".getBytes(StandardCharsets.UTF_8));
            terminalOutput.flush();
            assertTrue(interactiveStarted.await(3, TimeUnit.SECONDS));

            // "$" is the escape hatch: it bypasses the interactive guard
            // and dispatches through the parse path even while an
            // interactive command holds the slot
            terminalOutput.write("$ escape-target-command\n".getBytes(StandardCharsets.UTF_8));
            terminalOutput.flush();
            assertTrue(escapeRan.await(3, TimeUnit.SECONDS));

            terminalOutput.write("finish\n".getBytes(StandardCharsets.UTF_8));
            terminalOutput.flush();
            assertTrue(interactiveFinished.await(3, TimeUnit.SECONDS));

            // the "$"-line was never routed into the interactive command
            assertEquals("finish", receivedLines.poll(1, TimeUnit.SECONDS));
            assertNull(receivedLines.poll(300, TimeUnit.MILLISECONDS));

            terminal.stop();
            terminalOutput.close();
            assertTrue(terminal.stopAndWait(2000));
        }
        finally {
            System.setIn(originalInput);
            terminalOutput.close();
            terminal.stopAndWait(2000);
        }
    }

    @Test
    public void testChainDispatchesSegmentsInOrder() throws Exception {
        InputStream originalInput = System.in;
        PipedInputStream terminalInput = new PipedInputStream();
        PipedOutputStream terminalOutput = new PipedOutputStream(terminalInput);

        TerminalModule terminal = new TerminalModule(true);
        final List<String> dispatchLog = Collections.synchronizedList(new ArrayList<>());
        final CountDownLatch secondRan = new CountDownLatch(1);

        try {
            terminal.placeCommand("chain-first", nonInteractiveCommand(new CommandBody() {
                @Override
                public void run(TerminalCommandInvocation invocation) {
                    dispatchLog.add("first-start");
                    try {
                        Thread.sleep(80);
                    }
                    catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                    dispatchLog.add("first-end");
                }
            }));
            terminal.placeCommand("chain-second", nonInteractiveCommand(new CommandBody() {
                @Override
                public void run(TerminalCommandInvocation invocation) {
                    dispatchLog.add("second-start");
                    secondRan.countDown();
                }
            }));

            System.setIn(terminalInput);
            terminal.start();

            terminalOutput.write("chain-first && chain-second\n".getBytes(StandardCharsets.UTF_8));
            terminalOutput.flush();

            assertTrue(secondRan.await(5, TimeUnit.SECONDS));
            Thread.sleep(200);

            // && semantics: the successor dispatches only after the
            // predecessor's bounded completion wait resolves
            assertEquals(
                java.util.Arrays.asList("first-start", "first-end", "second-start"),
                new ArrayList<>(dispatchLog));

            terminal.stop();
            terminalOutput.close();
            assertTrue(terminal.stopAndWait(2000));
        }
        finally {
            System.setIn(originalInput);
            terminalOutput.close();
            terminal.stopAndWait(2000);
        }
    }

    @Test
    public void testChainGateSkipsAfterFailureButStarGateRuns() throws Exception {
        InputStream originalInput = System.in;
        PipedInputStream terminalInput = new PipedInputStream();
        PipedOutputStream terminalOutput = new PipedOutputStream(terminalInput);

        TerminalModule terminal = new TerminalModule(true);
        final List<String> dispatched = Collections.synchronizedList(new ArrayList<>());
        final CountDownLatch alwaysRan = new CountDownLatch(1);

        try {
            terminal.placeCommand("gate-fail", nonInteractiveCommand(new CommandBody() {
                @Override
                public void run(TerminalCommandInvocation invocation) {
                    dispatched.add("fail");
                }
            }));
            // the failing command must report failure so the && successor
            // is gated out — a dedicated command returning an error result
            terminal.replaceCommand("gate-fail", new LxCommandInt() {
                @Override
                public ProcessingResult<Boolean> processing(TerminalCommandInvocation invocation) {
                    dispatched.add("fail");
                    return ProcessingResult.error(LogStatus.ERROR, "intentional gate-fail failure.", false);
                }
                @Override
                public boolean fetchInteractiveInput() {
                    return false;
                }
            });

            terminal.placeCommand("gate-skip", nonInteractiveCommand(new CommandBody() {
                @Override
                public void run(TerminalCommandInvocation invocation) {
                    dispatched.add("skip");
                }
            }));
            terminal.placeCommand("gate-always", nonInteractiveCommand(new CommandBody() {
                @Override
                public void run(TerminalCommandInvocation invocation) {
                    dispatched.add("always");
                    alwaysRan.countDown();
                }
            }));

            System.setIn(terminalInput);
            terminal.start();

            terminalOutput.write("gate-fail && gate-skip &&* gate-always\n".getBytes(StandardCharsets.UTF_8));
            terminalOutput.flush();

            assertTrue(alwaysRan.await(5, TimeUnit.SECONDS));
            Thread.sleep(300);

            assertTrue(dispatched.contains("fail"));
            assertTrue(dispatched.contains("always"));
            assertFalse(dispatched.contains("skip"));

            terminal.stop();
            terminalOutput.close();
            assertTrue(terminal.stopAndWait(2000));
        }
        finally {
            System.setIn(originalInput);
            terminalOutput.close();
            terminal.stopAndWait(2000);
        }
    }

    @Test
    public void testBackslashContinuationJoinsFragments() throws Exception {
        InputStream originalInput = System.in;
        PipedInputStream terminalInput = new PipedInputStream();
        PipedOutputStream terminalOutput = new PipedOutputStream(terminalInput);

        TerminalModule terminal = new TerminalModule(true);
        final CountDownLatch ran = new CountDownLatch(1);
        final AtomicReference<TerminalCommandInvocation> captured = new AtomicReference<>();

        TerminalCommandDocs docs = TerminalCommandDocs.of(
            "Status",
            "continuation test command",
            null,
            java.util.Arrays.asList(
                new TerminalCommandArgSpec("first", null, false, true, false, "first positional", null),
                new TerminalCommandArgSpec("second", null, false, true, false, "second positional", null)
            ),
            null,
            null
        );

        try {
            terminal.placeCommand("continuation-command", commandWithDocs(docs, new CommandBody() {
                @Override
                public void run(TerminalCommandInvocation invocation) {
                    captured.set(invocation);
                    ran.countDown();
                }
            }));

            System.setIn(terminalInput);
            terminal.start();

            // simple-mode continuation: fragment lines accumulate until a
            // non-"\"-terminated line completes the logical line
            terminalOutput.write("continuation-command alpha-\\\n".getBytes(StandardCharsets.UTF_8));
            terminalOutput.flush();
            Thread.sleep(300);
            assertFalse(ran.await(300, TimeUnit.MILLISECONDS));

            // "-y" pre-approves: supplied args would otherwise trigger the
            // approval prompt and the test would have to answer it
            terminalOutput.write("beta -y\n".getBytes(StandardCharsets.UTF_8));
            terminalOutput.flush();

            assertTrue(ran.await(3, TimeUnit.SECONDS));

            TerminalCommandInvocation invocation = captured.get();
            assertNotNull(invocation);
            Map<String, String> arguments = invocation.fetchArguments();
            assertNotNull(arguments);
            assertEquals("alpha-", arguments.get("first"));
            assertEquals("beta", arguments.get("second"));

            terminal.stop();
            terminalOutput.close();
            assertTrue(terminal.stopAndWait(2000));
        }
        finally {
            System.setIn(originalInput);
            terminalOutput.close();
            terminal.stopAndWait(2000);
        }
    }

    @Test
    public void testApprovalPromptedOnlyForSuppliedArguments() throws Exception {
        InputStream originalInput = System.in;
        PipedInputStream terminalInput = new PipedInputStream();
        PipedOutputStream terminalOutput = new PipedOutputStream(terminalInput);

        // session capture is active so approval answers are recorded with
        // the "approval-answer" kind through the controller's seam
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
        final AtomicInteger dispatchCount = new AtomicInteger(0);
        final AtomicReference<TerminalCommandInvocation> bareInvocation = new AtomicReference<>();
        final AtomicReference<TerminalCommandInvocation> approvedInvocation = new AtomicReference<>();

        TerminalCommandDocs docs = TerminalCommandDocs.of(
            "Status",
            "approval test command",
            null,
            java.util.Collections.singletonList(
                new TerminalCommandArgSpec("value", null, false, true, false, "optional value", null)
            ),
            null,
            null
        );

        try {
            terminal.placeCommand("approval-command", commandWithDocs(docs, new CommandBody() {
                @Override
                public void run(TerminalCommandInvocation invocation) {
                    dispatchCount.incrementAndGet();
                    if (invocation.fetchArguments() == null
                        || invocation.fetchArguments().isEmpty())
                        bareInvocation.compareAndSet(null, invocation);
                    else
                        approvedInvocation.compareAndSet(null, invocation);
                }
            }));

            System.setIn(terminalInput);
            terminal.start();

            // all five lines are consumed in FIFO order by the terminal
            // scanner: the bare command needs no approval; the arg-bearing
            // commands each consume their next line as the approval answer
            terminalOutput.write("approval-command\n".getBytes(StandardCharsets.UTF_8));
            terminalOutput.write("approval-command supplied\n".getBytes(StandardCharsets.UTF_8));
            terminalOutput.write("y\n".getBytes(StandardCharsets.UTF_8));
            terminalOutput.write("approval-command denied\n".getBytes(StandardCharsets.UTF_8));
            terminalOutput.write("n\n".getBytes(StandardCharsets.UTF_8));
            terminalOutput.flush();

            long deadline = System.currentTimeMillis() + 6000;
            while (dispatchCount.get() < 2 && System.currentTimeMillis() < deadline)
                Thread.sleep(50);
            Thread.sleep(400);

            assertEquals(2, dispatchCount.get());

            TerminalCommandInvocation bare = bareInvocation.get();
            assertNotNull(bare);
            assertFalse(bare.fetchApproved());

            TerminalCommandInvocation approved = approvedInvocation.get();
            assertNotNull(approved);
            assertTrue(approved.fetchApproved());
            assertEquals("supplied", approved.fetchArguments().get("value"));

            // both approval answers reached the session file as
            // "approval-answer" via the controller's capture seam
            Path sessionFile = fileLoggingController.getRunDirectory().resolve("terminal-session.log");
            assertTrue(waitForSessionContent(sessionFile,
                "[user-input:approval-answer] y", 3000));
            assertTrue(waitForSessionContent(sessionFile,
                "[user-input:approval-answer] n", 3000));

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
    }

    @Test
    public void testApprovalAnswerWithSpecUndeclaredSensitiveFlagIsMasked() throws Exception {
        // SEC-B2 regression (review B2): a --change-args answer naming a
        // sensitive flag that is NOT declared in the command's arg specs
        // survives both spec masking and SecretScrubber (space-separated
        // "--password value" is not a key=value shape) — the seam's
        // sanitizeCaptureText flag-value layer must mask it before the
        // approval-answer capture persists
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

        // docs declare ONLY a non-sensitive arg — "password" is not a
        // spec arg, so spec masking cannot cover it
        TerminalCommandDocs docs = TerminalCommandDocs.of(
            "Status",
            "undeclared-flag approval test command",
            null,
            java.util.Collections.singletonList(
                new TerminalCommandArgSpec("value", null, false, true, false, "optional value", null)
            ),
            null,
            null
        );

        try {
            terminal.placeCommand("undeclared-flag-command", commandWithDocs(docs, new CommandBody() {
                @Override
                public void run(TerminalCommandInvocation invocation) {
                    commandStarted.countDown();
                }
            }));

            System.setIn(terminalInput);
            terminal.start();

            // arg-bearing command triggers the approval prompt; the
            // first answer is a --change-args patch carrying a
            // spec-undeclared sensitive flag (invalid patch → the
            // controller re-prompts, then "n" declines)
            terminalOutput.write("undeclared-flag-command supplied\n".getBytes(StandardCharsets.UTF_8));
            terminalOutput.write("--change-args --password s3cr3t-flag\n".getBytes(StandardCharsets.UTF_8));
            terminalOutput.write("n\n".getBytes(StandardCharsets.UTF_8));
            terminalOutput.flush();

            Path sessionFile = fileLoggingController.getRunDirectory().resolve("terminal-session.log");
            assertTrue(waitForSessionContent(sessionFile,
                "[user-input:approval-answer]", 5000));
            Thread.sleep(500);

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
        // the spec-undeclared sensitive flag VALUE never reaches the
        // session file — the flag-value sanitize layer masked it
        assertFalse(content.contains("s3cr3t-flag"), content);
        assertTrue(content.contains("--password ***"), content);
    }

    // =====================================================================
    // SESSION CAPTURE (maskedLine / kinds)
    // =====================================================================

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

        terminal.placeCommand("capture-input-test-command", interactiveCommand(new CommandBody() {
            @Override
            public void run(TerminalCommandInvocation invocation) {
                commandStarted.countDown();
                ModuleManager.getScanner().nextLine();
                commandFinished.countDown();
            }
        }));

        try {
            System.setIn(terminalInput);
            terminal.start();

            // a command line is recorded with kind [command] — the masked
            // logical line (no sensitive args here, so it equals the typed
            // line minus any "$" sigil)
            terminalOutput.write("capture-input-test-command\n".getBytes(StandardCharsets.UTF_8));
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
        assertEquals(1, countOccurrences(content, "[user-input:command] capture-input-test-command"));
        assertEquals(1, countOccurrences(content, "[user-input:command-answer] command-answer-value"));
        assertEquals(1, countOccurrences(content, "[user-input:invalid] plain-junk-line"));
    }

    @Test
    public void testMaskedLineCaptureMasksSensitiveArgsAcrossChainSegments() throws Exception {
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
        final CountDownLatch ranTwice = new CountDownLatch(2);

        // sensitive values in BOTH chain segments must be masked in the
        // captured maskedLine (C2r2-2 — the secret is not only in the
        // first segment)
        TerminalCommandDocs docs = TerminalCommandDocs.of(
            "Status",
            "masked capture test command",
            null,
            java.util.Collections.singletonList(
                new TerminalCommandArgSpec("secret-value", null, false, false, true, "sensitive value", null)
            ),
            null,
            null
        );

        try {
            terminal.placeCommand("masked-test-command", commandWithDocs(docs, new CommandBody() {
                @Override
                public void run(TerminalCommandInvocation invocation) {
                    ranTwice.countDown();
                }
            }));

            System.setIn(terminalInput);
            terminal.start();

            // -y pre-approves both segments so no prompt interferes
            terminalOutput.write(
                "masked-test-command --secret-value alpha-secret -y && masked-test-command --secret-value beta-secret -y\n"
                    .getBytes(StandardCharsets.UTF_8));
            terminalOutput.flush();

            Path sessionFile = fileLoggingController.getRunDirectory().resolve("terminal-session.log");
            assertTrue(waitForSessionContent(sessionFile,
                "[user-input:command] masked-test-command --secret-value ***", 5000));

            // a malformed chain line is captured as [invalid]
            terminalOutput.write("&& bogus\n".getBytes(StandardCharsets.UTF_8));
            terminalOutput.flush();
            assertTrue(waitForSessionContent(sessionFile,
                "[user-input:invalid] && bogus", 3000));

            assertTrue(ranTwice.await(5, TimeUnit.SECONDS));
            Thread.sleep(300);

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
        assertTrue(content.contains("***"));
        // neither secret — in EITHER segment — ever reaches the session file
        assertFalse(content.contains("alpha-secret"));
        assertFalse(content.contains("beta-secret"));
        // the whole chain is captured ONCE as a single maskedLine entry
        assertEquals(1, countOccurrences(content,
            "[user-input:command] masked-test-command --secret-value ***"));
        assertEquals(1, countOccurrences(content, "[user-input:invalid] && bogus"));
    }

    @Test
    public void testUnroutableLineWithSecretShapeIsScrubbedBeforeCapture() throws Exception {
        // SEC-A1: an unroutable/invalid line has no resolvable docs, so
        // spec masking cannot help — the SecretScrubber fallback must
        // redact recognizable key=value secrets before capture
        InputStream originalInput = System.in;
        PipedInputStream terminalInput = new PipedInputStream();
        PipedOutputStream terminalOutput = new PipedOutputStream(terminalInput);

        FileLoggingModule fileLoggingModule = new FileLoggingModule(
            true, tempDir.toString(), FileLoggingModule.MODE_ALL_IN_ONE,
            "core.log", false, true, true, true, true, true, true,
            "terminal-session.log", "tasks", true
        );

        FileLoggingControllerModule fileLoggingController = new FileLoggingControllerModule(fileLoggingModule);
        assertTrue(fileLoggingController.start().getSuccess());
        ModuleManager.setFileLoggingControllerModule(fileLoggingController);

        TerminalModule terminal = new TerminalModule(true);

        try {
            System.setIn(terminalInput);
            terminal.start();

            // unknown command carrying a secret-shaped argument
            terminalOutput.write(
                "no-such-command --api-key hunter2-secret\n"
                    .getBytes(StandardCharsets.UTF_8));
            terminalOutput.flush();

            // a bare secret-shaped fragment (unparseable as a command)
            terminalOutput.write(
                "password=hunter3-lonely\n".getBytes(StandardCharsets.UTF_8));
            terminalOutput.flush();

            Path sessionFile = fileLoggingController.getRunDirectory().resolve("terminal-session.log");
            assertTrue(waitForSessionContent(sessionFile,
                "[user-input:invalid]", 5000));
            Thread.sleep(400);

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
        // NEITHER secret shape ever reaches the session file
        assertFalse(content.contains("hunter2-secret"), content);
        assertFalse(content.contains("hunter3-lonely"), content);
        // the scrubbed forms ARE captured (redaction marker present)
        assertTrue(content.contains("<redacted>"), content);
    }

    @Test
    public void testInteractiveAnswerWithSecretShapeIsScrubbedBeforeCapture() throws Exception {
        // SEC-A3: an interactive command receives the RAW answer, but
        // the session capture gets the SecretScrubber-scrubbed copy
        InputStream originalInput = System.in;
        PipedInputStream terminalInput = new PipedInputStream();
        PipedOutputStream terminalOutput = new PipedOutputStream(terminalInput);

        FileLoggingModule fileLoggingModule = new FileLoggingModule(
            true, tempDir.toString(), FileLoggingModule.MODE_ALL_IN_ONE,
            "core.log", false, true, true, true, true, true, true,
            "terminal-session.log", "tasks", true
        );

        FileLoggingControllerModule fileLoggingController = new FileLoggingControllerModule(fileLoggingModule);
        assertTrue(fileLoggingController.start().getSuccess());
        ModuleManager.setFileLoggingControllerModule(fileLoggingController);

        TerminalModule terminal = new TerminalModule(true);
        final CountDownLatch commandStarted = new CountDownLatch(1);
        final CountDownLatch commandFinished = new CountDownLatch(1);
        final AtomicReference<String> rawAnswer = new AtomicReference<>();

        terminal.placeCommand("secret-answer-command", interactiveCommand(new CommandBody() {
            @Override
            public void run(TerminalCommandInvocation invocation) {
                commandStarted.countDown();
                rawAnswer.set(ModuleManager.getScanner().nextLine());
                commandFinished.countDown();
            }
        }));

        try {
            System.setIn(terminalInput);
            terminal.start();

            terminalOutput.write("secret-answer-command\n".getBytes(StandardCharsets.UTF_8));
            terminalOutput.flush();
            assertTrue(commandStarted.await(3, TimeUnit.SECONDS));

            terminalOutput.write("api_key=s3cr3t-answer\n".getBytes(StandardCharsets.UTF_8));
            terminalOutput.flush();
            assertTrue(commandFinished.await(3, TimeUnit.SECONDS));

            // the command itself still receives the RAW answer
            assertEquals("api_key=s3cr3t-answer", rawAnswer.get());

            Path sessionFile = fileLoggingController.getRunDirectory().resolve("terminal-session.log");
            assertTrue(waitForSessionContent(sessionFile,
                "[user-input:command-answer]", 3000));
            Thread.sleep(400);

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
        // the command-answer capture is scrubbed — the raw secret never
        // reaches terminal-session.log even though the command saw it
        assertFalse(content.contains("s3cr3t-answer"), content);
        assertTrue(content.contains("<redacted>"), content);
    }

    @Test
    public void testContinuationFragmentsAreNeverCapturedRaw() throws Exception {
        // SEC-A2: trailing-\ fragments buffer WITHOUT capture; only the
        // JOINED logical line is captured once at its terminal route —
        // masked for commands, scrubbed for invalid lines
        InputStream originalInput = System.in;
        PipedInputStream terminalInput = new PipedInputStream();
        PipedOutputStream terminalOutput = new PipedOutputStream(terminalInput);

        FileLoggingModule fileLoggingModule = new FileLoggingModule(
            true, tempDir.toString(), FileLoggingModule.MODE_ALL_IN_ONE,
            "core.log", false, true, true, true, true, true, true,
            "terminal-session.log", "tasks", true
        );

        FileLoggingControllerModule fileLoggingController = new FileLoggingControllerModule(fileLoggingModule);
        assertTrue(fileLoggingController.start().getSuccess());
        ModuleManager.setFileLoggingControllerModule(fileLoggingController);

        TerminalModule terminal = new TerminalModule(true);
        final CountDownLatch ranOnce = new CountDownLatch(1);

        TerminalCommandDocs docs = TerminalCommandDocs.of(
            "Status",
            "continuation capture test command",
            null,
            java.util.Collections.singletonList(
                new TerminalCommandArgSpec("secret-value", null, false, false, true, "sensitive value", null)
            ),
            null,
            null
        );

        try {
            terminal.placeCommand("continuation-test-command", commandWithDocs(docs, new CommandBody() {
                @Override
                public void run(TerminalCommandInvocation invocation) {
                    ranOnce.countDown();
                }
            }));

            System.setIn(terminalInput);
            terminal.start();

            // fragment 1 carries the sensitive arg and ends with "\"
            terminalOutput.write(
                "continuation-test-command --secret-value cont-secret \\\n"
                    .getBytes(StandardCharsets.UTF_8));
            terminalOutput.flush();
            // fragment 2 completes the logical line (-y approves)
            terminalOutput.write("-y\n".getBytes(StandardCharsets.UTF_8));
            terminalOutput.flush();

            Path sessionFile = fileLoggingController.getRunDirectory().resolve("terminal-session.log");
            assertTrue(waitForSessionContent(sessionFile,
                "[user-input:command] continuation-test-command --secret-value ***", 5000));
            assertTrue(ranOnce.await(5, TimeUnit.SECONDS));
            Thread.sleep(400);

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
        // the joined line was captured ONCE, masked — no fragment ever
        // reached the file and the secret value is absent
        assertFalse(content.contains("cont-secret"), content);
        assertEquals(1, countOccurrences(content,
            "[user-input:command] continuation-test-command --secret-value ***"));
    }

    // =====================================================================
    // LIFECYCLE (unchanged behavior)
    // =====================================================================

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

            terminal.placeCommand("input-routing-test-command", interactiveCommand(new CommandBody() {
                @Override
                public void run(TerminalCommandInvocation invocation) {
                    commandStarted.countDown();
                    receivedInput.set(ModuleManager.getScanner().nextLine());
                    inputReceived.countDown();
                }
            }));

            terminal.start();

            terminalOutput.write("input-routing-test-command\n".getBytes(StandardCharsets.UTF_8));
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
            terminal.placeCommand("survive-error-test-command", nonInteractiveCommand(new CommandBody() {
                @Override
                public void run(TerminalCommandInvocation invocation) {
                    commandRan.countDown();
                }
            }));

            System.setIn(terminalInput);
            terminal.start();

            // this line triggers the injected Error before command dispatch
            terminalOutput.write("junk-line\n".getBytes(StandardCharsets.UTF_8));
            terminalOutput.flush();

            // the loop must survive and still accept and dispatch the next command
            terminalOutput.write("survive-error-test-command\n".getBytes(StandardCharsets.UTF_8));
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

    // =====================================================================
    // HELPERS
    // =====================================================================

    private interface CommandBody {
        void run(TerminalCommandInvocation invocation) throws Exception;
    }

    private static TerminalCommandInvocation invocationFor(
        String invocationId,
        String commandName
    ) {
        return new TerminalCommandInvocation(
            invocationId,
            commandName,
            null,
            false,
            commandName
        );
    }

    // non-interactive command: does not occupy the interactive input slot
    private static LxCommandInt nonInteractiveCommand(
        final CommandBody body
    ) {
        return new LxCommandInt() {
            @Override
            public ProcessingResult<Boolean> processing(
                TerminalCommandInvocation invocation
            ) {
                try {
                    body.run(invocation);
                }
                catch (Exception e) {
                    return ProcessingResult.error(LogStatus.EXCEPTION,
                        "Exception while running test command.", e);
                }

                return ProcessingResult.success(LogStatus.INFO,
                    "Test command finished.", true);
            }

            @Override
            public boolean fetchInteractiveInput() {
                return false;
            }
        };
    }

    // interactive command: occupies the interactive input slot (explicit
    // fetchInteractiveInput()=true opt-in — the LxCommandInt default is
    // false since 2.0.0) so prompt answers route through writeCommandInput
    private static LxCommandInt interactiveCommand(
        final CommandBody body
    ) {
        return new LxCommandInt() {
            @Override
            public ProcessingResult<Boolean> processing(
                TerminalCommandInvocation invocation
            ) {
                try {
                    body.run(invocation);
                }
                catch (Exception e) {
                    return ProcessingResult.error(LogStatus.EXCEPTION,
                        "Exception while running interactive test command.", e);
                }

                return ProcessingResult.success(LogStatus.INFO,
                    "Interactive test command finished.", true);
            }

            @Override
            public boolean fetchInteractiveInput() {
                return true;
            }
        };
    }

    private static LxCommandInt commandWithDocs(
        final TerminalCommandDocs docs,
        final CommandBody body
    ) {
        return new LxCommandInt() {
            @Override
            public ProcessingResult<Boolean> processing(
                TerminalCommandInvocation invocation
            ) {
                try {
                    body.run(invocation);
                }
                catch (Exception e) {
                    return ProcessingResult.error(LogStatus.EXCEPTION,
                        "Exception while running documented test command.", e);
                }

                return ProcessingResult.success(LogStatus.INFO,
                    "Documented test command finished.", true);
            }

            @Override
            public boolean fetchInteractiveInput() {
                return false;
            }

            @Override
            public TerminalCommandDocs fetchCommandDocs() {
                return docs;
            }
        };
    }

    // minimal LxTerminalMetaFlagInt stub for placeMetaFlag registry tests
    private static class StubMetaFlag implements LxTerminalMetaFlagInt {

        private final List<String> TOKENS;

        StubMetaFlag(String... tokens) {
            this.TOKENS = tokens == null
                ? Collections.emptyList()
                : java.util.Arrays.asList(tokens);
        }

        @Override
        public List<String> fetchMetaFlagTokens() {
            return this.TOKENS;
        }

        @Override
        public String fetchMetaFlagSyntax() {
            return this.TOKENS.isEmpty() ? "<none>" : this.TOKENS.get(0);
        }

        @Override
        public String fetchMetaFlagDescription() {
            return "test stub meta flag";
        }

        @Override
        public boolean fetchMetaFlagTakesArguments() {
            return false;
        }

        @Override
        public ProcessingResult<TerminalMetaFlagOutcome> apply(
            TerminalCommandInvocation invocation,
            List<String> flagArguments,
            TerminalMetaFlagContext context
        ) {
            return ProcessingResult.success(LogStatus.INFO,
                "Stub meta flag applied.",
                TerminalMetaFlagOutcome.continueOutcome(null));
        }
    }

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
