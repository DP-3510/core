package io.github.dp3510.core.terminal.tools;
// java
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
// mvn
// own

public class InterruptibleInputStream extends InputStream {

    // VARIABLES
    private static final long INPUT_POLL_INTERVAL_MS = 50;

    private final Object INPUT_LOCK;
    private final InputStream INPUT_STREAM;

    private volatile boolean closed;

    // CONSTRUCTORS
    public InterruptibleInputStream(
        InputStream inputStream
    ) {
        this.INPUT_LOCK = new Object();
        this.INPUT_STREAM = inputStream;

        this.closed = false;
    }

    // READ
    @Override
    public int read() throws IOException {
        synchronized (INPUT_LOCK) {
            while (!closed && INPUT_STREAM.available() < 1)
                waitForInput();

            if (closed)
                return -1;
        }

        return INPUT_STREAM.read();
    }

    @Override
    public int read(
        byte[] targetBuffer,
        int offset,
        int length
    ) throws IOException {
        if (targetBuffer == null)
            throw new NullPointerException("targetBuffer");

        if (offset < 0 || length < 0 || length > targetBuffer.length - offset)
            throw new IndexOutOfBoundsException("Invalid target buffer offset or length.");

        if (length == 0)
            return 0;

        int firstByte = read();
        if (firstByte == -1)
            return -1;

        targetBuffer[offset] = (byte) firstByte;

        int readBytesCount = 1;
        while (readBytesCount < length && INPUT_STREAM.available() > 0) {
            targetBuffer[offset + readBytesCount] = (byte) INPUT_STREAM.read();
            readBytesCount++;
        }

        return readBytesCount;
    }

    @Override
    public int available() throws IOException {
        return INPUT_STREAM.available();
    }

    // the underlying stream is shared and must survive stop/start cycles, so
    // close only ends this reading session; the blocked read wakes and returns -1
    @Override
    public void close() {
        synchronized (INPUT_LOCK) {
            closed = true;
            INPUT_LOCK.notifyAll();
        }
    }

    // IMPL
    public void reopen() {
        synchronized (INPUT_LOCK) {
            closed = false;
        }
    }

    // TOOLS
    private void waitForInput() throws InterruptedIOException {
        try {
            INPUT_LOCK.wait(INPUT_POLL_INTERVAL_MS);
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();

            InterruptedIOException interruptedIOException = new InterruptedIOException("Terminal input reading was interrupted.");
            interruptedIOException.initCause(e);
            throw interruptedIOException;
        }
    }
}
