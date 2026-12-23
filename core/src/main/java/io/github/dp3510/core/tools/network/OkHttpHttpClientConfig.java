package io.github.dp3510.core.tools.network;
// java
import java.net.http.HttpClient.Redirect;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.X509TrustManager;
// mvn
import okhttp3.Protocol;
// own
import io.github.dp3510.core.modules.ClientsModule;

// Immutable transport specification for OkHttpHttpClientImpl. Every field is
// public final (module style) so builders in other packages can read the
// effective values without getters; the Builder defensively copies the
// protocols list so the built config is immutable by contract.
//
// TLS material split: sslSocketFactory + trustManager are a NULLABLE PAIR —
// both null means the OkHttp platform default TLS trust material is used
// (the DEFAULT_HTTP_CLIENT shape), both non-null means OkHttp is pinned to
// the supplied (SSLSocketFactory, X509TrustManager) pair (the CUSTOM and
// TRUST_EVERY_ONE shapes). sslContext is still reported by the client's
// sslContext() accessor in BOTH cases; see the caveat below.
//
// sslContext() caveat: when the socketFactory/trustManager pair is null the
// transport uses OkHttp platform trust material, so sslContext() can diverge
// from the material actually used if the application calls
// SSLContext.setDefault(custom) AFTER this client is built.
//
// endpointIdentificationAlgorithm is an sslParameters() accessor value ONLY —
// OkHttp always performs its own hostname verification unless
// bypassHostnameVerification is true, so this field never weakens or
// strengthens the wire check by itself.
//
// protocols wire facts (BOTH must be understood by callers):
//   (a) "h2" only negotiates via ALPN on TLS — cleartext http:// is ALWAYS
//       HTTP/1.1 regardless of this list (OkHttp has no h2c upgrade; the JDK
//       HttpClient with version=HTTP_2 could issue an h2c upgrade request —
//       a semantic difference);
//   (b) an h2-only list leaves NO usable protocol for cleartext URLs — every
//       http:// exchange fails because no cleartext protocol is configured.
//
// connectionPoolKeepAliveDurationMillis is POSITIVE-ONLY (>0): OkHttp's
// ConnectionPool constructor rejects keepAliveDuration <= 0
// (IllegalArgumentException, verified against okhttp-jvm 5.5.1). To disable
// idle connection reuse set connectionPoolMaxIdleConnections=0 instead.
//
// maxRequestsPerHost is effectively min(maxRequestsPerHost, maxRequests) at
// runtime because the OkHttp dispatcher cannot run more calls per host than
// its global maxRequests cap.
//
// Residency bound (per client instance, worst case):
//   O(asyncPoolSize threads x (2 x maxResponseBodyBytes transient
//   double-buffer + maxRequestBodyBytes drain)
//   + maxRequests admitted calls + maxRequests executor queue slots
//   + sync callers x same per-call terms)
// The 2x maxResponseBodyBytes term covers the adapter's materialized byte[]
// plus the sender's downstream ofInputStream re-buffer of the same body.
public final class OkHttpHttpClientConfig {

    // PUBLIC FINAL FIELDS — transport spec (see class javadoc)
    public final SSLContext sslContext;
    public final SSLSocketFactory sslSocketFactory;
    public final X509TrustManager trustManager;
    public final String tlsVersion;
    public final boolean bypassHostnameVerification;
    public final String endpointIdentificationAlgorithm;
    public final long connectTimeoutMillis;
    public final List<Protocol> protocols;
    public final int connectionPoolMaxIdleConnections;
    public final long connectionPoolKeepAliveDurationMillis;
    public final int maxRequests;
    public final int maxRequestsPerHost;
    public final int asyncPoolSize;
    public final long readTimeoutMillis;
    public final long writeTimeoutMillis;
    public final long callTimeoutMillis;
    public final boolean retryOnConnectionFailure;
    public final Redirect redirectPolicy;
    public final long maxResponseBodyBytes;
    public final long aggregateMaxResponseBodyBytes;
    public final long maxRequestBodyBytes;
    public final boolean exposeCookieHandler;
    public final boolean exposeExecutor;
    public final String threadNamePrefix;

    // CONSTRUCTORS
    private OkHttpHttpClientConfig(
        Builder builder
    ) {
        this.sslContext = builder.sslContext;
        this.sslSocketFactory = builder.sslSocketFactory;
        this.trustManager = builder.trustManager;
        this.tlsVersion = builder.tlsVersion;
        this.bypassHostnameVerification = builder.bypassHostnameVerification;
        this.endpointIdentificationAlgorithm = builder.endpointIdentificationAlgorithm;
        this.connectTimeoutMillis = builder.connectTimeoutMillis;
        this.protocols = builder.protocols;
        this.connectionPoolMaxIdleConnections = builder.connectionPoolMaxIdleConnections;
        this.connectionPoolKeepAliveDurationMillis = builder.connectionPoolKeepAliveDurationMillis;
        this.maxRequests = builder.maxRequests;
        this.maxRequestsPerHost = builder.maxRequestsPerHost;
        this.asyncPoolSize = builder.asyncPoolSize;
        this.readTimeoutMillis = builder.readTimeoutMillis;
        this.writeTimeoutMillis = builder.writeTimeoutMillis;
        this.callTimeoutMillis = builder.callTimeoutMillis;
        this.retryOnConnectionFailure = builder.retryOnConnectionFailure;
        this.redirectPolicy = builder.redirectPolicy;
        this.maxResponseBodyBytes = builder.maxResponseBodyBytes;
        this.aggregateMaxResponseBodyBytes = builder.aggregateMaxResponseBodyBytes;
        this.maxRequestBodyBytes = builder.maxRequestBodyBytes;
        this.exposeCookieHandler = builder.exposeCookieHandler;
        this.exposeExecutor = builder.exposeExecutor;
        this.threadNamePrefix = builder.threadNamePrefix;
    }

    // FACTORIES
    public static Builder builder() {
        return new Builder();
    }

    // SINGLE token parser for the stored HTTP_CLIENT_PROTOCOLS value
    // (ClientsModule stores the canonical lowercase comma-joined form
    // produced by ClientsModuleBuilder's env validation). Tokens are
    // case-insensitive, blanks are skipped, duplicates are removed keeping
    // first-seen order, and only "h2"/"http/1.1" are accepted — anything
    // else fails fast with IllegalArgumentException. All transport
    // consumers (the builders.clients config factory) must go through this
    // method so the token allowlist lives in exactly one place.
    public static List<Protocol> parseProtocols(
        String value
    ) {
        if (value == null || value.isBlank())
            throw new IllegalArgumentException("Cannot parse HTTP client protocols because the value is null or blank.");

        List<Protocol> protocols = new ArrayList<>();
        String[] tokens = value.split(",");
        for (int i = 0; i < tokens.length; i++) {
            String token = tokens[i].trim().toLowerCase(Locale.ROOT);
            if (token.isEmpty())
                continue;

            Protocol protocol;
            if ("h2".equals(token))
                protocol = Protocol.HTTP_2;
            else if ("http/1.1".equals(token))
                protocol = Protocol.HTTP_1_1;
            else
                throw new IllegalArgumentException("Unsupported HTTP client protocol [" + token + "]. Allowed values are [h2] and [http/1.1].");

            if (!protocols.contains(protocol))
                protocols.add(protocol);
        }

        if (protocols.isEmpty())
            throw new IllegalArgumentException("Cannot parse HTTP client protocols because the value contains no usable protocol token.");

        return protocols;
    }

    // BUILDER
    public static class Builder {

        private SSLContext sslContext;
        private SSLSocketFactory sslSocketFactory;
        private X509TrustManager trustManager;
        private String tlsVersion;
        private boolean bypassHostnameVerification;
        private String endpointIdentificationAlgorithm = "HTTPS";
        private long connectTimeoutMillis;
        private List<Protocol> protocols;
        private int connectionPoolMaxIdleConnections = 5;
        private long connectionPoolKeepAliveDurationMillis = 300000L;
        private int maxRequests = 64;
        private int maxRequestsPerHost = 5;
        private int asyncPoolSize = 16;
        private long readTimeoutMillis;
        private long writeTimeoutMillis;
        private long callTimeoutMillis;
        private boolean retryOnConnectionFailure;
        private Redirect redirectPolicy = Redirect.NEVER;
        private long maxResponseBodyBytes = ClientsModule.DEFAULT_HTTP_RESPONSE_MAX_BODY_BYTES;
        private long aggregateMaxResponseBodyBytes = ClientsModule.DEFAULT_HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES;
        private long maxRequestBodyBytes = ClientsModule.DEFAULT_HTTP_RESPONSE_MAX_BODY_BYTES;
        private boolean exposeCookieHandler;
        private boolean exposeExecutor;
        private String threadNamePrefix = "okhttp-http-client-async";

        public Builder sslContext(
            SSLContext sslContext
        ) {
            this.sslContext = sslContext;
            return this;
        }

        public Builder sslSocketFactory(
            SSLSocketFactory sslSocketFactory
        ) {
            this.sslSocketFactory = sslSocketFactory;
            return this;
        }

        public Builder trustManager(
            X509TrustManager trustManager
        ) {
            this.trustManager = trustManager;
            return this;
        }

        public Builder tlsVersion(
            String tlsVersion
        ) {
            this.tlsVersion = tlsVersion;
            return this;
        }

        public Builder bypassHostnameVerification(
            boolean bypassHostnameVerification
        ) {
            this.bypassHostnameVerification = bypassHostnameVerification;
            return this;
        }

        public Builder endpointIdentificationAlgorithm(
            String endpointIdentificationAlgorithm
        ) {
            if (endpointIdentificationAlgorithm != null)
                this.endpointIdentificationAlgorithm = endpointIdentificationAlgorithm;

            return this;
        }

        public Builder connectTimeoutMillis(
            long connectTimeoutMillis
        ) {
            this.connectTimeoutMillis = connectTimeoutMillis;
            return this;
        }

        // accepts okhttp3.Protocol values; duplicates are removed keeping
        // first-seen order and the stored list is an immutable copy
        public Builder protocols(
            List<Protocol> protocols
        ) {
            if (protocols != null)
                this.protocols = new ArrayList<>(protocols);

            return this;
        }

        public Builder connectionPoolMaxIdleConnections(
            int connectionPoolMaxIdleConnections
        ) {
            this.connectionPoolMaxIdleConnections = connectionPoolMaxIdleConnections;
            return this;
        }

        public Builder connectionPoolKeepAliveDurationMillis(
            long connectionPoolKeepAliveDurationMillis
        ) {
            this.connectionPoolKeepAliveDurationMillis = connectionPoolKeepAliveDurationMillis;
            return this;
        }

        public Builder maxRequests(
            int maxRequests
        ) {
            this.maxRequests = maxRequests;
            return this;
        }

        public Builder maxRequestsPerHost(
            int maxRequestsPerHost
        ) {
            this.maxRequestsPerHost = maxRequestsPerHost;
            return this;
        }

        public Builder asyncPoolSize(
            int asyncPoolSize
        ) {
            this.asyncPoolSize = asyncPoolSize;
            return this;
        }

        public Builder readTimeoutMillis(
            long readTimeoutMillis
        ) {
            this.readTimeoutMillis = readTimeoutMillis;
            return this;
        }

        public Builder writeTimeoutMillis(
            long writeTimeoutMillis
        ) {
            this.writeTimeoutMillis = writeTimeoutMillis;
            return this;
        }

        public Builder callTimeoutMillis(
            long callTimeoutMillis
        ) {
            this.callTimeoutMillis = callTimeoutMillis;
            return this;
        }

        public Builder retryOnConnectionFailure(
            boolean retryOnConnectionFailure
        ) {
            this.retryOnConnectionFailure = retryOnConnectionFailure;
            return this;
        }

        public Builder redirectPolicy(
            Redirect redirectPolicy
        ) {
            if (redirectPolicy != null)
                this.redirectPolicy = redirectPolicy;

            return this;
        }

        public Builder maxResponseBodyBytes(
            long maxResponseBodyBytes
        ) {
            this.maxResponseBodyBytes = maxResponseBodyBytes;
            return this;
        }

        public Builder aggregateMaxResponseBodyBytes(
            long aggregateMaxResponseBodyBytes
        ) {
            this.aggregateMaxResponseBodyBytes = aggregateMaxResponseBodyBytes;
            return this;
        }

        public Builder maxRequestBodyBytes(
            long maxRequestBodyBytes
        ) {
            this.maxRequestBodyBytes = maxRequestBodyBytes;
            return this;
        }

        public Builder exposeCookieHandler(
            boolean exposeCookieHandler
        ) {
            this.exposeCookieHandler = exposeCookieHandler;
            return this;
        }

        public Builder exposeExecutor(
            boolean exposeExecutor
        ) {
            this.exposeExecutor = exposeExecutor;
            return this;
        }

        public Builder threadNamePrefix(
            String threadNamePrefix
        ) {
            if (threadNamePrefix != null)
                this.threadNamePrefix = threadNamePrefix;

            return this;
        }

        public OkHttpHttpClientConfig build() {
            if (this.sslContext == null)
                throw new IllegalArgumentException("Cannot build OkHttpHttpClientConfig because variable [sslContext] is null.");

            if (this.tlsVersion == null || this.tlsVersion.isBlank())
                throw new IllegalArgumentException("Cannot build OkHttpHttpClientConfig because variable [tlsVersion] is null or blank.");

            // the (SSLSocketFactory, X509TrustManager) pair is all-or-nothing:
            // half a pair would silently fall back to platform trust material
            // while the accessor still reports the configured context
            if ((this.sslSocketFactory == null) != (this.trustManager == null))
                throw new IllegalArgumentException("Cannot build OkHttpHttpClientConfig because [sslSocketFactory] and [trustManager] must be set together or both left null.");

            if (this.endpointIdentificationAlgorithm == null)
                throw new IllegalArgumentException("Cannot build OkHttpHttpClientConfig because variable [endpointIdentificationAlgorithm] is null.");

            if (this.connectTimeoutMillis < 0)
                throw new IllegalArgumentException("Cannot build OkHttpHttpClientConfig because variable [connectTimeoutMillis] is negative.");

            if (this.protocols == null || this.protocols.isEmpty()) {
                List<Protocol> defaultProtocols = new ArrayList<>();
                defaultProtocols.add(Protocol.HTTP_2);
                defaultProtocols.add(Protocol.HTTP_1_1);
                this.protocols = defaultProtocols;
            }

            // dedup keeping first-seen order, then an immutable copy so the
            // config stays immutable even if the caller mutates its list
            Set<Protocol> distinctProtocols = new LinkedHashSet<>(this.protocols);
            this.protocols = List.copyOf(distinctProtocols);

            if (this.connectionPoolMaxIdleConnections < 0)
                throw new IllegalArgumentException("Cannot build OkHttpHttpClientConfig because variable [connectionPoolMaxIdleConnections] is negative.");

            // OkHttp's ConnectionPool rejects keepAliveDuration <= 0
            // (IllegalArgumentException, verified on okhttp-jvm 5.5.1); to
            // disable idle connection reuse set maxIdleConnections=0
            if (this.connectionPoolKeepAliveDurationMillis <= 0)
                throw new IllegalArgumentException("Cannot build OkHttpHttpClientConfig because variable [connectionPoolKeepAliveDurationMillis] must be positive.");

            if (this.maxRequests <= 0)
                throw new IllegalArgumentException("Cannot build OkHttpHttpClientConfig because variable [maxRequests] must be positive.");

            if (this.maxRequestsPerHost <= 0)
                throw new IllegalArgumentException("Cannot build OkHttpHttpClientConfig because variable [maxRequestsPerHost] must be positive.");

            if (this.asyncPoolSize <= 0)
                throw new IllegalArgumentException("Cannot build OkHttpHttpClientConfig because variable [asyncPoolSize] must be positive.");

            if (this.readTimeoutMillis < 0)
                throw new IllegalArgumentException("Cannot build OkHttpHttpClientConfig because variable [readTimeoutMillis] is negative.");

            if (this.writeTimeoutMillis < 0)
                throw new IllegalArgumentException("Cannot build OkHttpHttpClientConfig because variable [writeTimeoutMillis] is negative.");

            if (this.callTimeoutMillis < 0)
                throw new IllegalArgumentException("Cannot build OkHttpHttpClientConfig because variable [callTimeoutMillis] is negative.");

            if (this.redirectPolicy == null)
                throw new IllegalArgumentException("Cannot build OkHttpHttpClientConfig because variable [redirectPolicy] is null.");

            // <=0 normalizes to the defaults, mirroring
            // HttpResponseBodyReaderModule's constructor contract
            if (this.maxResponseBodyBytes <= 0)
                this.maxResponseBodyBytes = ClientsModule.DEFAULT_HTTP_RESPONSE_MAX_BODY_BYTES;

            if (this.aggregateMaxResponseBodyBytes <= 0)
                this.aggregateMaxResponseBodyBytes = ClientsModule.DEFAULT_HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES;

            if (this.maxRequestBodyBytes <= 0)
                this.maxRequestBodyBytes = ClientsModule.DEFAULT_HTTP_RESPONSE_MAX_BODY_BYTES;

            if (this.threadNamePrefix.isBlank())
                throw new IllegalArgumentException("Cannot build OkHttpHttpClientConfig because variable [threadNamePrefix] is blank.");

            return new OkHttpHttpClientConfig(this);
        }
    }
}
