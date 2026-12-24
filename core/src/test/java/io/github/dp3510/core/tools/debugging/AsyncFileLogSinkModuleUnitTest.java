package io.github.dp3510.core.tools.debugging;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.interfaces.lifecycle.TeardownOwnership;
import io.github.dp3510.core.interfaces.logging.LogEnqueueOutcome;
import io.github.dp3510.core.interfaces.logging.LogOverflowAction;
import io.github.dp3510.core.interfaces.logging.LogOverflowPolicyResolverInt;
import io.github.dp3510.core.interfaces.logging.LogQueueEntryInt;
import io.github.dp3510.core.interfaces.logging.LxLogOverflowPolicyInt;
import io.github.dp3510.core.modules.FileLoggingModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

// untagged unit coverage for AsyncFileLogSinkModule: the tagged
// AsyncFileLogSinkModuleTest (@Tag("concurrency")) is excluded from the
// default surefire run, so the deterministic branches — enqueue outcomes,
// per-category drop accounting, post-close rejection, bounded policy
// waits, close-marker eviction, delegate failure containment, stop()
// idempotence — are exercised here without wall-clock sleeps: every wait
// is a latch await or a bounded poll loop.
public class AsyncFileLogSinkModuleUnitTest {

    @TempDir
    Path tempDir;

    // TESTS — happy path and overloads
    @Test
    public void testPrintOverloadsDrainToFilesOnClose() throws Exception {
        AsyncFileLogSinkModule sink = new AsyncFileLogSinkModule(new FileLogSinkModule(tempDir, fetchFileLoggingModule()));

        sink.print("plain two-arg line", true);
        sink.print("status line", false, LogStatus.MESSAGE);
        sink.print("routine category line", false, LogStatus.INFO, LogEventCategory.ROUTINE);
        sink.print("core category line", false, LogStatus.WARNING, LogEventCategory.CORE);

        sink.close();

        String allInOne = readFile(tempDir.resolve("core.log"));
        assertTrue(allInOne.contains("plain two-arg line"));
        assertTrue(allInOne.contains("status line"));
        assertTrue(allInOne.contains("routine category line"));
        assertFalse(allInOne.contains("core category line"),
            "CORE-category lines route to the dedicated core-events file, not the routine file.");

        String coreEvents = readFile(tempDir.resolve("core-events.log"));
        assertTrue(coreEvents.contains("core category line"));
    }

    @Test
    public void testSetModuleDelegatesToUnderlyingSink() throws Exception {
        FileLogSinkModule delegate = new FileLogSinkModule(tempDir, fetchFileLoggingModule());
        AsyncFileLogSinkModule sink = new AsyncFileLogSinkModule(delegate, 4, new LogSaturationMetrics(), null);

        FileLoggingModule replacement = fetchFileLoggingModule();
        sink.setModule(replacement);
        assertSame(replacement, fetchDelegateModule(delegate),
            "setModule must propagate the new module into the delegate's live reference.");

        // null is a no-op on the delegate: the previous module stays
        sink.setModule(null);
        assertSame(replacement, fetchDelegateModule(delegate),
            "setModule(null) must not clear the delegate's module.");

        sink.close();
    }

    @Test
    public void testNullMetricsAndResolverFallBackToDefaults() throws Exception {
        AsyncFileLogSinkModule sink = new AsyncFileLogSinkModule(
            new FileLogSinkModule(tempDir, fetchFileLoggingModule()), 4, null, null);

        sink.print("default-fallback line", false, LogStatus.MESSAGE);
        sink.close();

        assertTrue(readFile(tempDir.resolve("core.log")).contains("default-fallback line"));
    }

    @Test
    public void testNonPositiveCapacityIsFlooredToOne() throws Exception {
        LogSaturationMetrics metrics = new LogSaturationMetrics();
        AsyncFileLogSinkModule sink = new AsyncFileLogSinkModule(
            new FileLogSinkModule(tempDir, fetchFileLoggingModule()), 0, metrics, null);

        sink.print("capacity-floor line", false, LogStatus.MESSAGE);
        sink.close();

        assertTrue(readFile(tempDir.resolve("core.log")).contains("capacity-floor line"));
        assertTrue(metrics.getEnqueuedTotal() >= 1);
    }

    // TESTS — post-close rejection accounting
    @Test
    public void testPostClosePrintsAreCountedByCategory() throws Exception {
        LogSaturationMetrics metrics = new LogSaturationMetrics();
        AsyncFileLogSinkModule sink = new AsyncFileLogSinkModule(
            new FileLogSinkModule(tempDir, fetchFileLoggingModule()), 4, metrics, null);

        sink.print("before close", false, LogStatus.MESSAGE);
        sink.close();

        long routineBefore = metrics.getDroppedRoutineTimeout();
        long coreBefore = metrics.getDroppedCoreTimeout();

        sink.print("post-close routine", false, LogStatus.MESSAGE, LogEventCategory.ROUTINE);
        sink.print("post-close uncategorized", false, LogStatus.MESSAGE);
        sink.print("post-close core", false, LogStatus.WARNING, LogEventCategory.CORE);

        assertEquals(routineBefore + 2, metrics.getDroppedRoutineTimeout(),
            "post-close routine and uncategorized drops must count as routine saturation.");
        assertEquals(coreBefore + 1, metrics.getDroppedCoreTimeout(),
            "post-close CORE drops must count as audit loss.");

        assertFalse(readFile(tempDir.resolve("core.log")).contains("post-close"));
    }

    // TESTS — policy outcome accounting via an injected stub policy
    @Test
    public void testPolicyOutcomesAreCounted() throws Exception {
        LogSaturationMetrics metrics = new LogSaturationMetrics();
        StubPolicy policy = new StubPolicy(LogEnqueueOutcome.DROPPED_POLICY);
        AsyncFileLogSinkModule sink = new AsyncFileLogSinkModule(
            new FileLogSinkModule(tempDir, fetchFileLoggingModule()), 8, metrics,
            category -> policy);

        long routineTimeoutBefore = metrics.getDroppedRoutineTimeout();
        long routineEvictedBefore = metrics.getDroppedRoutineEvicted();
        long enqueuedBefore = metrics.getEnqueuedTotal();

        // DROPPED_POLICY: the entry is refused, counted as a routine timeout drop
        sink.print("dropped-policy line", false, LogStatus.MESSAGE, LogEventCategory.ROUTINE);
        assertEquals(routineTimeoutBefore + 1, metrics.getDroppedRoutineTimeout());

        // FAILED: same counted-drop path as DROPPED_POLICY
        policy.outcome = LogEnqueueOutcome.FAILED;
        sink.print("failed line", false, LogStatus.MESSAGE, LogEventCategory.ROUTINE);
        assertEquals(routineTimeoutBefore + 2, metrics.getDroppedRoutineTimeout());

        // DROPPED_EVICTED: the entry counts as enqueued AND the eviction is counted
        policy.outcome = LogEnqueueOutcome.DROPPED_EVICTED;
        sink.print("evicted line", false, LogStatus.MESSAGE, LogEventCategory.ROUTINE);
        assertEquals(enqueuedBefore + 1, metrics.getEnqueuedTotal());
        assertEquals(routineEvictedBefore + 1, metrics.getDroppedRoutineEvicted());

        // a CORE entry dropped by policy counts as audit loss, not routine
        long coreBefore = metrics.getDroppedCoreTimeout();
        policy.outcome = LogEnqueueOutcome.DROPPED_POLICY;
        sink.print("dropped core line", false, LogStatus.WARNING, LogEventCategory.CORE);
        assertEquals(coreBefore + 1, metrics.getDroppedCoreTimeout());
        assertEquals(routineTimeoutBefore + 2, metrics.getDroppedRoutineTimeout(),
            "CORE drops must not inflate the routine timeout counter.");

        sink.close();
    }

    @Test
    public void testResolverFailureIsContainedAndReported() {
        LogSaturationMetrics metrics = new LogSaturationMetrics();
        AsyncFileLogSinkModule sink = new AsyncFileLogSinkModule(
            new FileLogSinkModule(tempDir, fetchFileLoggingModule()), 8, metrics,
            category -> {
                throw new RuntimeException("injected resolver failure");
            });

        // the enqueue catch converts the failure into a stream-failure
        // report; print must never propagate the exception to the caller
        assertDoesNotThrow(() -> sink.print("resolver boom line", false, LogStatus.MESSAGE));
        assertEquals(0L, metrics.getEnqueuedTotal());

        sink.close();
    }

    // TESTS — bounded waits on a saturated queue (latch-driven, no sleeps)
    @Test
    public void testCoreEntryOnSaturatedQueueDropsAfterBoundedWait() throws Exception {
        BlockingDelegateFileLogSinkModule delegate = new BlockingDelegateFileLogSinkModule(tempDir, fetchFileLoggingModule());
        LogSaturationMetrics metrics = new LogSaturationMetrics();
        AsyncFileLogSinkModule sink = new AsyncFileLogSinkModule(delegate, 2, metrics, null);

        // the writer takes the seed and parks inside the delegate, so the
        // bounded queue stays full until release
        sink.print("seed", false, LogStatus.MESSAGE, LogEventCategory.ROUTINE);
        assertTrue(delegate.awaitFirstWrite(10, TimeUnit.SECONDS), "writer never reached the delegate");

        sink.print("core-fill-0", false, LogStatus.MESSAGE, LogEventCategory.CORE);
        sink.print("core-fill-1", false, LogStatus.MESSAGE, LogEventCategory.CORE);

        long startNanos = System.nanoTime();
        sink.print("core-probe", false, LogStatus.WARNING, LogEventCategory.CORE);
        long elapsedMillis = (System.nanoTime() - startNanos) / 1_000_000L;

        // bounded wait: the configured enqueue timeout (default 250 ms)
        // plus generous slack — the removed queue.put would block forever
        assertTrue(elapsedMillis < 10000L,
            "the CORE enqueue must return after the bounded wait; took [" + elapsedMillis + "]ms");
        assertTrue(metrics.getDroppedCoreTimeout() >= 1,
            "the saturated CORE drop must be counted; was [" + metrics.getDroppedCoreTimeout() + "]");

        delegate.releaseFirstWrite();
        sink.close();

        // the queued CORE fills still drain to the dedicated file; the
        // dropped probe never does
        String coreEvents = readFile(tempDir.resolve("core-events.log"));
        assertTrue(coreEvents.contains("core-fill-0"));
        assertTrue(coreEvents.contains("core-fill-1"));
        assertFalse(coreEvents.contains("core-probe"));
    }

    @Test
    public void testRoutineOverflowEvictsOldestRoutineEntry() throws Exception {
        BlockingDelegateFileLogSinkModule delegate = new BlockingDelegateFileLogSinkModule(tempDir, fetchFileLoggingModule());
        LogSaturationMetrics metrics = new LogSaturationMetrics();
        AsyncFileLogSinkModule sink = new AsyncFileLogSinkModule(delegate, 2, metrics, null);

        sink.print("routine-seed", false, LogStatus.MESSAGE, LogEventCategory.ROUTINE);
        assertTrue(delegate.awaitFirstWrite(10, TimeUnit.SECONDS), "writer never reached the delegate");

        // fill the remaining capacity, then overflow twice: each overflow
        // evicts the oldest routine entry instead of blocking the producer
        sink.print("routine-1", false, LogStatus.MESSAGE, LogEventCategory.ROUTINE);
        sink.print("routine-2", false, LogStatus.MESSAGE, LogEventCategory.ROUTINE);
        sink.print("routine-3", false, LogStatus.MESSAGE, LogEventCategory.ROUTINE);
        sink.print("routine-4", false, LogStatus.MESSAGE, LogEventCategory.ROUTINE);

        assertTrue(metrics.getDroppedRoutineEvicted() >= 2,
            "routine overflows must evict and count the oldest entries; was [" + metrics.getDroppedRoutineEvicted() + "]");

        delegate.releaseFirstWrite();
        sink.close();

        String[] lines = readFile(tempDir.resolve("core.log")).split("\\R");
        assertTrue(Arrays.asList(lines).contains("routine-seed"));
        assertTrue(Arrays.asList(lines).contains("routine-3"));
        assertTrue(Arrays.asList(lines).contains("routine-4"));
        assertFalse(Arrays.asList(lines).contains("routine-1"),
            "the oldest routine entry must have been evicted.");
        assertFalse(Arrays.asList(lines).contains("routine-2"),
            "the second-oldest routine entry must have been evicted.");
    }

    // TESTS — close-path eviction on a saturated queue
    @Test
    public void testCloseMarkerPlacementEvictsSaturatedCoreEntries() throws Exception {
        BlockingDelegateFileLogSinkModule delegate = new BlockingDelegateFileLogSinkModule(tempDir, fetchFileLoggingModule());
        LogSaturationMetrics metrics = new LogSaturationMetrics();
        AsyncFileLogSinkModule sink = new AsyncFileLogSinkModule(delegate, 2, metrics, null);

        sink.print("seed", false, LogStatus.MESSAGE, LogEventCategory.ROUTINE);
        assertTrue(delegate.awaitFirstWrite(10, TimeUnit.SECONDS), "writer never reached the delegate");

        // saturate the queue entirely with CORE audit entries: the close
        // marker cannot fit, so placement must evict them (CORE is the
        // last-resort eviction candidate) — every eviction counted. only
        // ONE eviction is needed: freeing a single slot lets the marker
        // offer succeed on the next loop iteration
        sink.print("core-a", false, LogStatus.WARNING, LogEventCategory.CORE);
        sink.print("core-b", false, LogStatus.WARNING, LogEventCategory.CORE);

        Thread closer = new Thread(new Runnable() {
            @Override
            public void run() {
                sink.close();
            }
        }, "async-sink-close-eviction");
        closer.setDaemon(true);
        closer.start();

        try {
            // poll the counter until the eviction is accounted (the
            // bounded offer inside placeCloseMarker adds ~250 ms)
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            while (metrics.getDroppedCoreTimeout() < 1
                && System.nanoTime() < deadline) {
                Thread.sleep(10);
            }

            assertTrue(metrics.getDroppedCoreTimeout() >= 1,
                "close-marker placement must count the evicted CORE entry; was [" + metrics.getDroppedCoreTimeout() + "]");

            // release the parked writer so close() can finish its join
            delegate.releaseFirstWrite();

            closer.join(10000);
            assertFalse(closer.isAlive(), "close did not finish after the writer was released");
        }
        finally {
            delegate.releaseFirstWrite();
        }
    }

    @Test
    public void testDelegateWriteFailureIsContainedAndWriterKeepsDraining() throws Exception {
        FileLogSinkModule flakyDelegate = new FileLogSinkModule(tempDir, fetchFileLoggingModule()) {
            @Override
            public void print(
                String output,
                boolean errorStream,
                LogStatus logStatus
            ) {
                if (output != null && output.contains("bad line"))
                    throw new RuntimeException("injected delegate failure");

                super.print(output, errorStream, logStatus);
            }
        };

        AsyncFileLogSinkModule sink = new AsyncFileLogSinkModule(flakyDelegate, 8, new LogSaturationMetrics(), null);

        sink.print("bad line one", false, LogStatus.MESSAGE, LogEventCategory.ROUTINE);
        sink.print("good line", false, LogStatus.MESSAGE, LogEventCategory.ROUTINE);
        sink.print("bad line two", false, LogStatus.MESSAGE, LogEventCategory.ROUTINE);
        sink.print("good line two", false, LogStatus.MESSAGE, LogEventCategory.ROUTINE);

        sink.close();

        String content = readFile(tempDir.resolve("core.log"));
        assertFalse(content.contains("bad line"), "failing entries must not reach the file.");
        assertTrue(content.contains("good line"));
        assertTrue(content.contains("good line two"),
            "the writer must keep draining after a delegate failure.");
    }

    // TESTS — lifecycle
    @Test
    public void testStopIsIdempotentAndReportsSuccess() {
        AsyncFileLogSinkModule sink = new AsyncFileLogSinkModule(
            new FileLogSinkModule(tempDir, fetchFileLoggingModule()), 4, new LogSaturationMetrics(), null);

        sink.print("stop-path line", false, LogStatus.MESSAGE);

        ProcessingResult<Boolean> firstStop = sink.stop();
        assertTrue(firstStop.getSuccess());
        assertEquals(Boolean.TRUE, firstStop.getData());

        // a second bounded stop hits the already-closed early return and
        // still reports success
        ProcessingResult<Boolean> secondStop = sink.stop();
        assertTrue(secondStop.getSuccess());

        assertEquals(TeardownOwnership.CORE_INFRA, sink.teardownOwnership());
    }

    @Test
    public void testCloseIsIdempotent() throws Exception {
        AsyncFileLogSinkModule sink = new AsyncFileLogSinkModule(
            new FileLogSinkModule(tempDir, fetchFileLoggingModule()), 4, new LogSaturationMetrics(), null);

        sink.print("double close line", false, LogStatus.MESSAGE);
        sink.close();
        sink.close();

        assertTrue(readFile(tempDir.resolve("core.log")).contains("double close line"));
    }

    // SUPPORT
    private String readFile(
        Path path
    ) throws IOException {
        return Files.exists(path)
            ? new String(Files.readAllBytes(path), StandardCharsets.UTF_8)
            : "";
    }

    private Object fetchDelegateModule(
        FileLogSinkModule delegate
    ) throws Exception {
        java.lang.reflect.Field moduleField = FileLogSinkModule.class.getDeclaredField("module");
        moduleField.setAccessible(true);
        return moduleField.get(delegate);
    }

    private FileLoggingModule fetchFileLoggingModule() {
        return new FileLoggingModule(
            true,
            tempDir.toString(),
            FileLoggingModule.MODE_ALL_IN_ONE,
            "core.log",
            true,
            true,
            true,
            true,
            true,
            true,
            false,
            "terminal-session.log",
            "tasks",
            true
        );
    }

    // a delegate whose first print parks on a latch so the bounded queue
    // stays full deterministically; every await is bounded, never a sleep
    private static final class BlockingDelegateFileLogSinkModule extends FileLogSinkModule {

        private final CountDownLatch firstWriteEntered;
        private final CountDownLatch releaseFirstWrite;
        private final AtomicBoolean firstWritePending;

        private BlockingDelegateFileLogSinkModule(
            Path runDirectory,
            FileLoggingModule module
        ) {
            super(runDirectory, module);
            this.firstWriteEntered = new CountDownLatch(1);
            this.releaseFirstWrite = new CountDownLatch(1);
            this.firstWritePending = new AtomicBoolean(true);
        }

        private boolean awaitFirstWrite(
            long timeout,
            TimeUnit unit
        ) throws InterruptedException {
            return this.firstWriteEntered.await(timeout, unit);
        }

        private void releaseFirstWrite() {
            this.releaseFirstWrite.countDown();
        }

        @Override
        public void print(
            String output,
            boolean errorStream,
            LogStatus logStatus
        ) {
            if (this.firstWritePending.compareAndSet(true, false)) {
                this.firstWriteEntered.countDown();

                try {
                    this.releaseFirstWrite.await(30, TimeUnit.SECONDS);
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }

            super.print(output, errorStream, logStatus);
        }
    }

    // a policy stub returning a preset outcome so every switch branch of
    // enqueue() is reachable without a real full queue
    private static final class StubPolicy implements LxLogOverflowPolicyInt {

        private volatile LogEnqueueOutcome outcome;

        private StubPolicy(
            LogEnqueueOutcome outcome
        ) {
            this.outcome = outcome;
        }

        @Override
        public String getPolicyId() {
            return "test-stub";
        }

        @Override
        public <T extends LogQueueEntryInt> LogEnqueueOutcome tryEnqueue(
            BlockingQueue<T> queue,
            T entry,
            long timeoutMillis
        ) {
            return this.outcome;
        }

        @Override
        public LogOverflowAction onOverflow(
            LogEventCategory category,
            int queueSize
        ) {
            return LogOverflowAction.DROP;
        }
    }
}
