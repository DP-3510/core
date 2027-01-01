package io.github.dp3510.core.interfaces.terminal;
// java
import java.util.Arrays;

/**
 * Immutable terminal output event delivered to
 * {@link LxTerminalOutputObserverInt} observers by the terminal session
 * output tap ({@code TerminalSessionTapModule}).
 *
 * <p>The payload is a byte-exact copy of what the console sink received —
 * prompt bytes, typed echo, command output, approval prompts, ANSI editor
 * redraw sequences and {@code System.err} content included, in the exact
 * byte order and chunking the tap observed (chunks are capped at the tap
 * chunk size; a single logical write may arrive as several consecutive
 * events). No sanitization, decoding or reformatting is applied — a UI
 * frontend reconstructs the terminal stream from these raw bytes.</p>
 *
 * <p>{@code droppedBeforeThis} is the number of output chunks the bounded
 * tap queue had already dropped (drop-oldest overflow policy) before this
 * event was enqueued; a non-zero value means earlier bytes were lost and
 * the stream has a gap the consumer must surface honestly.</p>
 */
public final class TerminalOutputEvent {

    // VARIABLES
    private final long sequence;
    private final boolean errorStream;
    private final byte[] bytes;
    private final long droppedBeforeThis;

    // CONSTRUCTORS
    public TerminalOutputEvent(
        long sequence,
        boolean errorStream,
        byte[] bytes,
        long droppedBeforeThis
    ) {
        this.sequence = sequence;
        this.errorStream = errorStream;
        // defensive copy: the caller's array may be a reused write buffer
        this.bytes = bytes == null ? new byte[0] : bytes.clone();
        this.droppedBeforeThis = droppedBeforeThis;
    }

    // GETTERS & SETTERS
    /**
     * @return monotonically increasing sequence number assigned at enqueue
     *         time; ordering is meaningful per tap installation, concurrent
     *         producers may interleave
     */
    public long fetchSequence() { return this.sequence; }

    /**
     * @return {@code true} when the bytes were written to the tapped
     *         {@code System.err} stream, {@code false} for {@code System.out}
     */
    public boolean fetchErrorStream() { return this.errorStream; }

    /**
     * @return defensive copy of the tapped bytes — never {@code null},
     *         possibly empty
     */
    public byte[] fetchBytes() { return this.bytes.clone(); }

    /**
     * @return number of tap chunks dropped by the bounded queue before this
     *         event was enqueued (0 when the stream is gap-free so far)
     */
    public long fetchDroppedBeforeThis() { return this.droppedBeforeThis; }

    // IMPL
    @Override
    public String toString() {
        return "TerminalOutputEvent[sequence=" + this.sequence
            + ", errorStream=" + this.errorStream
            + ", bytes=" + this.bytes.length
            + ", droppedBeforeThis=" + this.droppedBeforeThis + "]";
    }

    @Override
    public boolean equals(
        Object other
    ) {
        if (this == other)
            return true;

        if (!(other instanceof TerminalOutputEvent))
            return false;

        TerminalOutputEvent otherEvent = (TerminalOutputEvent) other;
        return this.sequence == otherEvent.sequence
            && this.errorStream == otherEvent.errorStream
            && this.droppedBeforeThis == otherEvent.droppedBeforeThis
            && Arrays.equals(this.bytes, otherEvent.bytes);
    }

    @Override
    public int hashCode() {
        int result = Long.hashCode(this.sequence);
        result = 31 * result + (this.errorStream ? 1 : 0);
        result = 31 * result + Arrays.hashCode(this.bytes);
        result = 31 * result + Long.hashCode(this.droppedBeforeThis);
        return result;
    }
}
