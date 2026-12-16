package io.github.dp3510.core.terminal.tools;
// java
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
// own

public class InterruptibleInputStreamModuleTest {

    // SUPPORT
    private Thread startRead(
        InterruptibleInputStreamModule inputStream,
        AtomicReference<Integer> readResult,
        AtomicReference<Throwable> readFailure,
        CountDownLatch readFinished
    ) {
        Thread readThread = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    readResult.set(inputStream.read());
                }
                catch (Throwable t) {
                    readFailure.set(t);
                }

                readFinished.countDown();
            }
        });
        readThread.start();

        return readThread;
    }

    private boolean awaitBufferedBytes(
        InterruptibleInputStreamModule inputStream,
        int expectedBytes,
        long timeoutMs
    ) throws Exception {
        long deadline = System.currentTimeMillis() + timeoutMs;

        while (System.currentTimeMillis() < deadline) {
            if (inputStream.available() >= expectedBytes)
                return true;

            Thread.sleep(10);
        }

        return false;
    }

    @SuppressWarnings("unchecked")
    private Map<InputStream, ?> fetchSharedStates() throws Exception {
        Field sharedStatesField = InterruptibleInputStreamModule.class.getDeclaredField("SHARED_STATES");
        sharedStatesField.setAccessible(true);

        return (Map<InputStream, ?>) sharedStatesField.get(null);
    }

    private boolean awaitSharedStateEviction(
        InputStream inputStream,
        long timeoutMs
    ) throws Exception {
        long deadline = System.currentTimeMillis() + timeoutMs;

        while (System.currentTimeMillis() < deadline) {
            if (!fetchSharedStates().containsKey(inputStream))
                return true;

            Thread.sleep(10);
        }

        return false;
    }

    // TESTS
    @Test
    public void testReadReturnsBytesThenEndOfStreamOnUnderlyingEof() throws Exception {
        InterruptibleInputStreamModule inputStream = new InterruptibleInputStreamModule(new ByteArrayInputStream("abc".getBytes(StandardCharsets.UTF_8)));

        assertEquals('a', inputStream.read());
        assertEquals('b', inputStream.read());
        assertEquals('c', inputStream.read());
        assertEquals(-1, inputStream.read());
        assertEquals(-1, inputStream.read());
    }

    @Test
    public void testEmptyStreamReturnsEndOfStreamPromptly() throws Exception {
        InterruptibleInputStreamModule inputStream = new InterruptibleInputStreamModule(new ByteArrayInputStream(new byte[0]));

        AtomicReference<Integer> readResult = new AtomicReference<>();
        AtomicReference<Throwable> readFailure = new AtomicReference<>();
        CountDownLatch readFinished = new CountDownLatch(1);

        startRead(inputStream, readResult, readFailure, readFinished);

        assertTrue(readFinished.await(2, TimeUnit.SECONDS));
        assertNull(readFailure.get());
        assertEquals(-1, readResult.get());
    }

    @Test
    public void testPipedStreamEndOfStreamSurfacesAsMinusOne() throws Exception {
        PipedInputStream pipedInput = new PipedInputStream();
        PipedOutputStream pipedOutput = new PipedOutputStream(pipedInput);

        InterruptibleInputStreamModule inputStream = new InterruptibleInputStreamModule(pipedInput);

        pipedOutput.write("ab".getBytes(StandardCharsets.UTF_8));
        pipedOutput.flush();
        pipedOutput.close();

        assertEquals('a', inputStream.read());
        assertEquals('b', inputStream.read());

        AtomicReference<Integer> readResult = new AtomicReference<>();
        AtomicReference<Throwable> readFailure = new AtomicReference<>();
        CountDownLatch readFinished = new CountDownLatch(1);

        startRead(inputStream, readResult, readFailure, readFinished);

        assertTrue(readFinished.await(2, TimeUnit.SECONDS));
        assertNull(readFailure.get());
        assertEquals(-1, readResult.get());

        pipedInput.close();
    }

    @Test
    public void testCloseUnblocksPendingReadWithMinusOne() throws Exception {
        PipedInputStream pipedInput = new PipedInputStream();
        PipedOutputStream pipedOutput = new PipedOutputStream(pipedInput);

        InterruptibleInputStreamModule inputStream = new InterruptibleInputStreamModule(pipedInput);

        AtomicReference<Integer> readResult = new AtomicReference<>();
        AtomicReference<Throwable> readFailure = new AtomicReference<>();
        CountDownLatch readFinished = new CountDownLatch(1);

        startRead(inputStream, readResult, readFailure, readFinished);

        // give the read call time to reach the blocking wait
        Thread.sleep(300);

        // the underlying stream stays open: close() alone must unblock the read
        inputStream.close();

        assertTrue(readFinished.await(2, TimeUnit.SECONDS));
        assertNull(readFailure.get());
        assertEquals(-1, readResult.get());

        pipedOutput.close();
        pipedInput.close();
    }

    @Test
    public void testReopenRestoresReadingAfterClose() throws Exception {
        PipedInputStream pipedInput = new PipedInputStream();
        PipedOutputStream pipedOutput = new PipedOutputStream(pipedInput);

        InterruptibleInputStreamModule inputStream = new InterruptibleInputStreamModule(pipedInput);

        pipedOutput.write("ab".getBytes(StandardCharsets.UTF_8));
        pipedOutput.flush();

        inputStream.close();

        // a closed session answers -1 without consuming the buffered bytes
        assertEquals(-1, inputStream.read());

        inputStream.reopen();

        assertEquals('a', inputStream.read());
        assertEquals('b', inputStream.read());

        pipedOutput.write("cd".getBytes(StandardCharsets.UTF_8));
        pipedOutput.flush();

        assertEquals('c', inputStream.read());
        assertEquals('d', inputStream.read());

        inputStream.close();
        pipedOutput.close();
        pipedInput.close();
    }

    @Test
    public void testReadByteArrayReturnsBufferedBytesWithoutBlocking() throws Exception {
        InterruptibleInputStreamModule inputStream = new InterruptibleInputStreamModule(new ByteArrayInputStream("hello".getBytes(StandardCharsets.UTF_8)));

        assertTrue(awaitBufferedBytes(inputStream, 5, 2000));

        // available() also counts source bytes the pump has not buffered yet,
        // so the first bulk read may legitimately return fewer than 3 bytes;
        // collect until the chunk is full — every call still returns
        // promptly without blocking
        byte[] firstChunk = new byte[3];
        int firstChunkBytes = 0;
        while (firstChunkBytes < 3) {
            int readBytes = inputStream.read(firstChunk, firstChunkBytes, 3 - firstChunkBytes);
            assertTrue(readBytes > 0, "buffered bytes must be delivered without blocking");
            firstChunkBytes = firstChunkBytes + readBytes;
        }
        assertEquals("hel", new String(firstChunk, StandardCharsets.UTF_8));

        byte[] secondChunk = new byte[10];
        int secondChunkBytes = 0;
        while (secondChunkBytes < 2) {
            int readBytes = inputStream.read(secondChunk, secondChunkBytes, 10 - secondChunkBytes);
            assertTrue(readBytes > 0, "remaining buffered bytes must be delivered without blocking");
            secondChunkBytes = secondChunkBytes + readBytes;
        }
        assertEquals("lo", new String(secondChunk, 0, 2, StandardCharsets.UTF_8));

        assertEquals(-1, inputStream.read(secondChunk, 0, 10));
    }

    @Test
    public void testReadByteArrayValidatesArguments() throws Exception {
        InterruptibleInputStreamModule inputStream = new InterruptibleInputStreamModule(new ByteArrayInputStream(new byte[0]));

        byte[] targetBuffer = new byte[4];

        assertThrows(NullPointerException.class, new org.junit.jupiter.api.function.Executable() {
            @Override
            public void execute() throws Exception {
                inputStream.read(null, 0, 1);
            }
        });

        assertThrows(IndexOutOfBoundsException.class, new org.junit.jupiter.api.function.Executable() {
            @Override
            public void execute() throws Exception {
                inputStream.read(targetBuffer, -1, 1);
            }
        });

        assertThrows(IndexOutOfBoundsException.class, new org.junit.jupiter.api.function.Executable() {
            @Override
            public void execute() throws Exception {
                inputStream.read(targetBuffer, 0, 5);
            }
        });

        assertEquals(0, inputStream.read(targetBuffer, 0, 0));
    }

    @Test
    public void testInterruptedReadThrowsInterruptedIOException() throws Exception {
        PipedInputStream pipedInput = new PipedInputStream();
        PipedOutputStream pipedOutput = new PipedOutputStream(pipedInput);

        InterruptibleInputStreamModule inputStream = new InterruptibleInputStreamModule(pipedInput);

        AtomicReference<Integer> readResult = new AtomicReference<>();
        AtomicReference<Throwable> readFailure = new AtomicReference<>();
        CountDownLatch readFinished = new CountDownLatch(1);

        Thread readThread = startRead(inputStream, readResult, readFailure, readFinished);

        // give the read call time to reach the blocking wait
        Thread.sleep(300);

        readThread.interrupt();

        assertTrue(readFinished.await(2, TimeUnit.SECONDS));
        assertNull(readResult.get());
        assertTrue(readFailure.get() instanceof InterruptedIOException);

        inputStream.close();
        pipedOutput.close();
        pipedInput.close();
    }

    @Test
    public void testClosedSessionDoesNotStealBytesFromSharedStream() throws Exception {
        PipedInputStream pipedInput = new PipedInputStream();
        PipedOutputStream pipedOutput = new PipedOutputStream(pipedInput);

        // TerminalModule.start() wraps the same underlying stream into a new
        // InterruptibleInputStreamModule on every start; both sessions share one
        // pump, so closing the first must not consume input for the second
        InterruptibleInputStreamModule firstSession = new InterruptibleInputStreamModule(pipedInput);
        InterruptibleInputStreamModule secondSession = new InterruptibleInputStreamModule(pipedInput);

        AtomicReference<Integer> firstReadResult = new AtomicReference<>();
        AtomicReference<Throwable> firstReadFailure = new AtomicReference<>();
        CountDownLatch firstReadFinished = new CountDownLatch(1);

        startRead(firstSession, firstReadResult, firstReadFailure, firstReadFinished);

        // give the read call time to reach the blocking wait, then close the
        // session while its reader pump is parked on the shared stream
        Thread.sleep(300);
        firstSession.close();

        assertTrue(firstReadFinished.await(2, TimeUnit.SECONDS));
        assertNull(firstReadFailure.get());
        assertEquals(-1, firstReadResult.get());

        pipedOutput.write("XY".getBytes(StandardCharsets.UTF_8));
        pipedOutput.flush();

        AtomicReference<Integer> secondReadResult = new AtomicReference<>();
        AtomicReference<Throwable> secondReadFailure = new AtomicReference<>();
        CountDownLatch secondReadFinished = new CountDownLatch(1);

        startRead(secondSession, secondReadResult, secondReadFailure, secondReadFinished);

        assertTrue(secondReadFinished.await(2, TimeUnit.SECONDS));
        assertNull(secondReadFailure.get());
        assertEquals('X', secondReadResult.get());
        assertEquals('Y', secondSession.read());

        firstSession.close();
        secondSession.close();
        pipedOutput.close();
        pipedInput.close();
    }

    @Test
    public void testReopenClearsStoredFailureAndDeliversBufferedBytes() throws Exception {
        InterruptibleInputStreamModule inputStream = new InterruptibleInputStreamModule(new FailThenDataInputStream());

        // the pump fails on the first underlying read and stores the failure
        assertThrows(IOException.class, new org.junit.jupiter.api.function.Executable() {
            @Override
            public void execute() throws Exception {
                inputStream.read();
            }
        });

        // reopen re-arms the session: the stored failure is cleared and a new
        // pump reads the remaining bytes instead of the stream staying bricked
        inputStream.reopen();

        assertEquals('h', inputStream.read());
        assertEquals('i', inputStream.read());
        assertEquals(-1, inputStream.read());
    }

    @Test
    public void testReopenAfterEndOfStreamKeepsReturningMinusOne() throws Exception {
        InterruptibleInputStreamModule inputStream = new InterruptibleInputStreamModule(new ByteArrayInputStream("ab".getBytes(StandardCharsets.UTF_8)));

        assertEquals('a', inputStream.read());
        assertEquals('b', inputStream.read());
        assertEquals(-1, inputStream.read());

        inputStream.reopen();

        AtomicReference<Integer> readResult = new AtomicReference<>();
        AtomicReference<Throwable> readFailure = new AtomicReference<>();
        CountDownLatch readFinished = new CountDownLatch(1);

        startRead(inputStream, readResult, readFailure, readFinished);

        // the restarted pump detects the underlying EOF again instead of
        // leaving the consumer waiting on cleared flags forever
        assertTrue(readFinished.await(2, TimeUnit.SECONDS));
        assertNull(readFailure.get());
        assertEquals(-1, readResult.get());
    }

    @Test
    public void testDeadStreamStateIsEvictedFromSharedStates() throws Exception {
        PipedInputStream pipedInput = new PipedInputStream();
        PipedOutputStream pipedOutput = new PipedOutputStream(pipedInput);

        InterruptibleInputStreamModule inputStream = new InterruptibleInputStreamModule(pipedInput);

        // drive the shared pump to EOF so the state is marked dead
        pipedOutput.write("x".getBytes(StandardCharsets.UTF_8));
        pipedOutput.flush();
        pipedOutput.close();

        assertEquals('x', inputStream.read());
        assertEquals(-1, inputStream.read());

        // the dead entry must be evicted by the pump thread; the wrapper
        // itself keeps working because it holds its own STATE reference
        assertTrue(awaitSharedStateEviction(pipedInput, 2000));

        inputStream.reopen();
        assertEquals(-1, inputStream.read());

        inputStream.close();
        pipedInput.close();
    }

    @Test
    public void testSharedStatesDoNotGrowAcrossOpenCloseCycles() throws Exception {
        int baselineSize = fetchSharedStates().size();

        for (int cycle = 0; cycle < 20; cycle++) {
            InputStream source = new ByteArrayInputStream("cycle".getBytes(StandardCharsets.UTF_8));
            InterruptibleInputStreamModule inputStream = new InterruptibleInputStreamModule(source);

            while (inputStream.read() != -1) {

            }

            inputStream.close();
        }

        // pump threads reach EOF asynchronously; wait until every dead entry
        // created by the cycles is evicted, then the map must not have grown
        long deadline = System.currentTimeMillis() + 5000;
        while (System.currentTimeMillis() < deadline && fetchSharedStates().size() > baselineSize)
            Thread.sleep(20);

        assertTrue(fetchSharedStates().size() <= baselineSize);
    }

    // SUPPORT STREAMS
    // fails the first read() call, then serves "hi" and EOF so a reopened
    // session can prove the stored failure was cleared and a new pump started
    private static class FailThenDataInputStream extends InputStream {

        private final byte[] DATA = "hi".getBytes(StandardCharsets.UTF_8);

        private int position;
        private boolean failed;

        FailThenDataInputStream() {
            this.position = 0;
            this.failed = false;
        }

        @Override
        public int read() throws IOException {
            if (!failed) {
                failed = true;
                throw new IOException("Simulated input read failure.");
            }

            if (position >= DATA.length)
                return -1;

            return DATA[position++] & 0xFF;
        }

        @Override
        public int available() {
            return DATA.length - position;
        }
    }
}
