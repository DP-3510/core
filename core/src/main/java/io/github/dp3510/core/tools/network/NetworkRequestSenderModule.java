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
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.cert.CertificateException;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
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
public class NetworkRequestSenderModule implements LxNetworkClientInt {

    private HttpClient client;
    private int maxAttempts = 5;
    private long retryDelayMs;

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
        this(client, maxAttempts, 0);
    }

    public NetworkRequestSenderModule(
        HttpClient client,
        int maxAttempts,
        long retryDelayMs
    ) {
        this.client = client;
        this.maxAttempts = maxAttempts;
        this.retryDelayMs = Math.max(0, retryDelayMs);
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
        String target = sanitizeUri(uri);
        HttpClient effectiveClient = resolveClient();
        if (!checkBeforeProcessing(uri, request, effectiveClient, timeout))
            return ProcessingResult.error(LogStatus.ERROR, "Cannot proceed because validations did not pass.");

        // one step-progress session per request; best-effort, skipped silently
        // when no progress controller is available (headless runs)
        LxProgressSessionInt progress = startRequestProgress(target);
        long maxResponseBodyBytes = resolveMaxResponseBodyBytes();
        ProcessingResult<HttpResponse<T>> sendResult = null;
        try {
            sendResult = sendWithRetries(request, bodyHandler, effectiveClient, target, timeout, maxResponseBodyBytes, progress);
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
                ProcessingResult<HttpResponse<T>> bufferedResponseResult = tryToBufferStreamBody(response, target, timeout, maxResponseBodyBytes, attempt, maxAttempts, willRetry);
                if (!bufferedResponseResult.getSuccess()) {
                    // the interrupt flag survives into the classified [interrupted] result
                    if (Thread.currentThread().isInterrupted()
                    || !willRetry)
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
                ProcessingResult<HttpResponse<T>> failureResult = classifyFailure(NetworkRequestStage.TIMEOUT, e, target, attempt, maxAttempts, willRetry);
                if (!willRetry)
                    return toFinalResult(failureResult, e);

                if (!sleepBeforeRetry(target, attempt, attemptsLeft))
                    return ProcessingResult.error(LogStatus.ERROR, "The thread was interrupted before retrying the HTTP request for target [" + target + "] at attempt [" + attempt + "/" + maxAttempts + "].");

                continue;
            }
            catch (ExecutionException | CompletionException e) {
                ProcessingResult<HttpResponse<T>> failureResult = classifyFailure(NetworkRequestStage.UNKNOWN, e, target, attempt, maxAttempts, willRetry);
                if (!willRetry)
                    return toFinalResult(failureResult, e);

                if (!sleepBeforeRetry(target, attempt, attemptsLeft))
                    return ProcessingResult.error(LogStatus.ERROR, "The thread was interrupted before retrying the HTTP request for target [" + target + "] at attempt [" + attempt + "/" + maxAttempts + "].");

                continue;
            }
            catch (InterruptedException e) {
                if (responseFuture != null)
                    responseFuture.cancel(true);
                Thread.currentThread().interrupt();
                return toFinalResult(classifyFailure(NetworkRequestStage.INTERRUPTED, e, target, attempt, maxAttempts, false), e);
            }
            catch (RuntimeException e) {
                return ProcessingResult.error(LogStatus.EXCEPTION, "Unexpected runtime exception while sending the HTTP request at stage [unknown], attempt [" + attempt + "/" + maxAttempts + "], target [" + target + "].", e);
            }
        }
        return ProcessingResult.error(LogStatus.ERROR, "All HTTP request attempts were exhausted; failed to send the request for target [" + target + "].");
    }

    // walks the cause chain (depth-capped) and matches the §1.2 exception taxonomy;
    // ExecutionException/CompletionException wrappers are unwrapped by the walk and
    // never reported as the cause; unmatched failures stay EXCEPTION at the context stage.
    // Per-attempt results are always built via errorWithoutOutput: the retry loop emits
    // ONE consolidated final result (promoted by toFinalResult on the last attempt) and
    // per-attempt detail goes to the step-progress session, not to log spam
    private <R> ProcessingResult<R> classifyFailure(
        NetworkRequestStage stage,
        Throwable throwable,
        String target,
        int attempt,
        int maxAttempts,
        boolean willRetry
    ) {
        try {
            if (throwable == null)
                return ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "Cannot classify the HTTP request failure because variable [throwable] is null.");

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

            if (matched == null) {
                NetworkRequestStage fallbackStage = stage == null ? NetworkRequestStage.UNKNOWN : stage;
                // report the deepest unmatched cause: ExecutionException/
                // CompletionException wrappers are never reported as the cause (§1.2)
                return ProcessingResult.errorWithoutOutput(LogStatus.EXCEPTION,
                buildFailureMessage(fallbackStage.getTag(),
                "Unclassified cause [" + deepestCause.getClass().getSimpleName() + ": " + deepestCause.getMessage() + "]",
                target, attempt, maxAttempts, willRetry));
            }

            return ProcessingResult.errorWithoutOutput(LogStatus.ERROR,
            buildFailureMessage(matchedStage.getTag(),
            describeCause(matched) + " [" + matched.getClass().getSimpleName() + ": " + matched.getMessage() + "]",
            target, attempt, maxAttempts, willRetry));
        }
        catch (RuntimeException e) {
            return ProcessingResult.errorWithoutOutput(LogStatus.EXCEPTION, "Exception while classifying the HTTP request failure for target [" + target + "].");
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
        if (willRetry)
            retryNote = this.retryDelayMs > 0 ? "Retry scheduled in [" + this.retryDelayMs + "] ms." : "Retrying immediately.";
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

        if (throwable instanceof UnknownHostException)
            return NetworkRequestStage.DNS_RESOLVE;

        if (throwable instanceof SSLException
        || throwable instanceof CertificateException)
            return NetworkRequestStage.TLS_HANDSHAKE;

        if (throwable instanceof ConnectException
        || throwable instanceof NoRouteToHostException
        || throwable instanceof PortUnreachableException)
            return NetworkRequestStage.CONNECT;

        // remaining IOException subtypes (EOFException, ProtocolException,
        // CharConversionException, SocketException, ClosedChannelException, ...) carry
        // no stage of their own: they are reported at the caller's context stage
        return null;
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

            if (retryDelayMs > 0)
                Thread.sleep(retryDelayMs);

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
    // progress names; keeps scheme, host, port and path (the endpoint identity)
    private String sanitizeUri(
        String uri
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
                sanitized.append(parsedUri.getPath());

            return sanitized.toString();
        }
        catch (URISyntaxException e) {
            return scrubRawUri(uri);
        }
    }

    private String scrubRawUri(
        String uri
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
            }

            return scrubbed;
        }
        catch (RuntimeException e) {
            return "<unsanitizable-uri>";
        }
    }

    @SuppressWarnings("unchecked")
    private <T> ProcessingResult<HttpResponse<T>> tryToBufferStreamBody(
        HttpResponse<T> response,
        String target,
        long timeout,
        long maxResponseBodyBytes,
        int attempt,
        int maxAttempts,
        boolean willRetry
    ) {
        try {
            if (response == null)
                return ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "Variable [response] is null for target [" + target + "] at attempt [" + attempt + "/" + maxAttempts + "].");
            if (!(response.body() instanceof InputStream))
                return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The response body is not a stream; buffering is not needed for target [" + target + "].", response);

            ProcessingResult<byte[]> bodyResult = readStreamBody((InputStream) response.body(), target, timeout, maxResponseBodyBytes, attempt, maxAttempts, willRetry);
            if (!bodyResult.getSuccess())
                return ProcessingResult.errorWithoutOutput(bodyResult.getLogStatus(), "The response body stream could not be read; " + bodyResult.getMessage());

            T bufferedBody = (T) new ByteArrayInputStream(bodyResult.getData());
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The response body stream was buffered for target [" + target + "]; bytes [" + bodyResult.getData().length + "].",
            new BufferedHttpResponse<T>(response, bufferedBody));
        }
        catch (RuntimeException e) {
            return ProcessingResult.errorWithoutOutput(LogStatus.EXCEPTION, "Exception while buffering the response body stream for target [" + target + "] at attempt [" + attempt + "/" + maxAttempts + "].");
        }
    }

    private ProcessingResult<byte[]> readStreamBody(
        InputStream bodyStream,
        String target,
        long timeout,
        long maxResponseBodyBytes,
        int attempt,
        int maxAttempts,
        boolean willRetry
    ) {
        HttpResponseBodyReaderModule bodyReader = new HttpResponseBodyReaderModule(bodyStream, maxResponseBodyBytes);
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
                    return ProcessingResult.errorWithoutOutput(LogStatus.ERROR,
                    buildFailureMessage(NetworkRequestStage.BODY_READ.getTag(),
                    "Local cause [body-stall: no bytes received within [" + timeout + "] ms; [" + currentReadBytes + "] bytes were received before the stall]",
                    target, attempt, maxAttempts, willRetry));
                }
                lastReadBytes = currentReadBytes;
            }

            if (!bodyReader.getSuccess()) {
                // the size cap is a local guard like the stall guard: the reader
                // thread already exited and closed the stream, and the partial
                // body is discarded — never returned as a truncated success
                if (bodyReader.getSizeLimitExceeded())
                    return ProcessingResult.errorWithoutOutput(LogStatus.ERROR,
                    buildFailureMessage(NetworkRequestStage.BODY_READ.getTag(),
                    "Local cause [response-body-size-limit: the response body exceeded the configured maximum of [" + maxResponseBodyBytes + "] bytes; [" + bodyReader.getReadBytes() + "] bytes were received before the limit was hit]",
                    target, attempt, maxAttempts, willRetry));

                return classifyFailure(NetworkRequestStage.BODY_READ, bodyReader.getException(), target, attempt, maxAttempts, willRetry);
            }

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The response body stream was read for target [" + target + "]; bytes [" + bodyReader.getReadBytes() + "].", bodyReader.getBody());
        }
        catch (InterruptedException e) {
            bodyReader.close();
            Thread.currentThread().interrupt();
            return classifyFailure(NetworkRequestStage.BODY_READ, e, target, attempt, maxAttempts, willRetry);
        }
        catch (RuntimeException e) {
            bodyReader.close();
            return ProcessingResult.errorWithoutOutput(LogStatus.EXCEPTION, "Exception while reading the response body stream for target [" + target + "] at attempt [" + attempt + "/" + maxAttempts + "].");
        }
    }

}
