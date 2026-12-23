package io.github.dp3510.core.lifecycle;
// java
import java.io.InputStream;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
// mvn
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.terminal.TerminalModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

import static org.junit.jupiter.api.Assertions.*;

// TerminalKeepAliveModule.ensureNonDaemonTerminalAlive (the shared
// keep-alive behind MAIN_MODULE_FAILSAFE_MODE and the shutdown
// suppression layer): covers the null / inactive-daemon /
// inactive-non-daemon / active-session paths, the single-flight
// guarantee, the sticky marker semantics and the in-place upgrade that
// preserves the command registry. Every started terminal thread —
// daemon or non-daemon — is stopped in @AfterEach so no test leaves a
// non-daemon thread pinning the JVM (CoreBootstrapFailsafeModeTest
// precedent).
public class TerminalKeepAliveModuleTest {

    @BeforeEach
    public void resetStateBefore() {
        ModuleManager.resetForTests();
    }

    @AfterEach
    public void resetStateAfter() {
        TerminalModule terminal = ModuleManager.getTerminal();

        if (terminal != null)
            terminal.stopAndWait(5000);

        ModuleManager.resetForTests();
    }

    // NULL TERMINAL — the helper initializes the TERMINAL module
    // non-daemon, marks KEEP_ALIVE_TERMINAL_ENGAGED before start() and
    // leaves NORMAL_TERMINAL_SESSION_ESTABLISHED unset
    @Test
    public void testEnsureNonDaemonTerminalAliveInitializesNonDaemonTerminal() throws Exception {
        PipedStreams streams = new PipedStreams();

        try {
            streams.installAsSystemIn();

            assertNull(ModuleManager.getTerminal());

            ProcessingResult<Boolean> result = TerminalKeepAliveModule.ensureNonDaemonTerminalAlive();

            assertTrue(result.getSuccess());
            assertTrue(result.getData());

            TerminalModule terminal = ModuleManager.getTerminal();
            assertNotNull(terminal);
            assertTrue(terminal.fetchTerminalEnabled(), "the keep-alive must leave a started terminal session");

            assertTrue(ModuleManager.isKeepAliveTerminalEngaged());
            assertFalse(ModuleManager.isNormalTerminalSessionEstablished(),
                "a keep-alive start must not record a normal terminal session");

            Thread terminalThread = findThreadByName("terminal-thread");
            assertNotNull(terminalThread);
            assertFalse(terminalThread.isDaemon(), "the keep-alive terminal thread must be non-daemon");
        }
        finally {
            streams.restoreAndClose();
        }
    }

    // INACTIVE DAEMON TERMINAL — the module is upgraded IN PLACE:
    // same instance survives, commands placed on its registry are kept,
    // and the next start produces a non-daemon thread
    @Test
    public void testEnsureNonDaemonTerminalAliveUpgradesInactiveDaemonTerminal() throws Exception {
        PipedStreams streams = new PipedStreams();

        try {
            streams.installAsSystemIn();

            ModuleManager.initTerminal();
            TerminalModule terminal = ModuleManager.getTerminal();
            assertNotNull(terminal);
            assertFalse(terminal.fetchTerminalEnabled(), "the terminal must be inactive for this path");

            LxCommandInt preservedCommand = new LxCommandInt() {
                @Override
                public ProcessingResult<Boolean> processing(
                    TerminalCommandInvocation invocation
                ) {
                    return ProcessingResult.success(LogStatus.INFO,
                        "Test command finished.", true);
                }

                @Override
                public boolean fetchInteractiveInput() {
                    return false;
                }
            };
            terminal.placeCommand("$ keep-alive-preserved-command", preservedCommand);

            ProcessingResult<Boolean> result = TerminalKeepAliveModule.ensureNonDaemonTerminalAlive();

            assertTrue(result.getSuccess());
            assertSame(terminal, ModuleManager.getTerminal(), "the keep-alive must upgrade the existing terminal in place, not replace it");
            assertSame(preservedCommand, terminal.fetchCommand("$ keep-alive-preserved-command"),
                "commands registered before the keep-alive must survive the in-place upgrade");
            assertTrue(terminal.fetchTerminalEnabled());

            assertTrue(ModuleManager.isKeepAliveTerminalEngaged());
            assertFalse(ModuleManager.isNormalTerminalSessionEstablished());

            Thread terminalThread = findThreadByName("terminal-thread");
            assertNotNull(terminalThread);
            assertFalse(terminalThread.isDaemon());
        }
        finally {
            streams.restoreAndClose();
        }
    }

    // INACTIVE NON-DAEMON TERMINAL — an already non-daemon inactive
    // terminal is started as-is; ensureNonDaemon is an idempotent no-op
    @Test
    public void testEnsureNonDaemonTerminalAliveStartsInactiveNonDaemonTerminal() throws Exception {
        PipedStreams streams = new PipedStreams();

        try {
            streams.installAsSystemIn();

            ModuleManager.initTerminal(false);
            TerminalModule terminal = ModuleManager.getTerminal();
            assertNotNull(terminal);
            assertFalse(terminal.fetchTerminalEnabled());

            ProcessingResult<Boolean> result = TerminalKeepAliveModule.ensureNonDaemonTerminalAlive();

            assertTrue(result.getSuccess());
            assertSame(terminal, ModuleManager.getTerminal());
            assertTrue(terminal.fetchTerminalEnabled());
            assertTrue(ModuleManager.isKeepAliveTerminalEngaged());
            assertFalse(ModuleManager.isNormalTerminalSessionEstablished());

            Thread terminalThread = findThreadByName("terminal-thread");
            assertNotNull(terminalThread);
            assertFalse(terminalThread.isDaemon());
        }
        finally {
            streams.restoreAndClose();
        }
    }

    // ACTIVE SESSION — a live terminal session is never replaced,
    // re-moded or re-marked: the helper is a no-op success, the
    // keep-alive marker stays unset and the normal-session marker set
    // by the real start() remains. The session must be NON-daemon:
    // since core-survivable-liveness a daemon start() no longer records
    // a normal terminal session (it pins nothing), so only a
    // non-daemon start produces the marker this test exercises
    @Test
    public void testEnsureNonDaemonTerminalAliveNoOpsOnActiveSession() throws Exception {
        PipedStreams streams = new PipedStreams();

        try {
            streams.installAsSystemIn();

            ModuleManager.initTerminal(false);
            TerminalModule terminal = ModuleManager.getTerminal();
            assertNotNull(terminal);
            assertTrue(terminal.start().getSuccess());
            assertTrue(terminal.fetchTerminalEnabled());

            // the normal start() hook recorded a normal session because
            // the keep-alive was not engaged
            assertTrue(ModuleManager.isNormalTerminalSessionEstablished());
            assertFalse(ModuleManager.isKeepAliveTerminalEngaged());

            ProcessingResult<Boolean> result = TerminalKeepAliveModule.ensureNonDaemonTerminalAlive();

            assertTrue(result.getSuccess());
            assertSame(terminal, ModuleManager.getTerminal(), "an active session must never be replaced");
            assertFalse(ModuleManager.isKeepAliveTerminalEngaged(), "the no-op path must not engage the keep-alive marker");
            assertTrue(ModuleManager.isNormalTerminalSessionEstablished());
        }
        finally {
            streams.restoreAndClose();
        }
    }

    // SINGLE-FLIGHT — concurrent callers serialize on the keep-alive
    // lock: every call succeeds, exactly one terminal exists and the
    // markers are consistent afterwards
    @Test
    public void testEnsureNonDaemonTerminalAliveIsSingleFlight() throws Exception {
        PipedStreams streams = new PipedStreams();

        try {
            streams.installAsSystemIn();

            final int callerCount = 8;
            final CountDownLatch startGate = new CountDownLatch(1);
            final CountDownLatch doneGate = new CountDownLatch(callerCount);
            final List<ProcessingResult<Boolean>> results = new ArrayList<>();
            final AtomicInteger successCount = new AtomicInteger(0);

            for (int i = 0; i < callerCount; i++) {
                Thread caller = new Thread(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            startGate.await();
                            ProcessingResult<Boolean> result = TerminalKeepAliveModule.ensureNonDaemonTerminalAlive();
                            synchronized (results) {
                                results.add(result);
                            }
                            if (result.getSuccess())
                                successCount.incrementAndGet();
                        }
                        catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                        }
                        finally {
                            doneGate.countDown();
                        }
                    }
                });
                caller.start();
            }

            startGate.countDown();
            assertTrue(doneGate.await(30, TimeUnit.SECONDS), "all keep-alive callers must finish");

            assertEquals(callerCount, results.size());
            assertEquals(callerCount, successCount.get(), "every concurrent keep-alive call must succeed");
            assertNotNull(ModuleManager.getTerminal());
            assertTrue(ModuleManager.isKeepAliveTerminalEngaged());
            assertFalse(ModuleManager.isNormalTerminalSessionEstablished());
        }
        finally {
            streams.restoreAndClose();
        }
    }

    // ensureNonDaemon contract — rejected while the terminal thread is
    // alive, succeeds once the session is stopped, idempotent on an
    // already non-daemon terminal
    @Test
    public void testEnsureNonDaemonRejectsRunningTerminal() throws Exception {
        PipedStreams streams = new PipedStreams();

        try {
            streams.installAsSystemIn();

            ModuleManager.initTerminal();
            TerminalModule terminal = ModuleManager.getTerminal();
            assertNotNull(terminal);
            assertTrue(terminal.start().getSuccess());

            ProcessingResult<Boolean> rejectedResult = terminal.ensureNonDaemon();
            assertFalse(rejectedResult.getSuccess(), "the daemon mode of a running terminal must not change");

            assertTrue(terminal.stopAndWait(5000));

            ProcessingResult<Boolean> upgradedResult = terminal.ensureNonDaemon();
            assertTrue(upgradedResult.getSuccess());
            assertTrue(upgradedResult.getData());

            // a second call is an idempotent no-op success
            ProcessingResult<Boolean> repeatResult = terminal.ensureNonDaemon();
            assertTrue(repeatResult.getSuccess());
            assertTrue(repeatResult.getData());
        }
        finally {
            streams.restoreAndClose();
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

    // piped System.in keeps the terminal read loop blocked (alive) until
    // the stream is closed, so daemon-mode assertions are deterministic
    // and stopAndWait always has a live thread to join
    private static class PipedStreams {

        private final InputStream originalInput = System.in;
        private final PipedInputStream input = new PipedInputStream();
        private final PipedOutputStream output;

        PipedStreams() throws Exception {
            this.output = new PipedOutputStream(this.input);
        }

        void installAsSystemIn() {
            System.setIn(this.input);
        }

        void restoreAndClose() {
            try {
                System.setIn(this.originalInput);
            }
            catch (Exception e) {
                // restoring System.in must never mask the test outcome
            }

            try {
                this.output.close();
            }
            catch (Exception e) {
                // closing the feed side is best-effort cleanup
            }
        }
    }
}
