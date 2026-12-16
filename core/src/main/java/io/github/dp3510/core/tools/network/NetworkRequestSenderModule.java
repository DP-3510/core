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
import java.security.cert.CertificateException;
import java.time.Duration;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import javax.net.ssl.SSLException;
// mvn
// own
import io.github.dp3510.core.modules.ClientsModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.network.LxNetworkClientInt;
import io.github.dp3510.core.interfaces.progress.LxProgressControllerInt;
import io.github.dp3510.core.interfaces.progress.LxProgressSessionInt;
import io.github.dp3510.core.tools.progress.TerminalProgressState;

// fixed-root universal egress module; stage vocabulary for classified failures is
// NetworkRequestStage (VALIDATION, DNS_RESOLVE, CONNECT, TLS_HANDSHAKE,
// REQUEST_WRITE, RESPONSE_HEADERS, BODY_READ, TIMEOUT, INTERRUPTED, UNKNOWN).
// Stage inference is documented on the enum: java.net.http exposes no granular
// phase hooks, so stages are inferred from the exception type plus the
// operational context (send window vs body-read window); ambiguous cases are
// reported at the caller's context stage ([unknown] for the send window,
// [body-read] for the body window)
//
// TRUST BOUNDARY (B-EXCEPTION-ECHO): the consolidated final failure result
// embeds the deepest cause's getMessage() verbatim (see classifyFailure) and
// is emitted to the configured console/file sinks by toFinalResult. Only the
// sanitized [target] is redacted — exception message text is
// consumer/peer-controlled (custom HttpClient implementations, TLS peers and
// BodyHandlers may embed arbitrary strings, including secret material), so
// callers must treat echoed cause messages as untrusted log content. Core
// never places its own managed secrets (the Vault token header, the
// secret-store path) into these messages; scrubbing arbitrary exception text
// cannot be exhaustive, so the boundary is documented rather than filtered.
public class NetworkRequestSenderModule implements LxNetworkClientInt {

    // requests carrying this header address a secret store (Vault): the URI
    // path embeds the secret-store coordinate, so it is redacted from every
    // sanitized log target — scheme, host and port are kept for diagnostics
    private static final String SECRET_STORE_TOKEN_HEADER = "X-Vault-Token";
    private static final String REDACTED_URI_PATH = "/***";

    private HttpClient client;
    private int maxAttempts = 5;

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
        LxProgressSessionInt progress = startRequestProgress(target);
        long maxResponseBodyBytes = resolveMaxResponseBodyBytes();
        long aggregateMaxBodyBytes = resolveAggregateMaxBodyBytes();
        ProcessingResult<HttpResponse<T>> sendResult = null;
        try {
            sendResult = sendWithRetries(request, bodyHandler, effectiveClient, target, timeout, maxResponseBodyBytes, aggregateMaxBodyBytes, progress);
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
        LxProgressSessionInt progress
    ) {
        for (int i = 0; i < maxAttempts; i++) {
            int attempt = i + 1;
            int attemptsLeft = maxAttempts - i - 1;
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
                AttemptOutcome<HttpResponse<T>> bufferedOutcome = tryToBufferStreamBody(response, target, timeout, maxResponseBodyBytes, aggregateMaxBodyBytes, attempt, maxAttempts, willRetry);
                ProcessingResult<HttpResponse<T>> bufferedResponseResult = bufferedOutcome.result;
                if (!bufferedResponseResult.getSuccess()) {
                    // the interrupt flag survives into the classified [interrupted] result;
                    // non-allowlisted failure stages fail fast instead of retrying
                    if (Thread.currentThread().isInterrupted()
                    || !willRetry
                    || !isRetryableStage(bufferedOutcome.stage))
                        return toFinalResult(bufferedResponseResult);

                    if (!sleepBeforeRetry(target, attempt, attemptsLeft))
                        return ProcessingResult.error(LogStatus.ERROR, "The thread was interrupted before retrying the HTTP request for target [" + target + "] at attempt [" + attempt + "/" + maxAttempts + "].");

                    continue;
                }

                return ProcessingResult.success(LogStatus.INFO, "The HTTP request was sent successfully for target [" + target + "] at attempt [" + attempt + "/" + maxAttempts + "].", bufferedResponseResult.getData());
            }
            catch (TimeoutException e) {
                if (responseFuture != null)
                    responseFuture.cancel(true);
                AttemptOutcome<HttpResponse<T>> failureOutcome = classifyFailure(NetworkRequestStage.TIMEOUT, e, target, attempt, maxAttempts, willRetry);
                ProcessingResult<HttpResponse<T>> failureResult = failureOutcome.result;
                if (!willRetry || !isRetryableStage(failureOutcome.stage))
                    return toFinalResult(failureResult, e);

                if (!sleepBeforeRetry(target, attempt, attemptsLeft))
                    return ProcessingResult.error(LogStatus.ERROR, "The thread was interrupted before retrying the HTTP request for target [" + target + "] at attempt [" + attempt + "/" + maxAttempts + "].");

                continue;
            }
            catch (ExecutionException | CompletionException e) {
                AttemptOutcome<HttpResponse<T>> failureOutcome = classifyFailure(NetworkRequestStage.UNKNOWN, e, target, attempt, maxAttempts, willRetry);
                ProcessingResult<HttpResponse<T>> failureResult = failureOutcome.result;
                if (!willRetry || !isRetryableStage(failureOutcome.stage))
                    return toFinalResult(failureResult, e);

                if (!sleepBeforeRetry(target, attempt, attemptsLeft))
                    return ProcessingResult.error(LogStatus.ERROR, "The thread was interrupted before retrying the HTTP request for target [" + target + "] at attempt [" + attempt + "/" + maxAttempts + "].");

                continue;
            }
            catch (InterruptedException e) {
                if (responseFuture != null)
                    responseFuture.cancel(true);
                Thread.currentThread().interrupt();
                AttemptOutcome<HttpResponse<T>> interruptedOutcome = classifyFailure(NetworkRequestStage.INTERRUPTED, e, target, attempt, maxAttempts, false);
                return toFinalResult(interruptedOutcome.result, e);
            }
            catch (RuntimeException e) {
                return ProcessingResult.error(LogStatus.EXCEPTION, "Unexpected runtime exception while sending the HTTP request at stage [unknown], attempt [" + attempt + "/" + maxAttempts + "], target [" + target + "].", e);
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
    // The echoed cause class/message below is verbatim consumer/peer-controlled
    // text — see the TRUST BOUNDARY note on the class for the sink exposure
    private <R> AttemptOutcome<R> classifyFailure(
        NetworkRequestStage stage,
        Throwable throwable,
        String target,
        int attempt,
        int maxAttempts,
        boolean willRetry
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
                causeDescription = "Unclassified cause [" + deepestCause.getClass().getSimpleName() + ": " + deepestCause.getMessage() + "]";
            }
            else {
                outcomeStage = matchedStage;
                causeDescription = describeCause(matched) + " [" + matched.getClass().getSimpleName() + ": " + matched.getMessage() + "]";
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

    // local causes are produced by this JVM (interrupt, local get() deadline);
    // remote causes come from the network stack or the peer
    private String describeCause(
        Throwable matched
    ) {
        if (matched instanceof InterruptedException
        || matched instanceof TimeoutException)
            return "Local cause";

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

        // remaining IOException subtypes (EOFException, ProtocolException,
        // CharConversionException, SocketException, ClosedChannelException, ...) carry
        // no stage of their own: they are reported at the caller's context stage
        return null;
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

    // promotes a quiet per-attempt result into the single consolidated final
    // result; the optional cause keeps the stack trace on send-window failures
    private <R> ProcessingResult<R> toFinalResult(
        ProcessingResult<R> attemptResult,
        Throwable cause
    ) {
        try {
            if (attemptResult == null)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot proceed because the HTTP request attempt result is null.");

            if (cause != null)
                return ProcessingResult.error(attemptResult.getLogStatus(), attemptResult.getMessage(), cause);

            return ProcessingResult.error(attemptResult.getLogStatus(), attemptResult.getMessage());
        }
        catch (RuntimeException e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the final HTTP request result.", e);
        }
    }

    private <R> ProcessingResult<R> toFinalResult(
        ProcessingResult<R> attemptResult
    ) {
        return toFinalResult(attemptResult, null);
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
        String target
    ) {
        try {
            ModuleManager.initTerminalProgressController();
            LxProgressControllerInt progressController = ModuleManager.getTerminalProgressController();
            if (progressController == null)
                return null;

            ProcessingResult<LxProgressSessionInt> progressStartResult = progressController.startStepProgress(
                "http-request-" + resolveProgressHost(target),
                this.maxAttempts,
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

    @SuppressWarnings("unchecked")
    private <T> AttemptOutcome<HttpResponse<T>> tryToBufferStreamBody(
        HttpResponse<T> response,
        String target,
        long timeout,
        long maxResponseBodyBytes,
        long aggregateMaxBodyBytes,
        int attempt,
        int maxAttempts,
        boolean willRetry
    ) {
        try {
            if (response == null)
                return new AttemptOutcome<>(ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "Variable [response] is null for target [" + target + "] at attempt [" + attempt + "/" + maxAttempts + "]."), NetworkRequestStage.BODY_READ);
            if (!(response.body() instanceof InputStream))
                return new AttemptOutcome<>(ProcessingResult.successWithoutOutput(LogStatus.INFO, "The response body is not a stream; buffering is not needed for target [" + target + "].", response), null);

            AttemptOutcome<byte[]> bodyResult = readStreamBody((InputStream) response.body(), target, timeout, maxResponseBodyBytes, aggregateMaxBodyBytes, attempt, maxAttempts, willRetry);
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
        boolean willRetry
    ) {
        HttpResponseBodyReaderModule bodyReader = new HttpResponseBodyReaderModule(bodyStream, maxResponseBodyBytes, aggregateMaxBodyBytes);
        // the retry note reflects the same stage gate the retry loop applies
        boolean retryAllowed = willRetry && isRetryableStage(NetworkRequestStage.BODY_READ);
        try {
            Thread readerThread = new Thread(bodyReader);
            readerThread.setName("http-body-reader-thread");
            readerThread.setDaemon(true);
            readerThread.start();

            // body is aborted only when no bytes were received during whole timeout
            long lastReadBytes = 0;
            while (true) {
                readerThread.join(timeout);
                if (!readerThread.isAlive())
                    break;

                long currentReadBytes = bodyReader.getReadBytes();
                if (currentReadBytes == lastReadBytes) {
                    bodyReader.close();
                    readerThread.interrupt();
                    return new AttemptOutcome<>(ProcessingResult.errorWithoutOutput(LogStatus.ERROR,
                    buildFailureMessage(NetworkRequestStage.BODY_READ.getTag(),
                    "Local cause [body-stall: no bytes received within [" + timeout + "] ms; [" + currentReadBytes + "] bytes were received before the stall]",
                    target, attempt, maxAttempts, retryAllowed)), NetworkRequestStage.BODY_READ);
                }
                lastReadBytes = currentReadBytes;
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

                return classifyFailure(NetworkRequestStage.BODY_READ, bodyReader.getException(), target, attempt, maxAttempts, willRetry);
            }

            return new AttemptOutcome<>(ProcessingResult.successWithoutOutput(LogStatus.INFO, "The response body stream was read for target [" + target + "]; bytes [" + bodyReader.getReadBytes() + "].", bodyReader.getBody()), null);
        }
        catch (InterruptedException e) {
            bodyReader.close();
            Thread.currentThread().interrupt();
            return classifyFailure(NetworkRequestStage.BODY_READ, e, target, attempt, maxAttempts, willRetry);
        }
        catch (RuntimeException e) {
            bodyReader.close();
            return new AttemptOutcome<>(ProcessingResult.errorWithoutOutput(LogStatus.EXCEPTION, "Exception while reading the response body stream for target [" + target + "] at attempt [" + attempt + "/" + maxAttempts + "]."), NetworkRequestStage.BODY_READ);
        }
    }

}
