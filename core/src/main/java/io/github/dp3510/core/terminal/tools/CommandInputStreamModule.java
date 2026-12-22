package io.github.dp3510.core.terminal.tools;
// java
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedList;
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class CommandInputStreamModule extends InputStream {

    // VARIABLES
    private static final int MAX_PENDING_LINES = 1000;

    private final Object INPUT_LOCK;
    private final LinkedList<byte[]> PENDING_LINES;

    private byte[] currentLine;
    private int currentLinePosition;
    private boolean closed;

    // CONSTRUCTORS
    public CommandInputStreamModule(
        
    ) {
        this.INPUT_LOCK = new Object();
        this.PENDING_LINES = new LinkedList<>();

        this.currentLine = new byte[0];
        this.currentLinePosition = 0;
        this.closed = false;
    }

    // READ
    @Override
    public int read() throws IOException {
        synchronized (INPUT_LOCK) {
            while (currentLinePosition >= currentLine.length) {
                if (!PENDING_LINES.isEmpty()) {
                    currentLine = PENDING_LINES.removeFirst();
                    currentLinePosition = 0;
                    continue;
                }

                if (closed)
                    return -1;

                waitForInput();
            }

            return currentLine[currentLinePosition++] & 0xFF;
        }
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
        synchronized (INPUT_LOCK) {
            while (readBytesCount < length) {
                if (currentLinePosition >= currentLine.length) {
                    if (PENDING_LINES.isEmpty())
                        break;

                    currentLine = PENDING_LINES.removeFirst();
                    currentLinePosition = 0;
                }

                int bytesToCopy = Math.min(length - readBytesCount, currentLine.length - currentLinePosition);
                System.arraycopy(currentLine, currentLinePosition, targetBuffer, offset + readBytesCount, bytesToCopy);

                currentLinePosition = currentLinePosition + bytesToCopy;
                readBytesCount = readBytesCount + bytesToCopy;
            }
        }

        return readBytesCount;
    }

    @Override
    public int available() throws IOException {
        synchronized (INPUT_LOCK) {
            int availableBytes = currentLine.length - currentLinePosition;

            for (int i = 0; i < PENDING_LINES.size(); i++) {
                availableBytes = availableBytes + PENDING_LINES.get(i).length;
            }

            return availableBytes;
        }
    }

    @Override
    public void close() {
        synchronized (INPUT_LOCK) {
            closed = true;
            INPUT_LOCK.notifyAll();
        }
    }

    // IMPL
    public ProcessingResult<Boolean> writeLine(
        String line
    ) {
        try {
            if (line == null)
                return ProcessingResult.error(LogStatus.ERROR, "Variable [terminal command input line] is null.");

            // T-0002 / conc-M2: only the queue mutation runs inside
            // INPUT_LOCK — ProcessingResult construction performs log
            // I/O (OUTPUT_LOCK → sinks) and must never happen while
            // readers are parked in wait() on this monitor
            boolean rejectedClosed = false;
            boolean rejectedLimit = false;

            synchronized (INPUT_LOCK) {
                if (closed) {
                    rejectedClosed = true;
                }
                else if (PENDING_LINES.size() >= MAX_PENDING_LINES) {
                    rejectedLimit = true;
                }
                else {
                    PENDING_LINES.add((line + "\n").getBytes(StandardCharsets.UTF_8));
                    INPUT_LOCK.notifyAll();
                }
            }

            if (rejectedClosed)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot write terminal command input because the input stream is closed.");

            if (rejectedLimit)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot write terminal command input because pending input limit [" + MAX_PENDING_LINES + "] was reached.");

            return ProcessingResult.success(LogStatus.INFO, "Terminal command input line was queued.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while writing terminal command input.", e);
        }
    }

    // OTHER
    public void clear() {
        try {
            synchronized (INPUT_LOCK) {
                PENDING_LINES.clear();
                currentLine = new byte[0];
                currentLinePosition = 0;
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while clearing terminal command input.", e);
        }
    }

    // TOOLS
    private void waitForInput() throws InterruptedIOException {
        try {
            INPUT_LOCK.wait();
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();

            InterruptedIOException interruptedIOException = new InterruptedIOException("Terminal command input reading was interrupted.");
            interruptedIOException.initCause(e);
            throw interruptedIOException;
        }
    }
}
