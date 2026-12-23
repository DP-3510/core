package io.github.dp3510.core.builders.clients;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.modules.ClientsModule;
import io.github.dp3510.core.tools.network.OkHttpHttpClientConfig;
import java.net.http.HttpClient.Redirect;
import javax.net.ssl.SSLContext;
import okhttp3.Protocol;
import org.junit.jupiter.api.Test;

// s4 — OkHttpClientConfigFactory.baseTransport maps every shared
// HTTP_CLIENT_* knob (plus the existing HTTP_RESPONSE_* body caps) onto
// OkHttpHttpClientConfig; per-client TLS/accessor/thread settings stay
// with the individual builders.
public class OkHttpClientBuilderMappingTest {

    @Test
    public void testBaseTransportMapsEverySharedKnob() throws Exception {
        ClientsModule module = moduleWithKnobs(
            "h2,http/1.1",
            7,
            45000,
            11,
            3,
            13,
            21000,
            22000,
            23000,
            true,
            "ALWAYS",
            987654321L
        );

        OkHttpHttpClientConfig config = OkHttpClientConfigFactory.baseTransport(module)
            .sslContext(SSLContext.getDefault())
            .tlsVersion("TLSv1.3")
            .build();

        assertEquals(2, config.protocols.size());
        assertEquals(Protocol.HTTP_2, config.protocols.get(0));
        assertEquals(Protocol.HTTP_1_1, config.protocols.get(1));

        assertEquals(7, config.connectionPoolMaxIdleConnections);
        assertEquals(45000L, config.connectionPoolKeepAliveDurationMillis);
        assertEquals(11, config.maxRequests);
        assertEquals(3, config.maxRequestsPerHost);
        assertEquals(13, config.asyncPoolSize);

        assertEquals(21000L, config.readTimeoutMillis);
        assertEquals(22000L, config.writeTimeoutMillis);
        assertEquals(23000L, config.callTimeoutMillis);
        assertTrue(config.retryOnConnectionFailure);
        assertEquals(Redirect.ALWAYS, config.redirectPolicy);

        // response caps come from the EXISTING HTTP_RESPONSE_* fields —
        // the helper fixes them to non-default sentinels below
        assertEquals(424242L, config.maxResponseBodyBytes);
        assertEquals(434343L, config.aggregateMaxResponseBodyBytes);
        assertEquals(987654321L, config.maxRequestBodyBytes);
    }

    @Test
    public void testBaseTransportAppliesJdkParityDefaults() throws Exception {
        ClientsModule module = module("TLSv1.3", true, false);

        OkHttpHttpClientConfig config = OkHttpClientConfigFactory.baseTransport(module)
            .sslContext(SSLContext.getDefault())
            .tlsVersion("TLSv1.3")
            .build();

        assertEquals(Redirect.NEVER, config.redirectPolicy);
        assertFalse(config.retryOnConnectionFailure);
        assertEquals(0L, config.readTimeoutMillis);
        assertEquals(0L, config.writeTimeoutMillis);
        assertEquals(0L, config.callTimeoutMillis);
        // older ClientsModule ctors leave the HTTP_CLIENT_* knobs at the
        // shared defaults and HTTP_RESPONSE_* at 0 -> config normalizes
        assertEquals(5, config.connectionPoolMaxIdleConnections);
        assertEquals(300000L, config.connectionPoolKeepAliveDurationMillis);
        assertEquals(64, config.maxRequests);
        assertEquals(5, config.maxRequestsPerHost);
        assertEquals(16, config.asyncPoolSize);
        assertEquals(ClientsModule.DEFAULT_HTTP_RESPONSE_MAX_BODY_BYTES, config.maxResponseBodyBytes);
        assertEquals(ClientsModule.DEFAULT_HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES, config.aggregateMaxResponseBodyBytes);
        assertEquals(ClientsModule.DEFAULT_HTTP_CLIENT_REQUEST_MAX_BODY_BYTES, config.maxRequestBodyBytes);
    }

    @Test
    public void testParseProtocolsAcceptsCanonicalAndMixedCase() {
        assertEquals(java.util.List.of(Protocol.HTTP_2, Protocol.HTTP_1_1),
            OkHttpHttpClientConfig.parseProtocols("h2,http/1.1"));
        assertEquals(java.util.List.of(Protocol.HTTP_1_1),
            OkHttpHttpClientConfig.parseProtocols(" HTTP/1.1 "));
        // duplicates removed keeping first-seen order
        assertEquals(java.util.List.of(Protocol.HTTP_2),
            OkHttpHttpClientConfig.parseProtocols("h2,H2"));
    }

    @Test
    public void testParseProtocolsRejectsUnknownAndEmpty() {
        assertThrows(IllegalArgumentException.class, () -> OkHttpHttpClientConfig.parseProtocols("h2,spdy/3"));
        assertThrows(IllegalArgumentException.class, () -> OkHttpHttpClientConfig.parseProtocols(""));
        assertThrows(IllegalArgumentException.class, () -> OkHttpHttpClientConfig.parseProtocols(null));
        assertThrows(IllegalArgumentException.class, () -> OkHttpHttpClientConfig.parseProtocols(" , ,"));
    }

    @Test
    public void testBaseTransportRejectsUnknownRedirectPolicy() {
        ClientsModule module = moduleWithKnobs(
            "h2,http/1.1", 5, 300000, 64, 5, 16, 0, 0, 0, false, "SOMETIMES", 0
        );

        assertThrows(IllegalArgumentException.class, () -> OkHttpClientConfigFactory.baseTransport(module));
    }

    @Test
    public void testBaseTransportNormalizesRedirectPolicyCase() throws Exception {
        OkHttpHttpClientConfig config = OkHttpClientConfigFactory.baseTransport(moduleWithKnobs(
            "http/1.1", 5, 300000, 64, 5, 16, 0, 0, 0, false, "normal", 0
        ))
            .sslContext(quietSslContext())
            .tlsVersion("TLSv1.3")
            .build();

        assertEquals(Redirect.NORMAL, config.redirectPolicy);
        assertEquals(java.util.List.of(Protocol.HTTP_1_1), config.protocols);
    }

    private static javax.net.ssl.SSLContext quietSslContext() {
        try {
            return SSLContext.getDefault();
        }
        catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private ClientsModule module(
        String tlsVersion,
        boolean buildDefault,
        boolean buildTrustEveryOne
    ) {
        return new ClientsModule(
            5000,
            tlsVersion,
            false,

            5000,
            tlsVersion,
            buildDefault,

            5000,
            tlsVersion,
            buildTrustEveryOne,

            30000
        );
    }

    // longest appended-parameter ctor: only the knobs under test vary;
    // HTTP_RESPONSE_* caps are fixed to sentinels so the mapping is
    // observable
    private ClientsModule moduleWithKnobs(
        String protocols,
        long poolMaxIdle,
        long poolKeepAliveMs,
        long maxRequests,
        long maxRequestsPerHost,
        long asyncPoolSize,
        long readTimeoutMs,
        long writeTimeoutMs,
        long callTimeoutMs,
        boolean retryOnConnectionFailure,
        String redirectPolicy,
        long requestMaxBodyBytes
    ) {
        return new ClientsModule(
            5000,
            "TLSv1.3",
            false,

            5000,
            "TLSv1.3",
            true,

            5000,
            "TLSv1.3",
            false,

            30000,
            424242L,

            true,
            true,
            false,

            0,
            0,
            0,
            0,
            null,

            434343L,

            false,

            false,
            ClientsModule.DEFAULT_HTTP_BODY_READER_POOL_SIZE,

            ClientsModule.DEFAULT_HTTP_BODY_READER_QUEUE_CAPACITY,
            false,
            0,

            protocols,
            poolMaxIdle,
            poolKeepAliveMs,
            maxRequests,
            maxRequestsPerHost,
            asyncPoolSize,
            readTimeoutMs,
            writeTimeoutMs,
            callTimeoutMs,
            retryOnConnectionFailure,
            redirectPolicy,
            requestMaxBodyBytes,

            ClientsModule.DEFAULT_HTTP_BODY_READER_SHUTDOWN_DRAIN_MS
        );
    }
}
