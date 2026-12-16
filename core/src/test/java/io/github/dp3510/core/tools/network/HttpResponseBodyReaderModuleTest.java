package io.github.dp3510.core.tools.network;
// java
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.modules.ClientsModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// ur-15 / DEV-003: the aggregate in-flight response-body budget is a shared
// counter across ALL HttpResponseBodyReaderModule instances; these tests pin
// the ceiling enforcement, the rejection flag, and the release-on-all-paths
// contract (success, per-response cap, stream error, interrupt, budget reject)
public class HttpResponseBodyReaderModuleTest {

    private static final long TEST_AGGREGATE_BUDGET_BYTES = 1024;

    @BeforeEach
    public void resetBudget() {
        HttpResponseBodyBudgetModule.getInstance().resetForTests();
    }

    @AfterEach
    public void cleanBudget() {
        HttpResponseBodyBudgetModule.getInstance().resetForTests();
    }

    // TESTS
    @Test
    public void testTryAcquireRespectsCeilingAndReleaseFrees() {
        HttpResponseBodyBudgetModule budget = HttpResponseBodyBudgetModule.getInstance();

        assertTrue(budget.tryAcquire(600, TEST_AGGREGATE_BUDGET_BYTES).getSuccess());
        assertEquals(600, budget.getInFlightBytes());

        ProcessingResult<Boolean> overCeilingResult = budget.tryAcquire(500, TEST_AGGREGATE_BUDGET_BYTES);
        assertFalse(overCeilingResult.getSuccess());
        assertEquals(LogStatus.WARNING, overCeilingResult.getLogStatus());
        assertEquals(600, budget.getInFlightBytes());

        assertTrue(budget.tryAcquire(424, TEST_AGGREGATE_BUDGET_BYTES).getSuccess());
        assertEquals(1024, budget.getInFlightBytes());

        assertTrue(budget.release(1024).getSuccess());
        assertEquals(0, budget.getInFlightBytes());
    }

    @Test
    public void testTryAcquireRejectsNonPositiveArguments() {
        HttpResponseBodyBudgetModule budget = HttpResponseBodyBudgetModule.getInstance();

        assertFalse(budget.tryAcquire(0, TEST_AGGREGATE_BUDGET_BYTES).getSuccess());
        assertFalse(budget.tryAcquire(1, 0).getSuccess());
        assertEquals(0, budget.getInFlightBytes());
    }

    @Test
    public void testReaderRejectsWhenAggregateBudgetIsExhausted() {
        HttpResponseBodyBudgetModule budget = HttpResponseBodyBudgetModule.getInstance();
        assertTrue(budget.tryAcquire(900, Long.MAX_VALUE).getSuccess());

        CloseTrackingInputStream bodyStream = new CloseTrackingInputStream(new byte[200]);
        HttpResponseBodyReaderModule reader = new HttpResponseBodyReaderModule(
            bodyStream,
            ClientsModule.DEFAULT_HTTP_RESPONSE_MAX_BODY_BYTES,
            TEST_AGGREGATE_BUDGET_BYTES);

        reader.run();

        assertFalse(reader.getSuccess());
        assertTrue(reader.getAggregateBudgetExceeded());
        assertFalse(reader.getSizeLimitExceeded());
        assertNotNull(reader.getException());
        assertTrue(bodyStream.isClosed(), "the reader must close the body stream on the budget-reject path");
        // the rejected reader reserved nothing; only the pre-held 900 bytes remain
        assertEquals(900, budget.getInFlightBytes());

        budget.release(900);
        assertEquals(0, budget.getInFlightBytes());
    }

    @Test
    public void testReaderReleasesReservationOnSuccess() {
        byte[] payload = "hello aggregate budget".getBytes(StandardCharsets.UTF_8);
        HttpResponseBodyReaderModule reader = new HttpResponseBodyReaderModule(
            new CloseTrackingInputStream(payload),
            ClientsModule.DEFAULT_HTTP_RESPONSE_MAX_BODY_BYTES,
            TEST_AGGREGATE_BUDGET_BYTES);

        reader.run();

        assertTrue(reader.getSuccess());
        assertArrayEquals(payload, reader.getBody());
        assertEquals(0, HttpResponseBodyBudgetModule.getInstance().getInFlightBytes());
    }

    @Test
    public void testReaderReleasesReservationOnPerResponseSizeLimit() {
        byte[] payload = new byte[2048];
        HttpResponseBodyReaderModule reader = new HttpResponseBodyReaderModule(
            new CloseTrackingInputStream(payload),
            100,
            TEST_AGGREGATE_BUDGET_BYTES);

        reader.run();

        assertFalse(reader.getSuccess());
        assertTrue(reader.getSizeLimitExceeded());
        assertFalse(reader.getAggregateBudgetExceeded());
        assertEquals(0, HttpResponseBodyBudgetModule.getInstance().getInFlightBytes());
    }

    @Test
    public void testReaderReleasesReservationOnStreamError() {
        FailingInputStream bodyStream = new FailingInputStream();
        HttpResponseBodyReaderModule reader = new HttpResponseBodyReaderModule(
            bodyStream,
            ClientsModule.DEFAULT_HTTP_RESPONSE_MAX_BODY_BYTES,
            TEST_AGGREGATE_BUDGET_BYTES);

        reader.run();

        assertFalse(reader.getSuccess());
        assertNotNull(reader.getException());
        assertEquals(0, HttpResponseBodyBudgetModule.getInstance().getInFlightBytes());
    }

    @Test
    public void testConcurrentReadersShareTheAggregateBudget() throws Exception {
        // reader A buffers 600 bytes then stalls inside read(); reader B then
        // finds only 424 bytes of headroom under the 1024 ceiling and is rejected
        ChunkThenBlockingInputStream blockingStream = new ChunkThenBlockingInputStream(600);
        HttpResponseBodyReaderModule blockingReader = new HttpResponseBodyReaderModule(
            blockingStream,
            ClientsModule.DEFAULT_HTTP_RESPONSE_MAX_BODY_BYTES,
            TEST_AGGREGATE_BUDGET_BYTES);

        Thread blockingThread = new Thread(blockingReader);
        blockingThread.setDaemon(true);
        blockingThread.start();

        try {
            waitForInFlightBytes(600);

            byte[] payload = new byte[500];
            HttpResponseBodyReaderModule rejectedReader = new HttpResponseBodyReaderModule(
                new CloseTrackingInputStream(payload),
                ClientsModule.DEFAULT_HTTP_RESPONSE_MAX_BODY_BYTES,
                TEST_AGGREGATE_BUDGET_BYTES);

            rejectedReader.run();

            assertFalse(rejectedReader.getSuccess());
            assertTrue(rejectedReader.getAggregateBudgetExceeded());
            assertNull(rejectedReader.getBody());
        }
        finally {
            blockingStream.release();
            blockingThread.join(5000);
        }

        assertTrue(blockingReader.getSuccess(), "the stalled reader must complete once unblocked");
        assertEquals(0, HttpResponseBodyBudgetModule.getInstance().getInFlightBytes());
    }

    @Test
    public void testReaderReleasesReservationOnInterrupt() throws Exception {
        InterruptibleBlockingInputStream bodyStream = new InterruptibleBlockingInputStream(400);
        HttpResponseBodyReaderModule reader = new HttpResponseBodyReaderModule(
            bodyStream,
            ClientsModule.DEFAULT_HTTP_RESPONSE_MAX_BODY_BYTES,
            TEST_AGGREGATE_BUDGET_BYTES);

        Thread readerThread = new Thread(reader);
        readerThread.setDaemon(true);
        readerThread.start();

        waitForInFlightBytes(400);
        readerThread.interrupt();
        readerThread.join(5000);

        assertFalse(readerThread.isAlive(), "the interrupted reader thread must exit");
        assertEquals(0, HttpResponseBodyBudgetModule.getInstance().getInFlightBytes());
    }

    // TOOLS
    private void waitForInFlightBytes(
        long expectedBytes
    ) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadline) {
            if (HttpResponseBodyBudgetModule.getInstance().getInFlightBytes() >= expectedBytes)
                return;

            Thread.sleep(10);
        }

        fail("timed out waiting for [" + expectedBytes + "] in-flight response-body bytes.");
    }

    private static class CloseTrackingInputStream extends FilterInputStream {

        private volatile boolean closed;

        private CloseTrackingInputStream(
            byte[] payload
        ) {
            super(new java.io.ByteArrayInputStream(payload));
        }

        @Override
        public void close() throws IOException {
            this.closed = true;
            super.close();
        }

        public boolean isClosed() {
            return this.closed;
        }
    }

    private static class FailingInputStream extends InputStream {

        @Override
        public int read() throws IOException {
            throw new IOException("simulated stream failure.");
        }
    }

    // returns one chunk of zeros, then blocks until release() is called; used
    // to hold an aggregate-budget reservation while a second reader runs
    private static class ChunkThenBlockingInputStream extends InputStream {

        private final int chunkSize;
        private final CountDownLatch releaseLatch;
        private int chunkBytesLeft;
        private boolean chunkDelivered;

        private ChunkThenBlockingInputStream(
            int chunkSize
        ) {
            this.chunkSize = chunkSize;
            this.releaseLatch = new CountDownLatch(1);
            this.chunkBytesLeft = 0;
            this.chunkDelivered = false;
        }

        @Override
        public int read() throws IOException {
            byte[] single = new byte[1];
            int result = read(single, 0, 1);
            return result == -1 ? -1 : single[0] & 0xFF;
        }

        @Override
        public int read(
            byte[] buffer,
            int offset,
            int length
        ) throws IOException {
            try {
                if (!this.chunkDelivered) {
                    this.chunkDelivered = true;
                    int count = Math.min(this.chunkSize, length);
                    for (int i = 0; i < count; i++)
                        buffer[offset + i] = 0;

                    this.chunkBytesLeft = this.chunkSize - count;
                    return count;
                }

                if (this.chunkBytesLeft > 0) {
                    int count = Math.min(this.chunkBytesLeft, length);
                    for (int i = 0; i < count; i++)
                        buffer[offset + i] = 0;

                    this.chunkBytesLeft -= count;
                    return count;
                }

                this.releaseLatch.await();
                return -1;
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new InterruptedIOException("interrupted while waiting for the stream release.");
            }
        }

        public void release() {
            this.releaseLatch.countDown();
        }
    }

    // returns one chunk, then blocks on an interruptible wait so the test can
    // interrupt the reader thread deterministically
    private static class InterruptibleBlockingInputStream extends InputStream {

        private final int chunkSize;
        private int chunkBytesLeft;
        private boolean chunkDelivered;
        private final Object lock;

        private InterruptibleBlockingInputStream(
            int chunkSize
        ) {
            this.chunkSize = chunkSize;
            this.chunkBytesLeft = 0;
            this.chunkDelivered = false;
            this.lock = new Object();
        }

        @Override
        public int read() throws IOException {
            byte[] single = new byte[1];
            int result = read(single, 0, 1);
            return result == -1 ? -1 : single[0] & 0xFF;
        }

        @Override
        public int read(
            byte[] buffer,
            int offset,
            int length
        ) throws IOException {
            try {
                if (!this.chunkDelivered) {
                    this.chunkDelivered = true;
                    int count = Math.min(this.chunkSize, length);
                    for (int i = 0; i < count; i++)
                        buffer[offset + i] = 0;

                    this.chunkBytesLeft = this.chunkSize - count;
                    return count;
                }

                if (this.chunkBytesLeft > 0) {
                    int count = Math.min(this.chunkBytesLeft, length);
                    for (int i = 0; i < count; i++)
                        buffer[offset + i] = 0;

                    this.chunkBytesLeft -= count;
                    return count;
                }

                synchronized (this.lock) {
                    this.lock.wait();
                }

                return -1;
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new InterruptedIOException("interrupted while blocked in read.");
            }
        }
    }
}
