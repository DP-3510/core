package io.github.dp3510.core.tools.network;
// java
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.Authenticator;
import java.net.CookieHandler;
import java.net.CookieManager;
import java.net.ProxySelector;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandler;
import java.net.http.HttpResponse.BodySubscriber;
import java.net.http.HttpResponse.PushPromiseHandler;
import java.net.http.HttpResponse.ResponseInfo;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.Flow;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import javax.net.ssl.HostnameVerifier;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSession;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.X509TrustManager;
// mvn
import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.ConnectionPool;
import okhttp3.ConnectionSpec;
import okhttp3.CookieJar;
import okhttp3.Dispatcher;
import okhttp3.Headers;
import okhttp3.HttpUrl;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Protocol;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// Generalized java.net.http.HttpClient facade over OkHttp 5.x, driven by an
// immutable OkHttpHttpClientConfig. Generalizes the proven
// TrustEveryOneHttpClientImpl translation for ALL core HTTP clients
// (DEFAULT/CUSTOM/TRUST_EVERY_ONE). The public contract stays
// java.net.http.HttpClient — callers never see OkHttp types.
//
// BUFFERING — BOTH directions are materialized in memory, bounded by caps:
//   - request bodies are drained from the JDK BodyPublisher into a byte[]
//     capped at config.maxRequestBodyBytes (HTTP_CLIENT_REQUEST_MAX_BODY_BYTES,
//     default 1 GiB). The JDK client streamed publishers, so this cap+drain
//     is NEW heap exposure on every client; a breach fails the send.
//   - response bodies are materialized through
//     HttpResponseBodyReaderModule's capped+budgeted loop over
//     response.body().byteStream() — NEVER responseBody.bytes(). The
//     per-response cap (config.maxResponseBodyBytes) and the aggregate
//     in-flight budget (config.aggregateMaxResponseBodyBytes) are enforced
//     DURING the read, chunk by chunk, for EVERY BodyHandler uniformly —
//     this newly bounds ofString/ofByteArray too (previously only the
//     sender's ofInputStream re-buffer was capped; an intentional
//     tightening). Cap/budget/transport failures surface as
//     HttpResponseBodyReadException -> BODY_READ stage.
//   - ofInputStream therefore yields a replayable stream over
//     already-buffered bytes; the sender's downstream re-buffer re-validates
//     cheaply over already-bounded bytes (transient ~2x body per in-flight
//     response — see the residency bound in OkHttpHttpClientConfig).
//
// ASYNC ADMISSION — sendAsync is NON-BLOCKING on the caller thread (JDK
// parity): the caller thread tryAcquires one of maxRequests semaphore
// permits, then submits ONE hop task to the bounded dispatcher executor
// (asyncPoolSize threads, ArrayBlockingQueue(maxRequests), AbortPolicy).
// The task performs ensureOpen -> newCall (incl. the capped request drain)
// -> call.enqueue; the whole OkHttp exchange (incl. capped body
// materialization in onResponse) then runs on the same bounded pool. The
// permit covers every post-acquire path and is released exactly once:
//   (a) ANY Throwable escaping newCall/ensureOpen (IOException AND
//       unchecked types) -> catch (Throwable) -> release + exceptional
//       future with the throwable as-is;
//   (b) future.isCancelled() before the task reaches enqueue -> release,
//       no enqueue;
//   (c) RejectedExecutionException from the executor submit (shutdown race;
//       the queue cannot fill because permits == queue capacity ==
//       maxRequests) -> release + IOException("closed")-style failure;
//   (d) normal path -> release in the OkHttp onResponse/onFailure callback
//       finally (covers cancel mid-flight via call.cancel());
//   (e) shutdownNow() -> hop tasks still QUEUED in the executor (never
//       ran) are drained from shutdownNow()'s returned list and aborted:
//       permit released + future completed exceptionally with
//       IOException("closed"); tasks already running observe the
//       interrupt/closed state through path (a).
// Saturation (tryAcquire failure) completes the future exceptionally with
// HttpClientAdmissionSaturatedException — provably pre-send — and emits a
// rate-limited WARNING (first rejection + every 100th, AtomicLong
// counter). Sync send stays caller-threaded like the JDK client.
//
// WIRE DIFFERENCES vs the JDK HttpClient (documented, accepted):
//   - OkHttp adds bridge headers when absent: User-Agent: okhttp/<version>
//     and Connection: Keep-Alive on HTTP/1.1. Accept-Encoding is pinned to
//     "identity" when the caller sets none (JDK-parity: no transparent
//     gzip); a caller-set Accept-Encoding passes through raw and OkHttp
//     does NOT transparently decompress it.
//   - cleartext http:// is ALWAYS HTTP/1.1 — OkHttp has no h2c upgrade
//     (the JDK client with version=HTTP_2 could issue one).
//   - the JDK client's IllegalArgumentException for restricted headers
//     (connection, expect, upgrade, host, content-length) is NOT
//     reproduced: the adapter only skips Host/Content-Length and lets the
//     other restricted headers pass through to OkHttp.
//   - newWebSocketBuilder() is NOT overridden — the base HttpClient throws
//     UnsupportedOperationException, same effective contract as the JDK
//     default client.
//   - sslContext() reports the configured SSLContext; when the
//     socketFactory/trustManager pair is null the transport actually uses
//     OkHttp platform trust material (see OkHttpHttpClientConfig javadoc).
//   - HttpResponse.sslSession() returns empty — OkHttp exposes no
//     SSLSession; HTTP/2 push promises are ignored; cookieHandler() is
//     present only when exposeCookieHandler is set and cookies are NOT
//     applied to requests or stored from responses (CookieJar.NO_COOKIES).
//
// THREADING: dispatcher threads are daemon, named via
// config.threadNamePrefix; capped response-body materialization runs on the
// dispatcher thread inside onResponse (bounded by asyncPoolSize).
public class OkHttpHttpClientImpl extends HttpClient {

    // VARIABLES
    private static final int BODY_CHUNK_SIZE = 65536;
    private static final int ADMISSION_SATURATION_WARNING_INTERVAL = 100;
    // defensive bound for the in-memory BodySubscriber stage: the response
    // body is already fully materialized before getBody() is awaited, so a
    // well-behaved subscriber resolves immediately; a subscriber that never
    // completes would otherwise park a bounded dispatcher thread forever
    private static final long BODY_SUBSCRIBER_STAGE_TIMEOUT_MILLIS = 60000L;

    private final OkHttpHttpClientConfig config;
    private final OkHttpClient okHttpClient;
    private final SSLParameters sslParameters;
    private final CookieManager cookieManager;
    private final ThreadPoolExecutor asyncExecutor;
    private final Semaphore admission;
    private final AtomicLong admissionRejections;
    private volatile boolean closed;

    // CONSTRUCTORS
    public OkHttpHttpClientImpl(
        OkHttpHttpClientConfig config
    ) {
        if (config == null)
            throw new IllegalArgumentException("Cannot create OkHttpHttpClientImpl because variable [config] is null.");

        this.config = config;
        this.admission = new Semaphore(config.maxRequests);
        this.admissionRejections = new AtomicLong(0);
        this.asyncExecutor = new ThreadPoolExecutor(
            config.asyncPoolSize,
            config.asyncPoolSize,
            0L,
            TimeUnit.MILLISECONDS,
            new ArrayBlockingQueue<Runnable>(config.maxRequests),
            new ThreadFactory() {
                private final AtomicInteger threadCounter = new AtomicInteger(0);

                @Override
                public Thread newThread(
                    Runnable runnable
                ) {
                    Thread thread = new Thread(runnable, config.threadNamePrefix + "-" + this.threadCounter.incrementAndGet());
                    thread.setDaemon(true);
                    return thread;
                }
            },
            new ThreadPoolExecutor.AbortPolicy()
        );

        Dispatcher dispatcher = new Dispatcher(this.asyncExecutor);
        dispatcher.setMaxRequests(config.maxRequests);
        dispatcher.setMaxRequestsPerHost(config.maxRequestsPerHost);

        // sslParameters() accessor contract: pinned protocol list and the
        // configured endpoint-identification algorithm (accessor only —
        // OkHttp performs its own hostname verification unless bypassed)
        this.sslParameters = new SSLParameters();
        this.sslParameters.setProtocols(new String[] {config.tlsVersion});
        this.sslParameters.setEndpointIdentificationAlgorithm(config.endpointIdentificationAlgorithm);

        this.cookieManager = config.exposeCookieHandler ? new CookieManager() : null;

        ConnectionSpec connectionSpec = new ConnectionSpec.Builder(true)
            .tlsVersions(config.tlsVersion)
            .build();

        OkHttpClient.Builder builder = new OkHttpClient.Builder()
            .connectionSpecs(Arrays.asList(connectionSpec, ConnectionSpec.CLEARTEXT))
            .protocols(config.protocols)
            .connectionPool(new ConnectionPool(
                config.connectionPoolMaxIdleConnections,
                config.connectionPoolKeepAliveDurationMillis,
                TimeUnit.MILLISECONDS
            ))
            .dispatcher(dispatcher)
            .retryOnConnectionFailure(config.retryOnConnectionFailure)
            .readTimeout(config.readTimeoutMillis, TimeUnit.MILLISECONDS)
            .writeTimeout(config.writeTimeoutMillis, TimeUnit.MILLISECONDS)
            .callTimeout(config.callTimeoutMillis, TimeUnit.MILLISECONDS)
            .cookieJar(CookieJar.NO_COOKIES);

        switch (config.redirectPolicy) {
            case NEVER:
                builder.followRedirects(false).followSslRedirects(false);
                break;
            case NORMAL:
                builder.followRedirects(true).followSslRedirects(false);
                break;
            case ALWAYS:
                builder.followRedirects(true).followSslRedirects(true);
                break;
            default:
                throw new IllegalArgumentException("Unsupported redirect policy [" + config.redirectPolicy + "].");
        }

        if (config.connectTimeoutMillis > 0)
            builder.connectTimeout(Duration.ofMillis(config.connectTimeoutMillis));

        // nullable pair: both null -> OkHttp platform default TLS trust
        // material; both non-null -> pinned (SSLSocketFactory, X509TrustManager)
        if (config.sslSocketFactory != null && config.trustManager != null)
            builder.sslSocketFactory(config.sslSocketFactory, config.trustManager);

        if (config.bypassHostnameVerification) {
            builder.hostnameVerifier(new HostnameVerifier() {
                @Override
                public boolean verify(
                    String hostname,
                    SSLSession session
                ) {
                    return true;
                }
            });
        }

        this.okHttpClient = builder.build();
    }

    // ACCESSORS — java.net.http.HttpClient contract
    @Override
    public Optional<CookieHandler> cookieHandler() {
        if (this.cookieManager == null)
            return Optional.empty();

        return Optional.of(this.cookieManager);
    }

    @Override
    public Optional<Duration> connectTimeout() {
        if (this.config.connectTimeoutMillis <= 0)
            return Optional.empty();

        return Optional.of(Duration.ofMillis(this.config.connectTimeoutMillis));
    }

    @Override
    public Redirect followRedirects() {
        return this.config.redirectPolicy;
    }

    @Override
    public Optional<ProxySelector> proxy() {
        return Optional.empty();
    }

    @Override
    public SSLContext sslContext() {
        return this.config.sslContext;
    }

    @Override
    public SSLParameters sslParameters() {
        return this.sslParameters;
    }

    @Override
    public Optional<Authenticator> authenticator() {
        return Optional.empty();
    }

    @Override
    public Version version() {
        return this.config.protocols.contains(Protocol.HTTP_2) ? Version.HTTP_2 : Version.HTTP_1_1;
    }

    @Override
    public Optional<Executor> executor() {
        if (!this.config.exposeExecutor)
            return Optional.empty();

        return Optional.of(this.asyncExecutor);
    }

    // SEND — sync path stays on the caller thread like the JDK client
    @Override
    public <T> HttpResponse<T> send(
        HttpRequest request,
        BodyHandler<T> responseBodyHandler
    ) throws IOException, InterruptedException {
        ensureOpen();
        Call call = newCall(request);
        return executeCall(call, request, responseBodyHandler);
    }

    // SEND ASYNC — non-blocking admission + executor hop (see class comment)
    @Override
    public <T> CompletableFuture<HttpResponse<T>> sendAsync(
        HttpRequest request,
        BodyHandler<T> responseBodyHandler
    ) {
        final CompletableFuture<HttpResponse<T>> future = new CompletableFuture<>();
        final AtomicReference<Call> callReference = new AtomicReference<>();

        // best-effort cancellation: OkHttp has no JDK-style future
        // cancellation, so a completed exchange cannot be un-sent
        future.whenComplete(new BiConsumer<HttpResponse<T>, Throwable>() {
            @Override
            public void accept(
                HttpResponse<T> response,
                Throwable throwable
            ) {
                if (!future.isCancelled())
                    return;

                Call call = callReference.get();
                if (call != null)
                    call.cancel();
            }
        });

        if (this.closed) {
            future.completeExceptionally(new IOException("closed"));
            return future;
        }

        if (!this.admission.tryAcquire()) {
            long rejections = this.admissionRejections.incrementAndGet();
            if (rejections == 1L || rejections % ADMISSION_SATURATION_WARNING_INTERVAL == 0L) {
                ProcessingResult.error(LogStatus.WARNING,
                    "HTTP client async admission is saturated; [" + rejections + "] sendAsync calls have been rejected because the admission bound [" + this.config.maxRequests + "] is fully in use.");
            }

            future.completeExceptionally(new HttpClientAdmissionSaturatedException(
                "HTTP client async admission is saturated.",
                new RejectedExecutionException("The async admission bound [" + this.config.maxRequests + "] is fully in use.")
            ));
            return future;
        }

        // typed hop task: shutdownNow() drains the executor queue and
        // aborts every AsyncHopTask still sitting there so its future and
        // admission permit never leak (see shutdownNow)
        AsyncHopTask<T> hopTask = new AsyncHopTask<>(future, request, responseBodyHandler, callReference);
        try {
            this.asyncExecutor.execute(hopTask);
        }
        catch (RejectedExecutionException e) {
            // shutdown race: permits == queue capacity == maxRequests so the
            // queue itself cannot fill; only executor shutdown rejects here
            hopTask.abort(new IOException("closed"));
        }

        return future;
    }

    @Override
    public <T> CompletableFuture<HttpResponse<T>> sendAsync(
        HttpRequest request,
        BodyHandler<T> responseBodyHandler,
        PushPromiseHandler<T> pushPromiseHandler
    ) {
        // OkHttp performs no HTTP/2 server push; the push-promise handler is
        // accepted for signature compatibility and ignored
        return sendAsync(request, responseBodyHandler);
    }

    // LIFECYCLE
    @Override
    public void shutdown() {
        this.closed = true;
        this.okHttpClient.dispatcher().cancelAll();
        this.okHttpClient.connectionPool().evictAll();
        this.asyncExecutor.shutdown();
    }

    @Override
    public void shutdownNow() {
        this.closed = true;
        this.okHttpClient.dispatcher().cancelAll();
        this.okHttpClient.connectionPool().evictAll();

        // queued hop tasks never ran: complete each future exceptionally
        // and release its admission permit so sendAsync callers cannot
        // hang and permits cannot leak. Tasks already running are not in
        // the returned list — they observe the interrupt/closed state
        // through their own catch/ensureOpen paths.
        List<Runnable> droppedTasks = this.asyncExecutor.shutdownNow();
        for (Runnable droppedTask : droppedTasks) {
            if (droppedTask instanceof AsyncHopTask)
                ((AsyncHopTask<?>) droppedTask).abort(new IOException("closed"));
        }
    }

    @Override
    public boolean awaitTermination(
        Duration duration
    ) throws InterruptedException {
        return this.asyncExecutor.awaitTermination(duration.toMillis(), TimeUnit.MILLISECONDS);
    }

    @Override
    public boolean isTerminated() {
        return this.asyncExecutor.isTerminated();
    }

    // LIVE INTROSPECTION — point-in-time admission + dispatcher snapshot
    // for `$ cli-stats` (module-class public like the worker pool's
    // leaked-permit getters, NOT part of the java.net.http.HttpClient
    // contract). IN_FLIGHT_REQUESTS counts every acquired-but-unreleased
    // admission permit — running exchanges AND queued hop tasks alike,
    // since the permit is taken on the caller thread before the executor
    // hop. All readings are sampled without locks; a snapshot never
    // blocks an in-flight exchange
    public OkHttpAdmissionStats fetchAdmissionStats() {
        return new OkHttpAdmissionStats(
            this.config.maxRequests,
            this.config.maxRequests - this.admission.availablePermits(),
            this.admissionRejections.get(),
            this.config.asyncPoolSize,
            this.asyncExecutor.getActiveCount(),
            this.asyncExecutor.getQueue().size()
        );
    }

    // TRANSLATION — java.net.http -> okhttp3
    private void ensureOpen() throws IOException {
        if (this.closed)
            throw new IOException("closed");
    }

    private Call newCall(
        HttpRequest request
    ) throws IOException, InterruptedException {
        HttpUrl url = HttpUrl.get(request.uri());
        if (url == null)
            throw new IOException("Cannot translate request URI [" + request.uri() + "] to an OkHttp URL.");

        Request.Builder builder = new Request.Builder().url(url);

        // headers: Host/Content-Length are owned by OkHttp; Content-Type is
        // carried on the RequestBody media type instead of a raw header.
        // JDK HttpHeaders keys are already lowercase.
        String contentType = null;
        Map<String, List<String>> headerMap = request.headers().map();
        for (Map.Entry<String, List<String>> entry : headerMap.entrySet()) {
            String name = entry.getKey();
            if ("host".equalsIgnoreCase(name) || "content-length".equalsIgnoreCase(name))
                continue;

            if ("content-type".equalsIgnoreCase(name)) {
                List<String> values = entry.getValue();
                if (values != null && !values.isEmpty())
                    contentType = values.get(0);

                continue;
            }

            List<String> values = entry.getValue();
            if (values == null)
                continue;

            for (int i = 0; i < values.size(); i++)
                builder.addHeader(name, values.get(i));
        }

        // JDK-parity: the JDK client never asks for compression, so pin
        // identity when the caller did not choose an Accept-Encoding. This
        // also disables OkHttp's transparent gzip (BridgeInterceptor only
        // engages when the header is absent); a caller-set value passes
        // through raw and is NOT transparently decompressed
        if (!headerMap.containsKey("accept-encoding"))
            builder.header("Accept-Encoding", "identity");

        // body: drain the JDK BodyPublisher under config.maxRequestBodyBytes
        // (see class comment for the documented buffering + cap contract)
        Optional<HttpRequest.BodyPublisher> bodyPublisher = request.bodyPublisher();
        RequestBody requestBody = toRequestBody(bodyPublisher.isPresent() ? bodyPublisher.get() : null, request.method(), contentType, builder);

        builder.method(request.method(), requestBody);

        Call call = this.okHttpClient.newCall(builder.build());

        // per-request timeout wins over the client-level call timeout
        Optional<Duration> requestTimeout = request.timeout();
        if (requestTimeout.isPresent())
            call.timeout().timeout(requestTimeout.get().toMillis(), TimeUnit.MILLISECONDS);

        return call;
    }

    private RequestBody toRequestBody(
        HttpRequest.BodyPublisher bodyPublisher,
        String method,
        String contentType,
        Request.Builder builder
    ) throws IOException, InterruptedException {
        if (bodyPublisher == null)
            return null;

        byte[] bodyBytes = drainBodyPublisher(bodyPublisher);

        // GET/HEAD may not carry a body in OkHttp; an empty publisher maps
        // to no body exactly like the JDK client treats it
        if (bodyBytes.length == 0 && ("GET".equalsIgnoreCase(method) || "HEAD".equalsIgnoreCase(method)))
            return null;

        MediaType mediaType = contentType == null ? null : MediaType.parse(contentType);
        if (mediaType != null)
            return RequestBody.create(bodyBytes, mediaType);

        // unparsable Content-Type: keep the raw header so the peer still
        // sees it (OkHttp only overrides Content-Type from a non-null
        // body media type)
        if (contentType != null)
            builder.header("Content-Type", contentType);

        return RequestBody.create(bodyBytes);
    }

    private byte[] drainBodyPublisher(
        HttpRequest.BodyPublisher bodyPublisher
    ) throws IOException, InterruptedException {
        try {
            long contentLength = bodyPublisher.contentLength();

            // fail fast when the publisher declares more than the cap; the
            // running-total check in the subscriber covers undeclared/lying
            // publishers chunk by chunk
            if (contentLength > this.config.maxRequestBodyBytes) {
                throw new IOException("The request body exceeded the maximum allowed size of [" + this.config.maxRequestBodyBytes + "] bytes.");
            }

            int initialCapacity = contentLength > 0
                ? (int) Math.min(contentLength, Math.min(this.config.maxRequestBodyBytes, Integer.MAX_VALUE))
                : 0;
            ByteArrayOutputStream buffer = new ByteArrayOutputStream(initialCapacity);

            PublisherDrainSubscriber subscriber = new PublisherDrainSubscriber(buffer, this.config.maxRequestBodyBytes);
            bodyPublisher.subscribe(subscriber);

            Throwable failure = subscriber.await();
            if (failure != null) {
                if (failure instanceof IOException)
                    throw (IOException) failure;

                if (failure instanceof RuntimeException)
                    throw (RuntimeException) failure;

                throw new IOException("Failed to drain the request body publisher.", failure);
            }

            return buffer.toByteArray();
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw e;
        }
    }

    // TRANSLATION — okhttp3 -> java.net.http
    private <T> HttpResponse<T> executeCall(
        Call call,
        HttpRequest request,
        BodyHandler<T> responseBodyHandler
    ) throws IOException, InterruptedException {
        Response response = call.execute();
        try {
            return translateResponse(request, response, responseBodyHandler);
        }
        finally {
            response.close();
        }
    }

    private <T> HttpResponse<T> translateResponse(
        HttpRequest request,
        Response response,
        BodyHandler<T> responseBodyHandler
    ) throws IOException, InterruptedException {
        Version version = toClientVersion(response.protocol());
        Headers headers = response.headers();
        HttpHeaders httpHeaders = toHttpHeaders(headers);
        int statusCode = response.code();

        // materialize the body through the SAME capped+budgeted reader the
        // sender uses downstream — NEVER responseBody.bytes(): the
        // per-response cap and the aggregate in-flight budget are enforced
        // chunk by chunk while reading, and the stream is closed in the
        // reader's finally. Applies to every BodyHandler uniformly.
        okhttp3.ResponseBody responseBody = response.body();
        byte[] bodyBytes;
        if (responseBody == null) {
            bodyBytes = new byte[0];
        }
        else {
            HttpResponseBodyReaderModule reader = new HttpResponseBodyReaderModule(
                responseBody.byteStream(),
                this.config.maxResponseBodyBytes,
                this.config.aggregateMaxResponseBodyBytes
            );
            reader.run();

            if (reader.getSizeLimitExceeded()) {
                throw new HttpResponseBodyReadException("The response body exceeded the maximum allowed size of [" + this.config.maxResponseBodyBytes + "] bytes.");
            }

            if (reader.getAggregateBudgetExceeded()) {
                throw new HttpResponseBodyReadException("The response body exceeded the aggregate in-flight body budget of [" + this.config.aggregateMaxResponseBodyBytes + "] bytes.");
            }

            if (reader.getException() != null) {
                String exceptionMessage = reader.getException().getMessage();
                throw new HttpResponseBodyReadException(
                    exceptionMessage == null ? "Failed to read the response body." : exceptionMessage,
                    reader.getException()
                );
            }

            bodyBytes = reader.getBody();
        }

        // drive the JDK BodyHandler/BodySubscriber reactive contract:
        // apply(ResponseInfo) -> onSubscribe -> request -> onNext -> onComplete
        // -> getBody(). This supports every BodyHandler type generically.
        AdapterResponseInfo responseInfo = new AdapterResponseInfo(statusCode, httpHeaders, version);
        BodySubscriber<T> subscriber = responseBodyHandler.apply(responseInfo);
        if (subscriber == null)
            throw new IOException("Body handler returned no body subscriber.");

        ByteBufferBodySubscription subscription = new ByteBufferBodySubscription(subscriber, bodyBytes);
        subscriber.onSubscribe(subscription);

        CompletionStage<T> bodyStage = subscriber.getBody();
        if (bodyStage == null)
            throw new IOException("Body subscriber returned no body stage.");

        T body;
        try {
            // bounded wait: the body is already materialized in memory, so
            // the subscriber stage resolves immediately for well-behaved
            // subscribers; the defensive timeout keeps a pathological
            // subscriber from parking a bounded dispatcher thread forever
            body = bodyStage.toCompletableFuture().get(BODY_SUBSCRIBER_STAGE_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS);
        }
        catch (TimeoutException e) {
            throw new IOException("Timed out waiting for the response body subscriber to complete.", e);
        }
        catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof IOException)
                throw new HttpResponseBodyReadException(
                    cause.getMessage() == null ? "Failed to read the response body." : cause.getMessage(),
                    cause
                );

            if (cause instanceof RuntimeException)
                throw (RuntimeException) cause;

            if (cause instanceof Error)
                throw (Error) cause;

            throw new IOException("Failed to read the response body.", cause);
        }

        return new AdapterHttpResponse<>(request, response, body, statusCode, httpHeaders, version);
    }

    private static HttpHeaders toHttpHeaders(
        Headers headers
    ) {
        Map<String, List<String>> multimap = new HashMap<>();
        for (int i = 0; i < headers.size(); i++) {
            String name = headers.name(i);
            String value = headers.value(i);

            List<String> values = multimap.get(name);
            if (values == null) {
                values = new ArrayList<>();
                multimap.put(name, values);
            }

            values.add(value);
        }

        return HttpHeaders.of(multimap, new BiPredicate<String, String>() {
            @Override
            public boolean test(
                String name,
                String value
            ) {
                return true;
            }
        });
    }

    private static Version toClientVersion(
        Protocol protocol
    ) {
        if (protocol == Protocol.HTTP_2)
            return Version.HTTP_2;

        return Version.HTTP_1_1;
    }

    // INTERNAL — the sendAsync hop task submitted to the bounded async
    // executor: performs ensureOpen -> newCall (incl. the capped request
    // drain) -> call.enqueue on a dispatcher thread. Typed so
    // shutdownNow() can recognize queued-but-never-run instances in the
    // executor's returned task list and abort them (future + permit).
    private final class AsyncHopTask<T> implements Runnable {

        private final CompletableFuture<HttpResponse<T>> future;
        private final HttpRequest request;
        private final BodyHandler<T> responseBodyHandler;
        private final AtomicReference<Call> callReference;

        private AsyncHopTask(
            CompletableFuture<HttpResponse<T>> future,
            HttpRequest request,
            BodyHandler<T> responseBodyHandler,
            AtomicReference<Call> callReference
        ) {
            this.future = future;
            this.request = request;
            this.responseBodyHandler = responseBodyHandler;
            this.callReference = callReference;
        }

        @Override
        public void run() {
            try {
                ensureOpen();

                if (this.future.isCancelled()) {
                    OkHttpHttpClientImpl.this.admission.release();
                    return;
                }

                Call call = newCall(this.request);
                this.callReference.set(call);

                if (this.future.isCancelled()) {
                    OkHttpHttpClientImpl.this.admission.release();
                    return;
                }

                call.enqueue(new Callback() {
                    @Override
                    public void onFailure(
                        Call call,
                        IOException e
                    ) {
                        try {
                            AsyncHopTask.this.future.completeExceptionally(e);
                        }
                        finally {
                            OkHttpHttpClientImpl.this.admission.release();
                        }
                    }

                    @Override
                    public void onResponse(
                        Call call,
                        Response response
                    ) {
                        try {
                            HttpResponse<T> httpResponse = translateResponse(AsyncHopTask.this.request, response, AsyncHopTask.this.responseBodyHandler);
                            AsyncHopTask.this.future.complete(httpResponse);
                        }
                        catch (Throwable t) {
                            AsyncHopTask.this.future.completeExceptionally(t);
                        }
                        finally {
                            response.close();
                            OkHttpHttpClientImpl.this.admission.release();
                        }
                    }
                });
            }
            catch (Throwable t) {
                if (t instanceof InterruptedException)
                    Thread.currentThread().interrupt();

                OkHttpHttpClientImpl.this.admission.release();
                this.future.completeExceptionally(t);
            }
        }

        // releases the admission permit and completes the future
        // exceptionally; only invoked for tasks that NEVER entered run()
        // (executor shutdown drain or submit rejection), so the permit is
        // released exactly once
        private void abort(
            Throwable cause
        ) {
            OkHttpHttpClientImpl.this.admission.release();
            this.future.completeExceptionally(cause);
        }
    }

    // INTERNAL — Flow.Subscriber that drains a JDK BodyPublisher into a
    // ByteArrayOutputStream under the configured request-body cap; requests
    // unbounded demand on subscribe so every publisher type
    // (ofString/ofByteArray/ofInputStream/ofFile/custom) completes without
    // per-publisher special-casing. On cap breach the subscription is
    // cancelled and the failure surfaces through await()
    private static final class PublisherDrainSubscriber implements Flow.Subscriber<ByteBuffer> {

        private final ByteArrayOutputStream buffer;
        private final long maxBodyBytes;
        private final CountDownLatch done = new CountDownLatch(1);
        private volatile Flow.Subscription subscription;
        private volatile long totalBytes;
        private volatile Throwable failure;

        private PublisherDrainSubscriber(
            ByteArrayOutputStream buffer,
            long maxBodyBytes
        ) {
            this.buffer = buffer;
            this.maxBodyBytes = maxBodyBytes;
        }

        @Override
        public void onSubscribe(
            Flow.Subscription subscription
        ) {
            this.subscription = subscription;
            subscription.request(Long.MAX_VALUE);
        }

        @Override
        public void onNext(
            ByteBuffer item
        ) {
            try {
                if (this.failure != null)
                    return;

                int chunkLength = item.remaining();

                // cap check BEFORE copying: the chunk must fit in the
                // remaining budget or the whole body is rejected without
                // ever buffering the offending chunk, so heap stays bounded
                // by maxBodyBytes even for a single oversized onNext. The
                // subtraction form cannot overflow for any maxBodyBytes.
                if (chunkLength > this.maxBodyBytes - this.totalBytes) {
                    fail(new IOException("The request body exceeded the maximum allowed size of [" + this.maxBodyBytes + "] bytes."));
                    return;
                }

                ByteBuffer duplicate = item.duplicate();
                byte[] chunk = new byte[chunkLength];
                duplicate.get(chunk);
                this.buffer.write(chunk, 0, chunkLength);
                this.totalBytes = this.totalBytes + chunkLength;
            }
            catch (RuntimeException e) {
                fail(e);
            }
        }

        // records the failure, cancels the subscription AND releases the
        // await() latch: publishers that stop silently after cancel (the
        // JDK ofInputStream/ofFile/ofIterable and custom subscribers never
        // signal onComplete/onError post-cancel) would otherwise park
        // await() — and the bounded async pool slot — forever
        private void fail(
            Throwable cause
        ) {
            if (this.failure == null)
                this.failure = cause;

            try {
                Flow.Subscription currentSubscription = this.subscription;
                if (currentSubscription != null)
                    currentSubscription.cancel();
            }
            catch (RuntimeException ignored) {
                // a misbehaving publisher must not mask the recorded
                // failure or skip the latch release below
            }

            this.done.countDown();
        }

        @Override
        public void onError(
            Throwable throwable
        ) {
            if (this.failure == null)
                this.failure = throwable;

            this.done.countDown();
        }

        @Override
        public void onComplete() {
            this.done.countDown();
        }

        private Throwable await() throws InterruptedException {
            this.done.await();
            return this.failure;
        }
    }

    // INTERNAL — Flow.Subscription that replays the buffered response body
    // to the caller's BodySubscriber in fixed-size ByteBuffer chunks,
    // honoring reactive-streams demand before each onNext
    private static final class ByteBufferBodySubscription implements Flow.Subscription {

        private final Flow.Subscriber<List<ByteBuffer>> subscriber;
        private final byte[] bodyBytes;
        private int position;
        private long demand;
        private boolean terminated;
        private boolean draining;

        private ByteBufferBodySubscription(
            Flow.Subscriber<List<ByteBuffer>> subscriber,
            byte[] bodyBytes
        ) {
            this.subscriber = subscriber;
            this.bodyBytes = bodyBytes;
        }

        @Override
        public void request(
            long n
        ) {
            if (n <= 0) {
                this.subscriber.onError(new IllegalArgumentException("Non-positive request demand [" + n + "]."));
                return;
            }

            if (this.demand + n < 0)
                this.demand = Long.MAX_VALUE;
            else
                this.demand += n;

            drain();
        }

        @Override
        public void cancel() {
            this.terminated = true;
        }

        private void drain() {
            // re-entrancy guard: a subscriber that calls request() from
            // inside onNext must NOT recurse into a nested drain() — the
            // nested call returns immediately and this outer loop picks up
            // the newly added demand, keeping stack depth at 1 regardless
            // of chunk count
            if (this.draining)
                return;

            this.draining = true;
            try {
                while (!this.terminated && this.demand > 0 && this.position < this.bodyBytes.length) {
                    int chunkLength = Math.min(OkHttpHttpClientImpl.BODY_CHUNK_SIZE, this.bodyBytes.length - this.position);
                    byte[] chunk = new byte[chunkLength];
                    System.arraycopy(this.bodyBytes, this.position, chunk, 0, chunkLength);
                    this.position += chunkLength;
                    this.demand--;

                    this.subscriber.onNext(Collections.singletonList(ByteBuffer.wrap(chunk)));

                    if (this.terminated)
                        return;
                }

                if (!this.terminated && this.position >= this.bodyBytes.length) {
                    this.terminated = true;
                    this.subscriber.onComplete();
                }
            }
            finally {
                this.draining = false;
            }

            // demand added by a request() that arrived while this drain was
            // in flight returned early above; if work is still pending,
            // run one more pass now that the guard is clear
            if (!this.terminated && this.demand > 0 && this.position < this.bodyBytes.length)
                drain();
        }
    }

    // INTERNAL — ResponseInfo handed to BodyHandler.apply(); mirrors the
    // status/headers/version triple the JDK client would have supplied
    private static final class AdapterResponseInfo implements ResponseInfo {

        private final int statusCode;
        private final HttpHeaders headers;
        private final Version version;

        private AdapterResponseInfo(
            int statusCode,
            HttpHeaders headers,
            Version version
        ) {
            this.statusCode = statusCode;
            this.headers = headers;
            this.version = version;
        }

        @Override
        public int statusCode() {
            return this.statusCode;
        }

        @Override
        public HttpHeaders headers() {
            return this.headers;
        }

        @Override
        public Version version() {
            return this.version;
        }
    }

    // INTERNAL — HttpResponse<T> produced after the BodyHandler resolves;
    // sslSession() is empty because OkHttp exposes no SSLSession, and
    // previousResponse() is empty because redirects are handled inside
    // OkHttp and not surfaced per-hop
    private static final class AdapterHttpResponse<T> implements HttpResponse<T> {

        private final HttpRequest request;
        private final URI uri;
        private final int statusCode;
        private final HttpHeaders headers;
        private final T body;
        private final Version version;

        private AdapterHttpResponse(
            HttpRequest request,
            Response response,
            T body,
            int statusCode,
            HttpHeaders headers,
            Version version
        ) {
            this.request = request;
            this.uri = URI.create(response.request().url().toString());
            this.statusCode = statusCode;
            this.headers = headers;
            this.body = body;
            this.version = version;
        }

        @Override
        public int statusCode() {
            return this.statusCode;
        }

        @Override
        public HttpRequest request() {
            return this.request;
        }

        @Override
        public Optional<HttpResponse<T>> previousResponse() {
            return Optional.empty();
        }

        @Override
        public HttpHeaders headers() {
            return this.headers;
        }

        @Override
        public T body() {
            return this.body;
        }

        @Override
        public Optional<SSLSession> sslSession() {
            return Optional.empty();
        }

        @Override
        public URI uri() {
            return this.uri;
        }

        @Override
        public Version version() {
            return this.version;
        }
    }
}
