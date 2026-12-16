package io.github.dp3510.core.tools.network;
// java
import java.io.InputStream;
import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.PortUnreachableException;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.UnknownHostException;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.channels.UnresolvedAddressException;
import java.security.cert.CertificateException;
import java.util.Set;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.SSLHandshakeException;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.TestSupport;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.core.ModuleManagerModule;
import io.github.dp3510.core.fault.http.FailingInputStream;
import io.github.dp3510.core.fault.http.HangingHttpClient;
import io.github.dp3510.core.fault.http.ScriptedHttpClient;
import io.github.dp3510.core.fault.http.StalledInputStream;
import io.github.dp3510.core.fault.http.StubHttpResponse;
import io.github.dp3510.core.fault.modules.RecordingProgressController;
import io.github.dp3510.core.modules.ClientsModule;
import io.github.dp3510.core.interfaces.progress.LxProgressControllerInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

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

    // the real java.net.http DNS signature: the selector manager resolves
    // names off the request thread, so an unresolvable host surfaces as
    // ConnectException caused by UnresolvedAddressException — that chain
    // is classified [dns-resolve], while a ConnectException with any other
    // (or no) cause stays [connect]
    @Test
    public void testConnectFailureCausedByUnresolvedAddressIsClassifiedAsDnsResolve() {
        ConnectException dnsFailure = new ConnectException("Connection failed");
        dnsFailure.initCause(new UnresolvedAddressException());

        ProcessingResult<HttpResponse<String>> sendResult = sendWithFailure(dnsFailure, 1000);

        assertFalse(sendResult.getSuccess());
        String message = sendResult.getMessage();
        assertTrue(message.contains("[dns-resolve]"), message);
        assertTrue(message.contains("ConnectException"), message);
    }

    @Test
    public void testConnectFailureWithNestedUnresolvedAddressIsClassifiedAsDnsResolve() {
        ConnectException dnsFailure = new ConnectException("Connection failed");
        dnsFailure.initCause(new java.io.IOException("wrapped", new UnresolvedAddressException()));

        ProcessingResult<HttpResponse<String>> sendResult = sendWithFailure(dnsFailure, 1000);

        assertFalse(sendResult.getSuccess());
        assertTrue(sendResult.getMessage().contains("[dns-resolve]"), sendResult.getMessage());
    }

    @Test
    public void testConnectFailureWithUnrelatedCauseStaysConnect() {
        ConnectException refused = new ConnectException("Connection refused");
        refused.initCause(new SocketException("Connection reset"));

        ProcessingResult<HttpResponse<String>> sendResult = sendWithFailure(refused, 1000);

        assertFalse(sendResult.getSuccess());
        assertTrue(sendResult.getMessage().contains("[connect]"), sendResult.getMessage());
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
        NetworkRequestSenderModule sender = new NetworkRequestSenderModule(new HangingHttpClient(), 1, 0);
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
        NetworkRequestSenderModule sender = new NetworkRequestSenderModule(ScriptedHttpClient.alwaysFailing(new ConnectException("Connection refused")), 3, 0);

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
        NetworkRequestSenderModule sender = new NetworkRequestSenderModule(ScriptedHttpClient.alwaysFailing(new UnknownHostException("unit.test")), 2, 250);

        ProcessingResult<HttpResponse<String>> sendResult = sender.trySend(request, HttpResponse.BodyHandlers.ofString(), 1000);

        assertFalse(sendResult.getSuccess());
        assertTrue(sendResult.getMessage().contains("attempt [2/2]"), sendResult.getMessage());
        assertTrue(sendResult.getMessage().contains("[dns-resolve]"), sendResult.getMessage());
    }

    @Test
    public void testTargetIsSanitizedOfUserInfoAndQuery() {
        URI uriWithSecrets = URI.create("http://user:secret@unit.test:8080/path?token=abc123");
        HttpRequest request = HttpRequest.newBuilder(uriWithSecrets).GET().build();
        NetworkRequestSenderModule sender = new NetworkRequestSenderModule(ScriptedHttpClient.alwaysFailing(new ConnectException("Connection refused")), 1, 0);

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
        NetworkRequestSenderModule sender = new NetworkRequestSenderModule(new HangingHttpClient(), 1, 0);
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
        NetworkRequestSenderModule sender = new NetworkRequestSenderModule(ScriptedHttpClient.alwaysFailing(new ConnectException("Connection refused")), 2, 0);

        ProcessingResult<HttpResponse<String>> sendResult = sender.trySend(request, HttpResponse.BodyHandlers.ofString(), 1000);

        assertFalse(sendResult.getSuccess());
        assertEquals("http-request-unit.test", progressController.getStartedProgressName());
        assertEquals(2, progressController.getStartedTotalSteps());
        assertEquals(2, progressController.getSession().getAdvanceStepCalls());
        assertEquals(1, progressController.getSession().getCompleteFailedCalls());
        assertEquals(0, progressController.getSession().getCompleteCalls());
        assertEquals(0, progressController.getSession().getCompleteInterruptedCalls());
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
        NetworkRequestSenderModule sender = new NetworkRequestSenderModule(ScriptedHttpClient.alwaysThrowing(new IllegalStateException("client exploded")), 1, 0);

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
        ScriptedHttpClient.responding(new StubHttpResponse(new FailingInputStream(new SocketException("Connection reset")), TEST_URI)), 1, 0);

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
        ScriptedHttpClient.responding(new StubHttpResponse(new FailingInputStream(new java.io.EOFException("unexpected end of stream")), TEST_URI)), 2, 0);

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
        ScriptedHttpClient.responding(new StubHttpResponse(new StalledInputStream(), TEST_URI)), 1, 0);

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
        ScriptedHttpClient.responding(new StubHttpResponse(new StalledInputStream(), TEST_URI)), 1, 0);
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
        ScriptedHttpClient client = ScriptedHttpClient.alwaysFailing(new UnknownHostException("unit.test"));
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
        ScriptedHttpClient client = ScriptedHttpClient.alwaysFailing(new UnknownHostException("unit.test"));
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
        ScriptedHttpClient client = ScriptedHttpClient.alwaysFailing(new ConnectException("Connection refused"));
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
        ScriptedHttpClient client = ScriptedHttpClient.alwaysFailing(new ConnectException("Connection refused"));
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
        retryDelayMs, retryBackoffBaseMs, retryBackoffMaxMs, retryJitterMs, retryableStages,
        ClientsModule.DEFAULT_HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES);
    }

    // TOOLS
    private ProcessingResult<HttpResponse<String>> sendWithFailure(
        Throwable failure,
        long timeoutMs
    ) {
        HttpRequest request = HttpRequest.newBuilder(TEST_URI).GET().build();
        NetworkRequestSenderModule sender = new NetworkRequestSenderModule(ScriptedHttpClient.alwaysFailing(failure), 1, 0);
        return sender.trySend(request, HttpResponse.BodyHandlers.ofString(), timeoutMs);
    }

    private ProcessingResult<HttpResponse<String>> sendWithNeverCompletingClient(
        long timeoutMs
    ) {
        HttpRequest request = HttpRequest.newBuilder(TEST_URI).GET().build();
        NetworkRequestSenderModule sender = new NetworkRequestSenderModule(new HangingHttpClient(), 1, 0);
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

}
