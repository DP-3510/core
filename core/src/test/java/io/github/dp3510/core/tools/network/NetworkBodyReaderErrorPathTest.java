package io.github.dp3510.core.tools.network;
// java
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
// mvn
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.fault.http.ScriptedHttpClient;
import io.github.dp3510.core.fault.http.StubHttpResponse;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

import static org.junit.jupiter.api.Assertions.*;

// mat-09d leg 5 — Error-path probes at the response body-reader seam.
// HttpResponseBodyReaderModule.run() catches IOException and
// RuntimeException only; an Error thrown by InputStream.read escapes
// run() itself (ki-16 theme). Two legs pin the CURRENT contract:
//   A — direct: run() propagates the Error; the exception/flag fields
//       stay untouched (the Error is never captured into `exception`),
//       and the finally block still closes the stream.
//   B — through NetworkRequestSenderModule.trySend: the Error kills the
//       daemon reader thread silently; the join loop observes a dead
//       thread with success=false and exception=null, so the request
//       fails at [body-read] via classifyFailure's null-throwable leg —
//       the caller gets an "unclassifiable" failure, never the Error.
public class NetworkBodyReaderErrorPathTest {

    @BeforeEach
    public void resetBudget() {
        HttpResponseBodyBudgetModule.getInstance().resetForTests();
    }

    @AfterEach
    public void cleanBudget() {
        HttpResponseBodyBudgetModule.getInstance().resetForTests();
    }

    // DIRECT — the Error escapes run() on the calling thread; nothing is
    // captured into the reader's exception field and the stream is still
    // closed by the finally block
    @Test
    public void testReaderRunPropagatesStreamErrorWithoutCapturingIt() {
        ErrorThrowingBodyStream bodyStream = new ErrorThrowingBodyStream();
        HttpResponseBodyReaderModule reader = new HttpResponseBodyReaderModule(bodyStream, 1024, 4096);

        StackOverflowError thrown = null;
        try {
            reader.run();
        }
        catch (StackOverflowError e) {
            thrown = e;
        }

        assertNotNull(thrown, "run() must propagate the stream Error — it is not caught by the IOException/RuntimeException handlers");
        assertEquals("body-read-error", thrown.getMessage());

        assertFalse(reader.getSuccess(), "a dead reader must never report success");
        assertNull(reader.getException(), "the Error must not be captured into the exception field");
        assertFalse(reader.getSizeLimitExceeded());
        assertFalse(reader.getAggregateBudgetExceeded());
        assertEquals(0L, reader.getReadBytes(), "no bytes were read before the Error");
        assertTrue(bodyStream.isClosed(), "the finally block must still close the stream on the Error path");
    }

    // THROUGH THE SENDER — the Error kills the daemon reader thread; the
    // sender's join loop breaks on !isAlive, sees success=false with a
    // null exception and classifyFailure reports the null-throwable leg.
    // The Error itself never reaches the caller thread.
    @Test
    public void testSendWithErrorThrowingBodyFailsAtBodyReadStage() {
        ErrorThrowingBodyStream bodyStream = new ErrorThrowingBodyStream();
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1/")).GET().build();
        NetworkRequestSenderModule sender = new NetworkRequestSenderModule(
            ScriptedHttpClient.responding(new StubHttpResponse(bodyStream)), 1, 0);

        ProcessingResult<HttpResponse<InputStream>> sendResult = sender.trySend(
            request, HttpResponse.BodyHandlers.ofInputStream(), 5000);

        assertFalse(sendResult.getSuccess(), "the request must fail when the body reader dies on an Error");
        String message = sendResult.getMessage();
        assertNotNull(message);
        // the null-throwable classify leg carries no stage tag in its
        // message — the [body-read] stage lives on the AttemptOutcome,
        // not in this consolidated text
        assertTrue(message.contains("The response body stream could not be read"), "the failure must come from the body-read stage, got [" + message + "]");
        assertTrue(message.contains("throwable] is null"),
            "the dead reader leaves exception=null so classifyFailure reports the null leg, got [" + message + "]");
        assertTrue(bodyStream.isClosed(), "the reader's finally block must close the stream even on the Error path");
    }

    // InputStream whose read throws a fixed Error — the mat-09d probe for
    // the catch (IOException | RuntimeException)-only reader contract
    private static class ErrorThrowingBodyStream extends InputStream {

        private final StackOverflowError FAILURE = new StackOverflowError("body-read-error");
        private boolean closed;

        @Override
        public int read() {
            throw this.FAILURE;
        }

        @Override
        public int read(
            byte[] buffer,
            int offset,
            int length
        ) {
            throw this.FAILURE;
        }

        @Override
        public void close() {
            this.closed = true;
        }

        public boolean isClosed() {
            return this.closed;
        }
    }
}
