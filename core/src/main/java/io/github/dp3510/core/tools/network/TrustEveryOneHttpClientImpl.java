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
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Flow;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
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
import okhttp3.ConnectionSpec;
import okhttp3.Headers;
import okhttp3.HttpUrl;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Protocol;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
// own

// SEC-001 trust-all transport for TRUST_EVERY_ONE_HTTP_CLIENT. This client
// MUST NOT be used in production: it bypasses BOTH TLS chain-of-trust
// verification (trust-all X509TrustManager) AND hostname verification
// (OkHttp HostnameVerifier that always returns true). The JDK
// java.net.http.HttpClient this class replaces could only disable the
// certificate check; it always enforced HTTPS SAN/hostname verification,
// so the previous builder produced a client that was NOT actually
// trust-all (bug core-survivable-liveness Bug 1). Construction stays behind
// the SEC-001 double opt-in in TrustEveryOneHttpClientBuilder
// (BUILD_TRUST_EVERY_ONE_HTTP_CLIENT + TRUST_EVERY_ONE_HTTP_CLIENT_OVERRIDE).
//
// Transport is OkHttp 5.x behind the java.net.http.HttpClient type so every
// existing caller (NetworkRequestSenderModule, VaultServerAdapterModule, SDK
// adapters) keeps working unchanged. Known, documented limitations:
//   - response bodies are fully buffered inside send/sendAsync before the
//     caller's BodyHandler sees them; ofInputStream therefore yields a
//     replayable stream over already-buffered bytes (NetworkRequestSenderModule
//     re-buffers and caps it anyway — see research/s0-audit.md section 5);
//   - request bodies are drained from the JDK BodyPublisher into memory
//     (production usage is BodyPublishers.ofString and no-body requests only);
//   - HttpResponse.sslSession() returns empty — OkHttp does not expose the
//     negotiated SSLSession through its public API;
//   - HTTP/2 server push promises are not supported; the 3-arg sendAsync
//     ignores the PushPromiseHandler;
//   - cookieHandler() returns a CookieManager for API completeness only —
//     cookies are NOT applied to requests or stored from responses
//     (OkHttp CookieJar stays NO_COOKIES);
//   - redirect policy matches the JDK HttpClient default (Redirect.NEVER):
//     OkHttp followRedirects/followSslRedirects are disabled.
public class TrustEveryOneHttpClientImpl extends HttpClient {

    // VARIABLES
    private static final String ASYNC_THREAD_NAME = "trust-every-one-http-client-async";
    private static final int BODY_CHUNK_SIZE = 65536;

    private final OkHttpClient okHttpClient;
    private final SSLContext sslContext;
    private final SSLParameters sslParameters;
    private final long connectTimeoutMillis;
    private final CookieManager cookieManager;
    private final ExecutorService asyncExecutor;

    // CONSTRUCTORS
    // trustManager must be the same X509TrustManager the sslContext was
    // initialized with — OkHttp requires the (SSLSocketFactory, X509TrustManager)
    // pair for certificate-chain cleaning. tlsVersion is the
    // TRUST_EVERY_ONE_HTTP_CLIENT_TLS_VERSION value (validated upstream to
    // TLSv1.2 or TLSv1.3) and pins the negotiated protocol via ConnectionSpec.
    public TrustEveryOneHttpClientImpl(
        SSLContext sslContext,
        X509TrustManager trustManager,
        String tlsVersion,
        long connectTimeoutMillis
    ) {
        this.sslContext = sslContext;
        this.connectTimeoutMillis = connectTimeoutMillis;
        this.cookieManager = new CookieManager();
        this.asyncExecutor = Executors.newCachedThreadPool(new ThreadFactory() {
            @Override
            public Thread newThread(
                Runnable runnable
            ) {
                Thread thread = new Thread(runnable, TrustEveryOneHttpClientImpl.ASYNC_THREAD_NAME);
                thread.setDaemon(true);
                return thread;
            }
        });

        // sslParameters() accessor contract kept identical to the previous
        // JDK-builder implementation: pinned protocol list and an empty
        // endpoint-identification algorithm (a no-op on the JDK client —
        // the REAL hostname bypass here is the OkHttp HostnameVerifier below)
        this.sslParameters = new SSLParameters();
        this.sslParameters.setProtocols(new String[] {tlsVersion});
        this.sslParameters.setEndpointIdentificationAlgorithm("");

        SSLSocketFactory sslSocketFactory = sslContext.getSocketFactory();
        ConnectionSpec connectionSpec = new ConnectionSpec.Builder(true)
            .tlsVersions(tlsVersion)
            .build();

        OkHttpClient.Builder builder = new OkHttpClient.Builder()
            .sslSocketFactory(sslSocketFactory, trustManager)
            // bypasses hostname/SAN verification for EVERY host — this is the
            // fix for Bug 1: the JDK client could not disable this check
            .hostnameVerifier(new HostnameVerifier() {
                @Override
                public boolean verify(
                    String hostname,
                    SSLSession session
                ) {
                    return true;
                }
            })
            .connectionSpecs(Arrays.asList(connectionSpec, ConnectionSpec.CLEARTEXT))
            // JDK HttpClient default is Redirect.NEVER — preserve it
            .followRedirects(false)
            .followSslRedirects(false)
            // JDK HttpClient does not retry failed exchanges
            .retryOnConnectionFailure(false)
            // OkHttp defaults (10s) would break long-lived/streaming exchanges
            // the JDK client tolerates; 0 disables them like the JDK client
            .readTimeout(0L, TimeUnit.MILLISECONDS)
            .writeTimeout(0L, TimeUnit.MILLISECONDS)
            .callTimeout(0L, TimeUnit.MILLISECONDS);

        if (connectTimeoutMillis > 0)
            builder.connectTimeout(Duration.ofMillis(connectTimeoutMillis));

        this.okHttpClient = builder.build();
    }

    // ACCESSORS — java.net.http.HttpClient contract
    @Override
    public Optional<CookieHandler> cookieHandler() {
        return Optional.of(this.cookieManager);
    }

    @Override
    public Optional<Duration> connectTimeout() {
        if (this.connectTimeoutMillis <= 0)
            return Optional.empty();

        return Optional.of(Duration.ofMillis(this.connectTimeoutMillis));
    }

    @Override
    public Redirect followRedirects() {
        return Redirect.NEVER;
    }

    @Override
    public Optional<ProxySelector> proxy() {
        return Optional.empty();
    }

    @Override
    public SSLContext sslContext() {
        return this.sslContext;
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
        // OkHttp negotiates h2 via ALPN like the JDK client; the per-response
        // version is reported accurately by AdapterHttpResponse
        return Version.HTTP_2;
    }

    @Override
    public Optional<Executor> executor() {
        return Optional.of(this.asyncExecutor);
    }

    // SEND
    @Override
    public <T> HttpResponse<T> send(
        HttpRequest request,
        BodyHandler<T> responseBodyHandler
    ) throws IOException, InterruptedException {
        Call call = newCall(request);
        return executeCall(call, request, responseBodyHandler);
    }

    @Override
    public <T> CompletableFuture<HttpResponse<T>> sendAsync(
        HttpRequest request,
        BodyHandler<T> responseBodyHandler
    ) {
        // the whole exchange runs on the daemon executor; cancellation is
        // best-effort via the in-flight OkHttp Call (OkHttp has no JDK-style
        // future cancellation, so a completed exchange cannot be un-sent)
        final CompletableFuture<HttpResponse<T>> future = new CompletableFuture<>();
        final AtomicReference<Call> callReference = new AtomicReference<>();

        this.asyncExecutor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    if (future.isCancelled())
                        return;

                    Call call = newCall(request);
                    callReference.set(call);

                    if (future.isCancelled()) {
                        call.cancel();
                        return;
                    }

                    HttpResponse<T> response = executeCall(call, request, responseBodyHandler);
                    future.complete(response);
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    future.completeExceptionally(e);
                }
                catch (Throwable t) {
                    future.completeExceptionally(t);
                }
            }
        });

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

        return future;
    }

    @Override
    public <T> CompletableFuture<HttpResponse<T>> sendAsync(
        HttpRequest request,
        BodyHandler<T> responseBodyHandler,
        PushPromiseHandler<T> pushPromiseHandler
    ) {
        // OkHttp performs no HTTP/2 server push; the push-promise handler is
        // accepted for signature compatibility and ignored (documented above)
        return sendAsync(request, responseBodyHandler);
    }

    // LIFECYCLE
    @Override
    public void shutdown() {
        this.okHttpClient.dispatcher().cancelAll();
        this.okHttpClient.connectionPool().evictAll();
        this.asyncExecutor.shutdown();
    }

    @Override
    public void shutdownNow() {
        this.okHttpClient.dispatcher().cancelAll();
        this.okHttpClient.connectionPool().evictAll();
        this.asyncExecutor.shutdownNow();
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

    // TRANSLATION — java.net.http -> okhttp3
    private Call newCall(
        HttpRequest request
    ) throws IOException, InterruptedException {
        HttpUrl url = HttpUrl.get(request.uri());
        if (url == null)
            throw new IOException("Cannot translate request URI [" + request.uri() + "] to an OkHttp URL.");

        Request.Builder builder = new Request.Builder().url(url);

        // headers: Host/Content-Length are owned by OkHttp; Content-Type is
        // carried on the RequestBody media type instead of a raw header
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

        // body: drain the JDK BodyPublisher fully (see class comment for the
        // documented buffering limitation); production publishers are
        // ofString/ofByteArray/noBody which all fit this contract
        Optional<HttpRequest.BodyPublisher> bodyPublisher = request.bodyPublisher();
        RequestBody requestBody = toRequestBody(bodyPublisher.isPresent() ? bodyPublisher.get() : null, request.method(), contentType, builder);

        builder.method(request.method(), requestBody);

        return this.okHttpClient.newCall(builder.build());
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
            ByteArrayOutputStream buffer = contentLength > 0 && contentLength <= Integer.MAX_VALUE
                ? new ByteArrayOutputStream((int) contentLength)
                : new ByteArrayOutputStream();

            PublisherDrainSubscriber subscriber = new PublisherDrainSubscriber(buffer);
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
        Optional<Duration> requestTimeout = request.timeout();
        if (requestTimeout.isPresent())
            call.timeout().timeout(requestTimeout.get().toMillis(), TimeUnit.MILLISECONDS);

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

        // buffer the body fully before engaging the caller's BodyHandler
        okhttp3.ResponseBody responseBody = response.body();
        byte[] bodyBytes = responseBody == null ? new byte[0] : responseBody.bytes();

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
            body = bodyStage.toCompletableFuture().get();
        }
        catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof IOException)
                throw (IOException) cause;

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

    // INTERNAL — Flow.Subscriber that drains a JDK BodyPublisher into a
    // ByteArrayOutputStream; requests unbounded demand on subscribe so every
    // publisher type (ofString/ofByteArray/ofInputStream/ofFile/custom)
    // completes without per-publisher special-casing
    private static final class PublisherDrainSubscriber implements Flow.Subscriber<ByteBuffer> {

        private final ByteArrayOutputStream buffer;
        private final CountDownLatch done = new CountDownLatch(1);
        private volatile Throwable failure;

        private PublisherDrainSubscriber(
            ByteArrayOutputStream buffer
        ) {
            this.buffer = buffer;
        }

        @Override
        public void onSubscribe(
            Flow.Subscription subscription
        ) {
            subscription.request(Long.MAX_VALUE);
        }

        @Override
        public void onNext(
            ByteBuffer item
        ) {
            try {
                ByteBuffer duplicate = item.duplicate();
                byte[] chunk = new byte[duplicate.remaining()];
                duplicate.get(chunk);
                this.buffer.write(chunk, 0, chunk.length);
            }
            catch (RuntimeException e) {
                if (this.failure == null)
                    this.failure = e;
            }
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
            while (!this.terminated && this.demand > 0 && this.position < this.bodyBytes.length) {
                int chunkLength = Math.min(TrustEveryOneHttpClientImpl.BODY_CHUNK_SIZE, this.bodyBytes.length - this.position);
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
    // previousResponse() is empty because redirects are never followed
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
