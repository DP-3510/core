package io.github.dp3510.core.lifecycle;
// java
import java.io.InputStream;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.environment.LxEnvironmentInt;
import io.github.dp3510.core.interfaces.performance.LxPerformanceMonitorInt;
import io.github.dp3510.core.terminal.TerminalModule;
import io.github.dp3510.core.terminal.tools.TerminalFooterLine;
import io.github.dp3510.core.builders.env.modules.MainModuleBuilder;
import io.github.dp3510.core.modules.MainModule;
import io.github.dp3510.core.tools.EnvironmentModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// ShutdownControllerModule survivable-mode suppression
// (failsafe-survivable-modes, plan steps B/C): MAIN_MODULE_NEVER_TERMINATE_MODE
// suppresses every failure-status shutdown (status != 0) for the app
// lifetime; MAIN_MODULE_FAILSAFE_MODE suppresses only while the bootstrap
// window is open (keep-alive engaged OR no normal terminal session yet).
// A suppressed call claims no latch, marks no lifecycle state, runs no
// teardown step and never invokes the SHUTDOWN_HANDLER — it returns a
// WARNING result instead, and a later shutdown(0) still runs fully.
// status == 0 is NEVER suppressed. Every suppressed call re-invokes the
// keep-alive ensure and suppresses only on its success. Piped System.in
// keeps started terminal threads alive deterministically until cleanup
// (TerminalKeepAliveModuleTest / CoreBootstrapFailsafeModeTest precedent).
public class ShutdownSuppressionModeTest {

    private final LxEnvironmentInt originalEnvironment = ModuleManager.getEnvironment();

    @BeforeEach
    public void resetStateBefore() {
        ModuleManager.resetForTests();
        ShutdownControllerModule.resetToDefault();
    }

    @AfterEach
    public void resetStateAfter() {
        TerminalModule terminal = ModuleManager.getTerminal();

        if (terminal != null)
            terminal.stopAndWait(5000);

        ShutdownControllerModule.resetToDefault();

        if (this.originalEnvironment != null)
            ModuleManager.setEnvironment(this.originalEnvironment);

        ModuleManager.resetForTests();
    }

    // NEVER-TERMINATE — shutdown(1) is suppressed: WARNING result naming
    // the flag and the status, the handler never runs, no lifecycle marks
    // are written and the latch stays free so a later shutdown(0) executes
    // the full sequence
    @Test
    public void testNeverTerminateModeSuppressesFailureShutdown() throws Exception {
        PipedStreams streams = new PipedStreams();

        try {
            streams.installAsSystemIn();
            installEnvironment(flagValues("MAIN_MODULE_NEVER_TERMINATE_MODE", "true"));

            List<String> events = new ArrayList<String>();
            RecordingShutdownHandler handler = new RecordingShutdownHandler(events);
            ShutdownControllerModule.setShutdownHandler(handler);

            ProcessingResult<Boolean> suppressedResult = ShutdownControllerModule.shutdown(1);

            assertTrue(suppressedResult.getSuccess());
            assertEquals(LogStatus.WARNING, suppressedResult.getLogStatus());
            assertTrue(suppressedResult.getMessage().contains("MAIN_MODULE_NEVER_TERMINATE_MODE"),
                "the suppression message must name the flag: " + suppressedResult.getMessage());
            assertTrue(suppressedResult.getMessage().contains("[1]"),
                "the suppression message must name the status: " + suppressedResult.getMessage());

            assertTrue(events.isEmpty(), "the shutdown handler must not run for a suppressed shutdown");
            assertEquals(CoreLifecycleState.NOT_STARTED, ModuleManager.getCoreLifecycleStatus().getState(),
                "a suppressed shutdown must not mark SHUTTING_DOWN or TERMINATED");
            assertTrue(ModuleManager.isKeepAliveTerminalEngaged(),
                "the suppressed shutdown must engage the terminal keep-alive");
            assertFalse(ModuleManager.isNormalTerminalSessionEstablished());

            // a repeated failure shutdown is suppressed again — the latch
            // was never claimed and SHUTDOWN_RESULT was never stored
            ProcessingResult<Boolean> repeatedResult = ShutdownControllerModule.shutdown(2);

            assertTrue(repeatedResult.getSuccess());
            assertEquals(LogStatus.WARNING, repeatedResult.getLogStatus());
            assertTrue(events.isEmpty());

            // the latch is still free: shutdown(0) runs the full sequence
            ProcessingResult<Boolean> gracefulResult = ShutdownControllerModule.shutdown(0);

            assertTrue(gracefulResult.getSuccess());
            assertEquals(1, events.size());
            assertEquals("handler-exit", events.get(0));
            assertEquals(0, handler.receivedStatus);
            assertEquals(CoreLifecycleState.TERMINATED, ModuleManager.getCoreLifecycleStatus().getState());
        }
        finally {
            streams.restoreAndClose();
        }
    }

    // FAILSAFE — during the bootstrap window (no normal terminal session
    // ever established) shutdown(1) is suppressed and the keep-alive
    // engages the terminal so the process stays alive for the operator
    @Test
    public void testFailsafeModeSuppressesFailureShutdownDuringBootstrapWindow() throws Exception {
        PipedStreams streams = new PipedStreams();

        try {
            streams.installAsSystemIn();
            installEnvironment(flagValues("MAIN_MODULE_FAILSAFE_MODE", "true"));

            List<String> events = new ArrayList<String>();
            RecordingShutdownHandler handler = new RecordingShutdownHandler(events);
            ShutdownControllerModule.setShutdownHandler(handler);

            assertNull(ModuleManager.getTerminal());
            assertFalse(ModuleManager.isNormalTerminalSessionEstablished());

            ProcessingResult<Boolean> suppressedResult = ShutdownControllerModule.shutdown(1);

            assertTrue(suppressedResult.getSuccess());
            assertEquals(LogStatus.WARNING, suppressedResult.getLogStatus());
            assertTrue(suppressedResult.getMessage().contains("MAIN_MODULE_FAILSAFE_MODE"),
                "the suppression message must name the failsafe flag: " + suppressedResult.getMessage());

            assertTrue(events.isEmpty(), "the shutdown handler must not run for a suppressed shutdown");
            assertEquals(CoreLifecycleState.NOT_STARTED, ModuleManager.getCoreLifecycleStatus().getState());
            assertTrue(ModuleManager.isKeepAliveTerminalEngaged());
            assertFalse(ModuleManager.isNormalTerminalSessionEstablished(),
                "the keep-alive session must not be recorded as a normal terminal session");

            TerminalModule terminal = ModuleManager.getTerminal();
            assertNotNull(terminal, "the suppressed shutdown must leave a kept-alive terminal");
            assertTrue(terminal.fetchTerminalEnabled());
        }
        finally {
            streams.restoreAndClose();
        }
    }

    // FAILSAFE — once a NORMAL terminal session was established the
    // failsafe is permanently inert: shutdown(1) runs the normal
    // sequence and the handler receives the failure status
    @Test
    public void testFailsafeModeDoesNotSuppressAfterNormalTerminalSession() throws Exception {
        PipedStreams streams = new PipedStreams();

        try {
            streams.installAsSystemIn();
            installEnvironment(flagValues("MAIN_MODULE_FAILSAFE_MODE", "true"));

            // a real app terminal start records the normal-session marker
            // because the keep-alive is not engaged — the session must be
            // NON-daemon: since core-survivable-liveness a daemon start()
            // pins nothing and must NOT close the failsafe window, so only
            // a non-daemon start counts as a normal session here
            ModuleManager.initTerminal(false);
            TerminalModule terminal = ModuleManager.getTerminal();
            assertNotNull(terminal);
            assertTrue(terminal.start().getSuccess());
            assertTrue(terminal.fetchTerminalEnabled());
            assertTrue(ModuleManager.isNormalTerminalSessionEstablished());
            assertFalse(ModuleManager.isKeepAliveTerminalEngaged());

            List<String> events = new ArrayList<String>();
            RecordingShutdownHandler handler = new RecordingShutdownHandler(events);
            ShutdownControllerModule.setShutdownHandler(handler);

            ProcessingResult<Boolean> shutdownResult = ShutdownControllerModule.shutdown(1);

            assertTrue(shutdownResult.getSuccess());
            assertNotEquals(LogStatus.WARNING, shutdownResult.getLogStatus(),
                "a post-session failure shutdown must not be suppressed");

            assertEquals(1, events.size());
            assertEquals("handler-exit", events.get(0));
            assertEquals(1, handler.receivedStatus);
            assertEquals(CoreLifecycleState.TERMINATED, ModuleManager.getCoreLifecycleStatus().getState());
        }
        finally {
            streams.restoreAndClose();
        }
    }

    // FLAGS OFF — with no survivable-mode flag set shutdown(1) behaves
    // exactly as before: the sequence runs and the handler gets status 1
    @Test
    public void testFailureShutdownRunsNormallyWhenFlagsAreOff() {
        installEnvironment(new HashMap<String, String>());

        List<String> events = new ArrayList<String>();
        RecordingShutdownHandler handler = new RecordingShutdownHandler(events);
        ShutdownControllerModule.setShutdownHandler(handler);

        ProcessingResult<Boolean> shutdownResult = ShutdownControllerModule.shutdown(1);

        assertTrue(shutdownResult.getSuccess());
        assertEquals(LogStatus.INFO, shutdownResult.getLogStatus());
        assertFalse(shutdownResult.getMessage().contains("suppressed"));

        assertEquals(1, events.size());
        assertEquals("handler-exit", events.get(0));
        assertEquals(1, handler.receivedStatus);
        assertEquals(CoreLifecycleState.TERMINATED, ModuleManager.getCoreLifecycleStatus().getState());
        assertFalse(ModuleManager.isKeepAliveTerminalEngaged(),
            "an unsuppressed shutdown must not engage the keep-alive");
    }

    // UNPARSABLE FLAG — an invalid boolean falls back to the default
    // (off): the failure shutdown proceeds normally
    @Test
    public void testUnparsableFlagFallsBackToNormalShutdown() {
        installEnvironment(flagValues("MAIN_MODULE_NEVER_TERMINATE_MODE", "not-a-boolean"));

        List<String> events = new ArrayList<String>();
        RecordingShutdownHandler handler = new RecordingShutdownHandler(events);
        ShutdownControllerModule.setShutdownHandler(handler);

        ShutdownControllerModule.shutdown(1);

        assertEquals(1, events.size());
        assertEquals("handler-exit", events.get(0));
        assertEquals(1, handler.receivedStatus);
    }

    // KEEP-ALIVE FAILURE — suppression requires the keep-alive ensure to
    // succeed: a terminal whose start() fails makes the ensure fail, so
    // the failure shutdown falls through to the normal sequence
    @Test
    public void testKeepAliveFailureFallsThroughToNormalShutdown() {
        installEnvironment(flagValues("MAIN_MODULE_NEVER_TERMINATE_MODE", "true"));

        ModuleManager.setTerminal(new FailingStartTerminalModule());

        List<String> events = new ArrayList<String>();
        RecordingShutdownHandler handler = new RecordingShutdownHandler(events);
        ShutdownControllerModule.setShutdownHandler(handler);

        ProcessingResult<Boolean> shutdownResult = ShutdownControllerModule.shutdown(1);

        assertTrue(shutdownResult.getSuccess());
        assertFalse(shutdownResult.getMessage().contains("suppressed"),
            "a failed keep-alive must not produce a suppression result: " + shutdownResult.getMessage());

        assertEquals(1, events.size());
        assertEquals("handler-exit", events.get(0));
        assertEquals(1, handler.receivedStatus);
        assertEquals(CoreLifecycleState.TERMINATED, ModuleManager.getCoreLifecycleStatus().getState());
    }

    // CONCURRENT SUPPRESSED CALLS — every concurrent shutdown(1) gets
    // its own WARNING suppression result, the keep-alive engages exactly
    // once (single-flight helper) and the latch stays free for shutdown(0)
    @Test
    public void testConcurrentSuppressedFailureShutdowns() throws Exception {
        PipedStreams streams = new PipedStreams();

        try {
            streams.installAsSystemIn();
            installEnvironment(flagValues("MAIN_MODULE_NEVER_TERMINATE_MODE", "true"));

            List<String> events = new ArrayList<String>();
            RecordingShutdownHandler handler = new RecordingShutdownHandler(events);
            ShutdownControllerModule.setShutdownHandler(handler);

            final int callerCount = 4;
            final CountDownLatch startGate = new CountDownLatch(1);
            final CountDownLatch doneGate = new CountDownLatch(callerCount);
            final List<ProcessingResult<Boolean>> results = new ArrayList<ProcessingResult<Boolean>>();
            final AtomicInteger suppressedCount = new AtomicInteger(0);

            for (int i = 0; i < callerCount; i++)
                results.add(null);

            Thread[] callers = new Thread[callerCount];

            for (int i = 0; i < callerCount; i++) {
                final int index = i;
                callers[i] = new Thread(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            startGate.await();
                            ProcessingResult<Boolean> result = ShutdownControllerModule.shutdown(1);
                            synchronized (results) {
                                results.set(index, result);
                            }
                            if (result.getSuccess() && result.getLogStatus() == LogStatus.WARNING)
                                suppressedCount.incrementAndGet();
                        }
                        catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                        }
                        finally {
                            doneGate.countDown();
                        }
                    }
                });
                callers[i].start();
            }

            startGate.countDown();
            assertTrue(doneGate.await(30L, TimeUnit.SECONDS), "all suppressed shutdown callers must finish");

            for (int i = 0; i < callers.length; i++)
                callers[i].join(10000L);

            assertEquals(callerCount, suppressedCount.get(), "every concurrent failure shutdown must be suppressed");
            assertTrue(events.isEmpty(), "the shutdown handler must not run for suppressed shutdowns");

            TerminalModule terminal = ModuleManager.getTerminal();
            assertNotNull(terminal, "the keep-alive must have engaged a terminal");
            assertTrue(terminal.fetchTerminalEnabled(), "exactly one keep-alive session must be active");
            assertTrue(ModuleManager.isKeepAliveTerminalEngaged());

            // the latch is still free: shutdown(0) runs the full sequence
            ProcessingResult<Boolean> gracefulResult = ShutdownControllerModule.shutdown(0);

            assertTrue(gracefulResult.getSuccess());
            assertEquals(1, events.size());
            assertEquals("handler-exit", events.get(0));
            assertEquals(0, handler.receivedStatus);
        }
        finally {
            streams.restoreAndClose();
        }
    }

    // STATUS 0 — shutdown(0) (and therefore stop()) is NEVER suppressed,
    // even with BOTH flags on: the sequence claims the latch immediately
    // and the handler receives status 0
    @Test
    public void testZeroStatusShutdownIsNeverSuppressed() {
        Map<String, String> values = flagValues("MAIN_MODULE_NEVER_TERMINATE_MODE", "true");
        values.put("MAIN_MODULE_FAILSAFE_MODE", "true");
        installEnvironment(values);

        List<String> events = new ArrayList<String>();
        RecordingShutdownHandler handler = new RecordingShutdownHandler(events);
        ShutdownControllerModule.setShutdownHandler(handler);

        ProcessingResult<Boolean> shutdownResult = ShutdownControllerModule.shutdown(0);

        assertTrue(shutdownResult.getSuccess());
        assertEquals(LogStatus.INFO, shutdownResult.getLogStatus());
        assertFalse(shutdownResult.getMessage().contains("suppressed"));

        assertEquals(1, events.size());
        assertEquals("handler-exit", events.get(0));
        assertEquals(0, handler.receivedStatus);
        assertEquals(CoreLifecycleState.TERMINATED, ModuleManager.getCoreLifecycleStatus().getState());
        assertFalse(ModuleManager.isKeepAliveTerminalEngaged(),
            "a status-0 shutdown must not engage the keep-alive");
    }

    // IN-PROGRESS ORDERING — a shutdown(1) arriving while a shutdown(0)
    // sequence is in progress gets the in-progress result, NOT a
    // suppression: the latch state is checked before the flags are read,
    // so the keep-alive is never engaged by the losing caller
    @Test
    public void testFailureShutdownDuringInProgressShutdownGetsInProgressResult() throws Exception {
        PipedStreams streams = new PipedStreams();

        try {
            streams.installAsSystemIn();
            installEnvironment(flagValues("MAIN_MODULE_FAILSAFE_MODE", "true"));

            BlockingPerformanceMonitor monitor = new BlockingPerformanceMonitor();
            ModuleManager.setPerformanceMonitor(monitor);

            List<String> events = new ArrayList<String>();
            RecordingShutdownHandler handler = new RecordingShutdownHandler(events);
            ShutdownControllerModule.setShutdownHandler(handler);

            // the claiming shutdown(0) parks inside the monitor stop step
            Thread claimingCaller = new Thread(new Runnable() {
                @Override
                public void run() {
                    ShutdownControllerModule.shutdown(0);
                }
            });
            claimingCaller.start();

            assertTrue(monitor.stopEntered.await(10L, TimeUnit.SECONDS),
                "the claiming shutdown never reached the monitor stop step");

            ProcessingResult<Boolean> concurrentResult = ShutdownControllerModule.shutdown(1);

            assertTrue(concurrentResult.getSuccess());
            assertEquals(LogStatus.WARNING, concurrentResult.getLogStatus());
            assertTrue(concurrentResult.getMessage().contains("already in progress"),
                "the concurrent caller must get the in-progress result: " + concurrentResult.getMessage());
            assertFalse(concurrentResult.getMessage().contains("suppressed"));

            assertNull(ModuleManager.getTerminal(),
                "the losing caller must not engage the keep-alive — the latch is checked first");
            assertFalse(ModuleManager.isKeepAliveTerminalEngaged());
            assertTrue(events.isEmpty());

            monitor.stopRelease.countDown();
            claimingCaller.join(10000L);

            assertEquals(1, events.size());
            assertEquals("handler-exit", events.get(0));
            assertEquals(0, handler.receivedStatus);
        }
        finally {
            streams.restoreAndClose();
        }
    }

    // TERMINATE BYPASS — terminate() is the explicit intentional-
    // terminate entry: with BOTH survivable flags set a failure-status
    // shutdown(1) is suppressed first (proving the flags are live), and
    // terminate() still runs the full sequence — the bypass no flag
    // check can block (core-survivable-liveness revision)
    @Test
    public void testTerminateBypassRunsFullSequenceWithBothFlags() throws Exception {
        PipedStreams streams = new PipedStreams();

        try {
            streams.installAsSystemIn();
            Map<String, String> values = flagValues("MAIN_MODULE_NEVER_TERMINATE_MODE", "true");
            values.put("MAIN_MODULE_FAILSAFE_MODE", "true");
            installEnvironment(values);

            List<String> events = new ArrayList<String>();
            RecordingShutdownHandler handler = new RecordingShutdownHandler(events);
            ShutdownControllerModule.setShutdownHandler(handler);

            // prove the suppression is actually armed: a failure-status
            // shutdown is suppressed under both flags
            ProcessingResult<Boolean> suppressedResult = ShutdownControllerModule.shutdown(1);

            assertTrue(suppressedResult.getSuccess());
            assertEquals(LogStatus.WARNING, suppressedResult.getLogStatus());
            assertTrue(suppressedResult.getMessage().contains("suppressed"));
            assertTrue(events.isEmpty());

            // the explicit bypass ignores the flags entirely and runs
            // the full sequence with status 0
            ProcessingResult<Boolean> terminateResult = ShutdownControllerModule.terminate();

            assertTrue(terminateResult.getSuccess());
            assertFalse(terminateResult.getMessage().contains("suppressed"),
                "terminate() must never produce a suppression result: " + terminateResult.getMessage());
            assertEquals(1, events.size());
            assertEquals("handler-exit", events.get(0));
            assertEquals(0, handler.receivedStatus);
            assertEquals(CoreLifecycleState.TERMINATED, ModuleManager.getCoreLifecycleStatus().getState());
        }
        finally {
            streams.restoreAndClose();
        }
    }

    // STOP BYPASS — stop() (LxStoppableInt) routes through the same
    // intentional-terminate bypass: NEVER_TERMINATE cannot suppress it
    @Test
    public void testStopBypassesSuppressionWithNeverTerminate() {
        installEnvironment(flagValues("MAIN_MODULE_NEVER_TERMINATE_MODE", "true"));

        List<String> events = new ArrayList<String>();
        RecordingShutdownHandler handler = new RecordingShutdownHandler(events);
        ShutdownControllerModule.setShutdownHandler(handler);

        ProcessingResult<Boolean> stopResult = new ShutdownControllerModule().stop();

        assertTrue(stopResult.getSuccess());
        assertFalse(stopResult.getMessage().contains("suppressed"),
            "stop() must never produce a suppression result: " + stopResult.getMessage());
        assertEquals(1, events.size());
        assertEquals("handler-exit", events.get(0));
        assertEquals(0, handler.receivedStatus);
        assertEquals(CoreLifecycleState.TERMINATED, ModuleManager.getCoreLifecycleStatus().getState());
    }

    // NEVER-TERMINATE + ENGAGED KEEP-ALIVE — the bootstrap-engaged
    // keep-alive must not be vetoed by a FRESH ensure failure: an
    // already-engaged non-daemon terminal is still pinning the JVM for
    // the operator, so shutdown(1) stays suppressed even when the
    // re-invoked ensure fails (the failing terminal replaces the engaged
    // one to simulate the dead-session case)
    @Test
    public void testNeverTerminateSuppressionSurvivesKeepAliveReinvokeFailure() throws Exception {
        PipedStreams streams = new PipedStreams();

        try {
            streams.installAsSystemIn();
            installEnvironment(flagValues("MAIN_MODULE_NEVER_TERMINATE_MODE", "true"));

            // engage the keep-alive exactly like the NEVER_TERMINATE
            // bootstrap does — the engaged marker latches for the session
            ProcessingResult<Boolean> keepAliveResult = TerminalKeepAliveModule.ensureNonDaemonTerminalAlive();
            assertTrue(keepAliveResult.getSuccess());
            assertTrue(ModuleManager.isKeepAliveTerminalEngaged());

            // simulate the engaged session dying: stop the live session
            // first so its non-daemon thread cannot leak, then swap in a
            // terminal whose start() always fails so the next ensure
            // re-invoke fails while the engaged marker stays latched
            ModuleManager.getTerminal().stopAndWait(5000);
            ModuleManager.setTerminal(new FailingStartTerminalModule());

            List<String> events = new ArrayList<String>();
            RecordingShutdownHandler handler = new RecordingShutdownHandler(events);
            ShutdownControllerModule.setShutdownHandler(handler);

            ProcessingResult<Boolean> suppressedResult = ShutdownControllerModule.shutdown(1);

            assertTrue(suppressedResult.getSuccess());
            assertEquals(LogStatus.WARNING, suppressedResult.getLogStatus(),
                "an already-engaged keep-alive must keep NEVER_TERMINATE suppressing: " + suppressedResult.getMessage());
            assertTrue(suppressedResult.getMessage().contains("MAIN_MODULE_NEVER_TERMINATE_MODE"));
            assertTrue(events.isEmpty(), "the shutdown handler must not run for a suppressed shutdown");
            assertEquals(CoreLifecycleState.NOT_STARTED, ModuleManager.getCoreLifecycleStatus().getState(),
                "a suppressed shutdown must not mark SHUTTING_DOWN or TERMINATED");
        }
        finally {
            streams.restoreAndClose();
        }
    }

    // FAILSAFE CONTRAST — the engaged-keep-alive veto relief is
    // NEVER_TERMINATE-only: FAILSAFE semantics are unchanged, so a fresh
    // keep-alive failure still falls through to the normal sequence even
    // when a keep-alive terminal was engaged earlier
    @Test
    public void testFailsafeSuppressionStillVetoedByKeepAliveFailure() throws Exception {
        PipedStreams streams = new PipedStreams();

        try {
            streams.installAsSystemIn();
            installEnvironment(flagValues("MAIN_MODULE_FAILSAFE_MODE", "true"));

            ProcessingResult<Boolean> keepAliveResult = TerminalKeepAliveModule.ensureNonDaemonTerminalAlive();
            assertTrue(keepAliveResult.getSuccess());
            assertTrue(ModuleManager.isKeepAliveTerminalEngaged());

            ModuleManager.getTerminal().stopAndWait(5000);
            ModuleManager.setTerminal(new FailingStartTerminalModule());

            List<String> events = new ArrayList<String>();
            RecordingShutdownHandler handler = new RecordingShutdownHandler(events);
            ShutdownControllerModule.setShutdownHandler(handler);

            ProcessingResult<Boolean> shutdownResult = ShutdownControllerModule.shutdown(1);

            assertTrue(shutdownResult.getSuccess());
            assertFalse(shutdownResult.getMessage().contains("suppressed"),
                "FAILSAFE must still fall through on a fresh keep-alive failure: " + shutdownResult.getMessage());
            assertEquals(1, events.size());
            assertEquals("handler-exit", events.get(0));
            assertEquals(1, handler.receivedStatus);
            assertEquals(CoreLifecycleState.TERMINATED, ModuleManager.getCoreLifecycleStatus().getState());
        }
        finally {
            streams.restoreAndClose();
        }
    }

    // SUPPORT
    private static Map<String, String> flagValues(
        String flagName,
        String flagValue
    ) {
        Map<String, String> values = new HashMap<String, String>();
        values.put(flagName, flagValue);
        return values;
    }

    private static void installEnvironment(
        Map<String, String> values
    ) {
        EnvironmentModule environment = EnvironmentModule.of(values);
        ModuleManager.setEnvironment(environment);
        // survivable-mode flags are build-time MainModule configuration
        // (audit B6a) — mirror the bootstrap path so shutdown-time reads
        // see the same values; an unparsable flag fails the build and
        // leaves the module absent, matching the "flag off" fallback
        ProcessingResult<MainModule> built = new MainModuleBuilder(environment).build();
        if (built.getSuccess() && built.getData() != null)
            ModuleManager.setMainModule(built.getData());
    }

    // records the exit-handler invocation without exiting the test JVM
    private static class RecordingShutdownHandler implements ShutdownHandler {

        public final List<String> events;
        public int receivedStatus = -1;

        public RecordingShutdownHandler(
            List<String> events
        ) {
            this.events = events;
        }

        @Override
        public void shutdown(
            int status
        ) {
            this.events.add("handler-exit");
            this.receivedStatus = status;
        }
    }

    // minimal performance-monitor seam that parks the claiming shutdown
    // inside stop() so a concurrent caller deterministically hits the
    // in-progress guard (ShutdownControllerModuleTest precedent)
    private static class BlockingPerformanceMonitor implements LxPerformanceMonitorInt {

        public final CountDownLatch stopEntered = new CountDownLatch(1);
        public final CountDownLatch stopRelease = new CountDownLatch(1);
        public boolean active = true;

        @Override
        public ProcessingResult<Boolean> start() {
            this.active = true;
            return ProcessingResult.success(LogStatus.INFO, "The test performance monitor was started.", true);
        }

        @Override
        public ProcessingResult<TerminalFooterLine> fetchMetricsRow(
            int terminalWidth
        ) {
            return ProcessingResult.error(LogStatus.ERROR, "The test performance monitor does not provide metrics rows.");
        }

        @Override
        public ProcessingResult<Boolean> stop() {
            this.active = false;
            this.stopEntered.countDown();

            try {
                this.stopRelease.await();
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new RuntimeException("The test performance monitor stop was interrupted.", e);
            }

            return ProcessingResult.success(LogStatus.INFO, "The test performance monitor was stopped.", true);
        }

        @Override
        public boolean isActive() { return this.active; }
    }

    // terminal whose start() always fails — forces
    // TerminalKeepAliveModule.ensureNonDaemonTerminalAlive() to return an
    // error so the suppression layer must fall through to the normal
    // shutdown sequence
    private static class FailingStartTerminalModule extends TerminalModule {

        public FailingStartTerminalModule(

        ) {
            super(false);
        }

        @Override
        public synchronized ProcessingResult<Boolean> start() {
            return ProcessingResult.error(LogStatus.ERROR, "The test terminal fails to start on purpose.");
        }
    }

    // piped System.in keeps the terminal read loop blocked (alive) until
    // the stream is closed, so daemon-mode and session assertions are
    // deterministic and stopAndWait always has a live thread to join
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
