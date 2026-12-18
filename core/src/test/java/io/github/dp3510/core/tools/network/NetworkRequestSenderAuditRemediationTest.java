package io.github.dp3510.core.tools.network;
// java
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.ConnectException;
import java.net.SocketException;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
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
// for streaming bodies, SEC-002 sanitized exception echo; F-28 bounded
// body-reader queue with opt-in bounded backpressure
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
            assertTrue(awaitAnyReadStart(10, firstStream, secondStream), "no body reader started within the wait window");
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

    // F-28: a saturated pool plus a full bounded queue rejects the send at
    // [body-read] with WARNING instead of queueing without limit or hanging;
    // exactly one of the three concurrent sends is rejected regardless of
    // which one reaches the executor submit last
    @Test
    public void testFullBodyReaderQueueRejectsWithWarning() throws Exception {
        ModuleManager.setClientsModule(auditClientsModuleF28(1, 1, false, 0));

        CountDownLatch releaseLatch = new CountDownLatch(1);
        LatchInputStream firstStream = new LatchInputStream(releaseLatch);
        LatchInputStream secondStream = new LatchInputStream(releaseLatch);
        LatchInputStream thirdStream = new LatchInputStream(releaseLatch);
        ScriptedHttpClient client = new ScriptedHttpClient()
        .enqueueResponse(new StubHttpResponse(firstStream, TEST_URI))
        .enqueueResponse(new StubHttpResponse(secondStream, TEST_URI))
        .enqueueResponse(new StubHttpResponse(thirdStream, TEST_URI));
        NetworkRequestSenderModule sender = new NetworkRequestSenderModule(client, 1, 0);
        HttpRequest request = HttpRequest.newBuilder(TEST_URI).GET().build();

        ExecutorService testExecutor = Executors.newFixedThreadPool(3);
        try {
            Future<ProcessingResult<HttpResponse<InputStream>>> firstSend = testExecutor.submit(() ->
            sender.trySend(request, HttpResponse.BodyHandlers.ofInputStream(), 15000));
            Future<ProcessingResult<HttpResponse<InputStream>>> secondSend = testExecutor.submit(() ->
            sender.trySend(request, HttpResponse.BodyHandlers.ofInputStream(), 15000));
            Future<ProcessingResult<HttpResponse<InputStream>>> thirdSend = testExecutor.submit(() ->
            sender.trySend(request, HttpResponse.BodyHandlers.ofInputStream(), 15000));

            // the first reader holds the single pool thread and the second
            // task fills the single queue slot; the third submit must be
            // rejected fast — the bounded WARNING result, never a hang.
            // stream→send binding follows client.send() arrival order while
            // reader submission is scheduled independently, so any of the
            // three latch streams may be the one that starts first
            assertTrue(awaitAnyReadStart(10, firstStream, secondStream, thirdStream), "no body reader started within the wait window");
            awaitSendCount(client, 3);
            Thread.sleep(500);
            releaseLatch.countDown();

            int rejectedCount =
            tallyQueueRejection(firstSend.get(20, TimeUnit.SECONDS)) +
            tallyQueueRejection(secondSend.get(20, TimeUnit.SECONDS)) +
            tallyQueueRejection(thirdSend.get(20, TimeUnit.SECONDS));

            assertEquals(1, rejectedCount, "exactly one send must hit the full bounded queue");
            assertEquals(3, client.sendCount());
        }
        finally {
            testExecutor.shutdownNow();
        }
    }

    // F-28: with HTTP_BODY_READER_WAIT_ENABLED the saturated queue waits up to
    // HTTP_BODY_READER_WAIT_MILLIS for capacity, then rejects with the same
    // bounded WARNING result
    @Test
    public void testWaitEnabledBodyReaderQueueTimesOutAndRejects() throws Exception {
        ModuleManager.setClientsModule(auditClientsModuleF28(1, 1, true, 400));

        CountDownLatch releaseLatch = new CountDownLatch(1);
        LatchInputStream firstStream = new LatchInputStream(releaseLatch);
        LatchInputStream secondStream = new LatchInputStream(releaseLatch);
        LatchInputStream thirdStream = new LatchInputStream(releaseLatch);
        ScriptedHttpClient client = new ScriptedHttpClient()
        .enqueueResponse(new StubHttpResponse(firstStream, TEST_URI))
        .enqueueResponse(new StubHttpResponse(secondStream, TEST_URI))
        .enqueueResponse(new StubHttpResponse(thirdStream, TEST_URI));
        NetworkRequestSenderModule sender = new NetworkRequestSenderModule(client, 1, 0);
        HttpRequest request = HttpRequest.newBuilder(TEST_URI).GET().build();

        ExecutorService testExecutor = Executors.newFixedThreadPool(3);
        try {
            Future<ProcessingResult<HttpResponse<InputStream>>> firstSend = testExecutor.submit(() ->
            sender.trySend(request, HttpResponse.BodyHandlers.ofInputStream(), 15000));
            Future<ProcessingResult<HttpResponse<InputStream>>> secondSend = testExecutor.submit(() ->
            sender.trySend(request, HttpResponse.BodyHandlers.ofInputStream(), 15000));
            Future<ProcessingResult<HttpResponse<InputStream>>> thirdSend = testExecutor.submit(() ->
            sender.trySend(request, HttpResponse.BodyHandlers.ofInputStream(), 15000));

            // same stream→send binding race as the fail-fast test: any of the
            // three latch streams may win the single pool thread
            assertTrue(awaitAnyReadStart(10, firstStream, secondStream, thirdStream), "no body reader started within the wait window");
            awaitSendCount(client, 3);
            // give the wait-enabled rejection its bounded 400 ms window plus
            // scheduling margin before releasing the blocked readers
            Thread.sleep(1200);
            releaseLatch.countDown();

            int rejectedCount =
            tallyQueueRejection(firstSend.get(20, TimeUnit.SECONDS)) +
            tallyQueueRejection(secondSend.get(20, TimeUnit.SECONDS)) +
            tallyQueueRejection(thirdSend.get(20, TimeUnit.SECONDS));

            assertEquals(1, rejectedCount, "exactly one send must hit the wait-enabled queue timeout");
            assertEquals(3, client.sendCount());
        }
        finally {
            testExecutor.shutdownNow();
        }
    }

    // F-28: a body-reader task cancelled while still queued is purged from
    // the bounded queue, so its slot accepts the next send instead of leaking
    @Test
    public void testCancelledQueuedBodyReaderTaskIsPurged() throws Exception {
        ModuleManager.setClientsModule(auditClientsModuleF28(1, 1, false, 0));

        CountDownLatch releaseLatch = new CountDownLatch(1);
        LatchInputStream runningStream = new LatchInputStream(releaseLatch);
        LatchInputStream queuedStream = new LatchInputStream(releaseLatch);
        ScriptedHttpClient client = new ScriptedHttpClient()
        .enqueueResponse(new StubHttpResponse(runningStream, TEST_URI))
        .enqueueResponse(new StubHttpResponse(queuedStream, TEST_URI))
        .enqueueResponse(new StubHttpResponse(
        new ByteArrayInputStream("ok".getBytes(StandardCharsets.UTF_8)), TEST_URI));
        NetworkRequestSenderModule sender = new NetworkRequestSenderModule(client, 1, 0);
        HttpRequest request = HttpRequest.newBuilder(TEST_URI).GET().build();

        ExecutorService testExecutor = Executors.newFixedThreadPool(3);
        try {
            // the first send holds the single pool thread; the second send's
            // reader task fills the single queue slot and stalls out while
            // still queued, so it is cancelled and purged
            Future<ProcessingResult<HttpResponse<InputStream>>> runningSend = testExecutor.submit(() ->
            sender.trySend(request, HttpResponse.BodyHandlers.ofInputStream(), 20000));
            assertTrue(awaitAnyReadStart(10, runningStream, queuedStream), "no body reader started within the wait window");

            Future<ProcessingResult<HttpResponse<InputStream>>> queuedSend = testExecutor.submit(() ->
            sender.trySend(request, HttpResponse.BodyHandlers.ofInputStream(), 1200));
            awaitSendCount(client, 2);

            // wait for the queued send's stall timeout to cancel+purge its
            // task, then submit a follow-up that needs the freed queue slot
            Thread.sleep(3000);
            Future<ProcessingResult<HttpResponse<InputStream>>> followUpSend = testExecutor.submit(() ->
            sender.trySend(request, HttpResponse.BodyHandlers.ofInputStream(), 20000));

            releaseLatch.countDown();

            assertTrue(runningSend.get(20, TimeUnit.SECONDS).getSuccess());
            assertFalse(queuedSend.get(20, TimeUnit.SECONDS).getSuccess(),
            "the queued send must fail on its stall timeout while still queued");
            ProcessingResult<HttpResponse<InputStream>> followUpResult = followUpSend.get(20, TimeUnit.SECONDS);
            assertTrue(followUpResult.getSuccess(),
            "the purged queue slot must accept the follow-up send: " + followUpResult.getMessage());
            assertEquals(3, client.sendCount());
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

    // F-28 variant of auditClientsModule carrying the bounded-queue knobs;
    // pool/queue sizes of 1 reproduce the saturated-queue legs deterministically
    private ClientsModule auditClientsModuleF28(
        long bodyReaderPoolSize,
        int bodyReaderQueueCapacity,
        boolean bodyReaderWaitEnabled,
        long bodyReaderWaitMillis
    ) {
        return new ClientsModule(
        5000, "TLSv1.3", false,
        5000, "TLSv1.3", true,
        5000, "TLSv1.3", false,
        30000, ClientsModule.DEFAULT_HTTP_RESPONSE_MAX_BODY_BYTES,
        true, true, false,
        0, 0, 0, 0, null,
        ClientsModule.DEFAULT_HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES,
        false,
        false,
        bodyReaderPoolSize,
        bodyReaderQueueCapacity,
        bodyReaderWaitEnabled,
        bodyReaderWaitMillis);
    }

    // counts a send as a queue rejection only when it failed with the bounded
    // WARNING body-reader-queue-full result; successful sends count as 0
    private int tallyQueueRejection(
        ProcessingResult<HttpResponse<InputStream>> sendResult
    ) {
        if (sendResult.getSuccess())
            return 0;

        assertEquals(ProcessingResult.LogStatus.WARNING, sendResult.getLogStatus(), sendResult.getMessage());
        assertTrue(sendResult.getMessage().contains("[body-read]"), sendResult.getMessage());
        assertTrue(sendResult.getMessage().contains("body-reader-queue-full"), sendResult.getMessage());
        return 1;
    }

    private void awaitSendCount(
        ScriptedHttpClient client,
        int expectedCount
    ) throws InterruptedException {
        long deadlineNanos = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (client.sendCount() < expectedCount && System.nanoTime() < deadlineNanos)
            Thread.sleep(25);

        assertEquals(expectedCount, client.sendCount(), "not all sends reached the scripted client within the wait window");
    }

    private boolean awaitAnyReadStart(
        long timeoutSeconds,
        LatchInputStream... streams
    ) throws InterruptedException {
        long deadlineNanos = System.nanoTime() + TimeUnit.SECONDS.toNanos(timeoutSeconds);
        while (System.nanoTime() < deadlineNanos) {
            for (int i = 0; i < streams.length; i++) {
                if (streams[i].isReadStarted())
                    return true;
            }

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
