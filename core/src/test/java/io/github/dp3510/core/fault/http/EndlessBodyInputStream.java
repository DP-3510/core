package io.github.dp3510.core.fault.http;
// java
import java.io.InputStream;
// mvn
// own

// mat-09a fault-injection harness — InputStream that yields bytes
// forever until closed, simulating a peer streaming an unbounded
// response body for the size-cap guard. Extracted from
// NetworkRequestSenderModuleTest.
public class EndlessBodyInputStream extends InputStream {

    // VARIABLES
    private volatile boolean closed;

    // InputStream
    @Override
    public int read() {
        return this.closed ? -1 : 'a';
    }

    @Override
    public int read(
        byte[] buffer,
        int offset,
        int length
    ) {
        if (this.closed)
            return -1;

        int count = Math.min(length, 8192);
        for (int i = 0; i < count; i++)
            buffer[offset + i] = 'a';

        return count;
    }

    @Override
    public void close() {
        this.closed = true;
    }

    // STATE
    public boolean isClosed() {
        return this.closed;
    }
}
