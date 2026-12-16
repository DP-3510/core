package io.github.dp3510.core.fault.http;
// java
import java.io.IOException;
import java.io.InputStream;
// mvn
// own

// mat-09a fault-injection harness — InputStream whose reads always fail
// with the given IOException, simulating a mid-body network failure
// inside the body-reader thread. Extracted from
// NetworkRequestFailureClassificationTest.
public class FailingInputStream extends InputStream {

    // VARIABLES
    private final IOException FAILURE;

    // CONSTRUCTORS
    public FailingInputStream(
        IOException failure
    ) {
        this.FAILURE = failure;
    }

    // InputStream
    @Override
    public int read() throws IOException {
        throw this.FAILURE;
    }

    @Override
    public int read(
        byte[] buffer,
        int offset,
        int length
    ) throws IOException {
        throw this.FAILURE;
    }

    @Override
    public void close() {
    }
}
