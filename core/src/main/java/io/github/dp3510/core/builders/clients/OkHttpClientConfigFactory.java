package io.github.dp3510.core.builders.clients;
// java
import java.net.http.HttpClient.Redirect;
import java.util.List;
import java.util.Locale;
// mvn
import okhttp3.Protocol;
// own
import io.github.dp3510.core.modules.ClientsModule;
import io.github.dp3510.core.tools.network.OkHttpHttpClientConfig;

// Shared ClientsModule -> OkHttpHttpClientConfig transport mapping for the
// three builders.clients builders (DEFAULT / CUSTOM / TRUST_EVERY_ONE).
// baseTransport() applies ONLY the knobs every client shares — the
// HTTP_CLIENT_* transport surface plus the response/request body caps fed
// from the existing HTTP_RESPONSE_*_MAX_BODY_BYTES fields. TLS material,
// endpoint identification, hostname-verification bypass, cookie/executor
// exposure, connect timeout and thread naming stay PER-BUILDER and are
// applied by the caller on the returned Builder.
//
// Long->int narrowing: the ClientsModuleBuilder validation bounds
// HTTP_CLIENT_CONNECTION_POOL_MAX_IDLE_CONNECTIONS,
// HTTP_CLIENT_MAX_REQUESTS, HTTP_CLIENT_MAX_REQUESTS_PER_HOST and
// HTTP_CLIENT_ASYNC_POOL_SIZE to Integer.MAX_VALUE; a ClientsModule built
// directly with out-of-range values fails fast inside
// OkHttpHttpClientConfig.Builder.build() via IllegalArgumentException,
// which the builders convert into an error ProcessingResult.
final class OkHttpClientConfigFactory {

    private OkHttpClientConfigFactory(

    ) {
    }

    // maps every shared transport knob; returns a Builder the caller
    // completes with its per-client TLS/accessor/thread settings
    static OkHttpHttpClientConfig.Builder baseTransport(
        ClientsModule clientsModule
    ) {
        OkHttpHttpClientConfig.Builder builder = OkHttpHttpClientConfig.builder();

        // protocols: single token parser lives on OkHttpHttpClientConfig so
        // the h2/http/1.1 allowlist is defined exactly once
        List<Protocol> protocols = OkHttpHttpClientConfig.parseProtocols(clientsModule.HTTP_CLIENT_PROTOCOLS);
        builder.protocols(protocols);

        // connection pool
        builder.connectionPoolMaxIdleConnections((int) clientsModule.HTTP_CLIENT_CONNECTION_POOL_MAX_IDLE_CONNECTIONS);
        builder.connectionPoolKeepAliveDurationMillis(clientsModule.HTTP_CLIENT_CONNECTION_POOL_KEEP_ALIVE_DURATION_MS);

        // dispatcher + bounded async admission pool
        builder.maxRequests((int) clientsModule.HTTP_CLIENT_MAX_REQUESTS);
        builder.maxRequestsPerHost((int) clientsModule.HTTP_CLIENT_MAX_REQUESTS_PER_HOST);
        builder.asyncPoolSize((int) clientsModule.HTTP_CLIENT_ASYNC_POOL_SIZE);

        // timeouts: 0 disables (JDK parity)
        builder.readTimeoutMillis(clientsModule.HTTP_CLIENT_READ_TIMEOUT_MS);
        builder.writeTimeoutMillis(clientsModule.HTTP_CLIENT_WRITE_TIMEOUT_MS);
        builder.callTimeoutMillis(clientsModule.HTTP_CLIENT_CALL_TIMEOUT_MS);

        builder.retryOnConnectionFailure(clientsModule.HTTP_CLIENT_RETRY_ON_CONNECTION_FAILURE);

        // redirect policy: ClientsModule stores the canonical uppercase
        // NEVER/NORMAL/ALWAYS; normalize defensively for directly-built
        // modules and let Redirect.valueOf reject anything else
        String redirectPolicy = clientsModule.HTTP_CLIENT_REDIRECT_POLICY == null
            ? null
            : clientsModule.HTTP_CLIENT_REDIRECT_POLICY.trim().toUpperCase(Locale.ROOT);
        builder.redirectPolicy(Redirect.valueOf(redirectPolicy));

        // body caps: response caps reuse the EXISTING HTTP_RESPONSE_*
        // ClientsModule fields (no new variables); the request-body cap is
        // the HTTP_CLIENT_REQUEST_MAX_BODY_BYTES knob. Values <= 0 are
        // normalized to the defaults inside OkHttpHttpClientConfig.build()
        builder.maxResponseBodyBytes(clientsModule.HTTP_RESPONSE_MAX_BODY_BYTES);
        builder.aggregateMaxResponseBodyBytes(clientsModule.HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES);
        builder.maxRequestBodyBytes(clientsModule.HTTP_CLIENT_REQUEST_MAX_BODY_BYTES);

        return builder;
    }
}
