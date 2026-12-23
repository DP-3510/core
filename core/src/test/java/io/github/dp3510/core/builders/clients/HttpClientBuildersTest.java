package io.github.dp3510.core.builders.clients;

import static org.junit.jupiter.api.Assertions.*;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import io.github.dp3510.core.interfaces.environment.LxSecretStoreInt;
import io.github.dp3510.core.modules.ClientsModule;
import io.github.dp3510.core.modules.NetworkModule;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.secrets.SecretManagerModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.network.NetworkRequestSenderModule;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

public class HttpClientBuildersTest {

    private static final char[] STORE_PASSWORD = "custom-client-test-store-pass".toCharArray();

    private static Path trustStorePath;

    private final ClientsModule originalModule = ModuleManager.getClientsModule();
    private final NetworkModule originalNetworkModule = ModuleManager.getNetworkModule();
    private final LxSecretStoreInt originalSecretManager = ModuleManager.getSecretManager();

    @BeforeAll
    public static void generateTrustStore() throws Exception {
        // PKCS12 truststore with a self-signed RSA cert, generated via the
        // JDK-bundled keytool (same approach as TrustEveryOneHttpClientImplTest)
        Path directory = Files.createTempDirectory("custom-http-client-test");
        directory.toFile().deleteOnExit();
        trustStorePath = directory.resolve("truststore.p12");

        String keytool = System.getProperty("java.home") + "/bin/keytool";
        Process process = new ProcessBuilder(
            keytool,
            "-genkeypair",
            "-alias", "test",
            "-keyalg", "RSA",
            "-keysize", "2048",
            "-sigalg", "SHA256withRSA",
            "-dname", "CN=localhost",
            "-validity", "3650",
            "-keystore", trustStorePath.toString(),
            "-storetype", "PKCS12",
            "-storepass", new String(STORE_PASSWORD),
            "-keypass", new String(STORE_PASSWORD)
        ).redirectErrorStream(true).start();

        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        boolean finished = process.waitFor(60L, TimeUnit.SECONDS);
        assertTrue(finished && process.exitValue() == 0, "keytool failed: " + output);
    }

    @AfterEach
    public void restoreModules() {
        ModuleManager.setClientsModule(originalModule);
        ModuleManager.setNetworkModule(originalNetworkModule);
        ModuleManager.removeModule(LxSecretStoreInt.class);
        if (originalSecretManager != null)
            ModuleManager.addModule(LxSecretStoreInt.class, originalSecretManager);
    }

    @Test
    public void testDefaultHttpClientUsesConfiguredTlsVersionAndHostnameVerification() {
        ModuleManager.setClientsModule(module("TLSv1.2", true, false));

        ProcessingResult<HttpClient> result = new DefaultHttpClientBuilder().build();

        assertTrue(result.getSuccess());
        assertArrayEquals(new String[] {"TLSv1.2"}, result.getData().sslParameters().getProtocols());
        assertEquals("HTTPS", result.getData().sslParameters().getEndpointIdentificationAlgorithm());
    }

    @Test
    public void testTrustEveryOneHttpClientUsesConfiguredTlsVersionAndDisablesHostnameVerification() {
        ModuleManager.setClientsModule(trustEveryOneModule("TLSv1.3", true, true));

        ProcessingResult<HttpClient> result = new TrustEveryOneHttpClientBuilder().build();

        assertTrue(result.getSuccess());
        assertArrayEquals(new String[] {"TLSv1.3"}, result.getData().sslParameters().getProtocols());
        assertEquals("", result.getData().sslParameters().getEndpointIdentificationAlgorithm());
    }

    // SEC-001: the trust-all client is a double opt-in — BUILD_TRUST_EVERY_ONE_HTTP_CLIENT
    // alone must refuse the build because TRUST_EVERY_ONE_HTTP_CLIENT_OVERRIDE is missing
    @Test
    public void testTrustEveryOneHttpClientRefusedWithoutOverride() {
        ModuleManager.setClientsModule(trustEveryOneModule("TLSv1.3", true, false));

        ProcessingResult<HttpClient> result = new TrustEveryOneHttpClientBuilder().build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testTrustEveryOneHttpClientRefusedWhenBuildFlagDisabled() {
        ModuleManager.setClientsModule(trustEveryOneModule("TLSv1.3", false, true));

        ProcessingResult<HttpClient> result = new TrustEveryOneHttpClientBuilder().build();

        assertFalse(result.getSuccess());
    }

    // non-env builders inherit the unsupported LxBuildableInt.buildDefaultPreset()
    // contract — the default-preset fallback must leave them unchanged
    @Test
    public void testHttpClientBuildersDoNotSupportDefaultPreset() {
        assertFalse(new DefaultHttpClientBuilder().buildDefaultPreset().getSuccess());
        assertFalse(new CustomHttpClientBuilder().buildDefaultPreset().getSuccess());
        assertFalse(new TrustEveryOneHttpClientBuilder().buildDefaultPreset().getSuccess());
    }

    @Test
    public void testDisabledDefaultHttpClientIsNotBuilt() {
        ModuleManager.setClientsModule(module("TLSv1.3", false, false));

        ProcessingResult<HttpClient> result = new DefaultHttpClientBuilder().build();

        assertFalse(result.getSuccess());
    }

    // core-survivable-liveness S3 — the builder-produced trust-all client
    // must work through the PRODUCTION send path, not just as a raw
    // HttpClient: NetworkRequestSenderModule wraps the exchange in its
    // body-reader/cap/retry logic, so a real localhost round trip proves
    // the OkHttp adapter is a drop-in java.net.http.HttpClient there
    @Test
    public void testTrustEveryOneClientSendsThroughNetworkRequestSenderModule() throws Exception {
        ModuleManager.setClientsModule(trustEveryOneModule("TLSv1.3", true, true));

        HttpClient client = new TrustEveryOneHttpClientBuilder().build().getData();
        assertNotNull(client);

        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0);
        server.createContext("/ping", new HttpHandler() {
            @Override
            public void handle(
                HttpExchange exchange
            ) throws IOException {
                byte[] payload = "trust-all-sender-ok".getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, payload.length);
                OutputStream out = exchange.getResponseBody();
                out.write(payload);
                out.close();
            }
        });
        server.start();

        try {
            String uri = "http://127.0.0.1:" + server.getAddress().getPort() + "/ping";
            HttpRequest request = HttpRequest.newBuilder(URI.create(uri)).GET().build();
            NetworkRequestSenderModule sender = new NetworkRequestSenderModule(client, 1, 0);

            ProcessingResult<HttpResponse<String>> sendResult = sender.trySend(request, HttpResponse.BodyHandlers.ofString(), 5000);

            assertTrue(sendResult.getSuccess(), sendResult.getMessage());
            assertEquals(200, sendResult.getData().statusCode());
            assertEquals("trust-all-sender-ok", sendResult.getData().body());
        }
        finally {
            server.stop(0);
        }
    }

    // mat-08: CustomHttpClientBuilder guard branches — every precondition
    // failure must surface as an error ProcessingResult, not an exception
    // or a half-built client.
    @Test
    public void testCustomHttpClientNotBuiltWhenModulesMissing() {
        ModuleManager.setClientsModule(null);
        ModuleManager.setNetworkModule(null);

        ProcessingResult<HttpClient> result = new CustomHttpClientBuilder().build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testCustomHttpClientNotBuiltWhenFlagDisabled() {
        ModuleManager.setClientsModule(module("TLSv1.3", true, false));
        ModuleManager.setNetworkModule(networkModule(true));

        ProcessingResult<HttpClient> result = new CustomHttpClientBuilder().build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testCustomHttpClientNotBuiltWhenSslDisabled() {
        ModuleManager.setClientsModule(moduleWithCustomBuild("TLSv1.3"));
        ModuleManager.setNetworkModule(networkModule(false));

        ProcessingResult<HttpClient> result = new CustomHttpClientBuilder().build();

        assertFalse(result.getSuccess());
    }

    // s4 — DEFAULT builder emits an OkHttp-backed client honoring the
    // shared HTTP_CLIENT_* knobs: JDK-parity redirect default is NEVER and
    // the connect timeout mirrors the per-client module value
    @Test
    public void testDefaultHttpClientRedirectPolicyDefaultsToNever() {
        ModuleManager.setClientsModule(module("TLSv1.3", true, false));

        ProcessingResult<HttpClient> result = new DefaultHttpClientBuilder().build();

        assertTrue(result.getSuccess());
        assertEquals(HttpClient.Redirect.NEVER, result.getData().followRedirects());
    }

    @Test
    public void testDefaultHttpClientHonorsRedirectPolicyKnob() {
        ModuleManager.setClientsModule(moduleWithTransport("TLSv1.3", true, false, "NORMAL", 4321L));

        ProcessingResult<HttpClient> normal = new DefaultHttpClientBuilder().build();
        assertTrue(normal.getSuccess());
        assertEquals(HttpClient.Redirect.NORMAL, normal.getData().followRedirects());
        assertEquals(Duration.ofMillis(4321L), normal.getData().connectTimeout().orElse(null));
        normal.getData().shutdown();

        ModuleManager.setClientsModule(moduleWithTransport("TLSv1.3", true, false, "ALWAYS", 0L));

        ProcessingResult<HttpClient> always = new DefaultHttpClientBuilder().build();
        assertTrue(always.getSuccess());
        assertEquals(HttpClient.Redirect.ALWAYS, always.getData().followRedirects());
        // connect timeout 0 disables -> empty Optional like the JDK client
        assertTrue(always.getData().connectTimeout().isEmpty());
        always.getData().shutdown();
    }

    // s4 — CUSTOM builder keeps the keystore/truststore path and produces
    // an OkHttp-backed client pinned to the truststore's X509TrustManager
    @Test
    public void testCustomHttpClientBuildsWithRealTrustStore() {
        ModuleManager.setClientsModule(moduleWithCustomBuild("TLSv1.3"));
        ModuleManager.setNetworkModule(new NetworkModule(
            8080,
            true,
            "TLS",

            "TLSv1.3",
            false,

            "not-set",
            "PKCS12",

            trustStorePath.toString(),
            "PKCS12",

            "not-set"
        ));

        SecretManagerModule secretManager = new SecretManagerModule();
        assertTrue(secretManager.put("TRUST_STORE_PWD", STORE_PASSWORD).getSuccess());
        ModuleManager.removeModule(LxSecretStoreInt.class);
        assertTrue(ModuleManager.addModule(LxSecretStoreInt.class, secretManager));

        ProcessingResult<HttpClient> result = new CustomHttpClientBuilder().build();

        assertTrue(result.getSuccess(), result.getMessage());
        HttpClient client = result.getData();
        assertNotNull(client);
        assertArrayEquals(new String[] {"TLSv1.3"}, client.sslParameters().getProtocols());
        assertEquals("HTTPS", client.sslParameters().getEndpointIdentificationAlgorithm());
        assertNotNull(client.sslContext());
        assertEquals(HttpClient.Redirect.NEVER, client.followRedirects());
        client.shutdown();
    }

    // the X509TrustManager selection is explicit: the SAME instance the
    // TrustManagerFactory produced is returned, and zero/multiple-distinct
    // managers fail the build instead of silently picking one
    @Test
    public void testSelectX509TrustManagerReturnsFactoryInstance() throws Exception {
        KeyStore trustStore = KeyStore.getInstance("PKCS12");
        try (FileInputStream fis = new FileInputStream(trustStorePath.toFile())) {
            trustStore.load(fis, STORE_PASSWORD);
        }

        TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        tmf.init(trustStore);

        X509TrustManager expected = null;
        TrustManager[] trustManagers = tmf.getTrustManagers();
        for (int i = 0; i < trustManagers.length; i++) {
            if (trustManagers[i] instanceof X509TrustManager)
                expected = (X509TrustManager) trustManagers[i];
        }
        assertNotNull(expected);

        ProcessingResult<X509TrustManager> selection = CustomHttpClientBuilder.selectX509TrustManager(trustManagers);

        assertTrue(selection.getSuccess(), selection.getMessage());
        assertSame(expected, selection.getData());
    }

    @Test
    public void testSelectX509TrustManagerRejectsZeroAndMultiple() {
        assertFalse(CustomHttpClientBuilder.selectX509TrustManager(new TrustManager[0]).getSuccess());
        assertFalse(CustomHttpClientBuilder.selectX509TrustManager(null).getSuccess());
        assertFalse(CustomHttpClientBuilder.selectX509TrustManager(new TrustManager[] {new TrustManager() {}}).getSuccess());

        X509TrustManager first = x509TrustManager();
        X509TrustManager second = x509TrustManager();
        assertFalse(CustomHttpClientBuilder.selectX509TrustManager(
            new TrustManager[] {first, second}).getSuccess());

        // the SAME instance appearing twice is still exactly one manager
        assertTrue(CustomHttpClientBuilder.selectX509TrustManager(
            new TrustManager[] {first, first, new TrustManager() {}}).getSuccess());
        assertSame(first, CustomHttpClientBuilder.selectX509TrustManager(
            new TrustManager[] {first, first}).getData());
    }

    private static X509TrustManager x509TrustManager() {
        return new X509TrustManager() {
            @Override
            public X509Certificate[] getAcceptedIssuers() {
                return new X509Certificate[0];
            }

            @Override
            public void checkClientTrusted(X509Certificate[] certs, String authType) {
            }

            @Override
            public void checkServerTrusted(X509Certificate[] certs, String authType) {
            }
        };
    }

    // s4 — TEO builder receives the shared transport tuning: redirect
    // policy and connect timeout are observable through the JDK contract,
    // and the exposed executor proves the TEO-only flags still apply
    @Test
    public void testTrustEveryOneClientReceivesSharedTransportKnobs() {
        ModuleManager.setClientsModule(moduleWithTransport("TLSv1.3", false, true, "NORMAL", 7777L));

        ProcessingResult<HttpClient> result = new TrustEveryOneHttpClientBuilder().build();

        assertTrue(result.getSuccess(), result.getMessage());
        HttpClient client = result.getData();
        assertEquals(HttpClient.Redirect.NORMAL, client.followRedirects());
        // connect timeout stays the PER-CLIENT knob
        // (TRUST_EVERY_ONE_HTTP_CLIENT_CONNECTION_TIME_OUT_MS = 5000 in the
        // helper), not a shared HTTP_CLIENT_* value
        assertEquals(Duration.ofMillis(5000L), client.connectTimeout().orElse(null));
        // TEO-only flags stay inside the impl: executor + cookie handler exposed
        assertTrue(client.executor().isPresent());
        assertTrue(client.cookieHandler().isPresent());
        client.shutdown();
    }

    private NetworkModule networkModule(
        boolean sslEnabled
    ) {
        return new NetworkModule(
            8080,
            sslEnabled,
            "TLS",

            "TLSv1.3",
            false,

            "not-set",
            "PKCS12",

            "not-set",
            "PKCS12",

            "not-set"
        );
    }

    private ClientsModule moduleWithCustomBuild(
        String tlsVersion
    ) {
        return new ClientsModule(
            5000,
            tlsVersion,
            true,

            5000,
            tlsVersion,
            true,

            5000,
            tlsVersion,
            false,

            30000,
            ClientsModule.DEFAULT_HTTP_RESPONSE_MAX_BODY_BYTES,

            true,
            true,
            false
        );
    }

    private ClientsModule trustEveryOneModule(
        String tlsVersion,
        boolean buildTrustEveryOne,
        boolean override
    ) {
        return new ClientsModule(
            5000,
            tlsVersion,
            false,

            5000,
            tlsVersion,
            false,

            5000,
            tlsVersion,
            buildTrustEveryOne,

            30000,
            ClientsModule.DEFAULT_HTTP_RESPONSE_MAX_BODY_BYTES,

            true,
            true,
            false,

            0,
            0,
            0,
            0,
            null,

            ClientsModule.DEFAULT_HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES,

            override,

            false,
            ClientsModule.DEFAULT_HTTP_BODY_READER_POOL_SIZE
        );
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

    // longest appended-parameter ctor so the shared HTTP_CLIENT_* knobs
    // can be exercised; the TEO override is enabled so the same helper
    // serves the trust-every-one tests
    private ClientsModule moduleWithTransport(
        String tlsVersion,
        boolean buildDefault,
        boolean buildTrustEveryOne,
        String redirectPolicy,
        long defaultConnectTimeoutMs
    ) {
        return new ClientsModule(
            5000,
            tlsVersion,
            false,

            defaultConnectTimeoutMs,
            tlsVersion,
            buildDefault,

            5000,
            tlsVersion,
            buildTrustEveryOne,

            30000,
            ClientsModule.DEFAULT_HTTP_RESPONSE_MAX_BODY_BYTES,

            true,
            true,
            false,

            0,
            0,
            0,
            0,
            null,

            ClientsModule.DEFAULT_HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES,

            true,

            false,
            ClientsModule.DEFAULT_HTTP_BODY_READER_POOL_SIZE,

            ClientsModule.DEFAULT_HTTP_BODY_READER_QUEUE_CAPACITY,
            false,
            0,

            ClientsModule.DEFAULT_HTTP_CLIENT_PROTOCOLS,
            ClientsModule.DEFAULT_HTTP_CLIENT_CONNECTION_POOL_MAX_IDLE_CONNECTIONS,
            ClientsModule.DEFAULT_HTTP_CLIENT_CONNECTION_POOL_KEEP_ALIVE_DURATION_MS,
            ClientsModule.DEFAULT_HTTP_CLIENT_MAX_REQUESTS,
            ClientsModule.DEFAULT_HTTP_CLIENT_MAX_REQUESTS_PER_HOST,
            ClientsModule.DEFAULT_HTTP_CLIENT_ASYNC_POOL_SIZE,
            ClientsModule.DEFAULT_HTTP_CLIENT_READ_TIMEOUT_MS,
            ClientsModule.DEFAULT_HTTP_CLIENT_WRITE_TIMEOUT_MS,
            ClientsModule.DEFAULT_HTTP_CLIENT_CALL_TIMEOUT_MS,
            ClientsModule.DEFAULT_HTTP_CLIENT_RETRY_ON_CONNECTION_FAILURE,
            redirectPolicy,
            ClientsModule.DEFAULT_HTTP_CLIENT_REQUEST_MAX_BODY_BYTES,

            ClientsModule.DEFAULT_HTTP_BODY_READER_SHUTDOWN_DRAIN_MS
        );
    }
}
