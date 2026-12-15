package io.github.dp3510.core.tools.network;
// java
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class HttpResponseBodyReaderModule implements Runnable {

    // VARIABLES
    private InputStream bodyStream;
    private volatile long readBytes;
    private volatile boolean success;
    private volatile byte[] body;
    private volatile Exception exception;

    // CONSTRUCTORS
    public HttpResponseBodyReaderModule(
        InputStream bodyStream
    ) {
        this.bodyStream = bodyStream;
        this.readBytes = 0;
        this.success = false;
        this.body = null;
        this.exception = null;
    }

    // GETTERS
    public long getReadBytes() { return this.readBytes; }
    public boolean getSuccess() { return this.success; }
    public byte[] getBody() { return this.body; }
    public Exception getException() { return this.exception; }

    // OTHER
    @Override
    public void run() {
        try {
            ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];

            int currentReadBytes;
            while ((currentReadBytes = bodyStream.read(buffer)) != -1) {
                outputStream.write(buffer, 0, currentReadBytes);
                readBytes = readBytes + currentReadBytes;
            }

            body = outputStream.toByteArray();
            success = true;
        }
        catch (IOException e) {
            exception = e;
            success = false;
        }
        catch (RuntimeException e) {
            exception = e;
            success = false;
        }
        finally {
            close();
        }
    }

    public void close() {
        try {
            if (bodyStream != null)
                bodyStream.close();
        }
        catch (IOException e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while closing HTTP response body stream.", e);
        }
        catch (RuntimeException e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while closing HTTP response body stream.", e);
        }
    }
}
