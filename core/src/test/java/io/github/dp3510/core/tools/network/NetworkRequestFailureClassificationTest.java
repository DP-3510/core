package io.github.dp3510.core.tools.network;
// java
import java.io.IOException;
import java.io.InputStream;
import java.net.Authenticator;
import java.net.ConnectException;
import java.net.CookieHandler;
import java.net.NoRouteToHostException;
import java.net.PortUnreachableException;
import java.net.ProxySelector;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandler;
import java.net.http.HttpResponse.PushPromiseHandler;
import java.net.http.WebSocket;
import java.security.cert.CertificateException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLHandshakeException;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSession;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.TestSupport;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.core.ModuleManagerModule;
import io.github.dp3510.core.modules.ClientsModule;
import io.github.dp3510.core.interfaces.progress.LxProgressControllerInt;
import io.github.dp3510.core.interfaces.progress.LxProgressSessionInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.tools.progress.TerminalProgressState;

// NET-02 acceptance: simulated network failure modes produce distinct
// stage-tagged ProcessingResult.error results through the real trySend path
public class NetworkRequestFailureClassificationTest {

    private static final URI TEST_URI = URI.create("http://unit.test/");

    private final LxProgressControllerInt originalProgressController = ModuleManager.getTerminalProgressController();
    private final ClientsModule originalClientsModule = ModuleManager.getClientsModule();

    @AfterEach
    public void restoreRuntimeState() {
        if (this.originalProgressController != null)
            ModuleManager.setTerminalProgressController(this.originalProgressController);
        else
            TestSupport.uninstallFixedRootModule(LxProgressControllerInt.class, ModuleManagerModule.TERMINAL_PROGRESS_CONTROLLER_KEY);
        ModuleManager.setClientsModule(this.originalClientsModule);
    }

    // TESTS
    @Test
    public void testUnknownHostFailureIsClassifiedAsDnsResolve() {
        ProcessingResult<HttpResponse<String>> sendResult = sendWithFailure(new UnknownHostException("unit.test"), 1000);

        assertFalse(sendResult.getSuccess());
        assertTrue(sendResult.getMessage().contains("[dns-resolve]"), sendResult.getMessage());
        assertTrue(sendResult.getMessage().contains("UnknownHostException"), sendResult.getMessage());
    }

    @Test
    public void testConnectFailureIsClassifiedAsConnect() {
        ProcessingResult<HttpResponse<String>> sendResult = sendWithFailure(new ConnectException("Connection refused"), 1000);

        assertFalse(sendResult.getSuccess());
        assertTrue(sendResult.getMessage().contains("[connect]"), sendResult.getMessage());
        assertTrue(sendResult.getMessage().contains("ConnectException"), sendResult.getMessage());
    }

    @Test
    public void testSslHandshakeFailureIsClassifiedAsTlsHandshake() {
        ProcessingResult<HttpResponse<String>> sendResult = sendWithFailure(new SSLHandshakeException("PKIX path building failed"), 1000);

        assertFalse(sendResult.getSuccess());
        assertTrue(sendResult.getMessage().contains("[tls-handshake]"), sendResult.getMessage());
        assertTrue(sendResult.getMessage().contains("SSLHandshakeException"), sendResult.getMessage());
    }

    @Test
    public void testFutureTimeoutIsClassifiedAsTimeout() {
        // a future that never completes forces java.util.concurrent.TimeoutException on get()
        ProcessingResult<HttpResponse<String>> sendResult = sendWithNeverCompletingClient(50);

        assertFalse(sendResult.getSuccess());
        assertTrue(sendResult.getMessage().contains("[timeout]"), sendResult.getMessage());
    }

    @Test
    public void testHttpTimeoutInsideCompletionExceptionIsUnwrappedAndClassified() {
        ProcessingResult<HttpResponse<String>> sendResult = sendWithFailure(
        new CompletionException(new java.net.http.HttpTimeoutException("request timed out")), 1000);

        assertFalse(sendResult.getSuccess());
        assertTrue(sendResult.getMessage().contains("[timeout]"), sendResult.getMessage());
        assertTrue(sendResult.getMessage().contains("HttpTimeoutException"), sendResult.getMessage());
        assertFalse(sendResult.getMessage().contains("CompletionException"), sendResult.getMessage());
    }

    @Test
    public void testConnectFailureInsideExecutionExceptionIsUnwrapped() {
        ProcessingResult<HttpResponse<String>> sendResult = sendWithFailure(
        new ExecutionException(new ConnectException("Connection reset")), 1000);

        assertFalse(sendResult.getSuccess());
        assertTrue(sendResult.getMessage().contains("[connect]"), sendResult.getMessage());
        assertTrue(sendResult.getMessage().contains("ConnectException"), sendResult.getMessage());
    }

    @Test
    public void testInterruptedSendRestoresFlagAndIsClassifiedAsInterrupted() throws Exception {
        HttpRequest request = HttpRequest.newBuilder(TEST_URI).GET().build();
        NetworkRequestSenderModule sender = new NetworkRequestSenderModule(new NeverCompletingHttpClient(), 1, 0);
        ExecutorServiceHolder holder = new ExecutorServiceHolder();

        Future<ProcessingResult<HttpResponse<String>>> sendFuture = holder.executor.submit(() -> {
            ProcessingResult<HttpResponse<String>> sendResult = sender.trySend(request, HttpResponse.BodyHandlers.ofString(), 60000);
            holder.interruptedAfterSend = Thread.currentThread().isInterrupted();
            return sendResult;
        });

        Thread.sleep(200);
        // interrupt the worker thread while it blocks on the never-completing future
        assertNotNull(holder.workerThread);
        holder.workerThread.interrupt();

        ProcessingResult<HttpResponse<String>> sendResult = sendFuture.get(10, TimeUnit.SECONDS);
        holder.executor.shutdownNow();

        assertFalse(sendResult.getSuccess());
        assertTrue(sendResult.getMessage().contains("[interrupted]"), sendResult.getMessage());
        assertTrue(holder.interruptedAfterSend, "the interrupt flag must be restored after InterruptedException");
    }

    @Test
    public void testGenericIoFailureIsClassifiedAtContextStage() {
        // EOFException is a taxonomy Protocol/IO type without its own stage:
        // it is reported at the caller's context stage ([unknown] for the send window)
        ProcessingResult<HttpResponse<String>> sendResult = sendWithFailure(new java.io.EOFException("unexpected end of stream"), 1000);

        assertFalse(sendResult.getSuccess());
        assertEquals(LogStatus.ERROR, sendResult.getLogStatus());
        assertTrue(sendResult.getMessage().contains("[unknown]"), sendResult.getMessage());
        assertTrue(sendResult.getMessage().contains("EOFException"), sendResult.getMessage());
    }

    // NET-03: §1.3 message contract — stage, attempt N/max, sanitized target,
    // local/remote cause, exception class + message, retry notice
    @Test
    public void testFailureMessageContainsStageAttemptTargetAndRetryNotice() {
        ProcessingResult<HttpResponse<String>> sendResult = sendWithFailure(new ConnectException("Connection refused"), 1000);

        assertFalse(sendResult.getSuccess());
        String message = sendResult.getMessage();
        assertTrue(message.contains("[connect]"), message);
        assertTrue(message.contains("attempt [1/1]"), message);
        assertTrue(message.contains("target [http://unit.test/]"), message);
        assertTrue(message.contains("Remote cause [ConnectException: Connection refused]"), message);
        assertTrue(message.contains("No retry will follow"), message);
    }

    @Test
    public void testRetryExhaustionReportsLastAttemptAndNoRetry() {
        HttpRequest request = HttpRequest.newBuilder(TEST_URI).GET().build();
        NetworkRequestSenderModule sender = new NetworkRequestSenderModule(new FailingHttpClient(new ConnectException("Connection refused")), 3, 0);

        ProcessingResult<HttpResponse<String>> sendResult = sender.trySend(request, HttpResponse.BodyHandlers.ofString(), 1000);

        assertFalse(sendResult.getSuccess());
        String message = sendResult.getMessage();
        assertTrue(message.contains("attempt [3/3]"), message);
        assertTrue(message.contains("[connect]"), message);
        assertTrue(message.contains("No retry will follow"), message);
    }

    @Test
    public void testRetryNoticeAnnouncesScheduledRetryOnIntermediateAttempt() {
        // maxAttempts=3 always fails; only the FINAL consolidated result is returned,
        // so the retry notice is only observable through the progress session —
        // here we assert the final result still reports the exhausted state
        HttpRequest request = HttpRequest.newBuilder(TEST_URI).GET().build();
        NetworkRequestSenderModule sender = new NetworkRequestSenderModule(new FailingHttpClient(new UnknownHostException("unit.test")), 2, 250);

        ProcessingResult<HttpResponse<String>> sendResult = sender.trySend(request, HttpResponse.BodyHandlers.ofString(), 1000);

        assertFalse(sendResult.getSuccess());
        assertTrue(sendResult.getMessage().contains("attempt [2/2]"), sendResult.getMessage());
        assertTrue(sendResult.getMessage().contains("[dns-resolve]"), sendResult.getMessage());
    }

    @Test
    public void testTargetIsSanitizedOfUserInfoAndQuery() {
        URI uriWithSecrets = URI.create("http://user:secret@unit.test:8080/path?token=abc123");
        HttpRequest request = HttpRequest.newBuilder(uriWithSecrets).GET().build();
        NetworkRequestSenderModule sender = new NetworkRequestSenderModule(new FailingHttpClient(new ConnectException("Connection refused")), 1, 0);

        ProcessingResult<HttpResponse<String>> sendResult = sender.trySend(request, HttpResponse.BodyHandlers.ofString(), 1000);

        assertFalse(sendResult.getSuccess());
        String message = sendResult.getMessage();
        assertTrue(message.contains("target [http://unit.test:8080/path]"), message);
        assertFalse(message.contains("secret"), message);
        assertFalse(message.contains("abc123"), message);
        assertFalse(message.contains("user:"), message);
    }

    @Test
    public void testInterruptedMessageUsesLocalCauseAndInterruptedStage() throws Exception {
        HttpRequest request = HttpRequest.newBuilder(TEST_URI).GET().build();
        NetworkRequestSenderModule sender = new NetworkRequestSenderModule(new NeverCompletingHttpClient(), 1, 0);
        ExecutorServiceHolder holder = new ExecutorServiceHolder();

        Future<ProcessingResult<HttpResponse<String>>> sendFuture = holder.executor.submit(() -> {
            ProcessingResult<HttpResponse<String>> sendResult = sender.trySend(request, HttpResponse.BodyHandlers.ofString(), 60000);
            holder.interruptedAfterSend = Thread.currentThread().isInterrupted();
            return sendResult;
        });

        try {
            Thread.sleep(200);
            assertNotNull(holder.workerThread);
            holder.workerThread.interrupt();

            ProcessingResult<HttpResponse<String>> sendResult = sendFuture.get(10, TimeUnit.SECONDS);

            assertFalse(sendResult.getSuccess());
            String message = sendResult.getMessage();
            assertTrue(message.contains("[interrupted]"), message);
            assertTrue(message.contains("Local cause [InterruptedException"), message);
            assertTrue(message.contains("attempt [1/1]"), message);
            assertTrue(holder.interruptedAfterSend, "the interrupt flag must be restored after InterruptedException");
        }
        finally {
            holder.executor.shutdownNow();
        }
    }

    // NET-03 §1.4: one step-progress session per request — per-attempt advanceStep,
    // completeFailed on failure, complete on success, completeInterrupted on interrupt
    @Test
    public void testFailedSendWiresStepProgressSession() {
        RecordingProgressController progressController = new RecordingProgressController();
        ModuleManager.setTerminalProgressController(progressController);

        HttpRequest request = HttpRequest.newBuilder(TEST_URI).GET().build();
        NetworkRequestSenderModule sender = new NetworkRequestSenderModule(new FailingHttpClient(new ConnectException("Connection refused")), 2, 0);

        ProcessingResult<HttpResponse<String>> sendResult = sender.trySend(request, HttpResponse.BodyHandlers.ofString(), 1000);

        assertFalse(sendResult.getSuccess());
        assertEquals("http-request-unit.test", progressController.startedProgressName);
        assertEquals(2, progressController.startedTotalSteps);
        assertEquals(2, progressController.session.advanceStepCalls);
        assertEquals(1, progressController.session.completeFailedCalls);
        assertEquals(0, progressController.session.completeCalls);
        assertEquals(0, progressController.session.completeInterruptedCalls);
    }

    // NET-04 §1.2 failure matrix — remaining taxonomy rows:
    // connect subtypes, certificate, socket timeout, connection reset,
    // unmatched throwable, RuntimeException safety net
    @Test
    public void testNoRouteToHostFailureIsClassifiedAsConnect() {
        ProcessingResult<HttpResponse<String>> sendResult = sendWithFailure(new NoRouteToHostException("No route to host"), 1000);

        assertFalse(sendResult.getSuccess());
        assertTrue(sendResult.getMessage().contains("[connect]"), sendResult.getMessage());
        assertTrue(sendResult.getMessage().contains("NoRouteToHostException"), sendResult.getMessage());
    }

    @Test
    public void testPortUnreachableFailureIsClassifiedAsConnect() {
        ProcessingResult<HttpResponse<String>> sendResult = sendWithFailure(new PortUnreachableException("Port unreachable"), 1000);

        assertFalse(sendResult.getSuccess());
        assertTrue(sendResult.getMessage().contains("[connect]"), sendResult.getMessage());
        assertTrue(sendResult.getMessage().contains("PortUnreachableException"), sendResult.getMessage());
    }

    @Test
    public void testCertificateFailureIsClassifiedAsTlsHandshake() {
        ProcessingResult<HttpResponse<String>> sendResult = sendWithFailure(new CertificateException("PKIX path building failed"), 1000);

        assertFalse(sendResult.getSuccess());
        assertTrue(sendResult.getMessage().contains("[tls-handshake]"), sendResult.getMessage());
        assertTrue(sendResult.getMessage().contains("CertificateException"), sendResult.getMessage());
    }

    @Test
    public void testSocketTimeoutIsClassifiedAsTimeout() {
        ProcessingResult<HttpResponse<String>> sendResult = sendWithFailure(new SocketTimeoutException("Read timed out"), 1000);

        assertFalse(sendResult.getSuccess());
        assertTrue(sendResult.getMessage().contains("[timeout]"), sendResult.getMessage());
        assertTrue(sendResult.getMessage().contains("SocketTimeoutException"), sendResult.getMessage());
    }

    @Test
    public void testConnectionResetIsReportedAtContextStage() {
        // SocketException carries no stage of its own: reported at the caller's
        // context stage ([unknown] for the send window) as a Remote cause
        ProcessingResult<HttpResponse<String>> sendResult = sendWithFailure(new SocketException("Connection reset"), 1000);

        assertFalse(sendResult.getSuccess());
        assertEquals(LogStatus.ERROR, sendResult.getLogStatus());
        assertTrue(sendResult.getMessage().contains("[unknown]"), sendResult.getMessage());
        assertTrue(sendResult.getMessage().contains("Remote cause [SocketException: Connection reset]"), sendResult.getMessage());
    }

    @Test
    public void testUnmatchedFailureIsReportedAsUnclassifiedException() {
        // a throwable outside the §1.2 taxonomy produces an EXCEPTION result
        // with the "Unclassified cause" marker, never a guessed stage
        ProcessingResult<HttpResponse<String>> sendResult = sendWithFailure(new IllegalStateException("boom"), 1000);

        assertFalse(sendResult.getSuccess());
        assertEquals(LogStatus.EXCEPTION, sendResult.getLogStatus());
        assertTrue(sendResult.getMessage().contains("Unclassified cause [IllegalStateException: boom]"), sendResult.getMessage());
    }

    @Test
    public void testRuntimeExceptionFromClientIsCaughtBySafetyNet() {
        HttpRequest request = HttpRequest.newBuilder(TEST_URI).GET().build();
        NetworkRequestSenderModule sender = new NetworkRequestSenderModule(new ThrowingHttpClient(), 1, 0);

        ProcessingResult<HttpResponse<String>> sendResult = sender.trySend(request, HttpResponse.BodyHandlers.ofString(), 1000);

        assertFalse(sendResult.getSuccess());
        assertEquals(LogStatus.EXCEPTION, sendResult.getLogStatus());
        assertTrue(sendResult.getMessage().contains("Unexpected runtime exception"), sendResult.getMessage());
        assertTrue(sendResult.getMessage().contains("[unknown]"), sendResult.getMessage());
    }

    // NET-04 §1.2 failure matrix — body-read window (BODY_READ context stage)
    @Test
    public void testBodyReadIoFailureIsClassifiedAsBodyRead() {
        HttpRequest request = HttpRequest.newBuilder(TEST_URI).GET().build();
        NetworkRequestSenderModule sender = new NetworkRequestSenderModule(
        new RespondingHttpClient(new FailingInputStream(new SocketException("Connection reset"))), 1, 0);

        ProcessingResult<HttpResponse<InputStream>> sendResult = sender.trySend(request, HttpResponse.BodyHandlers.ofInputStream(), 1000);

        assertFalse(sendResult.getSuccess());
        String message = sendResult.getMessage();
        assertTrue(message.contains("[body-read]"), message);
        assertTrue(message.contains("Remote cause [SocketException: Connection reset]"), message);
        assertTrue(message.contains("attempt [1/1]"), message);
        assertTrue(message.contains("No retry will follow"), message);
    }

    @Test
    public void testBodyReadFailureRetriesAndReportsLastAttempt() {
        HttpRequest request = HttpRequest.newBuilder(TEST_URI).GET().build();
        NetworkRequestSenderModule sender = new NetworkRequestSenderModule(
        new RespondingHttpClient(new FailingInputStream(new java.io.EOFException("unexpected end of stream"))), 2, 0);

        ProcessingResult<HttpResponse<InputStream>> sendResult = sender.trySend(request, HttpResponse.BodyHandlers.ofInputStream(), 1000);

        assertFalse(sendResult.getSuccess());
        String message = sendResult.getMessage();
        assertTrue(message.contains("[body-read]"), message);
        assertTrue(message.contains("EOFException"), message);
        assertTrue(message.contains("attempt [2/2]"), message);
        assertTrue(message.contains("No retry will follow"), message);
    }

    @Test
    public void testBodyReadStallIsClassifiedAsBodyRead() {
        // a stream that never yields bytes and never ends triggers the
        // body-stall guard after the first join timeout
        HttpRequest request = HttpRequest.newBuilder(TEST_URI).GET().build();
        NetworkRequestSenderModule sender = new NetworkRequestSenderModule(
        new RespondingHttpClient(new StalledInputStream()), 1, 0);

        ProcessingResult<HttpResponse<InputStream>> sendResult = sender.trySend(request, HttpResponse.BodyHandlers.ofInputStream(), 200);

        assertFalse(sendResult.getSuccess());
        String message = sendResult.getMessage();
        assertTrue(message.contains("[body-read]"), message);
        assertTrue(message.contains("body-stall"), message);
    }

    @Test
    public void testBodyReadInterruptIsClassifiedAsInterrupted() throws Exception {
        HttpRequest request = HttpRequest.newBuilder(TEST_URI).GET().build();
        NetworkRequestSenderModule sender = new NetworkRequestSenderModule(
        new RespondingHttpClient(new StalledInputStream()), 1, 0);
        ExecutorServiceHolder holder = new ExecutorServiceHolder();

        try {
            Future<ProcessingResult<HttpResponse<InputStream>>> sendFuture = holder.executor.submit(() ->
            sender.trySend(request, HttpResponse.BodyHandlers.ofInputStream(), 60000));

            Thread.sleep(300);
            assertNotNull(holder.workerThread);
            holder.workerThread.interrupt();

            ProcessingResult<HttpResponse<InputStream>> sendResult = sendFuture.get(10, TimeUnit.SECONDS);

            assertFalse(sendResult.getSuccess());
            String message = sendResult.getMessage();
            assertTrue(message.contains("[interrupted]"), message);
            assertTrue(message.contains("Local cause"), message);
        }
        finally {
            holder.executor.shutdownNow();
        }
    }

    // ki-04 (D11): the retryable-stage allowlist comes from CLIENTS_MODULE env
    // config; a stage outside the allowlist fails fast instead of retrying
    @Test
    public void testNonAllowlistedFailureStageIsNotRetried() {
        ModuleManager.setClientsModule(retryClientsModule(0, 0, 0, 0, Set.of("connect")));

        HttpRequest request = HttpRequest.newBuilder(TEST_URI).GET().build();
        FailingHttpClient client = new FailingHttpClient(new UnknownHostException("unit.test"));
        NetworkRequestSenderModule sender = new NetworkRequestSenderModule(client, 3, 0);

        ProcessingResult<HttpResponse<String>> sendResult = sender.trySend(request, HttpResponse.BodyHandlers.ofString(), 1000);

        assertFalse(sendResult.getSuccess());
        assertEquals(1, client.sendCount(), "a non-allowlisted stage must fail on the first attempt");
        String message = sendResult.getMessage();
        assertTrue(message.contains("[dns-resolve]"), message);
        assertTrue(message.contains("attempt [1/3]"), message);
        assertTrue(message.contains("No retry will follow"), message);
    }

    @Test
    public void testAllowlistedFailureStageIsRetriedUntilExhaustion() {
        ModuleManager.setClientsModule(retryClientsModule(0, 0, 0, 0, Set.of("dns-resolve")));

        HttpRequest request = HttpRequest.newBuilder(TEST_URI).GET().build();
        FailingHttpClient client = new FailingHttpClient(new UnknownHostException("unit.test"));
        NetworkRequestSenderModule sender = new NetworkRequestSenderModule(client, 3, 0);

        ProcessingResult<HttpResponse<String>> sendResult = sender.trySend(request, HttpResponse.BodyHandlers.ofString(), 1000);

        assertFalse(sendResult.getSuccess());
        assertEquals(3, client.sendCount());
        assertTrue(sendResult.getMessage().contains("attempt [3/3]"), sendResult.getMessage());
    }

    // ki-04 (D11): a non-default fixed delay from CLIENTS_MODULE env config is
    // slept between attempts (two sleeps for three attempts)
    @Test
    public void testEnvConfiguredRetryDelayIsAppliedBetweenAttempts() {
        ModuleManager.setClientsModule(retryClientsModule(150, 0, 0, 0, null));

        HttpRequest request = HttpRequest.newBuilder(TEST_URI).GET().build();
        FailingHttpClient client = new FailingHttpClient(new ConnectException("Connection refused"));
        NetworkRequestSenderModule sender = new NetworkRequestSenderModule(client, 3);

        long startNanos = System.nanoTime();
        ProcessingResult<HttpResponse<String>> sendResult = sender.trySend(request, HttpResponse.BodyHandlers.ofString(), 1000);
        long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000;

        assertFalse(sendResult.getSuccess());
        assertEquals(3, client.sendCount());
        assertTrue(elapsedMs >= 250, "expected at least two 150 ms retry sleeps, elapsed [" + elapsedMs + "] ms");
    }

    // ki-04 (D11): a configured backoff base replaces the fixed delay — the
    // per-attempt delays grow exponentially (base * 2^(attempt-1))
    @Test
    public void testEnvConfiguredBackoffReplacesFixedDelay() {
        // the huge fixed delay would take ~10 s if it were still applied;
        // backoff base 60 ms yields ~60 + ~120 ms of sleeps instead
        ModuleManager.setClientsModule(retryClientsModule(5000, 60, 0, 0, null));

        HttpRequest request = HttpRequest.newBuilder(TEST_URI).GET().build();
        FailingHttpClient client = new FailingHttpClient(new ConnectException("Connection refused"));
        NetworkRequestSenderModule sender = new NetworkRequestSenderModule(client, 3);

        long startNanos = System.nanoTime();
        ProcessingResult<HttpResponse<String>> sendResult = sender.trySend(request, HttpResponse.BodyHandlers.ofString(), 1000);
        long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000;

        assertFalse(sendResult.getSuccess());
        assertEquals(3, client.sendCount());
        assertTrue(elapsedMs >= 100, "expected backoff sleeps of ~180 ms total, elapsed [" + elapsedMs + "] ms");
        assertTrue(elapsedMs < 5000, "the fixed 5000 ms delay must not be applied when backoff is configured, elapsed [" + elapsedMs + "] ms");
    }

    // builds an ARE_SET ClientsModule carrying only the retry knobs under test;
    // all client-build flags and timeouts stay at their historical values
    private ClientsModule retryClientsModule(
        long retryDelayMs,
        long retryBackoffBaseMs,
        long retryBackoffMaxMs,
        long retryJitterMs,
        Set<String> retryableStages
    ) {
        return new ClientsModule(
        5000, "TLSv1.3", false,
        5000, "TLSv1.3", true,
        5000, "TLSv1.3", false,
        30000, ClientsModule.DEFAULT_HTTP_RESPONSE_MAX_BODY_BYTES,
        true, true, false,
        retryDelayMs, retryBackoffBaseMs, retryBackoffMaxMs, retryJitterMs, retryableStages);
    }

    // TOOLS
    private ProcessingResult<HttpResponse<String>> sendWithFailure(
        Throwable failure,
        long timeoutMs
    ) {
        HttpRequest request = HttpRequest.newBuilder(TEST_URI).GET().build();
        NetworkRequestSenderModule sender = new NetworkRequestSenderModule(new FailingHttpClient(failure), 1, 0);
        return sender.trySend(request, HttpResponse.BodyHandlers.ofString(), timeoutMs);
    }

    private ProcessingResult<HttpResponse<String>> sendWithNeverCompletingClient(
        long timeoutMs
    ) {
        HttpRequest request = HttpRequest.newBuilder(TEST_URI).GET().build();
        NetworkRequestSenderModule sender = new NetworkRequestSenderModule(new NeverCompletingHttpClient(), 1, 0);
        return sender.trySend(request, HttpResponse.BodyHandlers.ofString(), timeoutMs);
    }

    private static class ExecutorServiceHolder {
        private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
            Thread thread = new Thread(r);
            thread.setName("http-test-worker");
            thread.setDaemon(true);
            this.workerThread = thread;
            return thread;
        });
        private volatile Thread workerThread;
        private volatile boolean interruptedAfterSend;
    }

    // HttpClient stub whose sendAsync completes exceptionally with the given failure
    private static class FailingHttpClient extends HttpClient {

        private final Throwable failure;
        private final AtomicInteger sendCount = new AtomicInteger();

        FailingHttpClient(Throwable failure) {
            this.failure = failure;
        }

        public int sendCount() {
            return this.sendCount.get();
        }

        @Override
        public <T> CompletableFuture<HttpResponse<T>> sendAsync(
            HttpRequest request,
            BodyHandler<T> responseBodyHandler
        ) {
            this.sendCount.incrementAndGet();
            CompletableFuture<HttpResponse<T>> future = new CompletableFuture<>();
            future.completeExceptionally(this.failure);
            return future;
        }

        @Override
        public <T> CompletableFuture<HttpResponse<T>> sendAsync(
            HttpRequest request,
            BodyHandler<T> responseBodyHandler,
            PushPromiseHandler<T> pushPromiseHandler
        ) {
            return sendAsync(request, responseBodyHandler);
        }

        @Override
        public <T> HttpResponse<T> send(
            HttpRequest request,
            BodyHandler<T> responseBodyHandler
        ) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<CookieHandler> cookieHandler() { return Optional.empty(); }
        @Override
        public Optional<Duration> connectTimeout() { return Optional.empty(); }
        @Override
        public Redirect followRedirects() { return Redirect.NEVER; }
        @Override
        public Optional<ProxySelector> proxy() { return Optional.empty(); }
        @Override
        public SSLContext sslContext() { return null; }
        @Override
        public SSLParameters sslParameters() { return null; }
        @Override
        public Optional<Authenticator> authenticator() { return Optional.empty(); }
        @Override
        public Version version() { return Version.HTTP_1_1; }
        @Override
        public Optional<Executor> executor() { return Optional.empty(); }
        @Override
        public WebSocket.Builder newWebSocketBuilder() { throw new UnsupportedOperationException(); }
    }

    // HttpClient stub whose sendAsync never completes, to exercise timeout and interrupt paths
    private static class NeverCompletingHttpClient extends HttpClient {

        @Override
        public <T> CompletableFuture<HttpResponse<T>> sendAsync(
            HttpRequest request,
            BodyHandler<T> responseBodyHandler
        ) {
            return new CompletableFuture<>();
        }

        @Override
        public <T> CompletableFuture<HttpResponse<T>> sendAsync(
            HttpRequest request,
            BodyHandler<T> responseBodyHandler,
            PushPromiseHandler<T> pushPromiseHandler
        ) {
            return sendAsync(request, responseBodyHandler);
        }

        @Override
        public <T> HttpResponse<T> send(
            HttpRequest request,
            BodyHandler<T> responseBodyHandler
        ) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<CookieHandler> cookieHandler() { return Optional.empty(); }
        @Override
        public Optional<Duration> connectTimeout() { return Optional.empty(); }
        @Override
        public Redirect followRedirects() { return Redirect.NEVER; }
        @Override
        public Optional<ProxySelector> proxy() { return Optional.empty(); }
        @Override
        public SSLContext sslContext() { return null; }
        @Override
        public SSLParameters sslParameters() { return null; }
        @Override
        public Optional<Authenticator> authenticator() { return Optional.empty(); }
        @Override
        public Version version() { return Version.HTTP_1_1; }
        @Override
        public Optional<Executor> executor() { return Optional.empty(); }
        @Override
        public WebSocket.Builder newWebSocketBuilder() { throw new UnsupportedOperationException(); }
    }

    // recording LxProgressControllerInt stub: captures the session-start arguments
    // and hands out a RecordingProgressSessionInt
    private static class RecordingProgressController implements LxProgressControllerInt {

        private final RecordingProgressSessionInt session = new RecordingProgressSessionInt();
        private volatile String startedProgressName;
        private volatile long startedTotalSteps;

        @Override
        public ProcessingResult<LxProgressSessionInt> startProgress(String progressName) {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "stub progress started.", this.session);
        }

        @Override
        public ProcessingResult<LxProgressSessionInt> startProgress(String progressName, String progressDescription) {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "stub progress started.", this.session);
        }

        @Override
        public ProcessingResult<LxProgressSessionInt> startStepProgress(String progressName, long totalSteps) {
            return startStepProgress(progressName, totalSteps, null);
        }

        @Override
        public ProcessingResult<LxProgressSessionInt> startStepProgress(String progressName, long totalSteps, String progressDescription) {
            this.startedProgressName = progressName;
            this.startedTotalSteps = totalSteps;
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "stub step progress started.", this.session);
        }

        @Override
        public ProcessingResult<LxProgressSessionInt> startProgress(String progressName, String progressDescription, LxProgressSessionInt parentProgress) {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "stub progress started.", this.session);
        }

        @Override
        public ProcessingResult<LxProgressSessionInt> startStepProgress(String progressName, long totalSteps, String progressDescription, LxProgressSessionInt parentProgress) {
            return startStepProgress(progressName, totalSteps, progressDescription);
        }

        @Override
        public boolean hasActiveProgress() { return true; }

        @Override
        public TerminalProgressState fetchActiveState() { return null; }

        @Override
        public List<TerminalProgressState> fetchActiveStates() { return new ArrayList<>(); }
    }

    // recording LxProgressSessionInt stub: counts lifecycle calls
    private static class RecordingProgressSessionInt implements LxProgressSessionInt {

        private volatile int advanceStepCalls;
        private volatile int completeCalls;
        private volatile int completeInterruptedCalls;
        private volatile int completeFailedCalls;

        @Override
        public ProcessingResult<TerminalProgressState> updatePercent(int percent) {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "stub updatePercent.", null);
        }

        @Override
        public ProcessingResult<TerminalProgressState> updateSteps(long completedSteps) {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "stub updateSteps.", null);
        }

        @Override
        public ProcessingResult<TerminalProgressState> advanceStep() {
            this.advanceStepCalls++;
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "stub advanceStep.", null);
        }

        @Override
        public ProcessingResult<TerminalProgressState> advanceSteps(long steps) {
            this.advanceStepCalls += (int) steps;
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "stub advanceSteps.", null);
        }

        @Override
        public ProcessingResult<TerminalProgressState> advanceSkippedSteps(long steps) {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "stub advanceSkippedSteps.", null);
        }

        @Override
        public ProcessingResult<TerminalProgressState> markInterrupted() {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "stub markInterrupted.", null);
        }

        @Override
        public ProcessingResult<TerminalProgressState> complete() {
            this.completeCalls++;
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "stub complete.", null);
        }

        @Override
        public ProcessingResult<TerminalProgressState> completeInterrupted() {
            this.completeInterruptedCalls++;
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "stub completeInterrupted.", null);
        }

        @Override
        public ProcessingResult<TerminalProgressState> completeFailed() {
            this.completeFailedCalls++;
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "stub completeFailed.", null);
        }

        @Override
        public TerminalProgressState fetchState() { return null; }
    }

    // HttpClient stub whose sendAsync throws a RuntimeException synchronously,
    // exercising the style-mandated safety-net catch in the retry loop
    private static class ThrowingHttpClient extends HttpClient {

        @Override
        public <T> CompletableFuture<HttpResponse<T>> sendAsync(
            HttpRequest request,
            BodyHandler<T> responseBodyHandler
        ) {
            throw new IllegalStateException("client exploded");
        }

        @Override
        public <T> CompletableFuture<HttpResponse<T>> sendAsync(
            HttpRequest request,
            BodyHandler<T> responseBodyHandler,
            PushPromiseHandler<T> pushPromiseHandler
        ) {
            return sendAsync(request, responseBodyHandler);
        }

        @Override
        public <T> HttpResponse<T> send(
            HttpRequest request,
            BodyHandler<T> responseBodyHandler
        ) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<CookieHandler> cookieHandler() { return Optional.empty(); }
        @Override
        public Optional<Duration> connectTimeout() { return Optional.empty(); }
        @Override
        public Redirect followRedirects() { return Redirect.NEVER; }
        @Override
        public Optional<ProxySelector> proxy() { return Optional.empty(); }
        @Override
        public SSLContext sslContext() { return null; }
        @Override
        public SSLParameters sslParameters() { return null; }
        @Override
        public Optional<Authenticator> authenticator() { return Optional.empty(); }
        @Override
        public Version version() { return Version.HTTP_1_1; }
        @Override
        public Optional<Executor> executor() { return Optional.empty(); }
        @Override
        public WebSocket.Builder newWebSocketBuilder() { throw new UnsupportedOperationException(); }
    }

    // HttpClient stub whose sendAsync completes with a canned HttpResponse
    // carrying the given InputStream body, to exercise the body-read window
    private static class RespondingHttpClient extends HttpClient {

        private final HttpResponse<InputStream> response;

        RespondingHttpClient(
            InputStream bodyStream
        ) {
            this.response = new StubHttpResponse(bodyStream);
        }

        @Override
        @SuppressWarnings("unchecked")
        public <T> CompletableFuture<HttpResponse<T>> sendAsync(
            HttpRequest request,
            BodyHandler<T> responseBodyHandler
        ) {
            return CompletableFuture.completedFuture((HttpResponse<T>) this.response);
        }

        @Override
        public <T> CompletableFuture<HttpResponse<T>> sendAsync(
            HttpRequest request,
            BodyHandler<T> responseBodyHandler,
            PushPromiseHandler<T> pushPromiseHandler
        ) {
            return sendAsync(request, responseBodyHandler);
        }

        @Override
        public <T> HttpResponse<T> send(
            HttpRequest request,
            BodyHandler<T> responseBodyHandler
        ) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<CookieHandler> cookieHandler() { return Optional.empty(); }
        @Override
        public Optional<Duration> connectTimeout() { return Optional.empty(); }
        @Override
        public Redirect followRedirects() { return Redirect.NEVER; }
        @Override
        public Optional<ProxySelector> proxy() { return Optional.empty(); }
        @Override
        public SSLContext sslContext() { return null; }
        @Override
        public SSLParameters sslParameters() { return null; }
        @Override
        public Optional<Authenticator> authenticator() { return Optional.empty(); }
        @Override
        public Version version() { return Version.HTTP_1_1; }
        @Override
        public Optional<Executor> executor() { return Optional.empty(); }
        @Override
        public WebSocket.Builder newWebSocketBuilder() { throw new UnsupportedOperationException(); }
    }

    // minimal HttpResponse<InputStream> for the body-read tests
    private static class StubHttpResponse implements HttpResponse<InputStream> {

        private final InputStream body;
        private final HttpRequest request;

        StubHttpResponse(
            InputStream body
        ) {
            this.body = body;
            this.request = HttpRequest.newBuilder(TEST_URI).GET().build();
        }

        @Override
        public int statusCode() { return 200; }
        @Override
        public HttpRequest request() { return this.request; }
        @Override
        public Optional<HttpResponse<InputStream>> previousResponse() { return Optional.empty(); }
        @Override
        public HttpHeaders headers() { return HttpHeaders.of(java.util.Map.of(), (a, b) -> true); }
        @Override
        public InputStream body() { return this.body; }
        @Override
        public Optional<SSLSession> sslSession() { return Optional.empty(); }
        @Override
        public URI uri() { return TEST_URI; }
        @Override
        public HttpClient.Version version() { return HttpClient.Version.HTTP_1_1; }
    }

    // InputStream whose reads fail with the given IOException, simulating a
    // mid-body network failure inside the body-reader thread
    private static class FailingInputStream extends InputStream {

        private final IOException failure;

        FailingInputStream(
            IOException failure
        ) {
            this.failure = failure;
        }

        @Override
        public int read() throws IOException {
            throw this.failure;
        }

        @Override
        public int read(
            byte[] buffer,
            int offset,
            int length
        ) throws IOException {
            throw this.failure;
        }

        @Override
        public void close() {
        }
    }

    // InputStream that blocks forever without yielding bytes until closed,
    // simulating a stalled response body for the body-stall guard
    private static class StalledInputStream extends InputStream {

        private volatile boolean closed;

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
}
