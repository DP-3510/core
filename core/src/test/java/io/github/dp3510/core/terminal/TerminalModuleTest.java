package io.github.dp3510.core.terminal;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.TestSupport;
import io.github.dp3510.core.modules.FileLoggingModule;
import io.github.dp3510.core.interfaces.commands.LxCommandControllerInt;
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.interfaces.commands.LxTerminalMetaFlagInt;
import io.github.dp3510.core.interfaces.terminal.LxSecretInputInt;
import io.github.dp3510.core.interfaces.terminal.LxTerminalFrontendInt;
import io.github.dp3510.core.interfaces.terminal.LxTerminalInputGateInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.core.ModuleManagerModule;
import io.github.dp3510.core.modules.RuntimeResilienceConfigurationsModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandArgSpec;
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.terminal.invocation.TerminalMetaFlagContext;
import io.github.dp3510.core.terminal.invocation.TerminalMetaFlagOutcome;
import io.github.dp3510.core.terminal.tools.CommandInputStreamModule;
import io.github.dp3510.core.terminal.tools.ConsoleControllerModule;
import io.github.dp3510.core.terminal.tools.SecretInputModule;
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
        assertNotNull(terminal.fetchCommand("$ var"));
        assertNotNull(terminal.fetchCommand("$ var-get"));
        assertNotNull(terminal.fetchCommand("$ var-set"));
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
        assertNull(terminal.fetchCommand("$ edit-var"));
        assertNull(terminal.fetchCommand("$ edit-var"));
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
    // SECRET INPUT LANE (lifecycle-hardening c-05)
    // =====================================================================

    @Test
    public void testSecretLaneMaskedReadDeliversSecretAndCapturesMarker() throws Exception {
        // masked path: the pending-secret flag is already armed when the
        // terminal loop reaches its top-of-iteration check, so
        // processPendingSecretInput engages LxSecretInputInt.readSecret
        // INSTEAD of the scanner line read; the returned char[] flows
        // through writeSecretCommandInput into the command input stream
        // and the session capture records only the "<secret>" marker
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

        // hermetic secret-input stub: interactive available, returns a
        // fixed secret char[] per call and records the call arguments
        StubSecretInput secretInput = new StubSecretInput(true, "masked-s3cr3t");
        LxSecretInputInt previousSecretInput =
            ModuleManager.getModule(LxSecretInputInt.class);
        if (!ModuleManager.replaceModule(LxSecretInputInt.class, secretInput))
            ModuleManager.addModule(LxSecretInputInt.class, secretInput);

        // distinctive max-length knob proves the live config plumbing —
        // processPendingSecretInput must pass it to readSecret verbatim
        RuntimeResilienceConfigurationsModule previousResilience =
            ModuleManager.getModule(RuntimeResilienceConfigurationsModule.class);
        RuntimeResilienceConfigurationsModule resilienceConfig =
            new RuntimeResilienceConfigurationsModule(
                50, 4, 1000L, 80, 4096L, 250L, true, "", 5000L, 60000L,
                true, 2048);
        if (!ModuleManager.replaceModule(
                RuntimeResilienceConfigurationsModule.class, resilienceConfig))
            ModuleManager.addModule(
                RuntimeResilienceConfigurationsModule.class, resilienceConfig);

        // stub controller: the secret flag is armed BEFORE start so the
        // first loop iteration engages the masked lane deterministically
        // (the production flag is raised asynchronously by the command
        // thread — see the fallback-path test for that route); the
        // DEFAULT writeSecretCommandInput implementation is kept so the
        // real CommandInputStreamModule.writeSecret queue is exercised
        StubSecretCommandController commandController =
            new StubSecretCommandController();
        commandController.SECRET_EXPECTED.set(true);

        TerminalModule terminal = new TerminalModule(true, commandController);

        try {
            System.setIn(terminalInput);
            terminal.start();

            Path sessionFile = fileLoggingController.getRunDirectory()
                .resolve("terminal-session.log");
            assertTrue(waitForSessionContent(sessionFile,
                "[user-input:command-answer] <secret>", 5000));

            // the masked read ran exactly once with the configured
            // max length and a null prompt (the command renders its own)
            long readDeadline = System.currentTimeMillis() + 2000;
            while (secretInput.fetchReadCalls() < 1
                && System.currentTimeMillis() < readDeadline)
                Thread.sleep(50);
            assertEquals(1, secretInput.fetchReadCalls());
            Thread.sleep(300);
            assertEquals(1, secretInput.fetchReadCalls());
            assertEquals(2048, secretInput.fetchLastMaxLength());
            assertNull(secretInput.fetchLastPrompt());

            // the command-side stream received the secret as an ordinary
            // line ("masked-s3cr3t\n" queued by writeSecret)
            String delivered = new Scanner(
                commandController.fetchCommandInputStream()).nextLine();
            assertEquals("masked-s3cr3t", delivered);

            // the ordinary writeCommandInput path was never used
            assertTrue(commandController.fetchWrittenInputs().isEmpty());

            terminal.stop();
            terminalOutput.close();
            assertTrue(terminal.stopAndWait(2000));
        }
        finally {
            System.setIn(originalInput);
            terminalOutput.close();
            terminal.stopAndWait(2000);
            fileLoggingController.close();

            if (previousSecretInput == null)
                ModuleManager.removeModule(LxSecretInputInt.class);
            else
                ModuleManager.replaceModule(
                    LxSecretInputInt.class, previousSecretInput);

            if (previousResilience == null)
                ModuleManager.removeModule(
                    RuntimeResilienceConfigurationsModule.class);
            else
                ModuleManager.replaceModule(
                    RuntimeResilienceConfigurationsModule.class,
                    previousResilience);
        }

        Path sessionFile = fileLoggingController.getRunDirectory()
            .resolve("terminal-session.log");
        assertTrue(Files.exists(sessionFile));

        String content = new String(
            Files.readAllBytes(sessionFile), StandardCharsets.UTF_8);
        // the marker — never the value — is what session capture holds
        assertTrue(content.contains("[user-input:command-answer] <secret>"));
        assertFalse(content.contains("masked-s3cr3t"), content);
    }

    @Test
    public void testSecretLaneMaskedReadEngagesWhenFlagRisesWhileParked() throws Exception {
        // regression for the review finding: the secret flag rises
        // ASYNCHRONOUSLY on the command thread AFTER the terminal
        // thread parked in its input wait — with ZERO bytes typed the
        // parked wait's poll must still engage the masked lane. Under
        // the pre-fix unbounded hasNextLine() block this test deadlocks:
        // the flag is never observed and readSecret is never called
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

        StubSecretInput secretInput = new StubSecretInput(true, "parked-s3cr3t");
        LxSecretInputInt previousSecretInput =
            ModuleManager.getModule(LxSecretInputInt.class);
        if (!ModuleManager.replaceModule(LxSecretInputInt.class, secretInput))
            ModuleManager.addModule(LxSecretInputInt.class, secretInput);

        RuntimeResilienceConfigurationsModule previousResilience =
            ModuleManager.getModule(RuntimeResilienceConfigurationsModule.class);
        RuntimeResilienceConfigurationsModule resilienceConfig =
            new RuntimeResilienceConfigurationsModule(
                50, 4, 1000L, 80, 4096L, 250L, true, "", 5000L, 60000L,
                true, 2048);
        if (!ModuleManager.replaceModule(
                RuntimeResilienceConfigurationsModule.class, resilienceConfig))
            ModuleManager.addModule(
                RuntimeResilienceConfigurationsModule.class, resilienceConfig);

        // the flag starts DISARMED — the terminal loop parks in
        // awaitTerminalInput with available()=0; the test thread then
        // raises the flag exactly like the command thread does
        StubSecretCommandController commandController =
            new StubSecretCommandController();

        TerminalModule terminal = new TerminalModule(true, commandController);

        try {
            System.setIn(terminalInput);
            terminal.start();

            // let the loop finish its 500 ms startup sleep and settle
            // into the parked poll — NO input bytes are ever written,
            // so available() stays 0 the whole time
            Thread.sleep(1200);
            assertEquals(0, secretInput.fetchReadCalls());

            // asynchronous flag rise — the masked lane must engage
            // within a few poll intervals without any typed input
            commandController.SECRET_EXPECTED.set(true);

            long readDeadline = System.currentTimeMillis() + 3000;
            while (secretInput.fetchReadCalls() < 1
                && System.currentTimeMillis() < readDeadline)
                Thread.sleep(25);
            assertEquals(1, secretInput.fetchReadCalls());

            // give the delivery + capture a beat, then prove the flag
            // was consumed and the masked read did NOT repeat
            Thread.sleep(300);
            assertEquals(1, secretInput.fetchReadCalls());
            assertFalse(commandController.SECRET_EXPECTED.get());

            String delivered = new Scanner(
                commandController.fetchCommandInputStream()).nextLine();
            assertEquals("parked-s3cr3t", delivered);
            assertTrue(commandController.fetchWrittenInputs().isEmpty());

            terminal.stop();
            terminalOutput.close();
            assertTrue(terminal.stopAndWait(2000));
        }
        finally {
            System.setIn(originalInput);
            terminalOutput.close();
            terminal.stopAndWait(2000);
            fileLoggingController.close();

            if (previousSecretInput == null)
                ModuleManager.removeModule(LxSecretInputInt.class);
            else
                ModuleManager.replaceModule(
                    LxSecretInputInt.class, previousSecretInput);

            if (previousResilience == null)
                ModuleManager.removeModule(
                    RuntimeResilienceConfigurationsModule.class);
            else
                ModuleManager.replaceModule(
                    RuntimeResilienceConfigurationsModule.class,
                    previousResilience);
        }

        Path sessionFile = fileLoggingController.getRunDirectory()
            .resolve("terminal-session.log");
        assertTrue(Files.exists(sessionFile));

        String content = new String(
            Files.readAllBytes(sessionFile), StandardCharsets.UTF_8);
        assertTrue(content.contains("[user-input:command-answer] <secret>"));
        assertFalse(content.contains("parked-s3cr3t"), content);
    }

    @Test
    public void testSecretLanePipedMaskedReadDeliversSecretEndToEnd() throws Exception {
        // secret-zero s2/s7 TERMINAL-LEVEL piped proof: the REAL
        // SecretInputModule — bound to the SAME piped stream the
        // terminal reads (shared InterruptibleInputStreamModule pump,
        // sequential consumption) — collects the secret answer as
        // char[] on NON-TTY input and delivers it through
        // writeSecretCommandInput. The flag is raised asynchronously by
        // a REAL interactive command exactly like production; the
        // counting wrapper proves readSecret (the masked lane) ran —
        // not the String fallback — and the session capture holds only
        // the "<secret>" marker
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

        // the REAL masked lane bound to the piped session stream —
        // the s7 additive SecretInputModule(InputStream) seam; wrapped
        // in a call counter so the test can prove the masked read ran
        CountingSecretInput secretInput =
            new CountingSecretInput(new SecretInputModule(terminalInput));
        LxSecretInputInt previousSecretInput =
            ModuleManager.getModule(LxSecretInputInt.class);
        if (!ModuleManager.replaceModule(LxSecretInputInt.class, secretInput))
            ModuleManager.addModule(LxSecretInputInt.class, secretInput);

        // REAL command controller: the command raises the pending-
        // secret flag on its own thread — the production timing
        TerminalModule terminal = new TerminalModule(true);
        final CountDownLatch commandStarted = new CountDownLatch(1);
        final CountDownLatch commandFinished = new CountDownLatch(1);
        final AtomicBoolean secretExpected = new AtomicBoolean(false);
        final AtomicReference<String> receivedAnswer = new AtomicReference<>();

        terminal.placeCommand("piped-secret-e2e", new LxCommandInt() {
            @Override
            public ProcessingResult<Boolean> processing(
                TerminalCommandInvocation invocation
            ) {
                try {
                    secretExpected.set(true);
                    commandStarted.countDown();
                    receivedAnswer.set(ModuleManager.getScanner().nextLine());
                    commandFinished.countDown();
                }
                catch (Exception e) {
                    return ProcessingResult.error(LogStatus.EXCEPTION,
                        "Piped secret e2e command failed.", e);
                }
                return ProcessingResult.success(LogStatus.INFO,
                    "Piped secret e2e command finished.", true);
            }

            @Override
            public boolean fetchInteractiveInput() {
                return true;
            }

            @Override
            public boolean fetchSecretInputExpected() {
                return secretExpected.get();
            }

            @Override
            public void consumeSecretInputExpected() {
                secretExpected.set(false);
            }
        });

        try {
            System.setIn(terminalInput);
            terminal.start();

            terminalOutput.write("piped-secret-e2e\n"
                .getBytes(StandardCharsets.UTF_8));
            terminalOutput.flush();
            assertTrue(commandStarted.await(3, TimeUnit.SECONDS));

            // the flag is now pending on the command thread; the
            // terminal's next await poll engages the masked lane, which
            // blocks on the shared pump until these bytes arrive
            terminalOutput.write("e2e-piped-s3cr3t\n"
                .getBytes(StandardCharsets.UTF_8));
            terminalOutput.flush();
            assertTrue(commandFinished.await(5, TimeUnit.SECONDS));

            // the command-side stream received the secret verbatim —
            // delivered as bytes through writeSecret, never as a
            // terminal-side String on the masked lane
            assertEquals("e2e-piped-s3cr3t", receivedAnswer.get());
            assertFalse(secretExpected.get());

            // the masked lane ran EXACTLY once — proof the answer went
            // through readSecret, not the interactive-guard String path
            long readDeadline = System.currentTimeMillis() + 2000;
            while (secretInput.fetchReadCalls() < 1
                && System.currentTimeMillis() < readDeadline)
                Thread.sleep(25);
            assertEquals(1, secretInput.fetchReadCalls());
            Thread.sleep(300);
            assertEquals(1, secretInput.fetchReadCalls());

            terminal.stop();
            terminalOutput.close();
            assertTrue(terminal.stopAndWait(2000));
        }
        finally {
            System.setIn(originalInput);
            terminalOutput.close();
            terminal.stopAndWait(2000);
            fileLoggingController.close();

            if (previousSecretInput == null)
                ModuleManager.removeModule(LxSecretInputInt.class);
            else
                ModuleManager.replaceModule(
                    LxSecretInputInt.class, previousSecretInput);
        }

        Path sessionFile = fileLoggingController.getRunDirectory()
            .resolve("terminal-session.log");
        assertTrue(Files.exists(sessionFile));

        String content = new String(
            Files.readAllBytes(sessionFile), StandardCharsets.UTF_8);
        // the marker — never the value — is what session capture holds
        assertTrue(content.contains("[user-input:command-answer] <secret>"), content);
        assertFalse(content.contains("e2e-piped-s3cr3t"), content);
    }

    @Test
    public void testSecretLaneEditorFlagRisesMidEditDeliversViaCharArrayLane() throws Exception {
        // s3 micro-window (documented residual, now pinned): in EDITOR
        // mode the secret flag rises AFTER the last snapshot publish —
        // i.e. while the operator is mid-edit and the terminal thread
        // is parked inside the editor's readNewLine, where no await
        // cycle runs. submitLine therefore sees the stale FALSE
        // snapshot and commits through the NORMAL path; the command
        // loop's post-read LIVE isSecretInputExpected() check still
        // routes the delivered bytes through decodeSecretLineChars +
        // writeSecretCommandInput — char[] end-to-end on the delivery
        // lane (the transient editor String is the documented c-07
        // JVM-erasure residual). The masked readSecret must NOT fire:
        // the flag rose while parked, not during an await cycle
        InputStream originalInput = System.in;
        PipedInputStream terminalInput = new PipedInputStream();
        PipedOutputStream terminalOutput = new PipedOutputStream(terminalInput);
        ByteArrayOutputStream consoleCapture = new ByteArrayOutputStream();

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

        // masked lane AVAILABLE — proving it does not preempt a
        // mid-edit commit; fetchReadCalls must stay 0
        StubSecretInput secretInput = new StubSecretInput(true, "masked-never-used");
        LxSecretInputInt previousSecretInput =
            ModuleManager.getModule(LxSecretInputInt.class);
        if (!ModuleManager.replaceModule(LxSecretInputInt.class, secretInput))
            ModuleManager.addModule(LxSecretInputInt.class, secretInput);

        // editor-mode console controller over the same piped input —
        // setConsoleController bypasses processing() (no real console
        // in tests) so start() takes the TerminalInputStreamModule
        // branch and the line editor drives the session
        ConsoleControllerModule consoleController = new ConsoleControllerModule(
            new PrintStream(consoleCapture, true, "UTF-8"),
            new PrintStream(new ByteArrayOutputStream()),
            terminalInput);

        StubSecretCommandController commandController =
            new StubSecretCommandController();

        TerminalModule terminal = new TerminalModule(true, commandController);
        terminal.setConsoleController(consoleController);

        try {
            System.setIn(terminalInput);
            terminal.start();

            // let the loop finish its startup sleep, then type a
            // PARTIAL line — no newline, so the editor consumes the
            // keystrokes and parks inside readNewLine mid-edit
            Thread.sleep(1200);
            terminalOutput.write("mid-edit-s3cr3t"
                .getBytes(StandardCharsets.UTF_8));
            terminalOutput.flush();

            // wait until the editor's live echo proves the keystrokes
            // were consumed — the terminal thread is now parked inside
            // readNewLine and NO snapshot publish can run until submit
            long echoDeadline = System.currentTimeMillis() + 5000;
            while (System.currentTimeMillis() < echoDeadline) {
                String echoed = new String(
                    consoleCapture.toByteArray(), StandardCharsets.UTF_8);
                if (echoed.contains("mid-edit-s3cr3t"))
                    break;
                Thread.sleep(50);
            }
            String echoedBeforeFlag = new String(
                consoleCapture.toByteArray(), StandardCharsets.UTF_8);
            assertTrue(echoedBeforeFlag.contains("mid-edit-s3cr3t"),
                "The editor must have consumed the partial line before the flag rises: " + echoedBeforeFlag);

            // THE MICRO-WINDOW: the flag rises while the edit is
            // parked — the last published snapshot is still false
            commandController.SECRET_EXPECTED.set(true);

            // submit the line — normal commit (stale snapshot), then
            // the post-read live check routes char[] delivery
            terminalOutput.write("\n".getBytes(StandardCharsets.UTF_8));
            terminalOutput.flush();

            // the "<secret>" marker is recorded AFTER
            // writeSecretCommandInput returns — waiting for it proves
            // the secret line is already queued before nextLine() (a
            // bare nextLine here could block forever on a regression)
            Path sessionFile = fileLoggingController.getRunDirectory()
                .resolve("terminal-session.log");
            assertTrue(waitForSessionContent(sessionFile,
                "[user-input:command-answer] <secret>", 5000));

            String delivered = new Scanner(
                commandController.fetchCommandInputStream()).nextLine();
            assertEquals("mid-edit-s3cr3t", delivered);

            // delivered through the byte/char[] lane — the masked
            // readSecret never ran and the flag was consumed by
            // writeSecretCommandInput
            assertEquals(0, secretInput.fetchReadCalls());
            assertFalse(commandController.SECRET_EXPECTED.get());
            assertTrue(commandController.fetchWrittenInputs().isEmpty());

            terminal.stop();
            terminalOutput.close();
            assertTrue(terminal.stopAndWait(2000));
        }
        finally {
            System.setIn(originalInput);
            terminalOutput.close();
            terminal.stopAndWait(2000);
            fileLoggingController.close();

            if (previousSecretInput == null)
                ModuleManager.removeModule(LxSecretInputInt.class);
            else
                ModuleManager.replaceModule(
                    LxSecretInputInt.class, previousSecretInput);
        }

        Path sessionFile = fileLoggingController.getRunDirectory()
            .resolve("terminal-session.log");
        assertTrue(Files.exists(sessionFile));

        String content = new String(
            Files.readAllBytes(sessionFile), StandardCharsets.UTF_8);
        assertTrue(content.contains("[user-input:command-answer] <secret>"), content);
        // s3-review-L2 documented residual: the flag rose mid-edit, so
        // submitLine took the editor's NORMAL branch (stale FALSE
        // snapshot) — the typed chars were live-echoed per keystroke
        // and the submit echo re-rendered the line, and the session
        // mirror captures console output verbatim. The capture
        // CONTRACT is marker-only on the [user-input:...] RECORDS —
        // assert the value never reaches a record, not that it is
        // absent from the whole console mirror
        for (String sessionLine : content.split("\n")) {
            if (sessionLine.startsWith("[user-input:"))
                assertFalse(sessionLine.contains("mid-edit-s3cr3t"),
                    "Session input record must not carry the secret: " + sessionLine);
        }
    }

    @Test
    public void testSecretLaneUnavailableFallsBackToGuardSecretRoute() throws Exception {
        // fallback path: masked input is unavailable (piped/non-TTY), so
        // the operator's typed line is materialized as a String BUT the
        // interactive guard still routes it through the consume-and-
        // destroy writeSecret(char[]) lane and captures only the marker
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

        StubSecretInput unavailableSecretInput =
            new StubSecretInput(false, "masked-never-used");
        LxSecretInputInt previousSecretInput =
            ModuleManager.getModule(LxSecretInputInt.class);
        if (!ModuleManager.replaceModule(
                LxSecretInputInt.class, unavailableSecretInput))
            ModuleManager.addModule(
                LxSecretInputInt.class, unavailableSecretInput);

        TerminalModule terminal = new TerminalModule(true);
        final CountDownLatch commandStarted = new CountDownLatch(1);
        final CountDownLatch commandFinished = new CountDownLatch(1);
        final AtomicBoolean secretExpected = new AtomicBoolean(false);
        final AtomicReference<String> receivedAnswer = new AtomicReference<>();

        // secret-aware interactive command: raises the pending-secret
        // marker BEFORE blocking on the value prompt — the same contract
        // SetVariableCommand implements
        terminal.placeCommand("secret-fallback-test", new LxCommandInt() {
            @Override
            public ProcessingResult<Boolean> processing(
                TerminalCommandInvocation invocation
            ) {
                try {
                    secretExpected.set(true);
                    commandStarted.countDown();
                    receivedAnswer.set(ModuleManager.getScanner().nextLine());
                    commandFinished.countDown();
                }
                catch (Exception e) {
                    return ProcessingResult.error(LogStatus.EXCEPTION,
                        "Secret fallback test command failed.", e);
                }
                return ProcessingResult.success(LogStatus.INFO,
                    "Secret fallback test command finished.", true);
            }

            @Override
            public boolean fetchInteractiveInput() {
                return true;
            }

            @Override
            public boolean fetchSecretInputExpected() {
                return secretExpected.get();
            }

            @Override
            public void consumeSecretInputExpected() {
                secretExpected.set(false);
            }
        });

        try {
            System.setIn(terminalInput);
            terminal.start();

            terminalOutput.write("secret-fallback-test\n"
                .getBytes(StandardCharsets.UTF_8));
            terminalOutput.flush();
            assertTrue(commandStarted.await(3, TimeUnit.SECONDS));

            // the typed answer wakes the blocked terminal read; the
            // interactive guard sees the pending-secret marker and
            // delivers it through writeSecretCommandInput(char[])
            terminalOutput.write("typed-secret-123\n"
                .getBytes(StandardCharsets.UTF_8));
            terminalOutput.flush();
            assertTrue(commandFinished.await(3, TimeUnit.SECONDS));

            assertEquals("typed-secret-123", receivedAnswer.get());
            // the masked readSecret was never invoked — availability was
            // false, so only the guard-side char[] route ran
            assertEquals(0, unavailableSecretInput.fetchReadCalls());
            // the pending-secret marker was consumed by the delivery
            assertFalse(secretExpected.get());

            terminal.stop();
            terminalOutput.close();
            assertTrue(terminal.stopAndWait(2000));
        }
        finally {
            System.setIn(originalInput);
            terminalOutput.close();
            terminal.stopAndWait(2000);
            fileLoggingController.close();

            if (previousSecretInput == null)
                ModuleManager.removeModule(LxSecretInputInt.class);
            else
                ModuleManager.replaceModule(
                    LxSecretInputInt.class, previousSecretInput);
        }

        Path sessionFile = fileLoggingController.getRunDirectory()
            .resolve("terminal-session.log");
        assertTrue(Files.exists(sessionFile));

        String content = new String(
            Files.readAllBytes(sessionFile), StandardCharsets.UTF_8);
        assertTrue(content.contains("[user-input:command-answer] <secret>"));
        // the typed secret never reaches the session file — only the
        // marker is captured on the secret route
        assertFalse(content.contains("typed-secret-123"), content);
    }

    @Test
    public void testSecretLaneEditorLateFlagRoutesViaMarkerWithoutMaskedRead() throws Exception {
        // s3 late-flag routing (EDITOR mode): the masked lane is
        // unavailable, so processPendingSecretInput publishes the
        // pending-secret snapshot each poll; submitLine diverts the
        // committed line (mask-glyph submit echo, no history, UTF-8
        // byte pendingLine, consume-once marker) and the command loop
        // delivers char[] via writeSecretCommandInput — the line is
        // never materialized as a String on the secret path
        InputStream originalInput = System.in;
        PipedInputStream terminalInput = new PipedInputStream();
        PipedOutputStream terminalOutput = new PipedOutputStream(terminalInput);
        ByteArrayOutputStream consoleCapture = new ByteArrayOutputStream();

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

        StubSecretInput unavailableSecretInput =
            new StubSecretInput(false, "masked-never-used");
        LxSecretInputInt previousSecretInput =
            ModuleManager.getModule(LxSecretInputInt.class);
        if (!ModuleManager.replaceModule(
                LxSecretInputInt.class, unavailableSecretInput))
            ModuleManager.addModule(
                LxSecretInputInt.class, unavailableSecretInput);

        // editor-mode console controller over the same piped input —
        // setConsoleController bypasses processing() (no real console
        // in tests) so start() takes the TerminalInputStreamModule
        // branch and the line editor drives the session
        ConsoleControllerModule consoleController = new ConsoleControllerModule(
            new PrintStream(consoleCapture, true, "UTF-8"),
            new PrintStream(new ByteArrayOutputStream()),
            terminalInput);

        TerminalModule terminal = new TerminalModule(true);
        terminal.setConsoleController(consoleController);
        final CountDownLatch commandStarted = new CountDownLatch(1);
        final CountDownLatch commandFinished = new CountDownLatch(1);
        final AtomicBoolean secretExpected = new AtomicBoolean(false);
        final AtomicReference<String> receivedAnswer = new AtomicReference<>();

        // secret-aware interactive command: raises the pending-secret
        // marker BEFORE blocking on the value prompt — the same
        // contract SetVariableCommand implements
        terminal.placeCommand("secret-editor-test", new LxCommandInt() {
            @Override
            public ProcessingResult<Boolean> processing(
                TerminalCommandInvocation invocation
            ) {
                try {
                    secretExpected.set(true);
                    commandStarted.countDown();
                    receivedAnswer.set(ModuleManager.getScanner().nextLine());
                    commandFinished.countDown();
                }
                catch (Exception e) {
                    return ProcessingResult.error(LogStatus.EXCEPTION,
                        "Secret editor test command failed.", e);
                }
                return ProcessingResult.success(LogStatus.INFO,
                    "Secret editor test command finished.", true);
            }

            @Override
            public boolean fetchInteractiveInput() {
                return true;
            }

            @Override
            public boolean fetchSecretInputExpected() {
                return secretExpected.get();
            }

            @Override
            public void consumeSecretInputExpected() {
                secretExpected.set(false);
            }
        });

        try {
            System.setIn(terminalInput);
            terminal.start();

            terminalOutput.write("secret-editor-test\n"
                .getBytes(StandardCharsets.UTF_8));
            terminalOutput.flush();
            assertTrue(commandStarted.await(3, TimeUnit.SECONDS));

            // the flag is now pending; the await poll publishes the
            // editor snapshot and the typed answer is diverted by
            // submitLine — mask echo, marker, UTF-8 byte pendingLine
            terminalOutput.write("editor-s3cr3t\n"
                .getBytes(StandardCharsets.UTF_8));
            terminalOutput.flush();
            assertTrue(commandFinished.await(3, TimeUnit.SECONDS));

            assertEquals("editor-s3cr3t", receivedAnswer.get());
            // the masked readSecret was never invoked — availability
            // was false, so only the snapshot+marker+byte lane ran
            assertEquals(0, unavailableSecretInput.fetchReadCalls());
            // the pending-secret marker was consumed by the delivery
            assertFalse(secretExpected.get());

            terminal.stop();
            terminalOutput.close();
            assertTrue(terminal.stopAndWait(2000));
        }
        finally {
            System.setIn(originalInput);
            terminalOutput.close();
            terminal.stopAndWait(2000);
            fileLoggingController.close();

            if (previousSecretInput == null)
                ModuleManager.removeModule(LxSecretInputInt.class);
            else
                ModuleManager.replaceModule(
                    LxSecretInputInt.class, previousSecretInput);
        }

        Path sessionFile = fileLoggingController.getRunDirectory()
            .resolve("terminal-session.log");
        assertTrue(Files.exists(sessionFile));

        String content = new String(
            Files.readAllBytes(sessionFile), StandardCharsets.UTF_8);
        assertTrue(content.contains("[user-input:command-answer] <secret>"));
        // the secret never reaches a [user-input:...] RECORD — only
        // the marker. The live keystroke echo DID write the typed
        // chars to the console mirror (s3-review-L2 accepted
        // input-buffer residual — the masked lane is unavailable),
        // so value-absence from the WHOLE session file cannot be
        // asserted; the record-level check is the capture contract
        for (String sessionLine : content.split("\n")) {
            if (sessionLine.startsWith("[user-input:"))
                assertFalse(sessionLine.contains("editor-s3cr3t"),
                    "Session input record must not carry the secret: " + sessionLine);
        }

        // the SUBMITTED line echo is mask glyphs — "editor-s3cr3t" is
        // 13 logical chars. The live keystroke echo is the accepted
        // input-buffer residual (masked lane unavailable), so the
        // assertion targets the glyph run, not absence of the value
        String consoleOutput = new String(
            consoleCapture.toByteArray(), StandardCharsets.UTF_8);
        assertTrue(consoleOutput.contains("*************"), consoleOutput);
    }

    @Test
    public void testSecretLanePipedBackslashAnswerDeliveredVerbatim() throws Exception {
        // s3 simple/piped mode single-physical-line semantics: a
        // secret answer ending in '\' is delivered VERBATIM — the
        // masked lane treats 0x5C as an ordinary char and has no
        // continuation concept, so the byte-lane bypass of
        // processTerminalInput matches it exactly; the
        // pendingContinuationLine accumulator is never touched, so the
        // NEXT line cannot join to the secret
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

        StubSecretInput unavailableSecretInput =
            new StubSecretInput(false, "masked-never-used");
        LxSecretInputInt previousSecretInput =
            ModuleManager.getModule(LxSecretInputInt.class);
        if (!ModuleManager.replaceModule(
                LxSecretInputInt.class, unavailableSecretInput))
            ModuleManager.addModule(
                LxSecretInputInt.class, unavailableSecretInput);

        TerminalModule terminal = new TerminalModule(true);
        final CountDownLatch commandStarted = new CountDownLatch(1);
        final CountDownLatch commandFinished = new CountDownLatch(1);
        final CountDownLatch afterCommandRan = new CountDownLatch(1);
        final AtomicBoolean secretExpected = new AtomicBoolean(false);
        final AtomicReference<String> receivedAnswer = new AtomicReference<>();

        terminal.placeCommand("piped-secret-test", new LxCommandInt() {
            @Override
            public ProcessingResult<Boolean> processing(
                TerminalCommandInvocation invocation
            ) {
                try {
                    secretExpected.set(true);
                    commandStarted.countDown();
                    receivedAnswer.set(ModuleManager.getScanner().nextLine());
                    commandFinished.countDown();
                }
                catch (Exception e) {
                    return ProcessingResult.error(LogStatus.EXCEPTION,
                        "Piped secret test command failed.", e);
                }
                return ProcessingResult.success(LogStatus.INFO,
                    "Piped secret test command finished.", true);
            }

            @Override
            public boolean fetchInteractiveInput() {
                return true;
            }

            @Override
            public boolean fetchSecretInputExpected() {
                return secretExpected.get();
            }

            @Override
            public void consumeSecretInputExpected() {
                secretExpected.set(false);
            }
        });

        terminal.placeCommand("after-secret-test", nonInteractiveCommand(
            new CommandBody() {
                @Override
                public void run(TerminalCommandInvocation invocation) {
                    afterCommandRan.countDown();
                }
            }));

        try {
            System.setIn(terminalInput);
            terminal.start();

            terminalOutput.write("piped-secret-test\n"
                .getBytes(StandardCharsets.UTF_8));
            terminalOutput.flush();
            assertTrue(commandStarted.await(3, TimeUnit.SECONDS));

            // the trailing backslash is a LITERAL char of the secret
            // answer — piped secret answers are single physical lines
            terminalOutput.write("abc\\\n".getBytes(StandardCharsets.UTF_8));
            terminalOutput.flush();
            assertTrue(commandFinished.await(3, TimeUnit.SECONDS));

            assertEquals("abc\\", receivedAnswer.get());
            assertFalse(secretExpected.get());

            // the next line dispatches as its OWN command — proof the
            // continuation accumulator never saw the secret line (a
            // joined "abc\ after-secret-test" would parse unroutable
            // and this command would never run)
            terminalOutput.write("after-secret-test\n"
                .getBytes(StandardCharsets.UTF_8));
            terminalOutput.flush();
            assertTrue(afterCommandRan.await(3, TimeUnit.SECONDS));

            terminal.stop();
            terminalOutput.close();
            assertTrue(terminal.stopAndWait(2000));
        }
        finally {
            System.setIn(originalInput);
            terminalOutput.close();
            terminal.stopAndWait(2000);
            fileLoggingController.close();

            if (previousSecretInput == null)
                ModuleManager.removeModule(LxSecretInputInt.class);
            else
                ModuleManager.replaceModule(
                    LxSecretInputInt.class, previousSecretInput);
        }

        Path sessionFile = fileLoggingController.getRunDirectory()
            .resolve("terminal-session.log");
        assertTrue(Files.exists(sessionFile));

        String content = new String(
            Files.readAllBytes(sessionFile), StandardCharsets.UTF_8);
        assertTrue(content.contains("[user-input:command-answer] <secret>"));
        // the secret value (backslash included) never reaches capture
        assertFalse(content.contains("abc"), content);
    }

    @Test
    public void testSecretLaneDollarLineBypassesSecretRoutingAndKeepsFlag() throws Exception {
        // s3 '$' escape hatch (piped mode): a '$'-prefixed line while
        // the secret flag is pending is NEVER secret-routed — the
        // byte-level startsWithDollar check runs FIRST, the line takes
        // the normal command path and the pending-secret marker is
        // NOT consumed, so the real answer still routes secret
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

        // masked lane unavailable so the typed lines reach the
        // byte-first command-loop path (the '$' check lives there)
        StubSecretInput unavailableSecretInput =
            new StubSecretInput(false, "masked-never-used");
        LxSecretInputInt previousSecretInput =
            ModuleManager.getModule(LxSecretInputInt.class);
        if (!ModuleManager.replaceModule(
                LxSecretInputInt.class, unavailableSecretInput))
            ModuleManager.addModule(
                LxSecretInputInt.class, unavailableSecretInput);

        // stub controller: permanently "active" interactive command
        // with a controllable pending-secret flag — the '$' line must
        // leave the flag armed for the real answer
        StubSecretCommandController commandController =
            new StubSecretCommandController();
        commandController.SECRET_EXPECTED.set(true);

        TerminalModule terminal = new TerminalModule(true, commandController);

        try {
            System.setIn(terminalInput);
            terminal.start();

            // '$ interrupt' while the flag is pending — the escape
            // hatch preserves the interrupt command; it must NOT be
            // eaten as a secret answer
            terminalOutput.write("$ interrupt\n"
                .getBytes(StandardCharsets.UTF_8));
            terminalOutput.flush();

            Path sessionFile = fileLoggingController.getRunDirectory()
                .resolve("terminal-session.log");
            assertTrue(waitForSessionContent(sessionFile,
                "[user-input:command]", 5000));

            // the '$' line was captured as a COMMAND, never as a
            // secret answer — and writeCommandInput was not used
            // either (the '$' prefix bypasses the interactive guard)
            assertTrue(commandController.fetchWrittenInputs().isEmpty());
            assertTrue(commandController.SECRET_EXPECTED.get());

            String dollarContent = new String(
                Files.readAllBytes(sessionFile), StandardCharsets.UTF_8);
            assertFalse(dollarContent.contains("<secret>"), dollarContent);
            assertTrue(dollarContent.contains("interrupt"), dollarContent);

            // the flag survived: the REAL answer still routes secret
            terminalOutput.write("real-s3cr3t\n"
                .getBytes(StandardCharsets.UTF_8));
            terminalOutput.flush();

            String delivered = new Scanner(
                commandController.fetchCommandInputStream()).nextLine();
            assertEquals("real-s3cr3t", delivered);
            assertFalse(commandController.SECRET_EXPECTED.get());
            assertTrue(commandController.fetchWrittenInputs().isEmpty());

            terminal.stop();
            terminalOutput.close();
            assertTrue(terminal.stopAndWait(2000));
        }
        finally {
            System.setIn(originalInput);
            terminalOutput.close();
            terminal.stopAndWait(2000);
            fileLoggingController.close();

            if (previousSecretInput == null)
                ModuleManager.removeModule(LxSecretInputInt.class);
            else
                ModuleManager.replaceModule(
                    LxSecretInputInt.class, previousSecretInput);
        }

        Path sessionFile = fileLoggingController.getRunDirectory()
            .resolve("terminal-session.log");
        String content = new String(
            Files.readAllBytes(sessionFile), StandardCharsets.UTF_8);
        assertTrue(content.contains("[user-input:command-answer] <secret>"));
        // the '$' line and the secret value never leak into capture
        // as answers — the secret appears only as the marker
        assertFalse(content.contains("real-s3cr3t"), content);
    }

    @Test
    public void testSecretLaneDeadCommandStaleSnapshotDeliversLineAsNormalCommand() throws Exception {
        // r2 stale-true edge: an interactive command that ENDED while
        // its secret flag was still pending leaves the editor snapshot
        // true for <1 poll interval — the hasActiveInputCommand()
        // guard must keep the next line OUT of
        // writeSecretCommandInput (which would destroy it); the line is
        // delivered as a NORMAL line (mask-echo/no-history cosmetics
        // only, self-correcting on the next poll)
        InputStream originalInput = System.in;
        PipedInputStream terminalInput = new PipedInputStream();
        PipedOutputStream terminalOutput = new PipedOutputStream(terminalInput);
        ByteArrayOutputStream consoleCapture = new ByteArrayOutputStream();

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

        StubSecretInput unavailableSecretInput =
            new StubSecretInput(false, "masked-never-used");
        LxSecretInputInt previousSecretInput =
            ModuleManager.getModule(LxSecretInputInt.class);
        if (!ModuleManager.replaceModule(
                LxSecretInputInt.class, unavailableSecretInput))
            ModuleManager.addModule(
                LxSecretInputInt.class, unavailableSecretInput);

        ConsoleControllerModule consoleController = new ConsoleControllerModule(
            new PrintStream(consoleCapture, true, "UTF-8"),
            new PrintStream(new ByteArrayOutputStream()),
            terminalInput);

        // flag armed (snapshot publishes true) but NO active command —
        // the dead-command stale-snapshot edge
        StubSecretCommandController commandController =
            new StubSecretCommandController();
        commandController.SECRET_EXPECTED.set(true);
        commandController.ACTIVE_COMMAND.set(false);

        TerminalModule terminal = new TerminalModule(true, commandController);
        terminal.setConsoleController(consoleController);

        try {
            System.setIn(terminalInput);
            terminal.start();

            // let the loop finish its startup sleep and publish at
            // least one snapshot cycle
            Thread.sleep(1200);

            terminalOutput.write("orphan-line\n"
                .getBytes(StandardCharsets.UTF_8));
            terminalOutput.flush();

            Path sessionFile = fileLoggingController.getRunDirectory()
                .resolve("terminal-session.log");
            assertTrue(waitForSessionContent(sessionFile,
                "orphan-line", 5000));

            // the line was delivered as a NORMAL line — captured as
            // invalid input, NEVER as a secret answer; the flag was
            // not consumed because writeSecretCommandInput never ran
            String content = new String(
                Files.readAllBytes(sessionFile), StandardCharsets.UTF_8);
            assertTrue(content.contains("orphan-line"), content);
            assertFalse(content.contains("<secret>"), content);
            assertTrue(commandController.SECRET_EXPECTED.get());
            assertTrue(commandController.fetchWrittenInputs().isEmpty());

            terminal.stop();
            terminalOutput.close();
            assertTrue(terminal.stopAndWait(2000));
        }
        finally {
            System.setIn(originalInput);
            terminalOutput.close();
            terminal.stopAndWait(2000);
            fileLoggingController.close();

            if (previousSecretInput == null)
                ModuleManager.removeModule(LxSecretInputInt.class);
            else
                ModuleManager.replaceModule(
                    LxSecretInputInt.class, previousSecretInput);
        }
    }

    // =====================================================================
    // INPUT GATE (P2) — non-stdin frontend submission surface
    // =====================================================================

    @Test
    public void testInputGateLineDispatchesCommandWithoutPipedInput() throws Exception {
        // the gate is the ONLY input source: nothing is ever written to
        // the PipedOutputStream, yet the submitted line dispatches a real
        // command through the normal parse/approval/dispatch path
        InputStream originalInput = System.in;
        PipedInputStream terminalInput = new PipedInputStream();
        PipedOutputStream terminalOutput = new PipedOutputStream(terminalInput);

        TerminalModule terminal = new TerminalModule(true);
        final AtomicInteger dispatchCount = new AtomicInteger(0);

        LxTerminalFrontendInt dockFrontend = new LxTerminalFrontendInt() {
            @Override
            public String getFrontendId() {
                return "ui-designer-dock";
            }
        };

        try {
            terminal.placeCommand("gate-dispatch-command", nonInteractiveCommand(new CommandBody() {
                @Override
                public void run(TerminalCommandInvocation invocation) {
                    dispatchCount.incrementAndGet();
                }
            }));

            System.setIn(terminalInput);
            terminal.start();

            LxTerminalInputGateInt gate = terminal.fetchInputGate();
            assertNotNull(gate);
            assertTrue(gate.submitLine("gate-dispatch-command", dockFrontend).getSuccess());

            long deadline = System.currentTimeMillis() + 4000;
            while (dispatchCount.get() < 1 && System.currentTimeMillis() < deadline)
                Thread.sleep(50);

            assertEquals(1, dispatchCount.get());

            // the queue drains to empty once the line is injected
            deadline = System.currentTimeMillis() + 2000;
            while (gate.fetchPendingLineCount() > 0 && System.currentTimeMillis() < deadline)
                Thread.sleep(50);
            assertEquals(0, gate.fetchPendingLineCount());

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
    public void testInputGateContinuationJoinsFragments() throws Exception {
        // two submitLine calls reproduce the typed `\<newline>`
        // continuation: the first fragment is accumulated and the second
        // completes the SAME logical line — proving the pendingLine
        // injection cannot deadlock on continuationActive
        InputStream originalInput = System.in;
        PipedInputStream terminalInput = new PipedInputStream();
        PipedOutputStream terminalOutput = new PipedOutputStream(terminalInput);

        TerminalModule terminal = new TerminalModule(true);
        final CountDownLatch ran = new CountDownLatch(1);
        final AtomicReference<TerminalCommandInvocation> captured = new AtomicReference<>();

        TerminalCommandDocs docs = TerminalCommandDocs.of(
            "Status",
            "gate continuation test command",
            null,
            java.util.Arrays.asList(
                new TerminalCommandArgSpec("first", null, false, true, false, "first positional", null),
                new TerminalCommandArgSpec("second", null, false, true, false, "second positional", null)
            ),
            null,
            null
        );

        try {
            terminal.placeCommand("gate-continuation-command", commandWithDocs(docs, new CommandBody() {
                @Override
                public void run(TerminalCommandInvocation invocation) {
                    captured.set(invocation);
                    ran.countDown();
                }
            }));

            System.setIn(terminalInput);
            terminal.start();

            LxTerminalInputGateInt gate = terminal.fetchInputGate();
            assertTrue(gate.submitLine("gate-continuation-command alpha-\\", null).getSuccess());
            assertTrue(gate.submitLine("beta -y", null).getSuccess());

            assertTrue(ran.await(5, TimeUnit.SECONDS));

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
    public void testInputGateApprovalAnswerReachesPrompt() throws Exception {
        // approval prompts are answered by the TERMINAL thread inside
        // processTerminalInput — outside the await cycle — so the gate
        // drain must also run inside the approval-answer wait; without
        // it a gate-submitted "y" would deadlock the prompt
        InputStream originalInput = System.in;
        PipedInputStream terminalInput = new PipedInputStream();
        PipedOutputStream terminalOutput = new PipedOutputStream(terminalInput);

        TerminalModule terminal = new TerminalModule(true);
        final AtomicReference<TerminalCommandInvocation> approvedInvocation = new AtomicReference<>();

        TerminalCommandDocs docs = TerminalCommandDocs.of(
            "Status",
            "gate approval test command",
            null,
            java.util.Collections.singletonList(
                new TerminalCommandArgSpec("value", null, false, true, false, "optional value", null)
            ),
            null,
            null
        );

        try {
            terminal.placeCommand("gate-approval-command", commandWithDocs(docs, new CommandBody() {
                @Override
                public void run(TerminalCommandInvocation invocation) {
                    approvedInvocation.compareAndSet(null, invocation);
                }
            }));

            System.setIn(terminalInput);
            terminal.start();

            LxTerminalInputGateInt gate = terminal.fetchInputGate();

            // both lines are queued up-front: the arg-bearing command
            // triggers the approval prompt and "y" waits in the gate
            // until the approval-answer wait drains it
            assertTrue(gate.submitLine("gate-approval-command supplied", null).getSuccess());
            assertTrue(gate.submitLine("y", null).getSuccess());

            long deadline = System.currentTimeMillis() + 6000;
            while (approvedInvocation.get() == null && System.currentTimeMillis() < deadline)
                Thread.sleep(50);

            TerminalCommandInvocation approved = approvedInvocation.get();
            assertNotNull(approved);
            assertTrue(approved.fetchApproved());
            assertEquals("supplied", approved.fetchArguments().get("value"));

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
    public void testInputGateInteractiveCommandAnswer() throws Exception {
        // a gate line submitted while an interactive command holds the
        // input slot follows the interactive guard verbatim — it reaches
        // writeCommandInput exactly like a typed answer
        InputStream originalInput = System.in;
        PipedInputStream terminalInput = new PipedInputStream();
        PipedOutputStream terminalOutput = new PipedOutputStream(terminalInput);

        TerminalModule terminal = new TerminalModule(true);
        final BlockingQueue<String> receivedLines = new LinkedBlockingQueue<>();
        final CountDownLatch interactiveStarted = new CountDownLatch(1);
        final CountDownLatch interactiveFinished = new CountDownLatch(1);

        try {
            terminal.placeCommand("gate-interactive-blocker", interactiveCommand(new CommandBody() {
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

            System.setIn(terminalInput);
            terminal.start();

            LxTerminalInputGateInt gate = terminal.fetchInputGate();
            assertTrue(gate.submitLine("gate-interactive-blocker", null).getSuccess());
            assertTrue(interactiveStarted.await(3, TimeUnit.SECONDS));

            // "&& bogus" would FAIL parsing — the interactive guard runs
            // before parse, so it must still reach the command verbatim
            assertTrue(gate.submitLine("&& bogus-unparseable", null).getSuccess());
            assertEquals("&& bogus-unparseable",
                receivedLines.poll(3, TimeUnit.SECONDS));

            assertTrue(gate.submitLine("finish", null).getSuccess());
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
    public void testInputGateSubmitSecretDeliversThroughSecretLane() throws Exception {
        // submitSecret queues into the gate's secret queue; the await
        // cycle's processPendingSecretInput polls it BEFORE the masked
        // lane, delivers through writeSecretCommandInput and captures
        // only the "<secret>" marker — the masked readSecret lane is
        // never engaged (unavailable stub proves the gate path alone)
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

        // masked lane deliberately UNAVAILABLE — if the gate poll did
        // not preempt it, no secret could ever be delivered
        StubSecretInput secretInput = new StubSecretInput(false, "masked-should-not-run");
        LxSecretInputInt previousSecretInput =
            ModuleManager.getModule(LxSecretInputInt.class);
        if (!ModuleManager.replaceModule(LxSecretInputInt.class, secretInput))
            ModuleManager.addModule(LxSecretInputInt.class, secretInput);

        StubSecretCommandController commandController =
            new StubSecretCommandController();
        commandController.SECRET_EXPECTED.set(true);

        TerminalModule terminal = new TerminalModule(true, commandController);

        try {
            System.setIn(terminalInput);
            terminal.start();

            // let the loop settle into its parked poll — the masked lane
            // is unavailable so nothing can steal the pending flag
            Thread.sleep(1200);

            char[] secretChars = "gate-s3cr3t".toCharArray();
            ProcessingResult<Boolean> submitResult =
                terminal.fetchInputGate().submitSecret(secretChars, null);
            assertTrue(submitResult.getSuccess());

            // consume-and-destroy: the caller's array is wiped on return
            for (char c : secretChars)
                assertEquals('\0', c);

            // the secret reaches the command input stream as an ordinary
            // line through writeSecretCommandInput
            String delivered = new Scanner(
                commandController.fetchCommandInputStream()).nextLine();
            assertEquals("gate-s3cr3t", delivered);

            // the ordinary writeCommandInput path was never used and
            // the masked lane never ran
            assertTrue(commandController.fetchWrittenInputs().isEmpty());
            assertEquals(0, secretInput.fetchReadCalls());
            assertFalse(commandController.SECRET_EXPECTED.get());

            terminal.stop();
            terminalOutput.close();
            assertTrue(terminal.stopAndWait(2000));
        }
        finally {
            System.setIn(originalInput);
            terminalOutput.close();
            terminal.stopAndWait(2000);
            fileLoggingController.close();

            if (previousSecretInput == null)
                ModuleManager.removeModule(LxSecretInputInt.class);
            else
                ModuleManager.replaceModule(
                    LxSecretInputInt.class, previousSecretInput);
        }

        Path sessionFile = fileLoggingController.getRunDirectory()
            .resolve("terminal-session.log");
        assertTrue(Files.exists(sessionFile));

        String content = new String(
            Files.readAllBytes(sessionFile), StandardCharsets.UTF_8);
        assertTrue(content.contains("[user-input:command-answer] <secret>"));
        assertFalse(content.contains("gate-s3cr3t"), content);
    }

    @Test
    public void testInputGateDollarPrefixBypassesSecretRouting() throws Exception {
        // while a secret answer is pending, a '$'-prefixed submitLine
        // stays a NORMAL line (the escape hatch) and dispatches a real
        // command; a plain submitLine is re-routed into the secret queue
        // at submit time and reaches writeSecretCommandInput — the same
        // command's scanner receives it as the secret answer
        InputStream originalInput = System.in;
        PipedInputStream terminalInput = new PipedInputStream();
        PipedOutputStream terminalOutput = new PipedOutputStream(terminalInput);

        // masked lane deliberately UNAVAILABLE so the await cycle can
        // never park inside the default SecretInputModule's piped read —
        // the gate poll still runs first on every cycle
        StubSecretInput secretInput = new StubSecretInput(false, "masked-should-not-run");
        LxSecretInputInt previousSecretInput =
            ModuleManager.getModule(LxSecretInputInt.class);
        if (!ModuleManager.replaceModule(LxSecretInputInt.class, secretInput))
            ModuleManager.addModule(LxSecretInputInt.class, secretInput);

        // REAL command controller: the interactive command raises the
        // pending-secret flag on its own thread exactly like production
        TerminalModule terminal = new TerminalModule(true);
        final CountDownLatch commandStarted = new CountDownLatch(1);
        final CountDownLatch commandFinished = new CountDownLatch(1);
        final CountDownLatch bypassRan = new CountDownLatch(1);
        final AtomicBoolean secretExpected = new AtomicBoolean(false);
        final AtomicReference<String> receivedAnswer = new AtomicReference<>();

        try {
            terminal.placeCommand("gate-secret-e2e", new LxCommandInt() {
                @Override
                public ProcessingResult<Boolean> processing(
                    TerminalCommandInvocation invocation
                ) {
                    try {
                        secretExpected.set(true);
                        commandStarted.countDown();
                        receivedAnswer.set(ModuleManager.getScanner().nextLine());
                        commandFinished.countDown();
                    }
                    catch (Exception e) {
                        return ProcessingResult.error(LogStatus.EXCEPTION,
                            "Gate secret e2e command failed.", e);
                    }
                    return ProcessingResult.success(LogStatus.INFO,
                        "Gate secret e2e command finished.", true);
                }

                @Override
                public boolean fetchInteractiveInput() {
                    return true;
                }

                @Override
                public boolean fetchSecretInputExpected() {
                    return secretExpected.get();
                }

                @Override
                public void consumeSecretInputExpected() {
                    secretExpected.set(false);
                }
            });

            terminal.placeCommand("gate-secret-bypass-command",
                nonInteractiveCommand(new CommandBody() {
                    @Override
                    public void run(TerminalCommandInvocation invocation) {
                        bypassRan.countDown();
                    }
                }));

            System.setIn(terminalInput);
            terminal.start();

            LxTerminalInputGateInt gate = terminal.fetchInputGate();
            assertTrue(gate.submitLine("gate-secret-e2e", null).getSuccess());
            assertTrue(commandStarted.await(3, TimeUnit.SECONDS));

            // the flag is now pending on the command thread: the '$'
            // line escapes secret routing and dispatches; the plain
            // line is secret-routed at submit time into the gate queue
            assertTrue(gate.submitLine("$ gate-secret-bypass-command", null).getSuccess());
            assertTrue(gate.submitLine("plain-secret-answer", null).getSuccess());

            assertTrue(bypassRan.await(3, TimeUnit.SECONDS));
            assertTrue(commandFinished.await(5, TimeUnit.SECONDS));

            assertEquals("plain-secret-answer", receivedAnswer.get());
            assertFalse(secretExpected.get());
            // the masked lane never ran — the gate poll preempted it
            assertEquals(0, secretInput.fetchReadCalls());

            terminal.stop();
            terminalOutput.close();
            assertTrue(terminal.stopAndWait(2000));
        }
        finally {
            System.setIn(originalInput);
            terminalOutput.close();
            terminal.stopAndWait(2000);

            if (previousSecretInput == null)
                ModuleManager.removeModule(LxSecretInputInt.class);
            else
                ModuleManager.replaceModule(
                    LxSecretInputInt.class, previousSecretInput);
        }
    }

    @Test
    public void testInputGateConcurrentSubmitLineAtomicity() throws Exception {
        // concurrent frontend submissions never lose or duplicate a
        // line: every accepted submitLine dispatches exactly once
        InputStream originalInput = System.in;
        PipedInputStream terminalInput = new PipedInputStream();
        PipedOutputStream terminalOutput = new PipedOutputStream(terminalInput);

        TerminalModule terminal = new TerminalModule(true);
        final AtomicInteger dispatchCount = new AtomicInteger(0);
        final int THREADS = 8;
        final int LINES_PER_THREAD = 4;
        final CountDownLatch startGate = new CountDownLatch(1);
        final java.util.concurrent.atomic.AtomicInteger accepted =
            new java.util.concurrent.atomic.AtomicInteger(0);
        final java.util.concurrent.atomic.AtomicInteger rejected =
            new java.util.concurrent.atomic.AtomicInteger(0);

        try {
            terminal.placeCommand("gate-atomic-command", nonInteractiveCommand(new CommandBody() {
                @Override
                public void run(TerminalCommandInvocation invocation) {
                    dispatchCount.incrementAndGet();
                }
            }));

            System.setIn(terminalInput);
            terminal.start();

            Thread[] submitters = new Thread[THREADS];
            for (int t = 0; t < THREADS; t++) {
                submitters[t] = new Thread(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            startGate.await();
                        }
                        catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            return;
                        }
                        for (int i = 0; i < LINES_PER_THREAD; i++) {
                            ProcessingResult<Boolean> result =
                                terminal.fetchInputGate().submitLine(
                                    "gate-atomic-command", null);
                            if (result != null && Boolean.TRUE.equals(result.getSuccess()))
                                accepted.incrementAndGet();
                            else
                                rejected.incrementAndGet();
                        }
                    }
                });
                submitters[t].start();
            }

            startGate.countDown();
            for (Thread submitter : submitters)
                submitter.join(5000);

            // 32 submissions against a 64-deep queue: every one is
            // accepted (the drain keeps pace) — zero rejections, zero
            // losses, zero duplicates downstream
            assertEquals(0, rejected.get());
            assertEquals(THREADS * LINES_PER_THREAD, accepted.get());

            long deadline = System.currentTimeMillis() + 8000;
            while (dispatchCount.get() < THREADS * LINES_PER_THREAD
                && System.currentTimeMillis() < deadline)
                Thread.sleep(50);

            assertEquals(THREADS * LINES_PER_THREAD, dispatchCount.get());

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
    public void testInputGateQueueBoundsAndValidation() throws Exception {
        // honest fail-fast bounds — no terminal session needed: the
        // gate queues regardless and the bounds are enforced at submit
        TerminalModule terminal = new TerminalModule(true);
        LxTerminalInputGateInt gate = terminal.fetchInputGate();

        // validation failures never consume queue capacity
        assertFalse(gate.submitLine(null, null).getSuccess());
        assertFalse(gate.submitLine("has\nbreak", null).getSuccess());
        assertFalse(gate.submitLine("has\rbreak", null).getSuccess());
        assertFalse(gate.submitLine("x".repeat(9000), null).getSuccess());
        assertEquals(0, gate.fetchPendingLineCount());

        for (int i = 0; i < 64; i++)
            assertTrue(gate.submitLine("filler-" + i, null).getSuccess());

        assertEquals(64, gate.fetchPendingLineCount());
        assertFalse(gate.submitLine("overflow-line", null).getSuccess());
        assertEquals(64, gate.fetchPendingLineCount());

        // secret queue bounds + validation + consume-and-destroy on
        // REJECTION: a disarmed controller rejects and still wipes
        StubSecretCommandController commandController =
            new StubSecretCommandController();
        TerminalModule secretTerminal = new TerminalModule(true, commandController);
        LxTerminalInputGateInt secretGate = secretTerminal.fetchInputGate();

        char[] rejectedSecret = "rejected-s3cr3t".toCharArray();
        assertFalse(secretGate.submitSecret(rejectedSecret, null).getSuccess());
        for (char c : rejectedSecret)
            assertEquals('\0', c);

        commandController.SECRET_EXPECTED.set(true);
        for (int i = 0; i < 4; i++) {
            char[] secretChars = ("queued-secret-" + i).toCharArray();
            assertTrue(secretGate.submitSecret(secretChars, null).getSuccess());
            for (char c : secretChars)
                assertEquals('\0', c);
        }

        char[] overflowSecret = "overflow-secret".toCharArray();
        assertFalse(secretGate.submitSecret(overflowSecret, null).getSuccess());
        for (char c : overflowSecret)
            assertEquals('\0', c);

        // session reset wipes the queued lines; oversize and multi-line
        // secrets are rejected (and still wiped)
        assertTrue(terminal.stop().getSuccess());
        assertEquals(0, gate.fetchPendingLineCount());
        assertTrue(secretTerminal.stop().getSuccess());

        for (String invalidSecret : new String[] {"x".repeat(9000), "two\nlines"}) {
            char[] secretChars = invalidSecret.toCharArray();
            assertFalse(secretGate.submitSecret(secretChars, null).getSuccess());
            for (char c : secretChars)
                assertEquals('\0', c);
        }
    }

    @Test
    public void testInputGatePartialStdinLineIsNeverMerged() throws Exception {
        // a half-typed stdin line keeps the gate line queued until the
        // operator completes it — both then dispatch intact
        InputStream originalInput = System.in;
        PipedInputStream terminalInput = new PipedInputStream();
        PipedOutputStream terminalOutput = new PipedOutputStream(terminalInput);

        TerminalModule terminal = new TerminalModule(true);
        final AtomicInteger dispatchCount = new AtomicInteger(0);

        try {
            terminal.placeCommand("gate-partial-command", nonInteractiveCommand(new CommandBody() {
                @Override
                public void run(TerminalCommandInvocation invocation) {
                    dispatchCount.incrementAndGet();
                }
            }));

            System.setIn(terminalInput);
            terminal.start();

            terminalOutput.write("gate-partial-".getBytes(StandardCharsets.UTF_8));
            terminalOutput.flush();
            Thread.sleep(900);

            LxTerminalInputGateInt gate = terminal.fetchInputGate();
            assertTrue(gate.submitLine("gate-partial-command", null).getSuccess());
            Thread.sleep(300);
            assertEquals(1, gate.fetchPendingLineCount());

            terminalOutput.write("command\n".getBytes(StandardCharsets.UTF_8));
            terminalOutput.flush();

            long deadline = System.currentTimeMillis() + 4000;
            while (dispatchCount.get() < 2 && System.currentTimeMillis() < deadline)
                Thread.sleep(50);

            assertEquals(2, dispatchCount.get());
            assertEquals(0, gate.fetchPendingLineCount());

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

    // =====================================================================
    // RAW-KEY INPUT LANE — keystroke-level frontend injection (UI
    // terminal parity: the core-terminal component IS a keyboard)
    // =====================================================================

    @Test
    public void testInjectTerminalKeyBytesDispatchesLikeTypedInput() throws Exception {
        // keystroke bytes land in the SAME session stream physical
        // stdin feeds — in simple mode (no console controller) they
        // assemble into a line the normal loop reads and dispatches,
        // exactly like bytes arriving on the pipe
        InputStream originalInput = System.in;
        PipedInputStream terminalInput = new PipedInputStream();
        PipedOutputStream terminalOutput = new PipedOutputStream(terminalInput);

        TerminalModule terminal = new TerminalModule(true);
        final AtomicInteger dispatchCount = new AtomicInteger(0);

        try {
            terminal.placeCommand("key-lane-command", nonInteractiveCommand(new CommandBody() {
                @Override
                public void run(TerminalCommandInvocation invocation) {
                    dispatchCount.incrementAndGet();
                }
            }));

            System.setIn(terminalInput);
            terminal.start();

            // typed characters then the line terminator — the same
            // byte sequence a keyboard produces
            byte[] typed = "key-lane-command".getBytes(StandardCharsets.UTF_8);
            assertTrue(terminal.injectTerminalKeyBytes(typed, 0, typed.length).getSuccess());
            byte[] newline = { '\n' };
            assertTrue(terminal.injectTerminalKeyBytes(newline, 0, 1).getSuccess());

            long deadline = System.currentTimeMillis() + 4000;
            while (dispatchCount.get() < 1 && System.currentTimeMillis() < deadline)
                Thread.sleep(50);

            assertEquals(1, dispatchCount.get());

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
    public void testInjectTerminalKeyBytesHonestFailures() throws Exception {
        // no active session -> honest error, never a throw or a drop;
        // invalid arguments are rejected before the stream is touched
        InputStream originalInput = System.in;
        PipedInputStream terminalInput = new PipedInputStream();
        PipedOutputStream terminalOutput = new PipedOutputStream(terminalInput);

        TerminalModule terminal = new TerminalModule(true);

        ProcessingResult<Boolean> noSession =
            terminal.injectTerminalKeyBytes(new byte[] { 'x' }, 0, 1);
        assertNotNull(noSession);
        assertFalse(noSession.getSuccess());

        try {
            System.setIn(terminalInput);
            terminal.start();

            ProcessingResult<Boolean> nullBytes =
                terminal.injectTerminalKeyBytes(null, 0, 0);
            assertNotNull(nullBytes);
            assertFalse(nullBytes.getSuccess());

            ProcessingResult<Boolean> badRange =
                terminal.injectTerminalKeyBytes(new byte[] { 'x' }, 0, 5);
            assertNotNull(badRange);
            assertFalse(badRange.getSuccess());
        }
        finally {
            System.setIn(originalInput);
            terminalOutput.close();
            terminal.stop();
            terminal.stopAndWait(2000);
        }
    }

    // =====================================================================
    // INPUT GATE + STDIN EOF (live-defects-r2 C1) — gate-only liveness
    // =====================================================================

    @Test
    public void testInputGateLineDispatchesAfterStdinEof() throws Exception {
        // C1: stdin EOF must not kill the terminal — the gate-only loop
        // keeps draining submitted lines and terminalEnabled stays true
        InputStream originalInput = System.in;
        PipedInputStream terminalInput = new PipedInputStream();
        PipedOutputStream terminalOutput = new PipedOutputStream(terminalInput);

        TerminalModule terminal = new TerminalModule(true);
        final AtomicInteger dispatchCount = new AtomicInteger(0);

        try {
            terminal.placeCommand("gate-eof-dispatch-command", nonInteractiveCommand(new CommandBody() {
                @Override
                public void run(TerminalCommandInvocation invocation) {
                    dispatchCount.incrementAndGet();
                }
            }));

            System.setIn(terminalInput);
            terminal.start();

            // drive the shared source to EOF and let the pump record it
            terminalOutput.close();
            Thread.sleep(600);

            LxTerminalInputGateInt gate = terminal.fetchInputGate();
            assertNotNull(gate);

            // TWO submissions prove sustained gate-only liveness, not a
            // single post-EOF drain before the loop dies
            assertTrue(gate.submitLine("gate-eof-dispatch-command", null).getSuccess());
            assertTrue(gate.submitLine("gate-eof-dispatch-command", null).getSuccess());

            long deadline = System.currentTimeMillis() + 4000;
            while (dispatchCount.get() < 2 && System.currentTimeMillis() < deadline)
                Thread.sleep(50);

            assertEquals(2, dispatchCount.get());

            // the session stays ENABLED on gate input alone —
            // terminalEnabled was the pre-fix kill switch
            assertTrue(terminal.fetchTerminalEnabled());

            // the queue drains to empty post-EOF
            deadline = System.currentTimeMillis() + 2000;
            while (gate.fetchPendingLineCount() > 0 && System.currentTimeMillis() < deadline)
                Thread.sleep(50);
            assertEquals(0, gate.fetchPendingLineCount());

            terminal.stop();
            assertTrue(terminal.stopAndWait(2000));
        }
        finally {
            System.setIn(originalInput);
            terminal.stopAndWait(2000);
        }
    }

    @Test
    public void testInputGateApprovalAnswerAfterStdinEof() throws Exception {
        // C1 second drain site: fetchApprovalAnswerLine must keep
        // draining the gate post-EOF — a gate-submitted "y" resolves
        // the prompt instead of auto-declining on isTerminalInputEnded
        InputStream originalInput = System.in;
        PipedInputStream terminalInput = new PipedInputStream();
        PipedOutputStream terminalOutput = new PipedOutputStream(terminalInput);

        TerminalModule terminal = new TerminalModule(true);
        final AtomicReference<TerminalCommandInvocation> approvedInvocation = new AtomicReference<>();

        TerminalCommandDocs docs = TerminalCommandDocs.of(
            "Status",
            "gate eof approval test command",
            null,
            java.util.Collections.singletonList(
                new TerminalCommandArgSpec("value", null, false, true, false, "optional value", null)
            ),
            null,
            null
        );

        try {
            terminal.placeCommand("gate-eof-approval-command", commandWithDocs(docs, new CommandBody() {
                @Override
                public void run(TerminalCommandInvocation invocation) {
                    approvedInvocation.compareAndSet(null, invocation);
                }
            }));

            System.setIn(terminalInput);
            terminal.start();

            // EOF first, THEN the command + answer — the approval wait
            // runs entirely in gate-only mode
            terminalOutput.close();
            Thread.sleep(600);

            LxTerminalInputGateInt gate = terminal.fetchInputGate();
            assertTrue(gate.submitLine("gate-eof-approval-command supplied", null).getSuccess());
            assertTrue(gate.submitLine("y", null).getSuccess());

            long deadline = System.currentTimeMillis() + 6000;
            while (approvedInvocation.get() == null && System.currentTimeMillis() < deadline)
                Thread.sleep(50);

            TerminalCommandInvocation approved = approvedInvocation.get();
            assertNotNull(approved);
            assertTrue(approved.fetchApproved());
            assertEquals("supplied", approved.fetchArguments().get("value"));

            terminal.stop();
            assertTrue(terminal.stopAndWait(2000));
        }
        finally {
            System.setIn(originalInput);
            terminal.stopAndWait(2000);
        }
    }

    @Test
    public void testTerminalStopStillExitsAfterStdinEof() throws Exception {
        // gate-only liveness must not trap the session: the parked
        // loop still exits on stop() — terminalEnabled/close/interrupt
        // remain the exit paths ($ terminate funnels through the same
        // shutdown -> stop() sequence)
        InputStream originalInput = System.in;
        PipedInputStream terminalInput = new PipedInputStream();
        PipedOutputStream terminalOutput = new PipedOutputStream(terminalInput);

        TerminalModule terminal = new TerminalModule(true);

        try {
            System.setIn(terminalInput);
            terminal.start();

            terminalOutput.close();
            Thread.sleep(600);

            // the loop is alive and parked on the gate — prove it with
            // one injected line before stopping
            final AtomicInteger dispatchCount = new AtomicInteger(0);
            terminal.placeCommand("gate-eof-stop-probe", nonInteractiveCommand(new CommandBody() {
                @Override
                public void run(TerminalCommandInvocation invocation) {
                    dispatchCount.incrementAndGet();
                }
            }));
            assertTrue(terminal.fetchInputGate()
                .submitLine("gate-eof-stop-probe", null).getSuccess());

            long deadline = System.currentTimeMillis() + 4000;
            while (dispatchCount.get() < 1 && System.currentTimeMillis() < deadline)
                Thread.sleep(50);
            assertEquals(1, dispatchCount.get());
            assertTrue(terminal.fetchTerminalEnabled());

            terminal.stop();
            assertTrue(terminal.stopAndWait(2000));
            assertFalse(terminal.fetchTerminalEnabled());
        }
        finally {
            System.setIn(originalInput);
            terminal.stopAndWait(2000);
        }
    }

    @Test
    public void testInputGateSecretAnswerAfterStdinEofSkipsMaskedLane() throws Exception {
        // C1 secret-lane review: with the session stream ENDED the
        // masked readSecret lane is skipped honestly (its read can only
        // fail instantly — no fail-spam) while the GATE secret queue
        // remains the delivery path
        InputStream originalInput = System.in;
        PipedInputStream terminalInput = new PipedInputStream();
        PipedOutputStream terminalOutput = new PipedOutputStream(terminalInput);

        // masked lane reports AVAILABLE — post-EOF the terminal must
        // NOT call it (a real lane would fail instantly every poll)
        StubSecretInput secretInput = new StubSecretInput(true, "masked-must-not-run");
        LxSecretInputInt previousSecretInput =
            ModuleManager.getModule(LxSecretInputInt.class);
        if (!ModuleManager.replaceModule(LxSecretInputInt.class, secretInput))
            ModuleManager.addModule(LxSecretInputInt.class, secretInput);

        StubSecretCommandController commandController =
            new StubSecretCommandController();

        TerminalModule terminal = new TerminalModule(true, commandController);

        try {
            System.setIn(terminalInput);
            terminal.start();

            terminalOutput.close();
            Thread.sleep(600);

            // arm the secret expectation ONLY after EOF is recorded so
            // the masked lane can never win the race
            commandController.SECRET_EXPECTED.set(true);

            char[] secretChars = "gate-eof-s3cr3t".toCharArray();
            ProcessingResult<Boolean> submitResult =
                terminal.fetchInputGate().submitSecret(secretChars, null);
            assertTrue(submitResult.getSuccess());

            // consume-and-destroy: the caller's array is wiped on return
            for (char c : secretChars)
                assertEquals('\0', c);

            // the gate secret reaches the command input stream exactly
            // like a masked-lane readSecret result
            String delivered = new Scanner(
                commandController.fetchCommandInputStream()).nextLine();
            assertEquals("gate-eof-s3cr3t", delivered);

            // honest skip proof: the masked lane was NEVER invoked
            // post-EOF (pre-fix it would fail-spam every poll cycle)
            assertEquals(0, secretInput.fetchReadCalls());
            assertFalse(commandController.SECRET_EXPECTED.get());
            assertTrue(commandController.fetchWrittenInputs().isEmpty());

            terminal.stop();
            assertTrue(terminal.stopAndWait(2000));
        }
        finally {
            System.setIn(originalInput);
            terminal.stopAndWait(2000);

            if (previousSecretInput == null)
                ModuleManager.removeModule(LxSecretInputInt.class);
            else
                ModuleManager.replaceModule(
                    LxSecretInputInt.class, previousSecretInput);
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

    // c-05 stub LxSecretInputInt: availability is configurable; every
    // readSecret call returns a FRESH clone of the configured secret
    // (the production consume-and-destroy lane wipes what it is given)
    // and records the call arguments for assertions
    private static class StubSecretInput implements LxSecretInputInt {

        private final boolean AVAILABLE;
        private final char[] SECRET;
        private final AtomicInteger READ_CALLS = new AtomicInteger(0);
        private final AtomicInteger LAST_MAX_LENGTH = new AtomicInteger(-1);
        private final AtomicReference<char[]> LAST_PROMPT = new AtomicReference<>();

        StubSecretInput(
            boolean available,
            String secret
        ) {
            this.AVAILABLE = available;
            this.SECRET = secret.toCharArray();
        }

        int fetchReadCalls() {
            return this.READ_CALLS.get();
        }

        int fetchLastMaxLength() {
            return this.LAST_MAX_LENGTH.get();
        }

        char[] fetchLastPrompt() {
            return this.LAST_PROMPT.get();
        }

        @Override
        public String getSecretInputId() {
            return "stub-secret-input";
        }

        @Override
        public boolean isInteractiveSecretInputAvailable() {
            return this.AVAILABLE;
        }

        @Override
        public ProcessingResult<char[]> readSecret(
            char[] prompt,
            int maxLength
        ) {
            this.READ_CALLS.incrementAndGet();
            this.LAST_MAX_LENGTH.set(maxLength);
            this.LAST_PROMPT.set(prompt == null ? null : prompt.clone());

            if (!this.AVAILABLE)
                return ProcessingResult.error(LogStatus.WARNING,
                    "Stub secret input is unavailable.");

            return ProcessingResult.success(LogStatus.INFO,
                "Stub secret input was read.", this.SECRET.clone());
        }
    }

    // s7 delegating wrapper: forwards every LxSecretInputInt call to a
    // REAL implementation (e.g. SecretInputModule bound to a piped
    // stream) while counting readSecret invocations — lets the
    // terminal-level piped test prove the masked lane ran without
    // re-implementing it
    private static class CountingSecretInput implements LxSecretInputInt {

        private final LxSecretInputInt delegate;
        private final AtomicInteger READ_CALLS = new AtomicInteger(0);

        CountingSecretInput(
            LxSecretInputInt delegate
        ) {
            this.delegate = delegate;
        }

        int fetchReadCalls() {
            return this.READ_CALLS.get();
        }

        @Override
        public String getSecretInputId() {
            return this.delegate.getSecretInputId();
        }

        @Override
        public boolean isInteractiveSecretInputAvailable() {
            return this.delegate.isInteractiveSecretInputAvailable();
        }

        @Override
        public ProcessingResult<char[]> readSecret(
            char[] prompt,
            int maxLength
        ) {
            this.READ_CALLS.incrementAndGet();
            return this.delegate.readSecret(prompt, maxLength);
        }
    }

    // c-05 stub LxCommandControllerInt for the masked-lane terminal
    // test: reports a permanently active interactive command and a
    // controllable pending-secret flag; writeSecretCommandInput keeps
    // the interface DEFAULT implementation so the real
    // CommandInputStreamModule.writeSecret queue path is exercised,
    // and clears the flag on successful delivery exactly like the
    // production consumeSecretInputExpected hook
    private static class StubSecretCommandController
        implements LxCommandControllerInt {

        final CommandInputStreamModule INPUT_STREAM =
            new CommandInputStreamModule();
        final AtomicBoolean SECRET_EXPECTED = new AtomicBoolean(false);
        // s3 dead-command edge: hasActiveInputCommand() must be
        // controllable independently of the secret flag so tests can
        // simulate a command that terminated with the flag still
        // pending (stale-true snapshot)
        final AtomicBoolean ACTIVE_COMMAND = new AtomicBoolean(true);
        private final List<String> WRITTEN_INPUTS =
            Collections.synchronizedList(new ArrayList<>());

        List<String> fetchWrittenInputs() {
            synchronized (this.WRITTEN_INPUTS) {
                return new ArrayList<>(this.WRITTEN_INPUTS);
            }
        }

        @Override
        public InputStream fetchCommandInputStream() {
            return this.INPUT_STREAM;
        }

        @Override
        public ProcessingResult<Boolean> startCommand(
            TerminalCommandInvocation invocation,
            LxCommandInt command
        ) {
            return ProcessingResult.success(LogStatus.INFO,
                "Stub command was not dispatched.", true);
        }

        @Override
        public boolean awaitCommandCompletion(
            TerminalCommandInvocation invocation,
            long timeoutMs
        ) {
            return false;
        }

        @Override
        public ProcessingResult<Boolean> interruptActiveCommand() {
            return ProcessingResult.success(LogStatus.INFO,
                "No stub command to interrupt.", true);
        }

        @Override
        public ProcessingResult<Boolean> writeCommandInput(
            String input
        ) {
            this.WRITTEN_INPUTS.add(input);
            return ProcessingResult.success(LogStatus.INFO,
                "Stub command input was recorded.", true);
        }

        @Override
        public ProcessingResult<Boolean> writeSecretCommandInput(
            char[] secretChars
        ) {
            ProcessingResult<Boolean> writeResult =
                LxCommandControllerInt.super.writeSecretCommandInput(
                    secretChars);

            if (writeResult != null
                && Boolean.TRUE.equals(writeResult.getSuccess()))
                this.SECRET_EXPECTED.set(false);

            return writeResult;
        }

        @Override
        public boolean isSecretInputExpected() {
            return this.SECRET_EXPECTED.get();
        }

        @Override
        public boolean hasActiveInputCommand() {
            return this.ACTIVE_COMMAND.get();
        }

        @Override
        public String fetchActiveInputCommandName() {
            return "stub-secret-command";
        }

        @Override
        public boolean waitForActiveCommand(
            long timeoutMs
        ) {
            return true;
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
