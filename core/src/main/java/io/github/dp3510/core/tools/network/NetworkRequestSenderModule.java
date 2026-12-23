package io.github.dp3510.core.tools.network;
// java
import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.PortUnreachableException;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandler;
import java.net.http.HttpTimeoutException;
import java.nio.channels.UnresolvedAddressException;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.security.cert.CertificateException;
import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import javax.net.ssl.SSLException;
// mvn
// own
import io.github.dp3510.core.modules.ClientsModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.lifecycle.LxTeardownInt;
import io.github.dp3510.core.interfaces.lifecycle.TeardownOwnership;
import io.github.dp3510.core.interfaces.network.LxNetworkClientInt;
import io.github.dp3510.core.interfaces.progress.LxProgressControllerInt;
import io.github.dp3510.core.interfaces.progress.LxProgressSessionInt;
import io.github.dp3510.core.tools.progress.TerminalProgressState;

// fixed-root universal egress module; stage vocabulary for classified failures is
// NetworkRequestStage (VALIDATION, ADMISSION, DNS_RESOLVE, CONNECT, TLS_HANDSHAKE,
// REQUEST_WRITE, RESPONSE_HEADERS, BODY_READ, TIMEOUT, INTERRUPTED, UNKNOWN).
// Stage inference is documented on the enum: neither java.net.http nor the
// OkHttpHttpClientImpl adapter exposes granular phase hooks, so stages are
// inferred from the exception type plus the operational context (send window
// vs body-read window); ambiguous cases are reported at the caller's context
// stage ([unknown] for the send window, [body-read] for the body window).
// The OkHttp adapter surfaces java.net exception types through the same
// java.net.http facade, plus two package-private markers:
// HttpClientAdmissionSaturatedException (bounded sendAsync admission
// rejected BEFORE the call was enqueued — provably pre-send, mapped to
// [admission]) and HttpResponseBodyReadException (ANY post-header body
// materialization failure — transport read errors and per-response/aggregate
// cap rejections — mapped to [body-read], restoring the stage the JDK
// streaming path produced).
//
// TRUST BOUNDARY (B-EXCEPTION-ECHO / SEC-002): the consolidated final failure
// result embeds the deepest cause's getMessage() (see classifyFailure) and is
// emitted to the configured console/file sinks by toFinalResult. Only the
// sanitized [target] is redacted — exception message text is
// consumer/peer-controlled (custom HttpClient implementations, TLS peers and
// BodyHandlers may embed arbitrary strings, including secret material), so
// callers must treat echoed cause messages as untrusted log content. Core
// never places its own managed secrets (the Vault token header, the
// secret-store path) into these messages. Embedded cause text IS sanitized
// before echo (audit F-02 / SEC-002): sanitizeExceptionMessage strips control
// characters, redacts values of known sensitive request headers and caps the
// length, and the throwable attached for the stack-trace payload is replaced
// by a sanitized mirror chain (sanitizeThrowableForEcho) because
// ExceptionDiagnostics prints raw chain messages; scrubbing arbitrary
// exception text cannot be
// exhaustive, so the boundary is still documented rather than fully filtered.
//
// ADMISSION-CONTROL EXEMPTION (lifecycle-hardening c-03, documented
// per spec): this module deliberately does NOT consult
// LxAdmissionPolicyInt. Two reasons: (1) bootstrap-time fetches —
// Vault secret retrieval and any L2 bootstrap HTTP — run while the
// lifecycle is BASIC_STARTED, a state where workload admission is
// owned by planner-A's bootstrap gating, not the degraded-state
// policy; and (2) EMERGENCY can only be latched POST-bootstrap (the
// first OOM or an explicit report), by which point in-flight fetches
// are legitimately admitted work finishing under the c-01 contract
// ("in-flight work continues to completion"). Gating NEW sends here
// would also block operator recovery fetches (e.g. a manual Vault
// pull) precisely when the runtime is degraded. The WORKLOAD/
// NETWORK_REQUEST shed happens at the workload-submit and
// worker-pool-submit gates instead; if a future embedder needs
// per-request egress shedding it can wrap LxNetworkClientInt.
// lifecycle-hardening b-03: implements LxTeardownInt so the shutdown
// teardown walk releases the lazily created body-reader executor on
// NON-exiting shutdowns — the module has no close hook of its own and
// the daemon readers would otherwise survive in-process. Post-stop
// resolveBodyReaderExecutor() returns null (never recreates) and
// readStreamBody already maps that to a clean BODY_READ error.
public class NetworkRequestSenderModule implements LxNetworkClientInt, LxTeardownInt {

    // requests carrying this header address a secret store (Vault): the URI
    // path embeds the secret-store coordinate, so it is redacted from every
    // sanitized log target — scheme, host and port are kept for diagnostics
    private static final String SECRET_STORE_TOKEN_HEADER = "X-Vault-Token";
    private static final String REDACTED_URI_PATH = "/***";

    // SEC-002 (F-02): echoed cause messages are sanitized before they reach the
    // consolidated failure result — control characters are stripped (log/ANSI
    // injection), values of known sensitive request headers are redacted and
    // the text is capped so a hostile peer cannot flood the log sinks
    private static final int MAX_EXCEPTION_MESSAGE_LENGTH = 500;
    private static final String TRUNCATED_EXCEPTION_MESSAGE_MARKER = "...[truncated]";
    private static final String REDACTED_SENSITIVE_HEADER_VALUE = "[redacted]";
    private static final Set<String> SENSITIVE_HEADER_NAMES = Set.of(
        "authorization",
        "proxy-authorization",
        "x-api-key",
        "api-key",
        "x-auth-token",
        "x-vault-token",
        "cookie");

    // BUG-004 (F-02): hard ceiling for the configured body-reader pool size so
    // a misconfigured env value cannot create an unbounded thread pool
    private static final int MAX_BODY_READER_POOL_SIZE = 64;

    private HttpClient client;
    private int maxAttempts = 5;

    // BUG-004 (F-02): lazily created shared bounded pool of daemon threads
    // that drains streaming response bodies; the module has no close hook and
    // daemon threads never block JVM shutdown, matching the HttpClient
    // selector-thread lifecycle model
    private volatile ThreadPoolExecutor bodyReaderExecutor;

    // F-28: opt-in backpressure permits matching the executor queue capacity;
    // published before bodyReaderExecutor inside the creation lock so a
    // reader that observes the executor also observes its semaphore
    private volatile Semaphore bodyReaderQueuePermits;

    // lifecycle-hardening b-03: CAS latch set by stop() BEFORE the
    // executor snapshot/shutdown; resolveBodyReaderExecutor() checks it
    // first (and again inside the creation lock) so a stopped sender can
    // never hand out — or lazily recreate — a body-reader executor
    private final AtomicBoolean STOPPED = new AtomicBoolean(false);

    // bounded second await after shutdownNow() interrupts queued/daemon
    // readers; short by design — interrupted in-flight stream reads
    // surface as BODY_READ failures to their senders' callers
    private static final long BODY_READER_POST_INTERRUPT_AWAIT_MILLIS = 1000L;

    // retry timing fields use -1 as "not configured": an explicitly passed
    // non-negative value always wins, while unset values fall back to the
    // CLIENTS_MODULE environment configuration and finally to the historical
    // defaults (fixed delay, all failure stages retryable)
    private long retryDelayMs = -1;
    private long retryBackoffBaseMs = -1;
    private long retryBackoffMaxMs = -1;
    private long retryJitterMs = -1;
    private Set<String> retryableFailureStages;

    // the no-arg constructor leaves [client] unset: every send then resolves
    // the preferred shared HttpClient from ModuleManager at call time, so the
    // fixed-root module always tracks rebuilt CUSTOM/DEFAULT/TRUST_EVERY_ONE clients
    public NetworkRequestSenderModule(

    ) {
        this.client = null;
    }

    public NetworkRequestSenderModule(
        HttpClient client
    ) {
        this.client = client;
    }

    public NetworkRequestSenderModule(
        HttpClient client,
        int maxAttempts
    ) {
        this(client, maxAttempts, -1);
    }

    public NetworkRequestSenderModule(
        HttpClient client,
        int maxAttempts,
        long retryDelayMs
    ) {
        this(client, maxAttempts, retryDelayMs, -1, -1, -1, null);
    }

    public NetworkRequestSenderModule(
        HttpClient client,
        int maxAttempts,
        long retryDelayMs,
        long retryBackoffBaseMs,
        long retryBackoffMaxMs,
        long retryJitterMs,
        Set<String> retryableFailureStages
    ) {
        this.client = client;
        this.maxAttempts = maxAttempts;
        this.retryDelayMs = retryDelayMs < 0 ? -1 : retryDelayMs;
        this.retryBackoffBaseMs = retryBackoffBaseMs < 0 ? -1 : retryBackoffBaseMs;
        this.retryBackoffMaxMs = retryBackoffMaxMs < 0 ? -1 : retryBackoffMaxMs;
        this.retryJitterMs = retryJitterMs < 0 ? -1 : retryJitterMs;
        this.retryableFailureStages = retryableFailureStages;
    }

    private HttpClient resolveClient() {
        try {
            if (this.client != null)
                return this.client;

            return ModuleManager.getPreferredHttpClient();
        }
        catch (RuntimeException e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving the HTTP client for the network request sender.", e);
            return null;
        }
    }

    // the response-body cap comes from CLIENTS_MODULE when configured; a missing
    // module or a non-positive value falls back to the safe framework default so
    // programmatic senders without ModuleManager wiring stay bounded too
    private long resolveMaxResponseBodyBytes() {
        try {
            ClientsModule clientsModule = ModuleManager.getClientsModule();
            if (clientsModule == null)
                return ClientsModule.DEFAULT_HTTP_RESPONSE_MAX_BODY_BYTES;

            long configuredMaxBodyBytes = clientsModule.HTTP_RESPONSE_MAX_BODY_BYTES;
            if (configuredMaxBodyBytes <= 0)
                return ClientsModule.DEFAULT_HTTP_RESPONSE_MAX_BODY_BYTES;

            return configuredMaxBodyBytes;
        }
        catch (RuntimeException e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving the HTTP response body size limit.", e);
            return ClientsModule.DEFAULT_HTTP_RESPONSE_MAX_BODY_BYTES;
        }
    }

    // the aggregate in-flight body budget (ur-15 / DEV-003) comes from
    // CLIENTS_MODULE when configured; a missing module or a non-positive value
    // falls back to the safe framework default, same resolution contract as
    // the per-response cap above
    private long resolveAggregateMaxBodyBytes() {
        try {
            ClientsModule clientsModule = ModuleManager.getClientsModule();
            if (clientsModule == null)
                return ClientsModule.DEFAULT_HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES;

            long configuredAggregateMaxBodyBytes = clientsModule.HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES;
            if (configuredAggregateMaxBodyBytes <= 0)
                return ClientsModule.DEFAULT_HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES;

            return configuredAggregateMaxBodyBytes;
        }
        catch (RuntimeException e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving the aggregate HTTP response body budget.", e);
            return ClientsModule.DEFAULT_HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES;
        }
    }

    // resolved retry policy for one send; constructor-provided values (>= 0)
    // take precedence over CLIENTS_MODULE environment values, which in turn
    // fall back to the historical defaults (0 ms fixed delay, every stage
    // retryable) when the module is missing or not configured
    private RetryPolicy resolveRetryPolicy() {
        try {
            ClientsModule clientsModule = ModuleManager.getClientsModule();
            boolean envConfigured = clientsModule != null && clientsModule.ARE_SET;

            return new RetryPolicy(
            this.retryDelayMs >= 0 ? this.retryDelayMs : (envConfigured ? Math.max(0, clientsModule.HTTP_REQUESTS_RETRY_DELAY_MS) : 0),
            this.retryBackoffBaseMs >= 0 ? this.retryBackoffBaseMs : (envConfigured ? Math.max(0, clientsModule.HTTP_REQUESTS_RETRY_BACKOFF_BASE_MS) : 0),
            this.retryBackoffMaxMs >= 0 ? this.retryBackoffMaxMs : (envConfigured ? Math.max(0, clientsModule.HTTP_REQUESTS_RETRY_BACKOFF_MAX_MS) : 0),
            this.retryJitterMs >= 0 ? this.retryJitterMs : (envConfigured ? Math.max(0, clientsModule.HTTP_REQUESTS_RETRY_JITTER_MS) : 0),
            this.retryableFailureStages != null ? this.retryableFailureStages : (envConfigured ? clientsModule.HTTP_REQUESTS_RETRYABLE_FAILURE_STAGES : null));
        }
        catch (RuntimeException e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving the HTTP request retry policy.", e);
            return new RetryPolicy(0, 0, 0, 0, null);
        }
    }

    // deterministic delay before the next attempt: exponential backoff
    // (base * 2^(failedAttempt-1), saturated and capped by the configured max)
    // when a backoff base is set — it replaces the fixed delay — otherwise the
    // fixed delay; jitter is added separately at sleep time
    private long computeRetryDelayMs(
        RetryPolicy policy,
        int failedAttempt
    ) {
        try {
            if (policy == null)
                return 0;

            if (policy.backoffBaseMs <= 0)
                return Math.max(0, policy.delayMs);

            long delayMs = policy.backoffBaseMs;
            for (int i = 1; i < failedAttempt; i++) {
                if (delayMs > Long.MAX_VALUE / 2) {
                    delayMs = Long.MAX_VALUE;
                    break;
                }
                delayMs *= 2;
            }
            if (policy.backoffMaxMs > 0 && delayMs > policy.backoffMaxMs)
                delayMs = policy.backoffMaxMs;

            return delayMs;
        }
        catch (RuntimeException e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while computing the HTTP request retry delay.", e);
            return 0;
        }
    }

    // failure-class gate: an empty allowlist (the default) keeps every stage
    // retryable; a configured allowlist retries only matching stage tags
    private boolean isRetryableStage(
        NetworkRequestStage stage
    ) {
        try {
            if (stage == null)
                return true;

            RetryPolicy policy = resolveRetryPolicy();
            if (policy == null || policy.retryableStages == null || policy.retryableStages.isEmpty())
                return true;

            return policy.retryableStages.contains(stage.getTag());
        }
        catch (RuntimeException e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while checking the retryable failure stages.", e);
            return true;
        }
    }

    // BUG-002 (F-02): the env opt-in that allows retrying non-idempotent
    // methods; unset or non-ARE_SET CLIENTS_MODULE keeps the safe default
    private boolean resolveRetryNonIdempotentMethods() {
        try {
            ClientsModule clientsModule = ModuleManager.getClientsModule();
            return clientsModule != null
            && clientsModule.ARE_SET
            && clientsModule.HTTP_REQUESTS_RETRY_NON_IDEMPOTENT_METHODS;
        }
        catch (RuntimeException e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving the non-idempotent retry opt-in.", e);
            return false;
        }
    }

    // idempotent methods per RFC 9110 semantics: repeating them cannot
    // duplicate a server-side effect, so they keep the full retry budget
    private boolean isIdempotentMethod(
        String method
    ) {
        if (method == null)
            return false;

        return "GET".equalsIgnoreCase(method)
        || "HEAD".equalsIgnoreCase(method)
        || "OPTIONS".equalsIgnoreCase(method)
        || "PUT".equalsIgnoreCase(method)
        || "DELETE".equalsIgnoreCase(method)
        || "TRACE".equalsIgnoreCase(method);
    }

    // stages that prove the request bytes never left this JVM: a DNS, connect,
    // TLS or adapter-admission failure means nothing was sent, so even a
    // non-idempotent retry cannot duplicate a server-side effect. ADMISSION
    // qualifies because the OkHttp adapter rejects saturated sendAsync calls
    // before the Call is even enqueued — the rejection is provably local
    private boolean isDefinitelyPreSendStage(
        NetworkRequestStage stage
    ) {
        return stage == NetworkRequestStage.DNS_RESOLVE
        || stage == NetworkRequestStage.CONNECT
        || stage == NetworkRequestStage.TLS_HANDSHAKE
        || stage == NetworkRequestStage.ADMISSION;
    }

    // BUG-002 (F-02): per-send retry gate on top of the stage allowlist —
    // idempotent methods retry every allowlisted stage; non-idempotent methods
    // retry only when the env opt-in is set AND the failure stage is provably
    // pre-send (timeouts, body reads and unclassified failures are ambiguous:
    // the request may already have been delivered, so they never retry)
    private boolean isRetryPermittedForMethod(
        NetworkRequestStage stage,
        boolean idempotentMethod
    ) {
        try {
            if (idempotentMethod)
                return true;

            if (!resolveRetryNonIdempotentMethods())
                return false;

            return isDefinitelyPreSendStage(stage);
        }
        catch (RuntimeException e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while checking the HTTP method retry permission.", e);
            return false;
        }
    }

    // BUG-002 (F-02): the effective attempt budget for one send — non-
    // idempotent methods collapse to a single attempt unless the env opt-in
    // is set; the result feeds both the retry loop and the step-progress
    // total so progress reporting stays accurate
    private int resolveEffectiveMaxAttempts(
        HttpRequest request
    ) {
        try {
            if (request == null || this.maxAttempts <= 1)
                return this.maxAttempts;

            if (isIdempotentMethod(request.method()) || resolveRetryNonIdempotentMethods())
                return this.maxAttempts;

            return 1;
        }
        catch (RuntimeException e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving the effective HTTP request attempt budget.", e);
            return 1;
        }
    }

    // SEC-002 (F-02): values of known sensitive request headers are collected
    // once per send so classifyFailure can redact them when a peer echoes
    // them back inside an exception message; java.net.http already returns
    // header names in lowercase
    private Set<String> collectSensitiveHeaderValues(
        HttpRequest request
    ) {
        try {
            Set<String> sensitiveValues = new HashSet<>();
            if (request == null)
                return sensitiveValues;

            Map<String, List<String>> headers = request.headers().map();
            for (Map.Entry<String, List<String>> header : headers.entrySet()) {
                if (!SENSITIVE_HEADER_NAMES.contains(header.getKey().toLowerCase()))
                    continue;

                List<String> headerValues = header.getValue();
                for (int i = 0; i < headerValues.size(); i++) {
                    String headerValue = headerValues.get(i);
                    if (headerValue != null && !headerValue.isEmpty())
                        sensitiveValues.add(headerValue);
                }
            }

            return sensitiveValues;
        }
        catch (RuntimeException e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while collecting the sensitive HTTP header values.", e);
            return new HashSet<>();
        }
    }

    private boolean checkBeforeProcessing(
        String uri,
        HttpRequest request,
        HttpClient client,
        long timeout
    ) {
        if (request == null) {
            ProcessingResult.error(LogStatus.ERROR, "Cannot send the HTTP request because variable [request] is null.");
            return false;
        }
        if (uri == null) {
            ProcessingResult.error(LogStatus.ERROR, "Cannot send the HTTP request because variable [uri] is null.");
            return false;
        }
        if (client == null) {
            ProcessingResult.error(LogStatus.ERROR, "Cannot send the HTTP request because variable [client] is null.");
            return false;
        }
        if (maxAttempts <= 0) {
            ProcessingResult.error(LogStatus.ERROR, "Cannot send the HTTP request because variable [maxAttempts] is less than or equal to zero.");
            return false;
        }
        if (timeout <= 0) {
            ProcessingResult.error(LogStatus.ERROR, "Cannot send the HTTP request because variable [timeout] is less than or equal to zero.");
            return false;
        }


        return true;
    }

    @Override
    public <T> ProcessingResult<HttpResponse<T>> trySend(
        HttpRequest request,
        HttpResponse.BodyHandler<T> bodyHandler
    ) {
        ClientsModule clientsModule = ModuleManager.getClientsModule();
        if (clientsModule == null)
            return ProcessingResult.error(LogStatus.ERROR, "Cannot send the HTTP request because the CLIENTS_MODULE module is null.");

        return processing(request, bodyHandler, clientsModule.HTTP_REQUESTS_TIME_OUT_MS);
    }

    @Override
    public <T> ProcessingResult<HttpResponse<T>> trySend(
        HttpRequest request,
        HttpResponse.BodyHandler<T> bodyHandler,
        long timeout
    ) {
        return processing(request, bodyHandler, timeout);
    }


    private <T> ProcessingResult<HttpResponse<T>> processing(
        HttpRequest request,
        HttpResponse.BodyHandler<T> bodyHandler,
        long timeout
    ) {
        String uri = request == null ? null : request.uri().toString();
        boolean redactPath = request != null
        && request.headers().firstValue(SECRET_STORE_TOKEN_HEADER).isPresent();
        String target = sanitizeUri(uri, redactPath);
        HttpClient effectiveClient = resolveClient();
        if (!checkBeforeProcessing(uri, request, effectiveClient, timeout))
            return ProcessingResult.error(LogStatus.ERROR, "Cannot proceed because validations did not pass.");

        // one step-progress session per request; best-effort, skipped silently
        // when no progress controller is available (headless runs)
        // BUG-002 (F-02): the effective attempt budget collapses to a single
        // attempt for non-idempotent methods unless the env opt-in is set, and
        // SEC-002 (F-02): sensitive header values are collected once so echoed
        // cause messages can be redacted
        int effectiveMaxAttempts = resolveEffectiveMaxAttempts(request);
        Set<String> sensitiveHeaderValues = collectSensitiveHeaderValues(request);
        LxProgressSessionInt progress = startRequestProgress(target, effectiveMaxAttempts);
        long maxResponseBodyBytes = resolveMaxResponseBodyBytes();
        long aggregateMaxBodyBytes = resolveAggregateMaxBodyBytes();
        ProcessingResult<HttpResponse<T>> sendResult = null;
        try {
            sendResult = sendWithRetries(request, bodyHandler, effectiveClient, target, timeout, maxResponseBodyBytes, aggregateMaxBodyBytes, progress, effectiveMaxAttempts, sensitiveHeaderValues);
        }
        catch (RuntimeException e) {
            sendResult = ProcessingResult.error(LogStatus.EXCEPTION, "Unexpected runtime exception while sending the HTTP request for target [" + target + "].", e);
        }
        finally {
            finalizeRequestProgress(progress, sendResult);
        }

        return sendResult;
    }

    private <T> ProcessingResult<HttpResponse<T>> sendWithRetries(
        HttpRequest request,
        HttpResponse.BodyHandler<T> bodyHandler,
        HttpClient effectiveClient,
        String target,
        long timeout,
        long maxResponseBodyBytes,
        long aggregateMaxBodyBytes,
        LxProgressSessionInt progress,
        int effectiveMaxAttempts,
        Set<String> sensitiveHeaderValues
    ) {
        // BUG-002 (F-02): the per-send method gate — non-idempotent requests
        // retry only pre-send failures and only when the env opt-in is set
        boolean idempotentMethod = isIdempotentMethod(request == null ? null : request.method());
        for (int i = 0; i < effectiveMaxAttempts; i++) {
            int attempt = i + 1;
            int attemptsLeft = effectiveMaxAttempts - i - 1;
            boolean willRetry = attemptsLeft >= 1;
            advanceRequestProgress(progress, target);

            CompletableFuture<HttpResponse<T>> responseFuture = null;
            try {
                HttpRequest timedRequest = HttpRequest.newBuilder(request, (name, value) -> true)
                .timeout(Duration.ofMillis(timeout))
                .build();

                // request timeout covers only response headers, future timeout covers headers and not stream bodies
                responseFuture = effectiveClient.sendAsync(timedRequest, bodyHandler);
                HttpResponse<T> response = responseFuture.get(timeout, TimeUnit.MILLISECONDS);

                // stream bodies are read here, under stall timeout
                AttemptOutcome<HttpResponse<T>> bufferedOutcome = tryToBufferStreamBody(response, target, timeout, maxResponseBodyBytes, aggregateMaxBodyBytes, attempt, effectiveMaxAttempts, willRetry, sensitiveHeaderValues);
                ProcessingResult<HttpResponse<T>> bufferedResponseResult = bufferedOutcome.result;
                if (!bufferedResponseResult.getSuccess()) {
                    // the interrupt flag survives into the classified [interrupted] result;
                    // non-allowlisted failure stages fail fast instead of retrying, and
                    // non-idempotent methods retry only provably pre-send failures
                    if (Thread.currentThread().isInterrupted()
                    || !willRetry
                    || !isRetryableStage(bufferedOutcome.stage)
                    || !isRetryPermittedForMethod(bufferedOutcome.stage, idempotentMethod))
                        return toFinalResult(bufferedResponseResult);

                    if (!sleepBeforeRetry(target, attempt, attemptsLeft))
                        return ProcessingResult.error(LogStatus.ERROR, "The thread was interrupted before retrying the HTTP request for target [" + target + "] at attempt [" + attempt + "/" + effectiveMaxAttempts + "].");

                    continue;
                }

                return ProcessingResult.success(LogStatus.INFO, "The HTTP request was sent successfully for target [" + target + "] at attempt [" + attempt + "/" + effectiveMaxAttempts + "].", bufferedResponseResult.getData());
            }
            catch (TimeoutException e) {
                if (responseFuture != null)
                    responseFuture.cancel(true);
                AttemptOutcome<HttpResponse<T>> failureOutcome = classifyFailure(NetworkRequestStage.TIMEOUT, e, target, attempt, effectiveMaxAttempts, willRetry, sensitiveHeaderValues);
                ProcessingResult<HttpResponse<T>> failureResult = failureOutcome.result;
                if (!willRetry || !isRetryableStage(failureOutcome.stage) || !isRetryPermittedForMethod(failureOutcome.stage, idempotentMethod))
                    return toFinalResult(failureResult, e, sensitiveHeaderValues);

                if (!sleepBeforeRetry(target, attempt, attemptsLeft))
                    return ProcessingResult.error(LogStatus.ERROR, "The thread was interrupted before retrying the HTTP request for target [" + target + "] at attempt [" + attempt + "/" + effectiveMaxAttempts + "].");

                continue;
            }
            catch (ExecutionException | CompletionException e) {
                AttemptOutcome<HttpResponse<T>> failureOutcome = classifyFailure(NetworkRequestStage.UNKNOWN, e, target, attempt, effectiveMaxAttempts, willRetry, sensitiveHeaderValues);
                ProcessingResult<HttpResponse<T>> failureResult = failureOutcome.result;
                if (!willRetry || !isRetryableStage(failureOutcome.stage) || !isRetryPermittedForMethod(failureOutcome.stage, idempotentMethod))
                    return toFinalResult(failureResult, e, sensitiveHeaderValues);

                if (!sleepBeforeRetry(target, attempt, attemptsLeft))
                    return ProcessingResult.error(LogStatus.ERROR, "The thread was interrupted before retrying the HTTP request for target [" + target + "] at attempt [" + attempt + "/" + effectiveMaxAttempts + "].");

                continue;
            }
            catch (InterruptedException e) {
                if (responseFuture != null)
                    responseFuture.cancel(true);
                Thread.currentThread().interrupt();
                AttemptOutcome<HttpResponse<T>> interruptedOutcome = classifyFailure(NetworkRequestStage.INTERRUPTED, e, target, attempt, effectiveMaxAttempts, false, sensitiveHeaderValues);
                return toFinalResult(interruptedOutcome.result, e, sensitiveHeaderValues);
            }
            catch (RuntimeException e) {
                return ProcessingResult.error(LogStatus.EXCEPTION, "Unexpected runtime exception while sending the HTTP request at stage [unknown], attempt [" + attempt + "/" + effectiveMaxAttempts + "], target [" + target + "].", e);
            }
        }
        return ProcessingResult.error(LogStatus.ERROR, "All HTTP request attempts were exhausted; failed to send the request for target [" + target + "].");
    }

    // carries a per-attempt failure together with the stage tag that produced
    // it, so the retry loop can apply the HTTP_REQUESTS_RETRYABLE_FAILURE_STAGES
    // allowlist without re-inferring the stage from the result message
    private static final class AttemptOutcome<R> {

        private final ProcessingResult<R> result;
        private final NetworkRequestStage stage;

        private AttemptOutcome(
            ProcessingResult<R> result,
            NetworkRequestStage stage
        ) {
            this.result = result;
            this.stage = stage;
        }
    }

    // resolved per-send retry knobs; zero/empty values mean "not configured"
    // and the historical behavior (fixed 0 ms delay, every stage retryable)
    private static final class RetryPolicy {

        private final long delayMs;
        private final long backoffBaseMs;
        private final long backoffMaxMs;
        private final long jitterMs;
        private final Set<String> retryableStages;

        private RetryPolicy(
            long delayMs,
            long backoffBaseMs,
            long backoffMaxMs,
            long jitterMs,
            Set<String> retryableStages
        ) {
            this.delayMs = delayMs;
            this.backoffBaseMs = backoffBaseMs;
            this.backoffMaxMs = backoffMaxMs;
            this.jitterMs = jitterMs;
            this.retryableStages = retryableStages;
        }
    }

    // walks the cause chain (depth-capped) and matches the §1.2 exception taxonomy;
    // ExecutionException/CompletionException wrappers are unwrapped by the walk and
    // never reported as the cause; unmatched failures stay EXCEPTION at the context stage.
    // Per-attempt results are always built via errorWithoutOutput: the retry loop emits
    // ONE consolidated final result (promoted by toFinalResult on the last attempt) and
    // per-attempt detail goes to the step-progress session, not to log spam.
    // The echoed cause class/message below is consumer/peer-controlled text —
    // see the TRUST BOUNDARY note on the class; it is sanitized by
    // sanitizeExceptionMessage (control characters stripped, sensitive header
    // values redacted, length capped) before it reaches the result message
    private <R> AttemptOutcome<R> classifyFailure(
        NetworkRequestStage stage,
        Throwable throwable,
        String target,
        int attempt,
        int maxAttempts,
        boolean willRetry,
        Set<String> sensitiveHeaderValues
    ) {
        try {
            if (throwable == null)
                return new AttemptOutcome<>(ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "Cannot classify the HTTP request failure because variable [throwable] is null."), stage);

            Throwable matched = null;
            NetworkRequestStage matchedStage = null;
            Throwable ioCandidate = null;
            Throwable deepestCause = throwable;
            Throwable current = throwable;
            int depth = 0;
            while (current != null && depth < 8) {
                if (!isAsyncWrapper(current))
                    deepestCause = current;
                NetworkRequestStage inferredStage = inferStage(current);
                if (inferredStage != null) {
                    matched = current;
                    matchedStage = inferredStage;
                    break;
                }
                if (ioCandidate == null && current instanceof IOException)
                    ioCandidate = current;

                current = current.getCause();
                depth++;
            }

            if (matched == null && ioCandidate != null) {
                matched = ioCandidate;
                matchedStage = stage == null ? NetworkRequestStage.UNKNOWN : stage;
            }

            NetworkRequestStage outcomeStage;
            String causeDescription;
            if (matched == null) {
                outcomeStage = stage == null ? NetworkRequestStage.UNKNOWN : stage;
                // report the deepest unmatched cause: ExecutionException/
                // CompletionException wrappers are never reported as the cause (§1.2)
                causeDescription = "Unclassified cause [" + deepestCause.getClass().getSimpleName() + ": " + sanitizeExceptionMessage(deepestCause.getMessage(), sensitiveHeaderValues) + "]";
            }
            else {
                outcomeStage = matchedStage;
                causeDescription = describeCause(matched) + " [" + matched.getClass().getSimpleName() + ": " + sanitizeExceptionMessage(matched.getMessage(), sensitiveHeaderValues) + "]";
            }

            // the retry note reflects the same stage gate the retry loop applies,
            // so a non-allowlisted failure never claims a retry will follow
            boolean retryAllowed = willRetry && isRetryableStage(outcomeStage);
            LogStatus failureLogStatus = matched == null ? LogStatus.EXCEPTION : LogStatus.ERROR;
            return new AttemptOutcome<>(ProcessingResult.errorWithoutOutput(failureLogStatus,
            buildFailureMessage(outcomeStage.getTag(), causeDescription, target, attempt, maxAttempts, retryAllowed)), outcomeStage);
        }
        catch (RuntimeException e) {
            return new AttemptOutcome<>(ProcessingResult.errorWithoutOutput(LogStatus.EXCEPTION, "Exception while classifying the HTTP request failure for target [" + target + "]."), stage);
        }
    }

    // §1.3 message contract: stage, attempt N/maxAttempts, sanitized target,
    // local vs remote cause, exception class + message, retry notice
    private String buildFailureMessage(
        String stageTag,
        String causeDescription,
        String target,
        int attempt,
        int maxAttempts,
        boolean willRetry
    ) {
        String retryNote;
        if (willRetry) {
            RetryPolicy policy = resolveRetryPolicy();
            long scheduledDelayMs = computeRetryDelayMs(policy, attempt);
            long jitterMs = policy == null ? 0 : policy.jitterMs;
            if (scheduledDelayMs > 0 || jitterMs > 0) {
                retryNote = "Retry scheduled in [" + scheduledDelayMs + "] ms";
                if (jitterMs > 0)
                    retryNote += " plus up to [" + jitterMs + "] ms jitter";
                retryNote += ".";
            }
            else
                retryNote = "Retrying immediately.";
        }
        else
            retryNote = "No retry will follow; this was the last attempt.";

        return "HTTP request failed at stage [" + stageTag + "], attempt [" + attempt + "/" + maxAttempts + "], target [" + target + "]. " +
        causeDescription + ". " + retryNote;
    }

    // local causes are produced by this JVM (interrupt, local get() deadline,
    // adapter admission saturation); remote causes come from the network
    // stack or the peer
    private String describeCause(
        Throwable matched
    ) {
        if (matched instanceof InterruptedException
        || matched instanceof TimeoutException
        || matched instanceof HttpClientAdmissionSaturatedException)
            return "Local cause";

        // the adapter's body marker wraps BOTH transport read errors (remote)
        // and the per-response/aggregate cap rejections (local guards — the
        // same "Local cause" the JDK streaming path reported for them); the
        // cap messages carry the shared "The response body exceeded" prefix
        if (matched instanceof HttpResponseBodyReadException) {
            String message = matched.getMessage();
            if (message != null && message.startsWith("The response body exceeded"))
                return "Local cause";
        }

        return "Remote cause";
    }

    // async wrappers are transport, never the reported cause (§1.2)
    private boolean isAsyncWrapper(
        Throwable throwable
    ) {
        return throwable instanceof ExecutionException
        || throwable instanceof CompletionException;
    }

    private NetworkRequestStage inferStage(
        Throwable throwable
    ) {
        if (throwable instanceof InterruptedException)
            return NetworkRequestStage.INTERRUPTED;

        if (throwable instanceof TimeoutException
        || throwable instanceof HttpTimeoutException
        || throwable instanceof SocketTimeoutException)
            return NetworkRequestStage.TIMEOUT;

        // OkHttp timeout signal: the adapter's per-request call timeout and
        // OkHttp's AsyncTimeout surface as InterruptedIOException("timeout")
        // or an InterruptedIOException caused by SocketTimeoutException/
        // TimeoutException. EVERY OTHER InterruptedIOException — "executor
        // rejected", "socket closed", or any non-"timeout" message — is
        // ambiguous (dispatcher pool exhaustion mid-flight, torn-down
        // transport) and stays unmatched at the caller's context stage;
        // returning null lets the cause-chain walk continue below it.
        // SocketTimeoutException is an InterruptedIOException subtype but
        // is already claimed by the clause above, so this check can never
        // shadow it
        if (throwable instanceof InterruptedIOException
        && isOkHttpTimeoutSignal(throwable))
            return NetworkRequestStage.TIMEOUT;

        // OkHttpHttpClientImpl markers (same package): the admission
        // rejection is provably pre-send — the request never left this JVM
        if (throwable instanceof HttpClientAdmissionSaturatedException)
            return NetworkRequestStage.ADMISSION;

        // ANY post-header body-materialization failure inside the adapter —
        // transport read errors AND per-response/aggregate cap rejections —
        // restores the [body-read] stage the JDK streaming path produced
        if (throwable instanceof HttpResponseBodyReadException)
            return NetworkRequestStage.BODY_READ;

        if (throwable instanceof UnknownHostException
        || throwable instanceof UnresolvedAddressException)
            return NetworkRequestStage.DNS_RESOLVE;

        if (throwable instanceof SSLException
        || throwable instanceof CertificateException)
            return NetworkRequestStage.TLS_HANDSHAKE;

        // java.net.http resolves names inside the selector manager, so a real
        // DNS failure surfaces as ConnectException caused by
        // java.nio.channels.UnresolvedAddressException instead of
        // UnknownHostException; the connect stage applies only when no
        // unresolved-address cause is present in the chain
        if (throwable instanceof ConnectException
        && hasUnresolvedAddressCause(throwable))
            return NetworkRequestStage.DNS_RESOLVE;

        if (throwable instanceof ConnectException
        || throwable instanceof NoRouteToHostException
        || throwable instanceof PortUnreachableException)
            return NetworkRequestStage.CONNECT;

        // remaining IOException subtypes carry no stage of their own and are
        // reported at the caller's context stage: java.io.EOFException and
        // java.net.ProtocolException (premature close / malformed stream),
        // java.net.SocketException ("Connection reset", "Socket closed",
        // "Broken pipe" — explicitly PINNED unmatched; its specific subtypes
        // SocketTimeoutException/ConnectException/NoRouteToHostException/
        // PortUnreachableException are claimed by the earlier clauses and
        // must never be shadowed by a future generic SocketException rule),
        // ClosedChannelException, and the OkHttp-internal StreamResetException
        // wrapped in IOException (HTTP/2 stream reset is ambiguous about how
        // much of the request reached the peer)
        return null;
    }

    // OkHttp timeout signature check for an InterruptedIOException: true
    // only when the message is "timeout" (OkHttp's AsyncTimeout/call-timeout
    // marker) or the cause chain carries SocketTimeoutException/
    // TimeoutException; every other InterruptedIOException is ambiguous and
    // must NOT classify as TIMEOUT
    private boolean isOkHttpTimeoutSignal(
        Throwable throwable
    ) {
        try {
            String message = throwable.getMessage();
            if (message != null && "timeout".equalsIgnoreCase(message.trim()))
                return true;

            return hasTimeoutCause(throwable);
        }
        catch (RuntimeException e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while checking the failure for the OkHttp timeout signal.", e);
            return false;
        }
    }

    // walks the cause chain below [throwable] (depth-capped like the
    // classifyFailure walk) looking for the OkHttp timeout signature:
    // SocketTimeoutException or java.util.concurrent.TimeoutException
    private boolean hasTimeoutCause(
        Throwable throwable
    ) {
        try {
            Throwable current = throwable == null ? null : throwable.getCause();
            int depth = 0;
            while (current != null && depth < 8) {
                if (current instanceof SocketTimeoutException
                || current instanceof TimeoutException)
                    return true;

                current = current.getCause();
                depth++;
            }

            return false;
        }
        catch (RuntimeException e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while checking the failure cause chain for a timeout cause.", e);
            return false;
        }
    }

    // walks the cause chain below [throwable] (depth-capped like the
    // classifyFailure walk) looking for the java.net.http DNS signature:
    // ConnectException caused — possibly through intermediate wrappers —
    // by java.nio.channels.UnresolvedAddressException
    private boolean hasUnresolvedAddressCause(
        Throwable throwable
    ) {
        try {
            Throwable current = throwable == null ? null : throwable.getCause();
            int depth = 0;
            while (current != null && depth < 8) {
                if (current instanceof UnresolvedAddressException)
                    return true;

                current = current.getCause();
                depth++;
            }

            return false;
        }
        catch (RuntimeException e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while checking the failure cause chain for an unresolved address.", e);
            return false;
        }
    }

    // SEC-002 (F-02): the throwable attached to the final result is echoed
    // into the stack-trace payload by ExceptionDiagnostics, which prints every
    // chain element's raw getMessage() — bypassing the message sanitization.
    // The attached cause is therefore replaced by a sanitized MIRROR chain:
    // each link keeps the original stack trace and carries
    // "originalClassName: sanitizedMessage" as its message, so the diagnostics
    // output stays structurally identical (class names, chain order, root
    // cause) while peer-controlled text — including sensitive header values —
    // cannot reach the log sinks through this channel either. The walk is
    // depth-capped like classifyFailure so a cyclic cause chain cannot loop
    private Throwable sanitizeThrowableForEcho(
        Throwable cause,
        Set<String> sensitiveHeaderValues
    ) {
        try {
            if (cause == null)
                return null;

            Throwable mirrorHead = null;
            Throwable mirrorTail = null;
            Throwable current = cause;
            int depth = 0;
            while (current != null && depth < 10) {
                String echoDescription = current.getClass().getName() + ": " + current.getMessage();
                Exception mirrorLink = new Exception(sanitizeExceptionMessage(echoDescription, sensitiveHeaderValues));
                mirrorLink.setStackTrace(current.getStackTrace());

                if (mirrorHead == null)
                    mirrorHead = mirrorLink;
                else
                    mirrorTail.initCause(mirrorLink);
                mirrorTail = mirrorLink;

                current = current.getCause();
                depth++;
            }

            return mirrorHead;
        }
        catch (RuntimeException e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while sanitizing the HTTP failure cause for echo.", e);
            return null;
        }
    }

    // promotes a quiet per-attempt result into the single consolidated final
    // result; the optional cause keeps the stack trace on send-window failures
    private <R> ProcessingResult<R> toFinalResult(
        ProcessingResult<R> attemptResult,
        Throwable cause,
        Set<String> sensitiveHeaderValues
    ) {
        try {
            if (attemptResult == null)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot proceed because the HTTP request attempt result is null.");

            if (cause != null)
                return ProcessingResult.error(attemptResult.getLogStatus(), attemptResult.getMessage(), sanitizeThrowableForEcho(cause, sensitiveHeaderValues));

            return ProcessingResult.error(attemptResult.getLogStatus(), attemptResult.getMessage());
        }
        catch (RuntimeException e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the final HTTP request result.", e);
        }
    }

    private <R> ProcessingResult<R> toFinalResult(
        ProcessingResult<R> attemptResult
    ) {
        return toFinalResult(attemptResult, null, null);
    }

    private boolean sleepBeforeRetry(
        String target,
        int attempt,
        int leftAttempts
    ) {
        try {
            if (leftAttempts < 1)
                return true;

            ProcessingResult.success(LogStatus.WARNING, "Retrying the HTTP request for target [" + target + "]; attempts left [" + leftAttempts + "] at attempt [" + attempt + "].");

            RetryPolicy policy = resolveRetryPolicy();
            long sleepMs = computeRetryDelayMs(policy, attempt);
            long jitterMs = policy == null ? 0 : policy.jitterMs;
            if (jitterMs > 0) {
                long jitterBound = jitterMs >= Long.MAX_VALUE ? Long.MAX_VALUE : jitterMs + 1;
                sleepMs += ThreadLocalRandom.current().nextLong(jitterBound);
            }
            if (sleepMs > 0)
                Thread.sleep(sleepMs);

            return !Thread.currentThread().isInterrupted();
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    // §1.4: one step-progress session per request, maxAttempts steps, attached to
    // the innermost live session; best-effort — a missing or failing controller
    // never fails the request
    private LxProgressSessionInt startRequestProgress(
        String target,
        int totalSteps
    ) {
        try {
            ModuleManager.initTerminalProgressController();
            LxProgressControllerInt progressController = ModuleManager.getTerminalProgressController();
            if (progressController == null)
                return null;

            ProcessingResult<LxProgressSessionInt> progressStartResult = progressController.startStepProgress(
                "http-request-" + resolveProgressHost(target),
                totalSteps,
                "HTTP request to [" + target + "];");
            if (!progressStartResult.getSuccess() || progressStartResult.getData() == null)
                return null;

            return progressStartResult.getData();
        }
        catch (RuntimeException e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while starting the HTTP request progress session for target [" + target + "].", e);
            return null;
        }
    }

    private void advanceRequestProgress(
        LxProgressSessionInt progress,
        String target
    ) {
        try {
            if (progress == null)
                return;

            progress.advanceStep();
        }
        catch (RuntimeException e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while advancing the HTTP request progress session for target [" + target + "].", e);
        }
    }

    private ProcessingResult<Boolean> finalizeRequestProgress(
        LxProgressSessionInt progress,
        ProcessingResult<?> result
    ) {
        try {
            if (progress == null)
                return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The HTTP request progress session is not active.", Boolean.TRUE);

            TerminalProgressState currentState = progress.fetchState();
            boolean interruptionWasRequested = Thread.currentThread().isInterrupted();
            if (currentState != null && currentState.getInterrupted())
                interruptionWasRequested = true;
            // the [interrupted] stage tag is the durable signal when the interrupt
            // flag was consumed before finalization
            if (result != null
            && result.getMessage() != null
            && result.getMessage().contains("[" + NetworkRequestStage.INTERRUPTED.getTag() + "]"))
                interruptionWasRequested = true;

            if (interruptionWasRequested)
                progress.completeInterrupted();
            else if (result == null || !result.getSuccess())
                progress.completeFailed();
            else
                progress.complete();

            TerminalProgressState finalState = progress.fetchState();
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The HTTP request progress session was finalized.", finalState != null && finalState.isFinal());
        }
        catch (RuntimeException e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while finalizing the HTTP request progress session.", e);
        }
    }

    private String resolveProgressHost(
        String target
    ) {
        try {
            String host = new URI(target).getHost();
            if (host != null && !host.isEmpty())
                return host;
        }
        catch (URISyntaxException e) {
            ProcessingResult.errorWithoutOutput(LogStatus.WARNING, "Cannot parse the sanitized target [" + target + "] for the HTTP request progress name.");
        }

        return "target";
    }

    // strips userinfo and query/fragment so secrets never reach log messages or
    // progress names; keeps scheme, host, port and path (the endpoint identity),
    // except for secret-store requests where the path is replaced by a redaction
    // marker because it embeds the secret-store coordinate
    private String sanitizeUri(
        String uri,
        boolean redactPath
    ) {
        try {
            if (uri == null)
                return "null";

            URI parsedUri = new URI(uri);
            StringBuilder sanitized = new StringBuilder();

            if (parsedUri.getScheme() != null)
                sanitized.append(parsedUri.getScheme()).append("://");

            String host = parsedUri.getHost();
            if (host != null) {
                sanitized.append(host);
                if (parsedUri.getPort() != -1)
                    sanitized.append(':').append(parsedUri.getPort());
            }
            else {
                String authority = parsedUri.getAuthority();
                if (authority != null) {
                    int userInfoEnd = authority.lastIndexOf('@');
                    if (userInfoEnd >= 0)
                        authority = authority.substring(userInfoEnd + 1);
                    sanitized.append(authority);
                }
            }

            if (parsedUri.getPath() != null && !parsedUri.getPath().isEmpty())
                sanitized.append(redactPath ? REDACTED_URI_PATH : parsedUri.getPath());

            return sanitized.toString();
        }
        catch (URISyntaxException e) {
            return scrubRawUri(uri, redactPath);
        }
    }

    private String scrubRawUri(
        String uri,
        boolean redactPath
    ) {
        try {
            String scrubbed = uri;

            int queryStart = -1;
            int fragmentStart = scrubbed.indexOf('#');
            int questionStart = scrubbed.indexOf('?');
            if (questionStart >= 0 && (fragmentStart < 0 || questionStart < fragmentStart))
                queryStart = questionStart;
            else if (fragmentStart >= 0)
                queryStart = fragmentStart;
            if (queryStart >= 0)
                scrubbed = scrubbed.substring(0, queryStart);

            int schemeEnd = scrubbed.indexOf("://");
            if (schemeEnd >= 0) {
                int authorityStart = schemeEnd + 3;
                int pathStart = scrubbed.indexOf('/', authorityStart);
                int authorityEnd = pathStart >= 0 ? pathStart : scrubbed.length();
                int userInfoEnd = scrubbed.lastIndexOf('@', authorityEnd - 1);
                if (userInfoEnd >= authorityStart)
                    scrubbed = scrubbed.substring(0, authorityStart) + scrubbed.substring(userInfoEnd + 1);

                if (redactPath) {
                    pathStart = scrubbed.indexOf('/', authorityStart);
                    if (pathStart >= 0)
                        scrubbed = scrubbed.substring(0, pathStart) + REDACTED_URI_PATH;
                }
            }

            return scrubbed;
        }
        catch (RuntimeException e) {
            return "<unsanitizable-uri>";
        }
    }

    // SEC-002 (F-02): sanitizes a peer/consumer-controlled exception message
    // before it is echoed into the consolidated failure result — strips ISO
    // control characters (log/ANSI injection), redacts values of known
    // sensitive request headers collected for this send, then caps the length;
    // a null message keeps the historical "null" rendering of string concat
    private String sanitizeExceptionMessage(
        String message,
        Set<String> sensitiveHeaderValues
    ) {
        try {
            if (message == null)
                return "null";

            String sanitized = stripControlCharacters(message);

            if (sensitiveHeaderValues != null) {
                for (String sensitiveValue : sensitiveHeaderValues) {
                    if (sensitiveValue == null || sensitiveValue.isEmpty())
                        continue;

                    sanitized = sanitized.replace(sensitiveValue, REDACTED_SENSITIVE_HEADER_VALUE);
                }
            }

            if (sanitized.length() > MAX_EXCEPTION_MESSAGE_LENGTH)
                sanitized = sanitized.substring(0, MAX_EXCEPTION_MESSAGE_LENGTH) + TRUNCATED_EXCEPTION_MESSAGE_MARKER;

            return sanitized;
        }
        catch (RuntimeException e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while sanitizing the HTTP failure cause message.", e);
            return "<unsanitizable-message>";
        }
    }

    private String stripControlCharacters(
        String value
    ) {
        StringBuilder stripped = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char currentChar = value.charAt(i);
            if (!Character.isISOControl(currentChar))
                stripped.append(currentChar);
        }

        return stripped.toString();
    }

    @SuppressWarnings("unchecked")
    private <T> AttemptOutcome<HttpResponse<T>> tryToBufferStreamBody(
        HttpResponse<T> response,
        String target,
        long timeout,
        long maxResponseBodyBytes,
        long aggregateMaxBodyBytes,
        int attempt,
        int maxAttempts,
        boolean willRetry,
        Set<String> sensitiveHeaderValues
    ) {
        try {
            if (response == null)
                return new AttemptOutcome<>(ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "Variable [response] is null for target [" + target + "] at attempt [" + attempt + "/" + maxAttempts + "]."), NetworkRequestStage.BODY_READ);
            if (!(response.body() instanceof InputStream))
                return new AttemptOutcome<>(ProcessingResult.successWithoutOutput(LogStatus.INFO, "The response body is not a stream; buffering is not needed for target [" + target + "].", response), null);

            AttemptOutcome<byte[]> bodyResult = readStreamBody((InputStream) response.body(), target, timeout, maxResponseBodyBytes, aggregateMaxBodyBytes, attempt, maxAttempts, willRetry, sensitiveHeaderValues);
            if (!bodyResult.result.getSuccess())
                return new AttemptOutcome<>(ProcessingResult.errorWithoutOutput(bodyResult.result.getLogStatus(), "The response body stream could not be read; " + bodyResult.result.getMessage()), bodyResult.stage);

            T bufferedBody = (T) new ByteArrayInputStream(bodyResult.result.getData());
            return new AttemptOutcome<>(ProcessingResult.successWithoutOutput(LogStatus.INFO, "The response body stream was buffered for target [" + target + "]; bytes [" + bodyResult.result.getData().length + "].",
            new BufferedHttpResponse<T>(response, bufferedBody)), null);
        }
        catch (RuntimeException e) {
            return new AttemptOutcome<>(ProcessingResult.errorWithoutOutput(LogStatus.EXCEPTION, "Exception while buffering the response body stream for target [" + target + "] at attempt [" + attempt + "/" + maxAttempts + "]."), NetworkRequestStage.BODY_READ);
        }
    }

    private AttemptOutcome<byte[]> readStreamBody(
        InputStream bodyStream,
        String target,
        long timeout,
        long maxResponseBodyBytes,
        long aggregateMaxBodyBytes,
        int attempt,
        int maxAttempts,
        boolean willRetry,
        Set<String> sensitiveHeaderValues
    ) {
        HttpResponseBodyReaderModule bodyReader = new HttpResponseBodyReaderModule(bodyStream, maxResponseBodyBytes, aggregateMaxBodyBytes);
        // the retry note reflects the same stage gate the retry loop applies
        boolean retryAllowed = willRetry && isRetryableStage(NetworkRequestStage.BODY_READ);
        try {
            // BUG-004 (F-02): the body is drained on the shared bounded
            // executor instead of a fresh thread per response; the stall
            // join/timeout semantics below are unchanged — only the worker
            // scheduling differs
            ThreadPoolExecutor executor = resolveBodyReaderExecutor();
            if (executor == null)
                return new AttemptOutcome<>(ProcessingResult.errorWithoutOutput(LogStatus.ERROR,
                "Cannot read the response body stream for target [" + target + "] because the body reader executor is unavailable."), NetworkRequestStage.BODY_READ);

            // F-28: opt-in bounded backpressure — when enabled, a saturated
            // queue waits up to HTTP_BODY_READER_WAIT_MILLIS for capacity; a
            // held permit bounds QUEUED reader tasks to the queue capacity
            // (running readers do not consume it) and is released exactly
            // once by the wrapped task or by the rejection/cancel paths below
            int queueCapacity = resolveBodyReaderQueueCapacity();
            Semaphore queuePermits = this.bodyReaderQueuePermits;
            boolean waitEnabled = resolveBodyReaderWaitEnabled();
            long waitMillis = resolveBodyReaderWaitMillis();

            boolean permitAcquired = false;
            if (waitEnabled && queuePermits != null)
                permitAcquired = queuePermits.tryAcquire(waitMillis, TimeUnit.MILLISECONDS);

            if (waitEnabled && queuePermits != null && !permitAcquired) {
                bodyReader.close();
                return bodyReaderQueueFullRejection(target, attempt, maxAttempts, retryAllowed, queueCapacity);
            }

            final Semaphore acquiredPermits = permitAcquired ? queuePermits : null;
            final AtomicBoolean permitReleased = new AtomicBoolean(false);
            Runnable readerTask = bodyReader;
            if (permitAcquired) {
                readerTask = new Runnable() {
                    @Override
                    public void run() {
                        // the permit guards a queue slot only: it is freed as
                        // soon as the task leaves the queue for a reader
                        // thread, so in-flight readers never consume
                        // backpressure capacity
                        releaseBodyReaderPermit(acquiredPermits, permitReleased);
                        bodyReader.run();
                    }
                };
            }

            Future<?> readerFuture;
            try {
                readerFuture = executor.submit(readerTask);
            }
            catch (RejectedExecutionException e) {
                // F-28: a saturated bounded queue is an expected-under-load
                // condition — reject with a bounded WARNING, never EXCEPTION
                releaseBodyReaderPermit(acquiredPermits, permitReleased);
                bodyReader.close();
                return bodyReaderQueueFullRejection(target, attempt, maxAttempts, retryAllowed, queueCapacity);
            }

            // body is aborted only when no bytes were received during whole timeout
            long lastReadBytes = 0;
            while (true) {
                try {
                    readerFuture.get(timeout, TimeUnit.MILLISECONDS);
                    break;
                }
                catch (TimeoutException e) {
                    long currentReadBytes = bodyReader.getReadBytes();
                    if (currentReadBytes == lastReadBytes) {
                        bodyReader.close();
                        readerFuture.cancel(true);
                        // F-28: purge drops the cancelled task from the
                        // bounded queue so it cannot hold a slot forever, and
                        // the permit release covers a task that never ran
                        executor.purge();
                        releaseBodyReaderPermit(acquiredPermits, permitReleased);
                        return new AttemptOutcome<>(ProcessingResult.errorWithoutOutput(LogStatus.ERROR,
                        buildFailureMessage(NetworkRequestStage.BODY_READ.getTag(),
                        "Local cause [body-stall: no bytes received within [" + timeout + "] ms; [" + currentReadBytes + "] bytes were received before the stall]",
                        target, attempt, maxAttempts, retryAllowed)), NetworkRequestStage.BODY_READ);
                    }
                    lastReadBytes = currentReadBytes;
                }
                catch (ExecutionException e) {
                    // the reader died on an uncatchable error; the post-checks
                    // below report the failure exactly like a dead thread did
                    break;
                }
            }

            if (!bodyReader.getSuccess()) {
                // the size cap is a local guard like the stall guard: the reader
                // thread already exited and closed the stream, and the partial
                // body is discarded — never returned as a truncated success
                if (bodyReader.getSizeLimitExceeded())
                    return new AttemptOutcome<>(ProcessingResult.errorWithoutOutput(LogStatus.ERROR,
                    buildFailureMessage(NetworkRequestStage.BODY_READ.getTag(),
                    "Local cause [response-body-size-limit: the response body exceeded the configured maximum of [" + maxResponseBodyBytes + "] bytes; [" + bodyReader.getReadBytes() + "] bytes were received before the limit was hit]",
                    target, attempt, maxAttempts, retryAllowed)), NetworkRequestStage.BODY_READ);

                // the aggregate budget rejection is an expected-under-load
                // condition, so the consolidated final result carries WARNING
                // status instead of ERROR
                if (bodyReader.getAggregateBudgetExceeded())
                    return new AttemptOutcome<>(ProcessingResult.errorWithoutOutput(LogStatus.WARNING,
                    buildFailureMessage(NetworkRequestStage.BODY_READ.getTag(),
                    "Local cause [aggregate-body-budget: the aggregate in-flight response-body budget of [" + aggregateMaxBodyBytes + "] bytes was exhausted; [" + bodyReader.getReadBytes() + "] bytes were received before the rejection]",
                    target, attempt, maxAttempts, retryAllowed)), NetworkRequestStage.BODY_READ);

                return classifyFailure(NetworkRequestStage.BODY_READ, bodyReader.getException(), target, attempt, maxAttempts, willRetry, sensitiveHeaderValues);
            }

            return new AttemptOutcome<>(ProcessingResult.successWithoutOutput(LogStatus.INFO, "The response body stream was read for target [" + target + "]; bytes [" + bodyReader.getReadBytes() + "].", bodyReader.getBody()), null);
        }
        catch (InterruptedException e) {
            bodyReader.close();
            Thread.currentThread().interrupt();
            return classifyFailure(NetworkRequestStage.BODY_READ, e, target, attempt, maxAttempts, willRetry, sensitiveHeaderValues);
        }
        catch (RuntimeException e) {
            bodyReader.close();
            return new AttemptOutcome<>(ProcessingResult.errorWithoutOutput(LogStatus.EXCEPTION, "Exception while reading the response body stream for target [" + target + "] at attempt [" + attempt + "/" + maxAttempts + "]."), NetworkRequestStage.BODY_READ);
        }
    }

    // BUG-004 (F-02): the pool size comes from CLIENTS_MODULE when configured;
    // a missing module, an unset module or a non-positive value falls back to
    // the safe framework default, same resolution contract as the body caps
    private int resolveBodyReaderPoolSize() {
        try {
            ClientsModule clientsModule = ModuleManager.getClientsModule();
            if (clientsModule == null || !clientsModule.ARE_SET || clientsModule.HTTP_BODY_READER_POOL_SIZE <= 0)
                return (int) ClientsModule.DEFAULT_HTTP_BODY_READER_POOL_SIZE;

            long configuredPoolSize = clientsModule.HTTP_BODY_READER_POOL_SIZE;
            if (configuredPoolSize > MAX_BODY_READER_POOL_SIZE)
                configuredPoolSize = MAX_BODY_READER_POOL_SIZE;

            return (int) configuredPoolSize;
        }
        catch (RuntimeException e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving the HTTP body reader pool size.", e);
            return (int) ClientsModule.DEFAULT_HTTP_BODY_READER_POOL_SIZE;
        }
    }

    // F-28: the queue bound comes from CLIENTS_MODULE when configured; same
    // resolution contract as the pool size — a missing module, an unset
    // module or a non-positive value falls back to the safe framework default
    private int resolveBodyReaderQueueCapacity() {
        try {
            ClientsModule clientsModule = ModuleManager.getClientsModule();
            if (clientsModule == null || !clientsModule.ARE_SET || clientsModule.HTTP_BODY_READER_QUEUE_CAPACITY <= 0)
                return ClientsModule.DEFAULT_HTTP_BODY_READER_QUEUE_CAPACITY;

            return clientsModule.HTTP_BODY_READER_QUEUE_CAPACITY;
        }
        catch (RuntimeException e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving the HTTP body reader queue capacity.", e);
            return ClientsModule.DEFAULT_HTTP_BODY_READER_QUEUE_CAPACITY;
        }
    }

    // F-28: bounded backpressure is opt-in; a missing or unset module keeps
    // the historical fail-fast behavior
    private boolean resolveBodyReaderWaitEnabled() {
        try {
            ClientsModule clientsModule = ModuleManager.getClientsModule();
            return clientsModule != null && clientsModule.ARE_SET && clientsModule.HTTP_BODY_READER_WAIT_ENABLED;
        }
        catch (RuntimeException e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving the HTTP body reader wait flag.", e);
            return false;
        }
    }

    private long resolveBodyReaderWaitMillis() {
        try {
            ClientsModule clientsModule = ModuleManager.getClientsModule();
            if (clientsModule == null || !clientsModule.ARE_SET || clientsModule.HTTP_BODY_READER_WAIT_MILLIS <= 0)
                return 0;

            return clientsModule.HTTP_BODY_READER_WAIT_MILLIS;
        }
        catch (RuntimeException e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving the HTTP body reader wait timeout.", e);
            return 0;
        }
    }

    // lifecycle-hardening b-03: shutdown drain budget for the body-reader
    // executor; same resolution contract as the sibling knobs — a missing
    // module, an unset module or a non-positive value falls back to the
    // 5000 ms framework default (ClientsModule.DEFAULT_HTTP_BODY_READER_
    // SHUTDOWN_DRAIN_MS)
    private long resolveBodyReaderShutdownDrainMillis() {
        try {
            ClientsModule clientsModule = ModuleManager.getClientsModule();
            if (clientsModule == null || !clientsModule.ARE_SET || clientsModule.HTTP_BODY_READER_SHUTDOWN_DRAIN_MS <= 0)
                return ClientsModule.DEFAULT_HTTP_BODY_READER_SHUTDOWN_DRAIN_MS;

            return clientsModule.HTTP_BODY_READER_SHUTDOWN_DRAIN_MS;
        }
        catch (RuntimeException e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving the HTTP body reader shutdown drain timeout.", e);
            return ClientsModule.DEFAULT_HTTP_BODY_READER_SHUTDOWN_DRAIN_MS;
        }
    }

    // BUG-004 (F-02): lazily creates the single shared bounded pool on first
    // stream read; double-checked locking keeps concurrent first sends on one
    // executor, and a shutdown executor is replaced defensively.
    // lifecycle-hardening b-03: once STOPPED is set this returns null —
    // the stopped flag wins over the isShutdown()-recreate branch so a
    // torn-down sender can never resurrect the pool; readStreamBody maps
    // null to a clean BODY_READ error
    private ThreadPoolExecutor resolveBodyReaderExecutor() {
        try {
            if (this.STOPPED.get())
                return null;

            ThreadPoolExecutor executor = this.bodyReaderExecutor;
            if (executor != null && !executor.isShutdown())
                return executor;

            synchronized (this) {
                // re-check under the creation lock: stop() clears the
                // published fields under the same monitor, so a stopped
                // module can never hand out or recreate an executor
                if (this.STOPPED.get())
                    return null;

                executor = this.bodyReaderExecutor;
                if (executor == null || executor.isShutdown()) {
                    int poolSize = resolveBodyReaderPoolSize();
                    int queueCapacity = resolveBodyReaderQueueCapacity();
                    executor = createBodyReaderExecutor(poolSize, queueCapacity);
                    // the semaphore is published before the executor so a
                    // reader that observes the executor also sees its permits
                    this.bodyReaderQueuePermits = new Semaphore(queueCapacity);
                    this.bodyReaderExecutor = executor;
                }

                return executor;
            }
        }
        catch (RuntimeException e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving the HTTP body reader executor.", e);
            return null;
        }
    }

    // BUG-004 (F-02): fixed-size pool of daemon threads named
    // "http-body-reader-N"; bounded so concurrent streaming responses cannot
    // spawn unbounded threads, daemon so they never block JVM shutdown, and
    // core-thread timeout lets idle readers die since the module has no
    // close hook of its own. F-28: the task queue is bounded by
    // HTTP_BODY_READER_QUEUE_CAPACITY so a saturated pool rejects instead of
    // growing the heap without limit
    private ThreadPoolExecutor createBodyReaderExecutor(
        int poolSize,
        int queueCapacity
    ) {
        // a bounded LinkedBlockingQueue backlog plus a nonzero keep-alive lets
        // idle core threads die (allowCoreThreadTimeOut rejects a zero
        // keep-alive), so the pool self-cleans between bursts of stream reads
        ThreadPoolExecutor executor = new ThreadPoolExecutor(
            poolSize,
            poolSize,
            60L,
            TimeUnit.SECONDS,
            new LinkedBlockingQueue<Runnable>(queueCapacity),
            new ThreadFactory() {
                private final AtomicInteger threadCounter = new AtomicInteger(0);

                @Override
                public Thread newThread(
                    Runnable runnable
                ) {
                    Thread thread = new Thread(runnable);
                    thread.setName("http-body-reader-" + this.threadCounter.incrementAndGet());
                    thread.setDaemon(true);
                    return thread;
                }
            });
        executor.allowCoreThreadTimeOut(true);
        return executor;
    }

    // lifecycle-hardening b-03 — teardown ownership: the network sender
    // is core infrastructure every producer shares; teardownOrder 0 keeps
    // it inside the default CORE_INFRA band (the walk's LIFO tie-break
    // already stops late-registered producers first)
    @Override
    public TeardownOwnership teardownOwnership() {
        return TeardownOwnership.CORE_INFRA;
    }

    @Override
    public int teardownOrder() {
        return 0;
    }

    // lifecycle-hardening b-03 — shutdown teardown: releases the lazily
    // created body-reader executor. The STOPPED CAS makes the method
    // re-entrant/idempotent — only the first caller performs teardown.
    // Drain budget comes from HTTP_BODY_READER_SHUTDOWN_DRAIN_MS
    // (ClientsModule, default 5000 ms): shutdown() stops new submissions,
    // awaitTermination drains in-flight readers, and on timeout
    // shutdownNow() interrupts the daemon readers followed by a short
    // second await. An interrupted mid-read stream surfaces as a
    // BODY_READ failure to its sender's caller — acceptable at shutdown
    // and reported as a WARNING, never silent. The published executor +
    // permits fields are cleared under the creation monitor AFTER the
    // shutdown completes so resolveBodyReaderExecutor() can never hand
    // out a dead executor; the STOPPED re-check inside that monitor is
    // what actually blocks recreation. A never-created executor is a
    // success no-op.
    @Override
    public ProcessingResult<Boolean> stop() {
        if (!this.STOPPED.compareAndSet(false, true))
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The network request sender was already stopped.", true);

        ThreadPoolExecutor executor;
        synchronized (this) {
            executor = this.bodyReaderExecutor;
        }

        if (executor == null) {
            synchronized (this) {
                this.bodyReaderExecutor = null;
                this.bodyReaderQueuePermits = null;
            }
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The network request sender stopped; no body reader executor was created.", true);
        }

        boolean terminated = false;
        boolean interrupted = false;
        try {
            executor.shutdown();
            long drainMillis = resolveBodyReaderShutdownDrainMillis();
            terminated = executor.awaitTermination(drainMillis, TimeUnit.MILLISECONDS);
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            interrupted = true;
        }
        catch (RuntimeException e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while draining the HTTP body reader executor.", e);
        }

        if (!terminated) {
            try {
                executor.shutdownNow();
                executor.awaitTermination(BODY_READER_POST_INTERRUPT_AWAIT_MILLIS, TimeUnit.MILLISECONDS);
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            catch (RuntimeException e) {
                ProcessingResult.error(LogStatus.EXCEPTION, "Exception while interrupting the HTTP body reader executor.", e);
            }
        }

        synchronized (this) {
            // clear only if the published executor is still the one this
            // stop() drained — resolveBodyReaderExecutor() cannot recreate
            // post-STOPPED, so this is a defensive identity check
            if (this.bodyReaderExecutor == executor) {
                this.bodyReaderExecutor = null;
                this.bodyReaderQueuePermits = null;
            }
        }

        if (!terminated)
            return ProcessingResult.success(LogStatus.WARNING, "The network request sender stopped; the body reader drain budget elapsed and queued readers were interrupted.", true);

        if (interrupted)
            return ProcessingResult.success(LogStatus.WARNING, "The network request sender stopped; the body reader drain was interrupted.", true);

        return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The network request sender stopped; the body reader executor was released.", true);
    }

    // F-28: a saturated body-reader queue is an expected-under-load
    // condition, so the consolidated result carries WARNING status like the
    // aggregate-budget rejection instead of the generic EXCEPTION path
    private AttemptOutcome<byte[]> bodyReaderQueueFullRejection(
        String target,
        int attempt,
        int maxAttempts,
        boolean retryAllowed,
        int queueCapacity
    ) {
        return new AttemptOutcome<>(ProcessingResult.errorWithoutOutput(LogStatus.WARNING,
        buildFailureMessage(NetworkRequestStage.BODY_READ.getTag(),
        "Local cause [body-reader-queue-full: the bounded body reader queue of [" + queueCapacity + "] tasks is saturated]",
        target, attempt, maxAttempts, retryAllowed)), NetworkRequestStage.BODY_READ);
    }

    // F-28: releases a backpressure permit exactly once across the wrapped
    // task's finally block and the rejection/cancel paths; a null permits
    // reference means backpressure was not acquired for this send
    private void releaseBodyReaderPermit(
        Semaphore permits,
        AtomicBoolean released
    ) {
        try {
            if (permits == null || released == null)
                return;

            if (released.compareAndSet(false, true))
                permits.release();
        }
        catch (RuntimeException e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while releasing the HTTP body reader queue permit.", e);
        }
    }

}
