package io.github.dp3510.core.tools.debugging;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

// lifecycle-hardening c-04 — BoundedConsoleLogSinkModule: the bounded
// asynchronous console channel behind OUTPUT_LOCK. print() only
// enqueues; a daemon writer drains FIFO into the delegate; a full
// queue evicts the oldest line COUNTED (console is not audit storage);
// stop() is idempotent with a bounded join
public class BoundedConsoleLogSinkModuleTest {

    @Test
    public void testLinesAreWrittenInFifoOrderThroughAsyncWriter() throws Exception {
        PrintStream originalOut = System.out;
        ByteArrayOutputStream captured = new ByteArrayOutputStream();
        System.setOut(new PrintStream(captured, true));

        BoundedConsoleLogSinkModule sink = new BoundedConsoleLogSinkModule(new ConsoleLogSinkModule());

        try {
            int lineCount = 50;
            for (int i = 0; i < lineCount; i++)
                sink.print("console-line-" + i, false);

            // the writer is asynchronous: poll until the tail lands
            String content = awaitContent(captured, "console-line-" + (lineCount - 1), 10000);
            assertTrue(content.contains("console-line-" + (lineCount - 1)), "the last line must be written");

            // per-sink FIFO is preserved
            int previousIndex = -1;
            for (int i = 0; i < lineCount; i++) {
                int index = content.indexOf("console-line-" + i);
                assertTrue(index > previousIndex, "console line " + i + " out of FIFO order");
                previousIndex = index;
            }
        }
        finally {
            sink.stop();
            System.setOut(originalOut);
        }
    }

    @Test
    public void testFullQueueEvictsOldestLineCounted() throws Exception {
        PrintStream originalOut = System.out;
        ByteArrayOutputStream captured = new ByteArrayOutputStream();
        System.setOut(new PrintStream(captured, true));

        LogSaturationMetrics metrics = new LogSaturationMetrics();
        // capacity 4: deterministic overflow without a stalled writer —
        // park the writer inside the delegate's first write instead
        CountDownLatch writerEntered = new CountDownLatch(1);
        CountDownLatch releaseWriter = new CountDownLatch(1);
        AtomicInteger delegateCalls = new AtomicInteger(0);

        ConsoleLogSinkModule blockingDelegate = new ConsoleLogSinkModule() {
            @Override
            public void print(
                String output,
                boolean errorStream
            ) {
                if (delegateCalls.getAndIncrement() == 0) {
                    writerEntered.countDown();
                    try {
                        releaseWriter.await(30, TimeUnit.SECONDS);
                    }
                    catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }

                super.print(output, errorStream);
            }
        };

        BoundedConsoleLogSinkModule sink = new BoundedConsoleLogSinkModule(blockingDelegate, metrics, 4);

        try {
            // the writer takes the seed and parks inside the delegate
            sink.print("console-seed", false);
            assertTrue(writerEntered.await(10, TimeUnit.SECONDS), "writer never reached the delegate");

            // fill the bounded queue
            for (int i = 0; i < 4; i++)
                sink.print("console-fill-" + i, false);

            // overflow: the oldest queued line is evicted COUNTED and the
            // producer never blocks
            long startNanos = System.nanoTime();
            sink.print("console-overflow", false);
            long elapsedMillis = (System.nanoTime() - startNanos) / 1_000_000L;
            assertTrue(elapsedMillis < 5000L, "console enqueue must never block; took [" + elapsedMillis + "]ms");
            assertTrue(metrics.getConsoleDrops() >= 1,
                "the evicted console line must be counted; was [" + metrics.getConsoleDrops() + "]");

            releaseWriter.countDown();
            String content = awaitContent(captured, "console-overflow", 10000);
            assertTrue(content.contains("console-seed"));
            assertTrue(content.contains("console-overflow"));
            assertFalse(content.contains("console-fill-0"), "the oldest queued line must have been evicted");
        }
        finally {
            releaseWriter.countDown();
            sink.stop();
            System.setOut(originalOut);
        }
    }

    @Test
    public void testStopIsIdempotentAndDrainsQueue() throws Exception {
        PrintStream originalOut = System.out;
        ByteArrayOutputStream captured = new ByteArrayOutputStream();
        System.setOut(new PrintStream(captured, true));

        BoundedConsoleLogSinkModule sink = new BoundedConsoleLogSinkModule(new ConsoleLogSinkModule());

        try {
            sink.print("before-stop-line", false);

            ProcessingResult<Boolean> first = sink.stop();
            ProcessingResult<Boolean> second = sink.stop();

            assertTrue(first.getSuccess());
            assertTrue(second.getSuccess(), "stop() must be idempotent");

            // prints after stop are ignored
            sink.print("after-stop-line", false);

            String content = awaitContent(captured, "before-stop-line", 10000);
            assertTrue(content.contains("before-stop-line"));
            assertFalse(content.contains("after-stop-line"));
        }
        finally {
            System.setOut(originalOut);
        }
    }

    private static String awaitContent(
        ByteArrayOutputStream captured,
        String marker,
        long timeoutMillis
    ) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMillis);
        String content;
        while (System.nanoTime() < deadline) {
            content = captured.toString(StandardCharsets.UTF_8);
            if (content.contains(marker))
                return content;

            Thread.sleep(10);
        }

        return captured.toString(StandardCharsets.UTF_8);
    }
}
