package io.github.dp3510.core.terminal.tools;
// java
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.util.concurrent.atomic.AtomicInteger;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// hermetic coverage of TerminalWidthWatcherModule (known-issues ws-b):
// the watch loop is driven by stubbed TerminalWidthProbeModule
// instances on BOTH sides — the watcher's own probe decides when a
// "resize" happened and the console controller's probe (the same seam
// ConsoleControllerModuleTest uses) supplies the refreshed width, so
// refreshTerminalWidth() latches deterministically without a real TTY.
// The poll floor is 100 ms; waits poll on wall-clock ticks with a
// generous timeout and every watcher is stopped in @AfterEach
public class TerminalWidthWatcherModuleTest {

    private static final long POLL_INTERVAL_MILLIS = 100;
    private static final long WAIT_TIMEOUT_MILLIS = 8000;

    private TerminalWidthWatcherModule watcher;

    @AfterEach
    public void stopWatcher() {
        if (this.watcher != null) {
            // capture the thread BEFORE stop(): stop() clears
            // watcherThread, so fetching it afterwards would always
            // yield null and the join below would be dead code
            Thread thread = this.watcher.fetchWatcherThread();
            this.watcher.stop();
            if (thread != null) {
                try {
                    thread.join(2000);
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        }
    }

    // SUPPORT
    private static ConsoleControllerModule newConsoleController(
        int terminalWidth,
        TerminalWidthProbeModule widthProbe
    ) {
        return new ConsoleControllerModule(
            new PrintStream(new ByteArrayOutputStream()),
            new PrintStream(new ByteArrayOutputStream()),
            new ByteArrayInputStream(new byte[0]),
            terminalWidth,
            widthProbe
        );
    }

    private static void awaitCondition(
        String description,
        ConditionProbe condition
    ) throws Exception {
        long deadline = System.currentTimeMillis() + WAIT_TIMEOUT_MILLIS;
        while (System.currentTimeMillis() < deadline) {
            if (condition.isMet())
                return;

            Thread.sleep(20);
        }

        fail("Timed out waiting for [" + description + "].");
    }

    private interface ConditionProbe {
        boolean isMet();
    }

    // stub probe: the width and the failure flag are flipped by the
    // test thread while the watcher thread reads them — both fields are
    // volatile/atomic so the hand-off is race-free
    private static class StubWidthProbe extends TerminalWidthProbeModule {

        private final AtomicInteger WIDTH;
        private final AtomicInteger CALL_COUNT;
        private volatile boolean FAIL;

        public StubWidthProbe(
            int width
        ) {
            super((SttyCommandExecutorModule) null);
            this.WIDTH = new AtomicInteger(width);
            this.CALL_COUNT = new AtomicInteger(0);
            this.FAIL = false;
        }

        public void setWidth(
            int width
        ) {
            this.WIDTH.set(width);
        }

        public void setFail(
            boolean fail
        ) {
            this.FAIL = fail;
        }

        public int fetchCallCount() {
            return this.CALL_COUNT.get();
        }

        // the watcher probes through processingQuietly() while the
        // console controller's refresh hook probes through
        // processing() — both funnel into the same stubbed answer so
        // either call site stays deterministic
        private ProcessingResult<Integer> probe() {
            this.CALL_COUNT.incrementAndGet();

            if (this.FAIL)
                return ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "The stubbed width probe failed.");

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The stubbed width probe returned a width.", this.WIDTH.get());
        }

        @Override
        public ProcessingResult<Integer> processing() {
            return probe();
        }

        @Override
        public ProcessingResult<Integer> processingQuietly() {
            return probe();
        }
    }

    // TESTS
    @Test
    public void testWidthChangeDelegatesToRefreshHook() throws Exception {
        StubWidthProbe controllerProbe = new StubWidthProbe(120);
        ConsoleControllerModule controller = newConsoleController(80, controllerProbe);

        StubWidthProbe watcherProbe = new StubWidthProbe(120);
        this.watcher = new TerminalWidthWatcherModule(controller, watcherProbe, POLL_INTERVAL_MILLIS);

        ProcessingResult<Boolean> startResult = this.watcher.start();
        assertTrue(startResult.getSuccess());
        assertTrue(this.watcher.isRunning());

        // the watcher observes 120 != latched 80 and calls
        // refreshTerminalWidth(), which latches the controller probe's 120
        awaitCondition("the console controller width to refresh to 120",
            () -> controller.fetchTerminalWidth() == 120);

        assertTrue(controllerProbe.fetchCallCount() >= 1,
            "The refresh hook must re-probe through the controller probe.");
    }

    @Test
    public void testUnchangedWidthNeverCallsRefreshHook() throws Exception {
        StubWidthProbe controllerProbe = new StubWidthProbe(80);
        ConsoleControllerModule controller = newConsoleController(80, controllerProbe);

        StubWidthProbe watcherProbe = new StubWidthProbe(80);
        this.watcher = new TerminalWidthWatcherModule(controller, watcherProbe, POLL_INTERVAL_MILLIS);
        assertTrue(this.watcher.start().getSuccess());

        // let several ticks elapse, then prove the probe ran but the
        // refresh hook was never invoked
        awaitCondition("at least three watch ticks",
            () -> watcherProbe.fetchCallCount() >= 3);

        Thread.sleep(POLL_INTERVAL_MILLIS * 2);

        assertEquals(0, controllerProbe.fetchCallCount(),
            "An unchanged width must not invoke the refresh hook.");
        assertEquals(80, controller.fetchTerminalWidth());
    }

    @Test
    public void testStopIsIdempotentAndReleasesTheThread() {
        StubWidthProbe controllerProbe = new StubWidthProbe(80);
        ConsoleControllerModule controller = newConsoleController(80, controllerProbe);

        StubWidthProbe watcherProbe = new StubWidthProbe(80);
        this.watcher = new TerminalWidthWatcherModule(controller, watcherProbe, POLL_INTERVAL_MILLIS);
        assertTrue(this.watcher.start().getSuccess());
        assertTrue(this.watcher.isRunning());

        ProcessingResult<Boolean> firstStop = this.watcher.stop();
        ProcessingResult<Boolean> secondStop = this.watcher.stop();

        assertTrue(firstStop.getSuccess());
        assertTrue(secondStop.getSuccess());
        assertFalse(this.watcher.isRunning());

        Thread thread = this.watcher.fetchWatcherThread();
        assertTrue(thread == null || !thread.isAlive(),
            "The watcher thread must exit promptly after stop().");
    }

    @Test
    public void testDoubleStartIsRejectedWhileRunning() {
        StubWidthProbe controllerProbe = new StubWidthProbe(80);
        ConsoleControllerModule controller = newConsoleController(80, controllerProbe);

        StubWidthProbe watcherProbe = new StubWidthProbe(80);
        this.watcher = new TerminalWidthWatcherModule(controller, watcherProbe, POLL_INTERVAL_MILLIS);
        assertTrue(this.watcher.start().getSuccess());

        ProcessingResult<Boolean> secondStart = this.watcher.start();
        assertTrue(secondStart.getSuccess());
        assertFalse(secondStart.getData(),
            "A second start() while running must report data=false.");
    }

    @Test
    public void testSubMinimumPollIntervalIsRejected() {
        StubWidthProbe controllerProbe = new StubWidthProbe(80);
        ConsoleControllerModule controller = newConsoleController(80, controllerProbe);

        this.watcher = new TerminalWidthWatcherModule(controller, new StubWidthProbe(80), 50);

        ProcessingResult<Boolean> startResult = this.watcher.start();
        assertFalse(startResult.getSuccess());
        assertFalse(this.watcher.isRunning());
    }

    @Test
    public void testNullConsoleControllerIsRejected() {
        this.watcher = new TerminalWidthWatcherModule(null, new StubWidthProbe(80), POLL_INTERVAL_MILLIS);

        ProcessingResult<Boolean> startResult = this.watcher.start();
        assertFalse(startResult.getSuccess());
    }

    @Test
    public void testRestartAfterStopEngagesAFreshThread() throws Exception {
        StubWidthProbe controllerProbe = new StubWidthProbe(80);
        ConsoleControllerModule controller = newConsoleController(80, controllerProbe);

        StubWidthProbe watcherProbe = new StubWidthProbe(80);
        this.watcher = new TerminalWidthWatcherModule(controller, watcherProbe, POLL_INTERVAL_MILLIS);
        assertTrue(this.watcher.start().getSuccess());

        Thread firstThread = this.watcher.fetchWatcherThread();
        assertNotNull(firstThread);
        assertTrue(this.watcher.stop().getSuccess());
        firstThread.join(2000);
        assertFalse(firstThread.isAlive(), "The first watcher thread must exit after stop().");

        // a start() after stop() must engage a NEW thread — the
        // session-restart path (TerminalModule start -> processing
        // self-exit -> start) relies on this never being rejected or
        // aliasing the dead thread
        ProcessingResult<Boolean> restartResult = this.watcher.start();
        assertTrue(restartResult.getSuccess());
        assertTrue(restartResult.getData());
        assertTrue(this.watcher.isRunning());

        Thread secondThread = this.watcher.fetchWatcherThread();
        assertNotNull(secondThread);
        assertNotSame(firstThread, secondThread,
            "A restart must create a fresh watcher thread, not resurrect the stopped one.");

        // and the fresh thread actually ticks — count probes from the
        // restart point so ticks of the FIRST thread cannot satisfy it
        int callsAtRestart = watcherProbe.fetchCallCount();
        awaitCondition("watch ticks on the restarted watcher",
            () -> watcherProbe.fetchCallCount() > callsAtRestart);
    }

    @Test
    public void testProbeFailureKeepsWidthAndRecovers() throws Exception {
        StubWidthProbe controllerProbe = new StubWidthProbe(100);
        ConsoleControllerModule controller = newConsoleController(80, controllerProbe);

        StubWidthProbe watcherProbe = new StubWidthProbe(80);
        watcherProbe.setFail(true);
        this.watcher = new TerminalWidthWatcherModule(controller, watcherProbe, POLL_INTERVAL_MILLIS);
        assertTrue(this.watcher.start().getSuccess());

        // failing probes must not touch the latched width
        awaitCondition("at least two failing watch ticks",
            () -> watcherProbe.fetchCallCount() >= 2);
        assertEquals(80, controller.fetchTerminalWidth());
        assertEquals(0, controllerProbe.fetchCallCount());

        // recovery: a successful probe with a new width engages refresh
        watcherProbe.setFail(false);
        watcherProbe.setWidth(100);

        awaitCondition("the console controller width to refresh to 100",
            () -> controller.fetchTerminalWidth() == 100);
    }
}
