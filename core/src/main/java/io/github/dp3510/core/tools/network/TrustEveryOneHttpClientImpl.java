package io.github.dp3510.core.tools.network;
// java
import java.io.IOException;
import java.net.Authenticator;
import java.net.CookieHandler;
import java.net.ProxySelector;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandler;
import java.net.http.HttpResponse.PushPromiseHandler;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.X509TrustManager;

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
// This class is now a thin java.net.http.HttpClient wrapper over
// OkHttpHttpClientImpl: all transport, translation, and buffering behavior
// lives in the generalized adapter. TEO only pins the trust-all TLS
// material and the accessor contract:
//   - sslContext/sslSocketFactory/trustManager come from the constructor
//     arguments (the sslSocketFactory is derived from sslContext);
//   - bypassHostnameVerification=true + endpointIdentificationAlgorithm=""
//     keep the Bug 1 fix: BOTH chain and hostname verification are off;
//   - exposeCookieHandler/exposeExecutor=true preserve the legacy
//     cookieHandler()/executor() accessors (cookies are still NOT applied
//     to requests or stored from responses — CookieJar stays NO_COOKIES);
//   - threadNamePrefix "trust-every-one-http-client-async" is preserved.
//
// Transport differences vs the previous TEO implementation (all inherited
// from OkHttpHttpClientImpl — see its class comment for the full list):
//   - the async pool is now BOUNDED (asyncPoolSize threads, ArrayBlockingQueue
//     of maxRequests, AbortPolicy) instead of the old unbounded cached pool;
//     saturation fails fast with HttpClientAdmissionSaturatedException
//     instead of queueing unboundedly;
//   - request bodies are drained under a configurable cap
//     (maxRequestBodyBytes, default 1 GiB) and response bodies are
//     materialized under the per-response and aggregate caps
//     (maxResponseBodyBytes / aggregateMaxResponseBodyBytes, default 1 GiB
//     each) — previously bodies were buffered uncapped;
//   - send after shutdown throws IOException("closed") like the JDK client;
//   - version() reports HTTP_1_1 when the configured protocol list has no
//     h2 (the legacy impl always reported HTTP_2);
//   - an Accept-Encoding: identity header is pinned when the caller sets
//     none (JDK parity — no transparent gzip).
//
// Known, documented limitations (unchanged):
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
//   - redirect policy matches the JDK HttpClient default (Redirect.NEVER):
//     OkHttp followRedirects/followSslRedirects are disabled.
public class TrustEveryOneHttpClientImpl extends HttpClient {

    // VARIABLES
    private static final String ASYNC_THREAD_NAME = "trust-every-one-http-client-async";

    private final OkHttpHttpClientImpl delegate;

    // CONSTRUCTORS
    // trustManager must be the same X509TrustManager the sslContext was
    // initialized with — OkHttp requires the (SSLSocketFactory, X509TrustManager)
    // pair for certificate-chain cleaning. tlsVersion is the
    // TRUST_EVERY_ONE_HTTP_CLIENT_TLS_VERSION value (validated upstream to
    // TLSv1.2 or TLSv1.3) and pins the negotiated protocol via ConnectionSpec.
    // Transport tuning uses the OkHttpHttpClientConfig defaults.
    public TrustEveryOneHttpClientImpl(
        SSLContext sslContext,
        X509TrustManager trustManager,
        String tlsVersion,
        long connectTimeoutMillis
    ) {
        this(sslContext, trustManager, tlsVersion, connectTimeoutMillis, null);
    }

    // Additive tuning overload: tuning carries the shared transport knobs
    // (protocols, connection pool, dispatcher, timeouts, retry, redirect,
    // body caps, ...). The trust-all TLS material stays authoritative INSIDE
    // this class — every security-relevant field is applied AFTER the caller
    // supplied builder, so a tuning surface can never weaken
    // bypassHostnameVerification or endpointIdentificationAlgorithm="".
    // A null tuning means OkHttpHttpClientConfig defaults.
    public TrustEveryOneHttpClientImpl(
        SSLContext sslContext,
        X509TrustManager trustManager,
        String tlsVersion,
        long connectTimeoutMillis,
        OkHttpHttpClientConfig.Builder tuning
    ) {
        OkHttpHttpClientConfig.Builder builder = tuning == null
            ? OkHttpHttpClientConfig.builder()
            : tuning;

        this.delegate = new OkHttpHttpClientImpl(builder
            .sslContext(sslContext)
            .sslSocketFactory(sslContext.getSocketFactory())
            .trustManager(trustManager)
            .tlsVersion(tlsVersion)
            .bypassHostnameVerification(true)
            .endpointIdentificationAlgorithm("")
            .exposeCookieHandler(true)
            .exposeExecutor(true)
            .threadNamePrefix(TrustEveryOneHttpClientImpl.ASYNC_THREAD_NAME)
            .connectTimeoutMillis(connectTimeoutMillis)
            .build());
    }

    // ACCESSORS — java.net.http.HttpClient contract (delegated)
    @Override
    public Optional<CookieHandler> cookieHandler() {
        return this.delegate.cookieHandler();
    }

    @Override
    public Optional<Duration> connectTimeout() {
        return this.delegate.connectTimeout();
    }

    @Override
    public Redirect followRedirects() {
        return this.delegate.followRedirects();
    }

    @Override
    public Optional<ProxySelector> proxy() {
        return this.delegate.proxy();
    }

    @Override
    public SSLContext sslContext() {
        return this.delegate.sslContext();
    }

    @Override
    public SSLParameters sslParameters() {
        return this.delegate.sslParameters();
    }

    @Override
    public Optional<Authenticator> authenticator() {
        return this.delegate.authenticator();
    }

    @Override
    public Version version() {
        return this.delegate.version();
    }

    @Override
    public Optional<Executor> executor() {
        return this.delegate.executor();
    }

    // SEND
    @Override
    public <T> HttpResponse<T> send(
        HttpRequest request,
        BodyHandler<T> responseBodyHandler
    ) throws IOException, InterruptedException {
        return this.delegate.send(request, responseBodyHandler);
    }

    @Override
    public <T> CompletableFuture<HttpResponse<T>> sendAsync(
        HttpRequest request,
        BodyHandler<T> responseBodyHandler
    ) {
        return this.delegate.sendAsync(request, responseBodyHandler);
    }

    @Override
    public <T> CompletableFuture<HttpResponse<T>> sendAsync(
        HttpRequest request,
        BodyHandler<T> responseBodyHandler,
        PushPromiseHandler<T> pushPromiseHandler
    ) {
        // OkHttp performs no HTTP/2 server push; the push-promise handler is
        // accepted for signature compatibility and ignored (documented above)
        return this.delegate.sendAsync(request, responseBodyHandler, pushPromiseHandler);
    }

    // LIVE INTROSPECTION — delegates the admission snapshot to the wrapped
    // OkHttpHttpClientImpl so `$ cli-stats` can read live counters through
    // the same seam as the other OkHttp-backed clients
    public OkHttpAdmissionStats fetchAdmissionStats() {
        return this.delegate.fetchAdmissionStats();
    }

    // LIFECYCLE
    @Override
    public void shutdown() {
        this.delegate.shutdown();
    }

    @Override
    public void shutdownNow() {
        this.delegate.shutdownNow();
    }

    @Override
    public boolean awaitTermination(
        Duration duration
    ) throws InterruptedException {
        return this.delegate.awaitTermination(duration);
    }

    @Override
    public boolean isTerminated() {
        return this.delegate.isTerminated();
    }
}
