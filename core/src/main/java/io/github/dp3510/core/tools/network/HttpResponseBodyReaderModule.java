package io.github.dp3510.core.tools.network;
// java
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
// mvn
// own
import io.github.dp3510.core.modules.ClientsModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class HttpResponseBodyReaderModule implements Runnable {

    // VARIABLES
    private InputStream bodyStream;
    private long maxBodyBytes;
    private volatile long readBytes;
    private volatile boolean success;
    private volatile boolean sizeLimitExceeded;
    private volatile byte[] body;
    private volatile Exception exception;

    // CONSTRUCTORS
    public HttpResponseBodyReaderModule(
        InputStream bodyStream
    ) {
        this(bodyStream, ClientsModule.DEFAULT_HTTP_RESPONSE_MAX_BODY_BYTES);
    }

    public HttpResponseBodyReaderModule(
        InputStream bodyStream,
        long maxBodyBytes
    ) {
        this.bodyStream = bodyStream;
        this.maxBodyBytes = maxBodyBytes > 0 ? maxBodyBytes : ClientsModule.DEFAULT_HTTP_RESPONSE_MAX_BODY_BYTES;
        this.readBytes = 0;
        this.success = false;
        this.sizeLimitExceeded = false;
        this.body = null;
        this.exception = null;
    }

    // GETTERS
    public long getReadBytes() { return this.readBytes; }
    public boolean getSuccess() { return this.success; }
    public boolean getSizeLimitExceeded() { return this.sizeLimitExceeded; }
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
                readBytes = readBytes + currentReadBytes;

                // the cap is enforced inside the read loop so a fast peer cannot
                // grow the buffer past the limit within a single stall window;
                // the finally block still closes the stream on this early return
                if (readBytes > this.maxBodyBytes) {
                    this.sizeLimitExceeded = true;
                    this.success = false;
                    this.exception = new IOException("The response body exceeded the maximum allowed size of [" + this.maxBodyBytes + "] bytes.");
                    return;
                }

                outputStream.write(buffer, 0, currentReadBytes);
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
