package io.github.dp3510.core.fault.http;
// java
import java.io.IOException;
import java.io.InputStream;
// mvn
// own

// mat-09a fault-injection harness — InputStream that blocks without
// yielding bytes until closed (or interrupted), simulating a stalled
// response body for the body-stall guard. Extracted from
// NetworkRequestFailureClassificationTest.
public class StalledInputStream extends InputStream {

    // VARIABLES
    private volatile boolean closed;

    // InputStream
    @Override
    public int read() throws IOException {
        return read(new byte[1], 0, 1);
    }

    @Override
    public int read(
        byte[] buffer,
        int offset,
        int length
    ) throws IOException {
        while (!this.closed) {
            try {
                Thread.sleep(50);
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return -1;
            }
        }

        return -1;
    }

    @Override
    public void close() {
        this.closed = true;
    }
}
