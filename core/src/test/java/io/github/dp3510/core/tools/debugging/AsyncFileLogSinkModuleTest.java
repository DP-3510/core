package io.github.dp3510.core.tools.debugging;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.modules.FileLoggingModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

@Tag("concurrency")
public class AsyncFileLogSinkModuleTest {

    @TempDir
    Path tempDir;

    @Test
    public void testCloseDrainsQueuedLinesInEnqueueOrder() throws Exception {
        AsyncFileLogSinkModule sink = new AsyncFileLogSinkModule(new FileLogSinkModule(tempDir, fetchFileLoggingModule()));

        int lineCount = 200;
        for (int i = 0; i < lineCount; i++)
            sink.print("ordered line " + i, false, LogStatus.MESSAGE);

        sink.close();

        String[] lines = readLogLines();
        assertEquals(lineCount, lines.length);
        for (int i = 0; i < lineCount; i++)
            assertEquals("ordered line " + i, lines[i]);
    }

    @Test
    public void testConcurrentPrintsPreservePerProducerOrderWithoutLoss() throws Exception {
        AsyncFileLogSinkModule sink = new AsyncFileLogSinkModule(new FileLogSinkModule(tempDir, fetchFileLoggingModule()));

        int producerCount = 8;
        int linesPerProducer = 250;
        Thread[] producers = new Thread[producerCount];

        for (int p = 0; p < producerCount; p++) {
            final int producerIndex = p;
            producers[p] = new Thread(new Runnable() {
                @Override
                public void run() {
                    for (int i = 0; i < linesPerProducer; i++)
                        sink.print("producer " + producerIndex + " line " + i, false, LogStatus.MESSAGE);
                }
            }, "async-sink-producer-" + p);
            producers[p].start();
        }

        for (int p = 0; p < producerCount; p++) {
            producers[p].join(60000);
            assertFalse(producers[p].isAlive(), "producer " + p + " did not finish enqueueing");
        }

        sink.close();

        String[] lines = readLogLines();
        assertEquals(producerCount * linesPerProducer, lines.length);

        // every producer's lines must appear consecutively in its own order;
        // interleaving between producers is allowed, reordering is not
        int[] lastLineIndex = new int[producerCount];
        Arrays.fill(lastLineIndex, -1);

        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            int producerIndex = Integer.parseInt(line.substring("producer ".length(), line.indexOf(' ', "producer ".length())));
            int lineIndex = Integer.parseInt(line.substring(line.lastIndexOf(' ') + 1));

            assertEquals(lastLineIndex[producerIndex] + 1, lineIndex, "producer " + producerIndex + " line order broken at file line " + i);
            lastLineIndex[producerIndex] = lineIndex;
        }

        for (int p = 0; p < producerCount; p++)
            assertEquals(linesPerProducer - 1, lastLineIndex[p], "producer " + p + " lost lines");
    }

    @Test
    public void testFullQueueAppliesBackpressureToProducer() throws Exception {
        CountDownLatch writerEntered = new CountDownLatch(1);
        CountDownLatch releaseWriter = new CountDownLatch(1);
        AtomicBoolean firstDelegateCall = new AtomicBoolean(true);

        FileLogSinkModule blockingDelegate = new FileLogSinkModule(tempDir, fetchFileLoggingModule()) {
            @Override
            public void print(
                String output,
                boolean errorStream,
                LogStatus logStatus
            ) {
                if (firstDelegateCall.compareAndSet(true, false)) {
                    writerEntered.countDown();
                    try {
                        releaseWriter.await(60, TimeUnit.SECONDS);
                    }
                    catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }

                super.print(output, errorStream, logStatus);
            }
        };

        AsyncFileLogSinkModule sink = new AsyncFileLogSinkModule(blockingDelegate);

        // the writer takes the seed entry and blocks inside the delegate, so
        // nothing drains the queue from here on
        sink.print("blocking seed line", false, LogStatus.MESSAGE);
        assertTrue(writerEntered.await(10, TimeUnit.SECONDS), "writer never reached the delegate");

        // fill the bounded queue while the writer is stuck
        for (int i = 0; i < AsyncFileLogSinkModule.QUEUE_CAPACITY; i++)
            sink.print("queued line " + i, false, LogStatus.MESSAGE);

        // routine overflow policy (audit M3): the producer does NOT block —
        // the full queue evicts the oldest routine entry to make room, so
        // the line is accepted immediately while "queued line 0" is lost
        AtomicBoolean producerFinished = new AtomicBoolean(false);
        Thread producer = new Thread(new Runnable() {
            @Override
            public void run() {
                sink.print("overflow line", false, LogStatus.MESSAGE);
                producerFinished.set(true);
            }
        }, "async-sink-backpressure-probe");
        producer.start();

        producer.join(10000);
        assertTrue(producerFinished.get(), "routine producer must not block on a full queue");

        releaseWriter.countDown();
        sink.close();

        String content = readLogContent();
        assertTrue(content.contains("blocking seed line"));
        assertTrue(content.contains("queued line " + (AsyncFileLogSinkModule.QUEUE_CAPACITY - 1)));
        assertTrue(content.contains("overflow line"));
        assertFalse(content.contains("queued line 0"), "the oldest routine entry must have been evicted by the overflow policy");
    }

    @Test
    public void testWriterSurvivesDelegateFailureAndKeepsDraining() throws Exception {
        AtomicInteger failuresRemaining = new AtomicInteger(2);

        FileLogSinkModule flakyDelegate = new FileLogSinkModule(tempDir, fetchFileLoggingModule()) {
            @Override
            public void print(
                String output,
                boolean errorStream,
                LogStatus logStatus
            ) {
                if (failuresRemaining.getAndDecrement() > 0)
                    throw new RuntimeException("injected delegate failure");

                super.print(output, errorStream, logStatus);
            }
        };

        AsyncFileLogSinkModule sink = new AsyncFileLogSinkModule(flakyDelegate);

        sink.print("lost line 1", false, LogStatus.MESSAGE);
        sink.print("lost line 2", false, LogStatus.MESSAGE);
        sink.print("surviving line", false, LogStatus.MESSAGE);
        sink.close();

        String content = readLogContent();
        assertFalse(content.contains("lost line"));
        assertTrue(content.contains("surviving line"));
    }

    @Test
    public void testPrintAfterCloseIsIgnored() throws Exception {
        AsyncFileLogSinkModule sink = new AsyncFileLogSinkModule(new FileLogSinkModule(tempDir, fetchFileLoggingModule()));

        sink.print("before close line", false, LogStatus.MESSAGE);
        sink.close();
        sink.print("after close line", false, LogStatus.MESSAGE);

        String content = readLogContent();
        assertTrue(content.contains("before close line"));
        assertFalse(content.contains("after close line"));
    }

    @Test
    public void testEntryEnqueuedConcurrentlyWithCloseIsWrittenOrReported() throws Exception {
        CountDownLatch writerEntered = new CountDownLatch(1);
        CountDownLatch releaseWriter = new CountDownLatch(1);
        AtomicBoolean firstDelegateCall = new AtomicBoolean(true);

        FileLogSinkModule blockingDelegate = new FileLogSinkModule(tempDir, fetchFileLoggingModule()) {
            @Override
            public void print(
                String output,
                boolean errorStream,
                LogStatus logStatus
            ) {
                if (firstDelegateCall.compareAndSet(true, false)) {
                    writerEntered.countDown();
                    try {
                        releaseWriter.await(60, TimeUnit.SECONDS);
                    }
                    catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }

                super.print(output, errorStream, logStatus);
            }
        };

        AsyncFileLogSinkModule sink = new AsyncFileLogSinkModule(blockingDelegate);

        // the writer takes the seed entry and blocks inside the delegate
        sink.print("blocking seed line", false, LogStatus.MESSAGE);
        assertTrue(writerEntered.await(10, TimeUnit.SECONDS), "writer never reached the delegate");

        // fill the bounded queue; under the routine overflow policy the
        // racing producer is NOT blocked by the full queue — it evicts the
        // oldest routine entry and enqueues immediately, so the close race
        // below still exercises an entry accepted concurrently with close
        for (int i = 0; i < AsyncFileLogSinkModule.QUEUE_CAPACITY; i++)
            sink.print("queued line " + i, false, LogStatus.MESSAGE);

        AtomicBoolean producerFinished = new AtomicBoolean(false);
        Thread producer = new Thread(new Runnable() {
            @Override
            public void run() {
                sink.print("racing close line", false, LogStatus.MESSAGE);
                producerFinished.set(true);
            }
        }, "async-sink-close-race-producer");
        producer.start();

        producer.join(10000);
        assertTrue(producerFinished.get(), "routine producer must not block on a full queue");

        // capture the stream-failure channel: a line that loses the race with
        // close must be reported here when the writer cannot write it
        PrintStream originalErr = System.err;
        ByteArrayOutputStream capturedErr = new ByteArrayOutputStream();
        System.setErr(new PrintStream(capturedErr, true));

        Thread closer = new Thread(new Runnable() {
            @Override
            public void run() {
                sink.close();
            }
        }, "async-sink-close-race-closer");
        closer.start();

        try {
            releaseWriter.countDown();

            producer.join(60000);
            assertTrue(producerFinished.get(), "producer did not finish enqueueing");
            closer.join(60000);
            assertFalse(closer.isAlive(), "close did not finish draining");

            String content = readLogContent();
            if (!content.contains("racing close line")) {
                // the entry was withdrawn after the close marker: the drop must
                // be reported through the stream-failure channel, never
                // silently lost; stderr stays captured while the asynchronous
                // failure reporter drains its queue
                String failureReport = waitForStreamFailureReport(capturedErr, "dropped a log line");
                assertTrue(failureReport.contains("dropped a log line"),
                    "racing entry was neither written nor reported; captured stderr: " + failureReport);
            }
        }
        finally {
            System.setErr(originalErr);
        }
    }

    @Test
    public void testInterruptedWriterStillDrainsQueuedEntries() throws Exception {
        CountDownLatch writerEntered = new CountDownLatch(1);
        CountDownLatch releaseWriter = new CountDownLatch(1);
        AtomicBoolean firstDelegateCall = new AtomicBoolean(true);

        FileLogSinkModule blockingDelegate = new FileLogSinkModule(tempDir, fetchFileLoggingModule()) {
            @Override
            public void print(
                String output,
                boolean errorStream,
                LogStatus logStatus
            ) {
                if (firstDelegateCall.compareAndSet(true, false)) {
                    writerEntered.countDown();
                    try {
                        releaseWriter.await(60, TimeUnit.SECONDS);
                    }
                    catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }

                super.print(output, errorStream, logStatus);
            }
        };

        AsyncFileLogSinkModule sink = new AsyncFileLogSinkModule(blockingDelegate);

        sink.print("blocking seed line", false, LogStatus.MESSAGE);
        assertTrue(writerEntered.await(10, TimeUnit.SECONDS), "writer never reached the delegate");

        int queuedCount = 50;
        for (int i = 0; i < queuedCount; i++)
            sink.print("queued before interrupt " + i, false, LogStatus.MESSAGE);

        // interrupt the writer while it is blocked inside the delegate; the
        // interrupt surfaces on the next queue.take() and must not abandon
        // the entries that are still queued
        Thread writerThread = findWriterThread();
        assertNotNull(writerThread, "file log writer thread not found");
        writerThread.interrupt();

        Thread.sleep(500);
        releaseWriter.countDown();

        sink.close();

        String[] lines = readLogLines();
        assertEquals(queuedCount + 1, lines.length);
        assertEquals("blocking seed line", lines[0]);
        for (int i = 0; i < queuedCount; i++)
            assertEquals("queued before interrupt " + i, lines[i + 1]);
    }

    @Test
    public void testInterruptedCloseReportsPossiblyUndrainedQueue() throws Exception {
        CountDownLatch writerEntered = new CountDownLatch(1);
        CountDownLatch releaseWriter = new CountDownLatch(1);
        AtomicBoolean firstDelegateCall = new AtomicBoolean(true);

        FileLogSinkModule blockingDelegate = new FileLogSinkModule(tempDir, fetchFileLoggingModule()) {
            @Override
            public void print(
                String output,
                boolean errorStream,
                LogStatus logStatus
            ) {
                if (firstDelegateCall.compareAndSet(true, false)) {
                    writerEntered.countDown();
                    try {
                        releaseWriter.await(60, TimeUnit.SECONDS);
                    }
                    catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }

                super.print(output, errorStream, logStatus);
            }
        };

        AsyncFileLogSinkModule sink = new AsyncFileLogSinkModule(blockingDelegate);

        // the writer is stuck inside the delegate, so close() blocks in join()
        sink.print("blocking seed line", false, LogStatus.MESSAGE);
        assertTrue(writerEntered.await(10, TimeUnit.SECONDS), "writer never reached the delegate");

        for (int i = 0; i < 10; i++)
            sink.print("queued line " + i, false, LogStatus.MESSAGE);

        PrintStream originalErr = System.err;
        ByteArrayOutputStream capturedErr = new ByteArrayOutputStream();
        System.setErr(new PrintStream(capturedErr, true));

        Thread closer = new Thread(new Runnable() {
            @Override
            public void run() {
                sink.close();
            }
        }, "async-sink-interrupted-close");
        closer.start();

        try {
            Thread.sleep(500);
            assertTrue(closer.isAlive(), "close finished before the interrupt could land");

            // interrupting the joining thread must surface a summary report
            // that the queued tail may not be fully drained
            closer.interrupt();
            closer.join(60000);
            assertFalse(closer.isAlive(), "close did not return after the interrupt");

            String failureReport = waitForStreamFailureReport(capturedErr, "may not be fully drained");
            assertTrue(failureReport.contains("may not be fully drained"),
                "interrupted close did not report the possibly undrained queue; captured stderr: " + failureReport);
        }
        finally {
            System.setErr(originalErr);
            releaseWriter.countDown();
        }
    }

    @Test
    public void testInterruptedCloseDropsTailInsteadOfWritingAfterDelegateClose() throws Exception {
        CountDownLatch writerEntered = new CountDownLatch(1);
        CountDownLatch releaseWriter = new CountDownLatch(1);
        AtomicBoolean firstDelegateCall = new AtomicBoolean(true);

        FileLogSinkModule blockingDelegate = new FileLogSinkModule(tempDir, fetchFileLoggingModule()) {
            @Override
            public void print(
                String output,
                boolean errorStream,
                LogStatus logStatus
            ) {
                if (firstDelegateCall.compareAndSet(true, false)) {
                    writerEntered.countDown();
                    try {
                        releaseWriter.await(60, TimeUnit.SECONDS);
                    }
                    catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }

                super.print(output, errorStream, logStatus);
            }
        };

        AsyncFileLogSinkModule sink = new AsyncFileLogSinkModule(blockingDelegate);

        // the writer is stuck inside the delegate, so close() blocks in join()
        sink.print("blocking seed line", false, LogStatus.MESSAGE);
        assertTrue(writerEntered.await(10, TimeUnit.SECONDS), "writer never reached the delegate");

        for (int i = 0; i < 10; i++)
            sink.print("queued line " + i, false, LogStatus.MESSAGE);

        PrintStream originalErr = System.err;
        ByteArrayOutputStream capturedErr = new ByteArrayOutputStream();
        System.setErr(new PrintStream(capturedErr, true));

        Thread closer = new Thread(new Runnable() {
            @Override
            public void run() {
                sink.close();
            }
        }, "async-sink-interrupted-close-tail");
        closer.start();

        try {
            Thread.sleep(500);
            assertTrue(closer.isAlive(), "close finished before the interrupt could land");

            // the interrupted join reports the tail, then finally closes the
            // delegate while the writer is still blocked inside it
            closer.interrupt();
            closer.join(60000);
            assertFalse(closer.isAlive(), "close did not return after the interrupt");

            // capture the writer while it is still blocked inside the delegate
            // print: once releaseWriter fires it drains the dropped tail and
            // exits within microseconds, so findWriterThread() must run first
            Thread writerThread = findWriterThread();
            assertNotNull(writerThread, "file log writer thread not found");

            // releasing the writer lets it resume draining the queue; every
            // remaining entry must be dropped by the delegateClosed gate
            // instead of racing delegate.print against the closed delegate
            releaseWriter.countDown();

            writerThread.join(60000);
            assertFalse(writerThread.isAlive(), "writer did not exit after draining the dropped tail");

            String failureReport = waitForStreamFailureReport(capturedErr, "delegate was closed while the writer was still draining");
            assertTrue(failureReport.contains("delegate was closed while the writer was still draining"),
                "dropped tail was not reported through the stream-failure channel; captured stderr: " + failureReport);

            Path logFile = tempDir.resolve("core.log");
            String content = Files.exists(logFile)
                ? new String(Files.readAllBytes(logFile), StandardCharsets.UTF_8)
                : "";
            assertFalse(content.contains("queued line"), "queued tail was written after the delegate was closed");
            assertFalse(content.contains("blocking seed line"), "in-flight line was written after the delegate was closed");
        }
        finally {
            System.setErr(originalErr);
            releaseWriter.countDown();
        }
    }

    @Test
    public void testCoreCategorySurvivesAsyncDispatchToDedicatedFile() throws Exception {
        AsyncFileLogSinkModule sink = new AsyncFileLogSinkModule(new FileLogSinkModule(tempDir, fetchFileLoggingModule()));

        sink.print("async routine line", false, LogStatus.MESSAGE);
        sink.print("async core event", false, LogStatus.WARNING, LogEventCategory.CORE);
        sink.close();

        String coreEventsContent = new String(Files.readAllBytes(tempDir.resolve("core-events.log")), StandardCharsets.UTF_8);
        assertTrue(coreEventsContent.contains("async core event"));
        assertFalse(coreEventsContent.contains("async routine line"));

        String content = readLogContent();
        assertTrue(content.contains("async routine line"));
        assertFalse(content.contains("async core event"));
    }

    // c-04 — the CORE bounded-offer contract: on a saturated queue a
    // CORE entry waits at most the configured enqueue timeout
    // (default 250 ms) and is then dropped COUNTED — never block-forever
    @Test
    public void testCoreEntryOnSaturatedQueueDropsAfterBoundedWait() throws Exception {
        BlockingDelegateFileLogSinkModule delegate = new BlockingDelegateFileLogSinkModule(tempDir, fetchFileLoggingModule());
        LogSaturationMetrics metrics = new LogSaturationMetrics();
        AsyncFileLogSinkModule sink = new AsyncFileLogSinkModule(delegate, 2, metrics, null);

        // writer takes the seed and parks inside the delegate
        sink.print("seed", false, LogStatus.MESSAGE, LogEventCategory.ROUTINE);
        assertTrue(delegate.awaitFirstWrite(5, TimeUnit.SECONDS));

        // fill the remaining capacity entirely with CORE audit entries so
        // no routine eviction can free space for the probe
        sink.print("core-fill-0", false, LogStatus.MESSAGE, LogEventCategory.CORE);
        sink.print("core-fill-1", false, LogStatus.MESSAGE, LogEventCategory.CORE);

        long startNanos = System.nanoTime();
        sink.print("core-probe", false, LogStatus.MESSAGE, LogEventCategory.CORE);
        long elapsedMillis = (System.nanoTime() - startNanos) / 1_000_000L;

        // bounded wait: the default 250 ms timeout plus generous slack —
        // the removed queue.put would have blocked until release
        assertTrue(elapsedMillis < 10000L,
            "the CORE enqueue must return after the bounded wait, not block; took [" + elapsedMillis + "]ms");
        assertTrue(metrics.getDroppedCoreTimeout() >= 1,
            "the saturated CORE drop must be counted; was [" + metrics.getDroppedCoreTimeout() + "]");

        delegate.releaseFirstWrite();
        sink.close();
    }

    // c-04 — counter correctness: enqueued/written/dropped attribution
    // across the shared metrics instance
    @Test
    public void testSaturationMetricsCountEnqueuedWrittenAndDrops() throws Exception {
        LogSaturationMetrics metrics = new LogSaturationMetrics();
        AsyncFileLogSinkModule sink = new AsyncFileLogSinkModule(
            new FileLogSinkModule(tempDir, fetchFileLoggingModule()), 2, metrics, null);

        sink.print("metric-line-0", false, LogStatus.MESSAGE, LogEventCategory.ROUTINE);
        sink.print("metric-line-1", false, LogStatus.MESSAGE, LogEventCategory.ROUTINE);
        sink.close();

        assertTrue(metrics.getEnqueuedTotal() >= 2, "enqueued lines must be counted");
        assertTrue(metrics.getWrittenTotal() >= 2, "drained lines must be counted as written");
        assertEquals(0L, metrics.getDroppedCoreTimeout());
        assertEquals(0L, metrics.getDroppedRoutineTimeout());
    }

    private Thread findWriterThread() {
        for (Thread thread : Thread.getAllStackTraces().keySet()) {
            if ("file-log-writer".equals(thread.getName()) && thread.isAlive())
                return thread;
        }

        return null;
    }

    private String waitForStreamFailureReport(
        ByteArrayOutputStream capturedErr,
        String expectedMessage
    ) throws InterruptedException {
        // the failure reporter drains its queue on a daemon thread, so poll
        // briefly for the asynchronously printed report
        for (int i = 0; i < 100; i++) {
            String captured = capturedErr.toString();
            if (captured.contains(expectedMessage))
                return captured;

            Thread.sleep(100);
        }

        return capturedErr.toString();
    }

    private String[] readLogLines() throws IOException {
        return readLogContent().split("\\R");
    }

    private String readLogContent() throws IOException {
        return new String(Files.readAllBytes(tempDir.resolve("core.log")), StandardCharsets.UTF_8);
    }

    @Test
    public void testRoutineOverflowDropsOldestRoutineWhileCoreEntryGetsBoundedDrop() throws Exception {
        BlockingDelegateFileLogSinkModule delegate = new BlockingDelegateFileLogSinkModule(tempDir, fetchFileLoggingModule());
        LogSaturationMetrics metrics = new LogSaturationMetrics();
        AsyncFileLogSinkModule sink = new AsyncFileLogSinkModule(delegate, 4, metrics, null);

        // seed one routine line: the writer takes it and parks inside the
        // delegate's first write, so the bounded queue stays full until
        // release
        sink.print("routine-0", false, LogStatus.MESSAGE, LogEventCategory.ROUTINE);
        assertTrue(delegate.awaitFirstWrite(5, TimeUnit.SECONDS));

        // flood the queue (capacity 4) with routine lines: the producer
        // must NOT block — each overflow evicts the oldest routine entry
        for (int i = 1; i < 10; i++)
            sink.print("routine-" + i, false, LogStatus.MESSAGE, LogEventCategory.ROUTINE);

        // c-04: a CORE audit event on the still-full queue gets the
        // bounded enqueue wait (RUNTIME_RESILIENCE_LOG_ENQUEUE_TIMEOUT_MS,
        // default 250 ms) and is then dropped COUNTED — the removed
        // block-forever queue.put under OUTPUT_LOCK was the stall defect
        Thread coreProducer = new Thread(new Runnable() {
            @Override
            public void run() {
                sink.print("core-audit-line", false, LogStatus.MESSAGE, LogEventCategory.CORE);
            }
        }, "core-log-producer");
        coreProducer.start();

        coreProducer.join(10000);
        assertFalse(coreProducer.isAlive(), "A CORE audit event must not block forever on a full queue; the bounded offer must return.");
        assertTrue(metrics.getDroppedCoreTimeout() >= 1,
            "the dropped CORE audit line must be counted in droppedCoreTimeout; was [" + metrics.getDroppedCoreTimeout() + "]");

        delegate.releaseFirstWrite();
        sink.close();

        // routine-0 was already taken by the writer; routine-1..5 were
        // evicted oldest-first; the last four routine lines survive —
        // bounded memory, surfaced drops; the CORE line was dropped
        // counted and must NOT appear
        String[] lines = readLogLines();
        assertEquals(5, lines.length, "Expected the blocked head plus the four surviving routine lines; got " + Arrays.toString(lines));
        assertEquals("routine-0", lines[0]);
        assertEquals("routine-9", lines[4]);
        assertFalse(readLogContent().contains("core-audit-line"), "the saturated CORE line must be dropped, not written");
    }

    @Test
    public void testRoutineOverflowNeverEvictsCloseMarker() throws Exception {
        BlockingDelegateFileLogSinkModule delegate = new BlockingDelegateFileLogSinkModule(tempDir, fetchFileLoggingModule());
        LogSaturationMetrics metrics = new LogSaturationMetrics();
        AsyncFileLogSinkModule sink = new AsyncFileLogSinkModule(delegate, 4, metrics, null);

        // the writer takes the seed line and parks inside the delegate, so
        // the bounded queue stays full until release
        sink.print("routine-seed", false, LogStatus.MESSAGE, LogEventCategory.ROUTINE);
        assertTrue(delegate.awaitFirstWrite(5, TimeUnit.SECONDS));

        // capture the writer while it is parked inside the delegate: after
        // release it may drain and exit before a later lookup could find it
        Thread writerThread = findWriterThread();
        assertNotNull(writerThread, "file log writer thread not found");

        // fill the queue (capacity 4 minus the in-flight seed) with CORE
        // audit traffic: no routine entry exists that overflow could evict
        for (int i = 0; i < 3; i++)
            sink.print("core-audit-" + i, false, LogStatus.MESSAGE, LogEventCategory.CORE);

        // place the close marker directly: close() itself cannot be used
        // here because it flips `closed` before enqueueing the marker,
        // which would make every later routine print return early and
        // never reach the overflow scan. the marker carries category=null,
        // which the pre-fix eviction scan treated as evictable routine
        LinkedBlockingQueue<Object> queue = fetchQueue(sink);
        Object closeMarker = fetchCloseMarker();
        assertTrue(queue.offer(closeMarker), "the queue must accept the close marker into its last free slot");
        assertEquals(4, queue.size(), "the queue must be completely full");

        // a routine producer on the full all-CORE queue must find no
        // evictable entry — the marker included — and take the bounded
        // offer then a COUNTED drop (c-04: the removed all-CORE
        // queue.put fallback); the marker itself must survive untouched
        AtomicBoolean producerFinished = new AtomicBoolean(false);
        Thread producer = new Thread(new Runnable() {
            @Override
            public void run() {
                sink.print("routine-late", false, LogStatus.MESSAGE, LogEventCategory.ROUTINE);
                producerFinished.set(true);
            }
        }, "routine-overflow-marker-probe");
        producer.start();

        producer.join(10000);
        assertFalse(producer.isAlive(), "the routine producer must not block: the bounded offer replaces the removed all-CORE queue.put fallback");
        assertTrue(producerFinished.get());
        assertTrue(metrics.getDroppedRoutineTimeout() >= 1,
            "the dropped routine line must be counted; was [" + metrics.getDroppedRoutineTimeout() + "]");

        // draining frees space; the writer consumes the marker and
        // finishes the tail, then exits — proving the sentinel survived
        // the overflow scan
        delegate.releaseFirstWrite();

        writerThread.join(10000);
        assertFalse(writerThread.isAlive(),
            "the writer must have consumed the close marker and exited; if the marker was evicted the writer would block in queue.take() forever");

        sink.close();
    }

    @SuppressWarnings("unchecked")
    private LinkedBlockingQueue<Object> fetchQueue(
        AsyncFileLogSinkModule sink
    ) throws Exception {
        java.lang.reflect.Field queueField = AsyncFileLogSinkModule.class.getDeclaredField("queue");
        queueField.setAccessible(true);
        return (LinkedBlockingQueue<Object>) queueField.get(sink);
    }

    private Object fetchCloseMarker() throws Exception {
        java.lang.reflect.Field markerField = AsyncFileLogSinkModule.class.getDeclaredField("CLOSE_MARKER");
        markerField.setAccessible(true);
        return markerField.get(null);
    }

    // SUPPORT — file sink whose first routine write parks until released,
    // simulating a stalled disk so the bounded queue stays full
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
                    this.releaseFirstWrite.await(15, TimeUnit.SECONDS);
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }

            super.print(output, errorStream, logStatus);
        }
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
}
