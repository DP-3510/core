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
import java.util.concurrent.atomic.AtomicReference;
// mvn
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.core.CoreBootstrapModule;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.environment.LxEnvironmentInt;
import io.github.dp3510.core.terminal.TerminalModule;
import io.github.dp3510.core.builders.env.modules.MainModuleBuilder;
import io.github.dp3510.core.modules.MainModule;
import io.github.dp3510.core.tools.EnvironmentModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

import static org.junit.jupiter.api.Assertions.*;

// JvmLivenessSentinelModule (core-survivable-liveness): the dedicated
// NON-DAEMON park thread that pins the JVM for the app lifetime when a
// survivable-mode flag is set at bootstrap. Covers engagement
// single-flight, thread daemon-mode, the test reset hook, the
// lifecycle-state loop exit, the TerminalModule.start() normal-session
// marker fix (daemon sessions pin nothing and must not close the failsafe
// suppression window) and the CoreStarterModule env-flag gate through a
// hermetic CoreBootstrapModule run. EVERY engagement test relies on
// ModuleManager.resetForTests() stopping the sentinel — a leaked
// non-daemon thread would pin the surefire JVM forever.
public class JvmLivenessSentinelModuleTest {

    private static final String SENTINEL_THREAD_NAME = "jvm-liveness-sentinel";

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

        // stops the sentinel BEFORE the registry reset clears the
        // lifecycle status the loop polls
        ModuleManager.resetForTests();
    }

    // ENGAGEMENT — the sentinel starts exactly one NON-DAEMON thread
    // named jvm-liveness-sentinel and a repeated call is an idempotent
    // no-op on the same thread (single-flight)
    @Test
    public void testEnsureSentinelEngagedStartsNonDaemonThread() {
        assertFalse(JvmLivenessSentinelModule.isSentinelEngaged());

        ProcessingResult<Boolean> result = JvmLivenessSentinelModule.ensureSentinelEngaged();

        assertTrue(result.getSuccess());
        assertTrue(result.getData());
        assertTrue(JvmLivenessSentinelModule.isSentinelEngaged());

        Thread sentinelThread = findThreadByName(SENTINEL_THREAD_NAME);
        assertNotNull(sentinelThread, "the sentinel thread must exist after engagement");
        assertTrue(sentinelThread.isAlive());
        assertFalse(sentinelThread.isDaemon(), "the sentinel must be NON-daemon — it IS the liveness pin");

        ProcessingResult<Boolean> repeatResult = JvmLivenessSentinelModule.ensureSentinelEngaged();

        assertTrue(repeatResult.getSuccess());
        assertSame(sentinelThread, findThreadByName(SENTINEL_THREAD_NAME),
            "a repeated engagement must reuse the running sentinel, not start a second one");
    }

    // SINGLE-FLIGHT — concurrent callers serialize on the sentinel lock:
    // every call succeeds and exactly one sentinel thread exists
    @Test
    public void testEnsureSentinelEngagedIsSingleFlight() throws Exception {
        final int callerCount = 4;
        final CountDownLatch startGate = new CountDownLatch(1);
        final CountDownLatch doneGate = new CountDownLatch(callerCount);
        final List<ProcessingResult<Boolean>> results = new ArrayList<ProcessingResult<Boolean>>();
        final AtomicInteger successCount = new AtomicInteger(0);

        for (int i = 0; i < callerCount; i++) {
            Thread caller = new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        startGate.await();
                        ProcessingResult<Boolean> result = JvmLivenessSentinelModule.ensureSentinelEngaged();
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
        assertTrue(doneGate.await(30, TimeUnit.SECONDS), "all sentinel callers must finish");

        assertEquals(callerCount, results.size());
        assertEquals(callerCount, successCount.get(), "every concurrent engagement call must succeed");
        assertEquals(1, countThreadsByName(SENTINEL_THREAD_NAME), "exactly one sentinel thread must exist");
    }

    // TEST RESET — resetForTests() interrupts and joins the sentinel,
    // clears the engaged flag and restores the production poll interval;
    // a later engagement starts a fresh thread
    @Test
    public void testResetForTestsStopsSentinel() {
        JvmLivenessSentinelModule.setSentinelPollIntervalForTests(60000);

        assertTrue(JvmLivenessSentinelModule.ensureSentinelEngaged().getSuccess());
        Thread firstThread = findThreadByName(SENTINEL_THREAD_NAME);
        assertNotNull(firstThread);
        assertTrue(firstThread.isAlive());

        ProcessingResult<Boolean> resetResult = JvmLivenessSentinelModule.resetForTests();

        assertTrue(resetResult.getSuccess());
        assertTrue(resetResult.getData());
        assertFalse(firstThread.isAlive(), "the sentinel must be dead after resetForTests");
        assertFalse(JvmLivenessSentinelModule.isSentinelEngaged());

        assertTrue(JvmLivenessSentinelModule.ensureSentinelEngaged().getSuccess());
        Thread secondThread = findThreadByName(SENTINEL_THREAD_NAME);
        assertNotNull(secondThread);
        assertTrue(secondThread.isAlive());
        assertNotSame(firstThread, secondThread, "re-engagement after reset must start a fresh thread");
    }

    // LIFECYCLE EXIT — the sentinel loop exits on its own once the core
    // lifecycle reaches SHUTTING_DOWN or TERMINATED (the shortened test
    // poll interval keeps the observation fast); the thread is never
    // asked to initiate an exit itself
    @Test
    public void testSentinelExitsOnShutdownLifecycleStates() throws InterruptedException {
        JvmLivenessSentinelModule.setSentinelPollIntervalForTests(50);

        assertTrue(JvmLivenessSentinelModule.ensureSentinelEngaged().getSuccess());
        Thread shuttingDownThread = findThreadByName(SENTINEL_THREAD_NAME);
        assertNotNull(shuttingDownThread);

        ModuleManager.setCoreLifecycleStatusForTests(CoreLifecycleState.SHUTTING_DOWN, "Test shutdown mark.");
        assertTrue(waitForThreadDeath(shuttingDownThread, 5000),
            "the sentinel must exit once the lifecycle reaches SHUTTING_DOWN");

        // restore a live lifecycle state so the next engagement does not
        // exit on the first loop check before it can be observed
        ModuleManager.setCoreLifecycleStatusForTests(CoreLifecycleState.NOT_STARTED, "Test lifecycle reset mark.");

        assertTrue(JvmLivenessSentinelModule.ensureSentinelEngaged().getSuccess());
        Thread terminatedThread = findThreadByName(SENTINEL_THREAD_NAME);
        assertNotNull(terminatedThread);
        assertNotSame(shuttingDownThread, terminatedThread);

        ModuleManager.setCoreLifecycleStatusForTests(CoreLifecycleState.TERMINATED, "Test terminated mark.");
        assertTrue(waitForThreadDeath(terminatedThread, 5000),
            "the sentinel must exit once the lifecycle reaches TERMINATED");
    }

    // MARKER — a DAEMON terminal start must NOT record a normal terminal
    // session: the session pins nothing, so it must not close the failsafe
    // suppression window (core-survivable-liveness marker fix)
    @Test
    public void testDaemonTerminalStartDoesNotRecordNormalSession() throws Exception {
        PipedStreams streams = new PipedStreams();

        try {
            streams.installAsSystemIn();

            ModuleManager.initTerminal();
            TerminalModule terminal = ModuleManager.getTerminal();
            assertNotNull(terminal);

            assertTrue(terminal.start().getSuccess());
            assertTrue(terminal.fetchTerminalEnabled());

            Thread terminalThread = findThreadByName("terminal-thread");
            assertNotNull(terminalThread);
            assertTrue(terminalThread.isDaemon(), "initTerminal() must produce the default daemon session");

            assertFalse(ModuleManager.isNormalTerminalSessionEstablished(),
                "a daemon session pins nothing and must not mark a normal terminal session");
            assertFalse(ModuleManager.isKeepAliveTerminalEngaged());
        }
        finally {
            streams.restoreAndClose();
        }
    }

    // MARKER — a NON-daemon terminal start still records the normal
    // session exactly like before the fix: it is a real app session that
    // pins the JVM
    @Test
    public void testNonDaemonTerminalStartRecordsNormalSession() throws Exception {
        PipedStreams streams = new PipedStreams();

        try {
            streams.installAsSystemIn();

            ModuleManager.initTerminal(false);
            TerminalModule terminal = ModuleManager.getTerminal();
            assertNotNull(terminal);

            assertTrue(terminal.start().getSuccess());
            assertTrue(terminal.fetchTerminalEnabled());

            Thread terminalThread = findThreadByName("terminal-thread");
            assertNotNull(terminalThread);
            assertFalse(terminalThread.isDaemon());

            assertTrue(ModuleManager.isNormalTerminalSessionEstablished(),
                "a non-daemon session is a real app session and must mark the normal-session marker");
            assertFalse(ModuleManager.isKeepAliveTerminalEngaged());
        }
        finally {
            streams.restoreAndClose();
        }
    }

    // SUPPRESSION WINDOW — with MAIN_MODULE_FAILSAFE_MODE set, a daemon
    // terminal session must leave the failsafe bootstrap window OPEN:
    // shutdown(1) is still suppressed because no normal (non-daemon)
    // session was ever established (ShutdownSuppressionModeTest harness)
    @Test
    public void testFailsafeSuppressionWindowStaysOpenAfterDaemonStart() throws Exception {
        PipedStreams streams = new PipedStreams();

        try {
            streams.installAsSystemIn();
            installEnvironment(flagValues("MAIN_MODULE_FAILSAFE_MODE", "true"));

            ModuleManager.initTerminal();
            TerminalModule terminal = ModuleManager.getTerminal();
            assertNotNull(terminal);
            assertTrue(terminal.start().getSuccess());
            assertTrue(terminal.fetchTerminalEnabled());
            assertFalse(ModuleManager.isNormalTerminalSessionEstablished());

            List<String> events = new ArrayList<String>();
            RecordingShutdownHandler handler = new RecordingShutdownHandler(events);
            ShutdownControllerModule.setShutdownHandler(handler);

            ProcessingResult<Boolean> suppressedResult = ShutdownControllerModule.shutdown(1);

            assertTrue(suppressedResult.getSuccess());
            assertEquals(LogStatus.WARNING, suppressedResult.getLogStatus(),
                "the failsafe window must stay open after a daemon start: " + suppressedResult.getMessage());
            assertTrue(suppressedResult.getMessage().contains("MAIN_MODULE_FAILSAFE_MODE"));
            assertTrue(events.isEmpty(), "the shutdown handler must not run for a suppressed shutdown");
            assertEquals(CoreLifecycleState.NOT_STARTED, ModuleManager.getCoreLifecycleStatus().getState(),
                "a suppressed shutdown must not mark SHUTTING_DOWN or TERMINATED");
        }
        finally {
            streams.restoreAndClose();
        }
    }

    // BOOTSTRAP GATE — hermetic CoreBootstrapModule run with
    // MAIN_MODULE_CORE_AUTO_START=false: the "main-equivalent" processing
    // returns normally over an all-daemon thread set, and the sentinel
    // thread must still be alive and NON-daemon (no HTTP traffic involved)
    @Tag("integration")
    @Test
    public void testFailsafeModeEngagesSentinelThroughCoreBootstrap() {
        Map<String, String> values = baseBootstrapValues();
        values.put("MAIN_MODULE_FAILSAFE_MODE", "true");

        ProcessingResult<Boolean> result = bootstrap(values);

        assertTrue(result.getSuccess());
        assertTrue(JvmLivenessSentinelModule.isSentinelEngaged(),
            "MAIN_MODULE_FAILSAFE_MODE=true must engage the sentinel during core bootstrap");

        Thread sentinelThread = findThreadByName(SENTINEL_THREAD_NAME);
        assertNotNull(sentinelThread, "the sentinel thread must be alive after bootstrap returns");
        assertTrue(sentinelThread.isAlive());
        assertFalse(sentinelThread.isDaemon());
    }

    // BOOTSTRAP GATE — MAIN_MODULE_NEVER_TERMINATE_MODE alone engages the
    // same permanent pin AND the non-daemon terminal keep-alive: the
    // operator terminal must actually work after main()-return, so the
    // session is engaged at bootstrap for the app lifetime
    // (core-survivable-liveness workability revision)
    @Tag("integration")
    @Test
    public void testNeverTerminateModeEngagesSentinelThroughCoreBootstrap() throws Exception {
        PipedStreams streams = new PipedStreams();

        try {
            streams.installAsSystemIn();

            Map<String, String> values = baseBootstrapValues();
            values.put("MAIN_MODULE_NEVER_TERMINATE_MODE", "true");

            ProcessingResult<Boolean> result = bootstrap(values);

            assertTrue(result.getSuccess());
            assertTrue(JvmLivenessSentinelModule.isSentinelEngaged());
            assertEquals(1, countThreadsByName(SENTINEL_THREAD_NAME));

            // workability: the keep-alive terminal is engaged and its
            // NON-daemon session is alive — the terminal works after
            // main()-return
            assertTrue(ModuleManager.isKeepAliveTerminalEngaged(),
                "NEVER_TERMINATE must engage the non-daemon terminal keep-alive at bootstrap");

            TerminalModule terminal = ModuleManager.getTerminal();
            assertNotNull(terminal, "the keep-alive must leave a terminal module");
            assertTrue(terminal.fetchTerminalEnabled(), "the keep-alive terminal session must be active");

            Thread terminalThread = findThreadByName("terminal-thread");
            assertNotNull(terminalThread, "the keep-alive terminal thread must be alive");
            assertFalse(terminalThread.isDaemon(), "the keep-alive session must be NON-daemon");
        }
        finally {
            streams.restoreAndClose();
        }
    }

    // BOOTSTRAP GATE — FAILSAFE alone engages the sentinel but NOT the
    // terminal keep-alive: proactive engagement is NEVER_TERMINATE-only,
    // failsafe keep-alive stays failure-path only
    @Tag("integration")
    @Test
    public void testFailsafeModeDoesNotEngageKeepAliveThroughCoreBootstrap() {
        Map<String, String> values = baseBootstrapValues();
        values.put("MAIN_MODULE_FAILSAFE_MODE", "true");

        ProcessingResult<Boolean> result = bootstrap(values);

        assertTrue(result.getSuccess());
        assertTrue(JvmLivenessSentinelModule.isSentinelEngaged(),
            "FAILSAFE still engages the JVM pin");
        assertFalse(ModuleManager.isKeepAliveTerminalEngaged(),
            "FAILSAFE must NOT proactively engage the terminal keep-alive");
        assertNull(ModuleManager.getTerminal(),
            "FAILSAFE bootstrap must not create a terminal session");
    }

    // BOOTSTRAP GATE — both flags set still produce exactly ONE sentinel
    // thread (single-flight across the || gate) and the NEVER_TERMINATE
    // keep-alive engagement
    @Tag("integration")
    @Test
    public void testBothModesEngageSingleSentinelThroughCoreBootstrap() throws Exception {
        PipedStreams streams = new PipedStreams();

        try {
            streams.installAsSystemIn();

            Map<String, String> values = baseBootstrapValues();
            values.put("MAIN_MODULE_FAILSAFE_MODE", "true");
            values.put("MAIN_MODULE_NEVER_TERMINATE_MODE", "true");

            ProcessingResult<Boolean> result = bootstrap(values);

            assertTrue(result.getSuccess());
            assertTrue(JvmLivenessSentinelModule.isSentinelEngaged());
            assertEquals(1, countThreadsByName(SENTINEL_THREAD_NAME),
                "both flags must not double-engage the sentinel");
            assertTrue(ModuleManager.isKeepAliveTerminalEngaged(),
                "NEVER_TERMINATE must engage the keep-alive even when FAILSAFE is also set");
        }
        finally {
            streams.restoreAndClose();
        }
    }

    // BOOTSTRAP GATE — flags off: a successful bootstrap engages nothing
    // and creates no sentinel thread
    @Tag("integration")
    @Test
    public void testBootstrapWithoutFlagsEngagesNoSentinel() {
        ProcessingResult<Boolean> result = bootstrap(baseBootstrapValues());

        assertTrue(result.getSuccess());
        assertFalse(JvmLivenessSentinelModule.isSentinelEngaged());
        assertEquals(0, countThreadsByName(SENTINEL_THREAD_NAME));
    }

    // BOOTSTRAP GATE — an unparsable NEVER_TERMINATE flag fails the
    // MAIN_MODULE build before the sentinel gate is ever reached:
    // MainModuleBuilder parses MAIN_MODULE_NEVER_TERMINATE_MODE strictly
    // at build time (audit B6a), exactly like MAIN_MODULE_FAILSAFE_MODE —
    // the observable contract is a failed bootstrap with no liveness
    // thread and no keep-alive terminal
    @Tag("integration")
    @Test
    public void testBootstrapWithUnparsableFlagEngagesNoSentinel() {
        Map<String, String> values = baseBootstrapValues();
        values.put("MAIN_MODULE_NEVER_TERMINATE_MODE", "not-a-boolean");

        ProcessingResult<Boolean> result = bootstrap(values);

        assertFalse(result.getSuccess(),
            "an unparsable NEVER_TERMINATE flag fails the MAIN_MODULE build before the sentinel gate");
        assertFalse(JvmLivenessSentinelModule.isSentinelEngaged(),
            "a bootstrap that never reaches the sentinel gate must engage nothing");
        assertEquals(0, countThreadsByName(SENTINEL_THREAD_NAME));
        assertFalse(ModuleManager.isKeepAliveTerminalEngaged());
        assertNull(ModuleManager.getTerminal());
    }

    // BOOTSTRAP GATE — an unparsable FAILSAFE flag never reaches the
    // sentinel gate at all: MainModuleBuilder parses
    // MAIN_MODULE_FAILSAFE_MODE strictly while building the basic
    // modules (before BASIC_STARTED), so the bootstrap fails early and
    // no sentinel can be engaged. This pins the observable contract —
    // unparsable failsafe input produces a failed bootstrap with no
    // liveness thread and no keep-alive terminal (the unparsable-NT
    // case above exercises the identical contract — both flags are
    // parsed strictly by MainModuleBuilder at build time, audit B6a)
    @Tag("integration")
    @Test
    public void testBootstrapWithUnparsableFailsafeFlagEngagesNoSentinel() {
        Map<String, String> values = baseBootstrapValues();
        values.put("MAIN_MODULE_FAILSAFE_MODE", "not-a-boolean");

        ProcessingResult<Boolean> result = bootstrap(values);

        assertFalse(result.getSuccess(),
            "an unparsable failsafe flag fails the MAIN_MODULE build before the sentinel gate");
        assertFalse(JvmLivenessSentinelModule.isSentinelEngaged(),
            "a bootstrap that never reaches the sentinel gate must engage nothing");
        assertEquals(0, countThreadsByName(SENTINEL_THREAD_NAME));
        assertFalse(ModuleManager.isKeepAliveTerminalEngaged());
        assertNull(ModuleManager.getTerminal());
    }

    // SHUTDOWN INVISIBILITY — shutdown(0) is never suppressed and runs the
    // full sequence with the sentinel engaged: the fake handler receives
    // status 0, and the sentinel exits only because the lifecycle reached
    // TERMINATED — it never initiates or blocks the exit itself
    @Tag("integration")
    @Test
    public void testShutdownZeroRunsNormallyWithSentinelEngaged() throws Exception {
        PipedStreams streams = new PipedStreams();

        try {
            streams.installAsSystemIn();
            JvmLivenessSentinelModule.setSentinelPollIntervalForTests(50);

            Map<String, String> values = baseBootstrapValues();
            values.put("MAIN_MODULE_NEVER_TERMINATE_MODE", "true");

            ProcessingResult<Boolean> bootstrapResult = bootstrap(values);
            assertTrue(bootstrapResult.getSuccess());

            Thread sentinelThread = findThreadByName(SENTINEL_THREAD_NAME);
            assertNotNull(sentinelThread);
            assertTrue(sentinelThread.isAlive());

            List<String> events = new ArrayList<String>();
            RecordingShutdownHandler handler = new RecordingShutdownHandler(events);
            ShutdownControllerModule.setShutdownHandler(handler);

            ProcessingResult<Boolean> shutdownResult = ShutdownControllerModule.shutdown(0);

            assertTrue(shutdownResult.getSuccess());
            assertEquals(1, events.size());
            assertEquals("handler-exit", events.get(0));
            assertEquals(0, handler.receivedStatus, "shutdown(0) must reach the handler untouched by the sentinel");
            assertEquals(CoreLifecycleState.TERMINATED, ModuleManager.getCoreLifecycleStatus().getState());

            // the sentinel observed TERMINATED and exited on its own — it
            // never called the shutdown handler itself
            assertTrue(waitForThreadDeath(sentinelThread, 5000),
                "the sentinel must exit after the lifecycle reaches TERMINATED");
        }
        finally {
            streams.restoreAndClose();
        }
    }

    // HERMETIC PIN — the "main-equivalent returns" scenario run on a
    // dedicated caller thread: once the bootstrap thread has exited,
    // the NON-DAEMON sentinel is still alive — the JVM pin does not
    // depend on any caller thread or on JDK HttpClient thread accident
    // (no HTTP traffic is involved anywhere in this path)
    @Tag("integration")
    @Test
    public void testSentinelSurvivesBootstrapCallerThreadReturn() throws Exception {
        Map<String, String> values = baseBootstrapValues();
        values.put("MAIN_MODULE_FAILSAFE_MODE", "true");

        final AtomicReference<ProcessingResult<Boolean>> bootstrapResult = new AtomicReference<ProcessingResult<Boolean>>();
        final AtomicReference<Throwable> bootstrapFailure = new AtomicReference<Throwable>();

        Thread bootstrapCaller = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    bootstrapResult.set(bootstrap(values));
                }
                catch (Throwable t) {
                    bootstrapFailure.set(t);
                }
            }
        });
        bootstrapCaller.start();
        bootstrapCaller.join(60000L);

        assertFalse(bootstrapCaller.isAlive(), "the bootstrap caller thread must have returned");
        assertNull(bootstrapFailure.get(), "the bootstrap must not throw on the caller thread");
        assertNotNull(bootstrapResult.get(), "the bootstrap must produce a result");
        assertTrue(bootstrapResult.get().getSuccess());

        Thread sentinelThread = findThreadByName(SENTINEL_THREAD_NAME);
        assertNotNull(sentinelThread, "the sentinel must still be alive after the bootstrap caller returned");
        assertTrue(sentinelThread.isAlive());
        assertFalse(sentinelThread.isDaemon(), "the sentinel is the liveness pin — it must be NON-daemon");
        assertEquals(1, countThreadsByName(SENTINEL_THREAD_NAME));
    }

    // NEVER_TERMINATE END-TO-END — the full survivable-liveness
    // contract through a real bootstrap: sentinel engaged + keep-alive
    // terminal engaged NON-DAEMON at bootstrap; a failure-status
    // shutdown(1) is suppressed with the terminal still alive; the
    // explicit terminate() bypass then runs the full sequence — the
    // handler receives status 0 and the sentinel exits on TERMINATED
    @Tag("integration")
    @Test
    public void testNeverTerminateEndToEndSuppressesFailureShutdownThenTerminateBypasses() throws Exception {
        PipedStreams streams = new PipedStreams();

        try {
            streams.installAsSystemIn();
            JvmLivenessSentinelModule.setSentinelPollIntervalForTests(50);

            Map<String, String> values = baseBootstrapValues();
            values.put("MAIN_MODULE_NEVER_TERMINATE_MODE", "true");

            ProcessingResult<Boolean> bootstrapResult = bootstrap(values);
            assertTrue(bootstrapResult.getSuccess());

            Thread sentinelThread = findThreadByName(SENTINEL_THREAD_NAME);
            assertNotNull(sentinelThread, "the sentinel must be engaged by the NEVER_TERMINATE bootstrap");
            assertTrue(sentinelThread.isAlive());
            assertFalse(sentinelThread.isDaemon());
            assertTrue(ModuleManager.isKeepAliveTerminalEngaged());

            TerminalModule terminal = ModuleManager.getTerminal();
            assertNotNull(terminal);
            assertTrue(terminal.fetchTerminalEnabled(), "the keep-alive terminal must be active after bootstrap");

            Thread terminalThread = findThreadByName("terminal-thread");
            assertNotNull(terminalThread);
            assertFalse(terminalThread.isDaemon(), "the keep-alive session must be NON-daemon — the terminal must work");

            List<String> events = new ArrayList<String>();
            RecordingShutdownHandler handler = new RecordingShutdownHandler(events);
            ShutdownControllerModule.setShutdownHandler(handler);

            // failure-status shutdown is suppressed: WARNING result, no
            // handler call, no lifecycle marks, terminal still alive
            ProcessingResult<Boolean> suppressedResult = ShutdownControllerModule.shutdown(1);

            assertTrue(suppressedResult.getSuccess());
            assertEquals(LogStatus.WARNING, suppressedResult.getLogStatus(),
                "NEVER_TERMINATE must suppress the failure-status shutdown: " + suppressedResult.getMessage());
            assertTrue(suppressedResult.getMessage().contains("MAIN_MODULE_NEVER_TERMINATE_MODE"));
            assertTrue(events.isEmpty(), "the shutdown handler must not run for a suppressed shutdown");
            // the bootstrap leaves BASIC_STARTED; a suppressed shutdown
            // must not advance it to SHUTTING_DOWN or TERMINATED
            assertEquals(CoreLifecycleState.BASIC_STARTED, ModuleManager.getCoreLifecycleStatus().getState(),
                "a suppressed shutdown must not mark SHUTTING_DOWN or TERMINATED");
            assertTrue(terminal.fetchTerminalEnabled(), "the suppressed shutdown must leave the terminal alive");
            assertTrue(terminalThread.isAlive(), "the keep-alive terminal thread must survive the suppressed shutdown");
            assertTrue(sentinelThread.isAlive(), "the sentinel must survive the suppressed shutdown");

            // the explicit bypass ignores the flag and runs the full
            // sequence: handler receives status 0, TERMINATED is marked
            // and the sentinel exits on its own — it never initiated it
            ProcessingResult<Boolean> terminateResult = ShutdownControllerModule.terminate();

            assertTrue(terminateResult.getSuccess());
            assertFalse(terminateResult.getMessage().contains("suppressed"),
                "terminate() must never produce a suppression result: " + terminateResult.getMessage());
            assertEquals(1, events.size());
            assertEquals("handler-exit", events.get(0));
            assertEquals(0, handler.receivedStatus, "terminate() must reach the handler with status 0");
            assertEquals(CoreLifecycleState.TERMINATED, ModuleManager.getCoreLifecycleStatus().getState());

            assertTrue(waitForThreadDeath(sentinelThread, 5000),
                "the sentinel must exit after the lifecycle reaches TERMINATED");
        }
        finally {
            streams.restoreAndClose();
        }
    }

    // CLEANUP — after the engagement + teardown sequence every test
    // relies on, NO liveness thread may remain: neither the sentinel
    // nor the keep-alive terminal-thread (a leaked non-daemon thread
    // would pin the surefire JVM forever)
    @Test
    public void testCleanupLeavesNoLivenessThreads() throws Exception {
        PipedStreams streams = new PipedStreams();

        try {
            streams.installAsSystemIn();

            assertTrue(JvmLivenessSentinelModule.ensureSentinelEngaged().getSuccess());
            Thread sentinelThread = findThreadByName(SENTINEL_THREAD_NAME);
            assertNotNull(sentinelThread);

            assertTrue(TerminalKeepAliveModule.ensureNonDaemonTerminalAlive().getSuccess());
            assertTrue(ModuleManager.isKeepAliveTerminalEngaged());

            Thread terminalThread = findThreadByName("terminal-thread");
            assertNotNull(terminalThread);
            assertFalse(terminalThread.isDaemon());

            // the exact @AfterEach cleanup sequence, run mid-test so the
            // assertions observe the post-cleanup state deterministically
            TerminalModule terminal = ModuleManager.getTerminal();

            if (terminal != null)
                assertTrue(terminal.stopAndWait(5000), "the keep-alive terminal must stop cleanly");

            ModuleManager.resetForTests();

            assertTrue(waitForThreadDeath(sentinelThread, 5000),
                "the sentinel must be dead after resetForTests");
            assertTrue(waitForThreadDeath(terminalThread, 5000),
                "the keep-alive terminal thread must be dead after stopAndWait");
            assertEquals(0, countThreadsByName(SENTINEL_THREAD_NAME),
                "no jvm-liveness-sentinel thread may remain after cleanup");
            assertEquals(0, countThreadsByName("terminal-thread"),
                "no terminal-thread may remain after cleanup");
            assertFalse(JvmLivenessSentinelModule.isSentinelEngaged());
            assertFalse(ModuleManager.isKeepAliveTerminalEngaged());
            assertFalse(ModuleManager.isNormalTerminalSessionEstablished());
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

    // minimal bootstrap env: CORE_AUTO_START=false returns right after
    // BASIC_STARTED — past the sentinel install point, before the
    // additional-modules build — so the gate is exercised without HTTP
    // clients, secrets loaders or file logging traffic
    private static Map<String, String> baseBootstrapValues() {
        Map<String, String> values = new HashMap<String, String>();
        values.put("MAIN_MODULE_CORE_AUTO_START", "false");
        values.put("MAIN_MODULE_IS_APP_ACTIVE", "true");
        values.put("MAIN_MODULE_APP_NAME", "jvm-liveness-sentinel-test");
        return values;
    }

    private static ProcessingResult<Boolean> bootstrap(
        Map<String, String> values
    ) {
        return CoreBootstrapModule.builder()
            .appVersion("jvm-liveness-sentinel-test")
            .environment(EnvironmentModule.of(values))
            .startTerminal(false)
            .build()
            .start();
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

    private int countThreadsByName(
        String threadName
    ) {
        int count = 0;

        for (Thread thread : Thread.getAllStackTraces().keySet()) {
            if (threadName.equals(thread.getName()) && thread.isAlive())
                count++;
        }

        return count;
    }

    private boolean waitForThreadDeath(
        Thread thread,
        long timeoutMs
    ) throws InterruptedException {
        long deadline = System.currentTimeMillis() + timeoutMs;

        while (thread.isAlive() && System.currentTimeMillis() < deadline)
            Thread.sleep(25);

        return !thread.isAlive();
    }

    // records the exit-handler invocation without exiting the test JVM
    // (ShutdownSuppressionModeTest precedent)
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

    // piped System.in keeps the terminal read loop blocked (alive) until
    // the stream is closed, so daemon-mode and session assertions are
    // deterministic and stopAndWait always has a live thread to join
    // (TerminalKeepAliveModuleTest / ShutdownSuppressionModeTest precedent)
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
