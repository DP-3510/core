package io.github.dp3510.core.terminal.tools;
// java
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// available() cannot distinguish "no data yet" from the underlying stream EOF,
// so a dedicated reader thread performs the blocking read() and pushes bytes
// into a bounded buffer; consumers poll the buffer so close() and EOF both
// surface as -1 without hanging.
//
// the underlying stream is shared between terminal sessions (TerminalModule.start()
// wraps it anew on every start and ConsoleControllerModule candidates are discarded
// unread), so the pump thread and the byte buffer are shared per underlying
// stream through SHARED_STATES: exactly one thread ever consumes the source,
// which makes cross-session byte theft impossible. A session only owns its
// closed flag; close() ends that session's reads with -1 while the shared
// pump keeps the buffered bytes available for the next session or reopen()
public class InterruptibleInputStreamModule extends InputStream {

    // VARIABLES
    private static final int BYTE_BUFFER_CAPACITY = 8192;
    private static final long INPUT_POLL_INTERVAL_MS = 50;
    private static final Map<InputStream, SharedInputState> SHARED_STATES = Collections.synchronizedMap(new IdentityHashMap<InputStream, SharedInputState>());

    private final SharedInputState STATE;
    private final InputStream INPUT_STREAM;

    private volatile boolean closed;

    // CONSTRUCTORS
    public InterruptibleInputStreamModule(
        InputStream inputStream
    ) {
        this.STATE = fetchOrCreateState(inputStream);
        this.INPUT_STREAM = inputStream;

        this.closed = false;
    }

    // READ
    @Override
    public int read() throws IOException {
        synchronized (STATE.LOCK) {
            if (!closed)
                ensurePumpStarted();

            while (STATE.bufferSize < 1 && !STATE.endOfStream && STATE.readFailure == null && !closed)
                waitForInput();

            if (closed)
                return -1;

            // buffered bytes are delivered before a stored failure or EOF
            if (STATE.bufferSize > 0) {
                int inputByte = STATE.BYTE_BUFFER[STATE.bufferHead] & 0xFF;
                STATE.bufferHead = (STATE.bufferHead + 1) % STATE.BYTE_BUFFER.length;
                STATE.bufferSize = STATE.bufferSize - 1;

                STATE.LOCK.notifyAll();

                return inputByte;
            }

            if (STATE.readFailure != null)
                throw STATE.readFailure;

            return -1;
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
        synchronized (STATE.LOCK) {
            while (readBytesCount < length && STATE.bufferSize > 0) {
                targetBuffer[offset + readBytesCount] = STATE.BYTE_BUFFER[STATE.bufferHead];
                STATE.bufferHead = (STATE.bufferHead + 1) % STATE.BYTE_BUFFER.length;
                STATE.bufferSize = STATE.bufferSize - 1;
                readBytesCount++;
            }

            STATE.LOCK.notifyAll();
        }

        return readBytesCount;
    }

    @Override
    public int available() throws IOException {
        int bufferedBytes;

        synchronized (STATE.LOCK) {
            if (!closed)
                ensurePumpStarted();

            bufferedBytes = STATE.bufferSize;
        }

        // buffered bytes plus whatever the shared source can still deliver
        // without blocking restores the pre-rewrite semantics on top of the
        // pump buffer, so escape-sequence and multibyte helpers do not race
        // the reader thread.
        //
        // EXCEPTION — BufferedInputStream: its read()/available() methods
        // are synchronized on the stream itself, and the pump's reader
        // thread parks inside fill() HOLDING that monitor for the whole
        // blocking native read. A terminal-thread available() call would
        // then wait on the monitor indefinitely — input appears dead and
        // command dispatch (including $ terminate) never runs. For that
        // stream type the pump ring is the honest answer: the reader
        // drains the stream's own buffer into the ring continuously, so
        // under-reporting is bounded to pump latency, never a hang.
        int underlying = INPUT_STREAM instanceof java.io.BufferedInputStream
            ? 0
            : INPUT_STREAM.available();

        return bufferedBytes + underlying;
    }

    // the underlying stream is shared and must survive stop/start cycles, so
    // close only ends this reading session; the blocked read wakes and returns -1
    @Override
    public void close() {
        synchronized (STATE.LOCK) {
            closed = true;
            STATE.LOCK.notifyAll();
        }
    }

    // c-05 masked-lane wake support: true when this session's reads
    // would return -1 immediately — the session was closed, the shared
    // source hit EOF, or a read failure is stored. Lets the terminal's
    // parked-input poll distinguish "no input yet" from "input closed"
    // without performing a blocking read
    public boolean isEnded() {
        synchronized (STATE.LOCK) {
            return closed || STATE.endOfStream || STATE.readFailure != null;
        }
    }

    // P2 terminal input gate: appends externally submitted bytes to the
    // SAME shared pump ring the underlying stream feeds, so gate input
    // is indistinguishable from stdin bytes downstream — one atomic
    // append per call under STATE.LOCK. FAIL-FAST: the call is rejected
    // when this session is closed or when bufferSize+length would
    // exceed BYTE_BUFFER_CAPACITY (the pump's own backpressure wait is
    // not applied to foreign submissions — the gate requeues instead).
    // Bytes appended after end-of-stream are still delivered: read()
    // serves buffered bytes before reporting -1
    public ProcessingResult<Boolean> injectInputBytes(
        byte[] bytes,
        int offset,
        int length
    ) {
        try {
            if (bytes == null)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Variable [bytes] is null.");

            if (offset < 0 || length < 0 || length > bytes.length - offset)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Invalid injected input offset or length.");

            if (length == 0)
                return ProcessingResult.success(LogStatus.INFO,
                    "No terminal input bytes were injected.", true);

            boolean injected = false;
            synchronized (STATE.LOCK) {
                if (closed) {
                    // session closed — the gate keeps the line queued
                    // rather than silently dropping it
                }
                else if (STATE.bufferSize + length > STATE.BYTE_BUFFER.length) {
                    // capacity bound — fail-fast, never block the caller
                }
                else {
                    for (int i = 0; i < length; i++) {
                        int bufferIndex =
                            (STATE.bufferHead + STATE.bufferSize + i) % STATE.BYTE_BUFFER.length;
                        STATE.BYTE_BUFFER[bufferIndex] = bytes[offset + i];
                    }
                    STATE.bufferSize = STATE.bufferSize + length;
                    STATE.LOCK.notifyAll();
                    injected = true;
                }
            }

            if (!injected)
                return ProcessingResult.errorWithoutOutput(LogStatus.WARNING,
                    "Terminal input bytes were not injected: the input session is closed or the buffer is full.");

            return ProcessingResult.success(LogStatus.INFO,
                "Terminal input bytes were injected.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while injecting terminal input bytes.", e);
        }
    }

    // c-05 masked-lane wake support: true when the shared pump buffer
    // already holds a complete '\n'-terminated line. Bytes still sitting
    // in the OS pipe are drained into the ring by the pump thread
    // eagerly, so a false here self-corrects on the next poll — it only
    // delays readiness by one poll interval, never loses input
    public boolean hasCompleteLine() {
        synchronized (STATE.LOCK) {
            for (int i = 0; i < STATE.bufferSize; i++) {
                int bufferIndex = (STATE.bufferHead + i) % STATE.BYTE_BUFFER.length;
                if (STATE.BYTE_BUFFER[bufferIndex] == '\n')
                    return true;
            }

            return false;
        }
    }

    // P2 terminal input gate support: true when the pump ring holds
    // bytes AFTER the last '\n' — an operator line typed but not yet
    // submitted. The gate refuses to inject in that state because ring
    // append is FIFO: injected bytes would merge into the partial line
    // ("abc" + "cmd\n" -> "abccmd\n"). Bytes still inside the OS pipe
    // are invisible to this scan — the pump drains them eagerly, so the
    // residual window is sub-poll-interval (documented on
    // TerminalInputGateModule)
    public boolean hasPartialLine() {
        synchronized (STATE.LOCK) {
            int lastNewlineIndex = -1;
            for (int i = 0; i < STATE.bufferSize; i++) {
                int bufferIndex = (STATE.bufferHead + i) % STATE.BYTE_BUFFER.length;
                if (STATE.BYTE_BUFFER[bufferIndex] == '\n')
                    lastNewlineIndex = i;
            }

            return lastNewlineIndex < STATE.bufferSize - 1;
        }
    }

    // IMPL
    public void reopen() {
        synchronized (STATE.LOCK) {
            closed = false;

            // re-arm the session: terminal flags belong to the shared pump
            // lifecycle, so a dead pump is restarted and EOF or a stored
            // failure is detected again instead of bricking the stream
            STATE.endOfStream = false;
            STATE.readFailure = null;
            ensurePumpStarted();
        }
    }

    // TOOLS
    private static SharedInputState fetchOrCreateState(
        InputStream inputStream
    ) {
        synchronized (SHARED_STATES) {
            SharedInputState state = SHARED_STATES.get(inputStream);

            if (state == null) {
                state = new SharedInputState(inputStream);
                SHARED_STATES.put(inputStream, state);
            }

            return state;
        }
    }

    // must be called under STATE.LOCK; a live pump is reused so wrappers of
    // the same underlying stream never create a second consumer of the source
    private void ensurePumpStarted() {
        if (STATE.pumpThread != null)
            return;

        STATE.pumpThread = new Thread(new Runnable() {
            @Override
            public void run() {
                readInput();
            }
        });
        STATE.pumpThread.setName("interruptible-input-reader");
        STATE.pumpThread.setDaemon(true);
        STATE.pumpThread.start();
    }

    // the pump thread owns the blocking call on the shared underlying stream;
    // it is not bound to any session closed flag because the state is shared,
    // so it exits only on stream EOF or a read failure
    private void readInput() {
        try {
            while (true) {
                int inputByte = STATE.INPUT_STREAM.read();

                if (inputByte == -1) {
                    markEndOfStreamReached();
                    return;
                }

                appendReadByte((byte) inputByte);
            }
        }
        catch (Exception e) {
            storeReadFailure(e);
        }
    }

    private void appendReadByte(
        byte inputByte
    ) throws InterruptedIOException {
        synchronized (STATE.LOCK) {
            while (STATE.bufferSize == STATE.BYTE_BUFFER.length)
                waitForInput();

            int bufferTail = (STATE.bufferHead + STATE.bufferSize) % STATE.BYTE_BUFFER.length;
            STATE.BYTE_BUFFER[bufferTail] = inputByte;
            STATE.bufferSize = STATE.bufferSize + 1;

            STATE.LOCK.notifyAll();
        }
    }

    private void markEndOfStreamReached() {
        synchronized (STATE.LOCK) {
            STATE.endOfStream = true;
            STATE.pumpThread = null;
            STATE.LOCK.notifyAll();
        }

        evictDeadState();
    }

    private void storeReadFailure(
        Exception failure
    ) {
        try {
            IOException storedFailure;

            if (failure instanceof IOException)
                storedFailure = (IOException) failure;
            else {
                storedFailure = new IOException("Terminal input reading failed.");
                storedFailure.initCause(failure);
            }

            synchronized (STATE.LOCK) {
                STATE.readFailure = storedFailure;
                STATE.pumpThread = null;
                STATE.LOCK.notifyAll();
            }

            evictDeadState();
        }
        catch (Exception e) {

        }
    }

    // a dead pump (EOF or stored failure) leaves its state unreachable for
    // new wrappers, so the entry is evicted to keep SHARED_STATES bounded;
    // existing wrappers keep their STATE reference and reopen() still
    // re-arms them, while the value check never evicts a newer state that a
    // concurrent wrapper may have registered for the same source
    private void evictDeadState() {
        SHARED_STATES.remove(INPUT_STREAM, STATE);
    }

    private void waitForInput() throws InterruptedIOException {
        try {
            STATE.LOCK.wait(INPUT_POLL_INTERVAL_MS);
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();

            InterruptedIOException interruptedIOException = new InterruptedIOException("Terminal input reading was interrupted.");
            interruptedIOException.initCause(e);
            throw interruptedIOException;
        }
    }

    // SHARED STATE
    private static class SharedInputState {

        // VARIABLES
        final Object LOCK;
        final InputStream INPUT_STREAM;
        final byte[] BYTE_BUFFER;
        Thread pumpThread;

        int bufferHead;
        int bufferSize;
        boolean endOfStream;
        IOException readFailure;

        // CONSTRUCTORS
        SharedInputState(
            InputStream inputStream
        ) {
            this.LOCK = new Object();
            this.INPUT_STREAM = inputStream;
            this.BYTE_BUFFER = new byte[BYTE_BUFFER_CAPACITY];

            this.pumpThread = null;

            this.bufferHead = 0;
            this.bufferSize = 0;
            this.endOfStream = false;
            this.readFailure = null;
        }
    }
}
