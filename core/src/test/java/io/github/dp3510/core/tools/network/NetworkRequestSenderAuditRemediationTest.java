package io.github.dp3510.core.tools.network;
// java
import java.io.IOException;
import java.io.InputStream;
import java.net.ConnectException;
import java.net.SocketException;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.fault.http.ScriptedHttpClient;
import io.github.dp3510.core.fault.http.StubHttpResponse;
import io.github.dp3510.core.modules.ClientsModule;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// audit-remediation F-02 acceptance: BUG-002 idempotent-only retry by default
// with env opt-in for non-idempotent methods, BUG-004 bounded shared executor
// for streaming bodies, SEC-002 sanitized exception echo
public class NetworkRequestSenderAuditRemediationTest {

    private static final URI TEST_URI = URI.create("http://unit.test/");

    private final ClientsModule originalClientsModule = ModuleManager.getClientsModule();

    @AfterEach
    public void restoreRuntimeState() {
        ModuleManager.setClientsModule(this.originalClientsModule);
    }

    // TESTS
    // BUG-002: a POST is non-idempotent — repeating it could duplicate a
    // server-side effect, so the default policy collapses it to one attempt
    @Test
    public void testPostRequestIsNotRetriedByDefault() {
        ModuleManager.setClientsModule(auditClientsModule(0, 0, 0, 0, null, false, ClientsModule.DEFAULT_HTTP_BODY_READER_POOL_SIZE));

        HttpRequest request = postRequest();
        ScriptedHttpClient client = ScriptedHttpClient.alwaysFailing(new ConnectException("Connection refused"));
        NetworkRequestSenderModule sender = new NetworkRequestSenderModule(client, 3, 0);

        ProcessingResult<HttpResponse<String>> sendResult = sender.trySend(request, HttpResponse.BodyHandlers.ofString(), 1000);

        assertFalse(sendResult.getSuccess());
        assertEquals(1, client.sendCount(), "a non-idempotent POST must not be retried by default");
        assertTrue(sendResult.getMessage().contains("attempt [1/1]"), sendResult.getMessage());
        assertTrue(sendResult.getMessage().contains("No retry will follow"), sendResult.getMessage());
    }

    // BUG-002: HTTP_REQUESTS_RETRY_NON_IDEMPOTENT_METHODS opts back in — and a
    // provably pre-send failure ([connect]) is still retried for a POST
    @Test
    public void testPostRequestIsRetriedWhenOptInEnabled() {
        ModuleManager.setClientsModule(auditClientsModule(0, 0, 0, 0, null, true, ClientsModule.DEFAULT_HTTP_BODY_READER_POOL_SIZE));

        HttpRequest request = postRequest();
        ScriptedHttpClient client = ScriptedHttpClient.alwaysFailing(new ConnectException("Connection refused"));
        NetworkRequestSenderModule sender = new NetworkRequestSenderModule(client, 3, 0);

        ProcessingResult<HttpResponse<String>> sendResult = sender.trySend(request, HttpResponse.BodyHandlers.ofString(), 1000);

        assertFalse(sendResult.getSuccess());
        assertEquals(3, client.sendCount(), "an opted-in POST must retry pre-send failures until exhaustion");
        assertTrue(sendResult.getMessage().contains("attempt [3/3]"), sendResult.getMessage());
    }

    // BUG-002: even with the opt-in, an ambiguous failure ([unknown] stage —
    // the request may already have been delivered) is never retried for a
    // non-idempotent method
    @Test
    public void testPostRequestAmbiguousFailureIsNotRetriedEvenWhenOptInEnabled() {
        ModuleManager.setClientsModule(auditClientsModule(0, 0, 0, 0, null, true, ClientsModule.DEFAULT_HTTP_BODY_READER_POOL_SIZE));

        HttpRequest request = postRequest();
        ScriptedHttpClient client = ScriptedHttpClient.alwaysFailing(new SocketException("Connection reset"));
        NetworkRequestSenderModule sender = new NetworkRequestSenderModule(client, 3, 0);

        ProcessingResult<HttpResponse<String>> sendResult = sender.trySend(request, HttpResponse.BodyHandlers.ofString(), 1000);

        assertFalse(sendResult.getSuccess());
        assertEquals(1, client.sendCount(), "an ambiguous post-send failure must not be retried for a POST");
        assertTrue(sendResult.getMessage().contains("[unknown]"), sendResult.getMessage());
    }

    // BUG-002 control: idempotent GET keeps the full retry budget under the
    // same default (opt-in disabled) configuration
    @Test
    public void testGetRequestIsStillRetriedByDefault() {
        ModuleManager.setClientsModule(auditClientsModule(0, 0, 0, 0, null, false, ClientsModule.DEFAULT_HTTP_BODY_READER_POOL_SIZE));

        HttpRequest request = HttpRequest.newBuilder(TEST_URI).GET().build();
        ScriptedHttpClient client = ScriptedHttpClient.alwaysFailing(new ConnectException("Connection refused"));
        NetworkRequestSenderModule sender = new NetworkRequestSenderModule(client, 3, 0);

        ProcessingResult<HttpResponse<String>> sendResult = sender.trySend(request, HttpResponse.BodyHandlers.ofString(), 1000);

        assertFalse(sendResult.getSuccess());
        assertEquals(3, client.sendCount(), "an idempotent GET must keep the full retry budget");
        assertTrue(sendResult.getMessage().contains("attempt [3/3]"), sendResult.getMessage());
    }

    // BUG-004: streaming bodies are drained on ONE bounded shared pool —
    // two concurrent stream reads with pool size 1 must not run two readers:
    // the second body stays queued until the first reader finishes, then both
    // sends complete (the old thread-per-response code would have started
    // both readers immediately)
    @Test
    public void testStreamingBodiesUseBoundedSharedExecutor() throws Exception {
        ModuleManager.setClientsModule(auditClientsModule(0, 0, 0, 0, null, false, 1));

        CountDownLatch releaseLatch = new CountDownLatch(1);
        LatchInputStream firstStream = new LatchInputStream(releaseLatch);
        LatchInputStream secondStream = new LatchInputStream(releaseLatch);
        ScriptedHttpClient client = new ScriptedHttpClient()
        .enqueueResponse(new StubHttpResponse(firstStream, TEST_URI))
        .enqueueResponse(new StubHttpResponse(secondStream, TEST_URI));
        NetworkRequestSenderModule sender = new NetworkRequestSenderModule(client, 1, 0);
        HttpRequest request = HttpRequest.newBuilder(TEST_URI).GET().build();

        ExecutorService testExecutor = Executors.newFixedThreadPool(2);
        try {
            Future<ProcessingResult<HttpResponse<InputStream>>> firstSend = testExecutor.submit(() ->
            sender.trySend(request, HttpResponse.BodyHandlers.ofInputStream(), 15000));
            Future<ProcessingResult<HttpResponse<InputStream>>> secondSend = testExecutor.submit(() ->
            sender.trySend(request, HttpResponse.BodyHandlers.ofInputStream(), 15000));

            // exactly one reader may start while the pool is saturated
            assertTrue(awaitAnyReadStart(firstStream, secondStream, 10), "no body reader started within the wait window");
            Thread.sleep(400);
            boolean firstStarted = firstStream.isReadStarted();
            boolean secondStarted = secondStream.isReadStarted();
            assertTrue(firstStarted != secondStarted,
            "pool size 1 must allow only one concurrent body reader; firstStarted [" + firstStarted + "], secondStarted [" + secondStarted + "]");

            releaseLatch.countDown();

            assertTrue(firstSend.get(20, TimeUnit.SECONDS).getSuccess());
            assertTrue(secondSend.get(20, TimeUnit.SECONDS).getSuccess());
            assertEquals(2, client.sendCount());
        }
        finally {
            testExecutor.shutdownNow();
        }
    }

    // SEC-002: control characters are stripped and values of known sensitive
    // request headers are redacted when a peer echoes them in an exception
    // message
    @Test
    public void testFailureMessageStripsControlCharactersAndRedactsSensitiveHeaders() {
        ModuleManager.setClientsModule(new ClientsModule());

        HttpRequest request = HttpRequest.newBuilder(TEST_URI)
        .header("Authorization", "Bearer super-secret-token")
        .GET()
        .build();
        ScriptedHttpClient client = ScriptedHttpClient.alwaysFailing(
        new ConnectException("auth failed\u0007 for Bearer super-secret-token\u001b[31m"));
        NetworkRequestSenderModule sender = new NetworkRequestSenderModule(client, 1, 0);

        ProcessingResult<HttpResponse<String>> sendResult = sender.trySend(request, HttpResponse.BodyHandlers.ofString(), 1000);

        assertFalse(sendResult.getSuccess());
        String message = sendResult.getMessage();
        assertTrue(message.contains("[connect]"), message);
        assertTrue(message.contains("[redacted]"), message);
        assertFalse(message.contains("super-secret-token"), message);
        assertFalse(message.contains("\u0007"), message);
        assertFalse(message.contains("\u001b"), message);
    }

    // SEC-002: the echoed cause message is capped so a hostile peer cannot
    // flood the log sinks with an unbounded string
    @Test
    public void testFailureMessageCapsEchoedCauseLength() {
        ModuleManager.setClientsModule(new ClientsModule());

        char[] padding = new char[2000];
        for (int i = 0; i < padding.length; i++)
            padding[i] = 'x';
        ScriptedHttpClient client = ScriptedHttpClient.alwaysFailing(
        new ConnectException("boom " + new String(padding)));
        HttpRequest request = HttpRequest.newBuilder(TEST_URI).GET().build();
        NetworkRequestSenderModule sender = new NetworkRequestSenderModule(client, 1, 0);

        ProcessingResult<HttpResponse<String>> sendResult = sender.trySend(request, HttpResponse.BodyHandlers.ofString(), 1000);

        assertFalse(sendResult.getSuccess());
        String message = sendResult.getMessage();
        assertTrue(message.contains("...[truncated]"), message);
        assertTrue(message.length() < 1000, "the consolidated message must stay bounded, length [" + message.length() + "]");
    }

    // TOOLS
    private HttpRequest postRequest() {
        return HttpRequest.newBuilder(TEST_URI)
        .POST(HttpRequest.BodyPublishers.ofString("payload"))
        .build();
    }

    // builds an ARE_SET ClientsModule carrying the audit F-02 knobs under test;
    // all client-build flags and timeouts stay at their historical values
    private ClientsModule auditClientsModule(
        long retryDelayMs,
        long retryBackoffBaseMs,
        long retryBackoffMaxMs,
        long retryJitterMs,
        Set<String> retryableStages,
        boolean retryNonIdempotentMethods,
        long bodyReaderPoolSize
    ) {
        return new ClientsModule(
        5000, "TLSv1.3", false,
        5000, "TLSv1.3", true,
        5000, "TLSv1.3", false,
        30000, ClientsModule.DEFAULT_HTTP_RESPONSE_MAX_BODY_BYTES,
        true, true, false,
        retryDelayMs, retryBackoffBaseMs, retryBackoffMaxMs, retryJitterMs, retryableStages,
        ClientsModule.DEFAULT_HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES,
        false,
        retryNonIdempotentMethods,
        bodyReaderPoolSize);
    }

    private boolean awaitAnyReadStart(
        LatchInputStream firstStream,
        LatchInputStream secondStream,
        long timeoutSeconds
    ) throws InterruptedException {
        long deadlineNanos = System.nanoTime() + TimeUnit.SECONDS.toNanos(timeoutSeconds);
        while (System.nanoTime() < deadlineNanos) {
            if (firstStream.isReadStarted() || secondStream.isReadStarted())
                return true;

            Thread.sleep(25);
        }

        return false;
    }

    // an InputStream whose first read blocks until the latch is released,
    // then reports EOF — used to hold a pooled body-reader task in flight;
    // [readStarted] flips on the first read() call so tests can observe
    // whether a reader task was actually scheduled
    private static class LatchInputStream extends InputStream {

        private final CountDownLatch releaseLatch;
        private final CountDownLatch readLatch = new CountDownLatch(1);

        private LatchInputStream(
            CountDownLatch releaseLatch
        ) {
            this.releaseLatch = releaseLatch;
        }

        public boolean isReadStarted() {
            return this.readLatch.getCount() == 0;
        }

        @Override
        public int read() throws IOException {
            this.readLatch.countDown();
            try {
                this.releaseLatch.await();
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }

            return -1;
        }
    }
}
