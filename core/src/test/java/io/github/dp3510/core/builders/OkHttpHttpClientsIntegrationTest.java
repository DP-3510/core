package io.github.dp3510.core.builders;
// java
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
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
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.builders.clients.DefaultHttpClientBuilder;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.environment.LxSecretStoreInt;
import io.github.dp3510.core.loaders.remote.secrets.NetworkSecretsLoaderModule;
import io.github.dp3510.core.modules.ClientsModule;
import io.github.dp3510.core.modules.NetworkModule;
import io.github.dp3510.core.modules.VaultModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.network.NetworkRequestSenderModule;
import io.github.dp3510.core.tools.network.OkHttpHttpClientImpl;
import io.github.dp3510.core.tools.network.TrustEveryOneHttpClientImpl;
import tools.jackson.databind.ObjectMapper;

// okhttp-http-clients s7 — end-to-end integration proof that the
// migrated client set works as a system: buildHttpClientsWithResult
// over a fully-populated ClientsModule (new longest ctor), the
// CUSTOM->DEFAULT->TEO preferred-client order on real OkHttp instances,
// disabled-kind displacement, the remote-secrets fetch path through a
// builder-produced DEFAULT client, sender success/retry/non-idempotent
// gate/body caps on the OkHttp transport, and the bounded async
// admission under concurrency. Loopback only (com.sun.net.httpserver on
// 127.0.0.1 ephemeral ports).
@Tag("integration")
public class OkHttpHttpClientsIntegrationTest {

    private static final char[] STORE_PASSWORD = "okhttp-integration-store-pass".toCharArray();
    private static final long SEND_TIMEOUT_MS = 10000L;
    private static final String OK_BODY = "okhttp-integration-ok";

    private static Path trustStorePath;

    private final ClientsModule originalClientsModule = ModuleManager.getClientsModule();
    private final NetworkModule originalNetworkModule = ModuleManager.getNetworkModule();
    private final VaultModule originalVaultModule = ModuleManager.getVaultModule();
    private final ObjectMapper originalObjectMapper = ModuleManager.getObjectMapper();
    private final HttpClient originalCustomHttpClient = ModuleManager.getCustomHttpClient();
    private final HttpClient originalDefaultHttpClient = ModuleManager.getDefaultHttpClient();
    private final HttpClient originalTrustEveryOneHttpClient = ModuleManager.getTrustEveryOneHttpClient();

    @BeforeAll
    public static void generateTrustStore() throws Exception {
        // PKCS12 truststore with a self-signed RSA cert — the CUSTOM
        // builder requires a real TRUST_STORE_PATH; same keytool approach
        // as HttpClientBuildersTest
        Path directory = Files.createTempDirectory("okhttp-integration-test");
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
    public void restoreRuntimeState() {
        // release test-built clients still sitting in the slots BEFORE
        // restoring the originals — the restoring setters discard
        // displaced refs without shutdown
        shutdownIfForeign(ModuleManager.getCustomHttpClient(), this.originalCustomHttpClient);
        shutdownIfForeign(ModuleManager.getDefaultHttpClient(), this.originalDefaultHttpClient);
        shutdownIfForeign(ModuleManager.getTrustEveryOneHttpClient(), this.originalTrustEveryOneHttpClient);

        ModuleManager.setCustomHttpClient(this.originalCustomHttpClient);
        ModuleManager.setDefaultHttpClient(this.originalDefaultHttpClient);
        ModuleManager.setTrustEveryOneHttpClient(this.originalTrustEveryOneHttpClient);
        ModuleManager.setClientsModule(this.originalClientsModule);
        ModuleManager.setNetworkModule(this.originalNetworkModule);
        ModuleManager.setVaultModule(this.originalVaultModule);
        ModuleManager.setObjectMapper(this.originalObjectMapper);

        LxSecretStoreInt secretManager = ModuleManager.getSecretManager();
        if (secretManager != null) {
            secretManager.remove("TRUST_STORE_PWD");
            secretManager.remove("KEY_STORE_PWD");
            secretManager.remove("NTW_VAULT_SECRET_PATH");
            secretManager.remove("NTW_VAULT_SECRET_TOKEN");
        }
    }

    private static void shutdownIfForeign(
        HttpClient current,
        HttpClient original
    ) {
        try {
            if (current != null && current != original)
                current.shutdownNow();
        }
        catch (Throwable ignored) {
        }
    }

    // SUPPORT — fully-populated ClientsModule through the NEW longest
    // appended-parameter ctor: every per-client build flag, fallback
    // flag, retry knob and all twelve shared HTTP_CLIENT_* transport
    // knobs are explicit (defaults passed for the ones under test)
    private ClientsModule fullModule(
        boolean buildCustom,
        boolean buildDefault,
        boolean buildTeo,
        boolean teoOverride,
        boolean customFallback,
        boolean defaultFallback,
        boolean teoFallback,
        long requestsTimeoutMs,
        long responseMaxBodyBytes,
        long requestMaxBodyBytes,
        long maxRequests,
        long maxRequestsPerHost,
        long asyncPoolSize
    ) {
        return new ClientsModule(
            5000,
            "TLSv1.3",
            buildCustom,

            5000,
            "TLSv1.3",
            buildDefault,

            5000,
            "TLSv1.3",
            buildTeo,

            requestsTimeoutMs,
            responseMaxBodyBytes,

            customFallback,
            defaultFallback,
            teoFallback,

            0,
            0,
            0,
            0,
            null,

            ClientsModule.DEFAULT_HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES,

            teoOverride,

            false,
            ClientsModule.DEFAULT_HTTP_BODY_READER_POOL_SIZE,

            ClientsModule.DEFAULT_HTTP_BODY_READER_QUEUE_CAPACITY,
            false,
            0,

            ClientsModule.DEFAULT_HTTP_CLIENT_PROTOCOLS,
            ClientsModule.DEFAULT_HTTP_CLIENT_CONNECTION_POOL_MAX_IDLE_CONNECTIONS,
            ClientsModule.DEFAULT_HTTP_CLIENT_CONNECTION_POOL_KEEP_ALIVE_DURATION_MS,
            maxRequests,
            maxRequestsPerHost,
            asyncPoolSize,
            ClientsModule.DEFAULT_HTTP_CLIENT_READ_TIMEOUT_MS,
            ClientsModule.DEFAULT_HTTP_CLIENT_WRITE_TIMEOUT_MS,
            ClientsModule.DEFAULT_HTTP_CLIENT_CALL_TIMEOUT_MS,
            ClientsModule.DEFAULT_HTTP_CLIENT_RETRY_ON_CONNECTION_FAILURE,
            ClientsModule.DEFAULT_HTTP_CLIENT_REDIRECT_POLICY,
            requestMaxBodyBytes,

            0
        );
    }

    // the module every sender leg uses: DEFAULT built, CUSTOM/TEO off,
    // generous caps — individual tests override the knobs they exercise
    private ClientsModule defaultOnlyModule(
        long responseMaxBodyBytes,
        long requestMaxBodyBytes,
        long maxRequests,
        long maxRequestsPerHost,
        long asyncPoolSize
    ) {
        return fullModule(
            false,
            true,
            false,
            false,
            true,
            true,
            false,
            30000,
            responseMaxBodyBytes,
            requestMaxBodyBytes,
            maxRequests,
            maxRequestsPerHost,
            asyncPoolSize
        );
    }

    private NetworkModule sslNetworkModule() {
        return new NetworkModule(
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
        );
    }

    private HttpServer startOkServer(
        String payload
    ) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0);
        server.createContext("/ok", new HttpHandler() {
            @Override
            public void handle(
                HttpExchange exchange
            ) throws IOException {
                byte[] body = payload.getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, body.length);
                OutputStream out = exchange.getResponseBody();
                out.write(body);
                out.close();
            }
        });
        server.start();
        return server;
    }

    private String loopbackUri(
        HttpServer server,
        String path
    ) {
        return "http://127.0.0.1:" + server.getAddress().getPort() + path;
    }

    // binds then immediately releases an ephemeral loopback port — the
    // deterministic connect-refused fixture used by the sender matrix
    private int reserveThenReleasePort() throws IOException {
        java.net.ServerSocket socket = new java.net.ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"));
        int port = socket.getLocalPort();
        socket.close();
        return port;
    }

    // TESTS
    // buildHttpClientsWithResult over a FULLY-POPULATED ClientsModule
    // (longest ctor, every build flag + knob explicit): all three kinds
    // are built on the OkHttp transport and getPreferredHttpClient keeps
    // the CUSTOM -> DEFAULT -> TEO -> null order on the real instances
    @Test
    public void testBuildHttpClientsWithResultBuildsAllThreeKindsAndPreferredOrder() {
        ModuleManager.setClientsModule(fullModule(
            true, true, true, true,
            true, true, false,
            30000,
            ClientsModule.DEFAULT_HTTP_RESPONSE_MAX_BODY_BYTES,
            ClientsModule.DEFAULT_HTTP_CLIENT_REQUEST_MAX_BODY_BYTES,
            ClientsModule.DEFAULT_HTTP_CLIENT_MAX_REQUESTS,
            ClientsModule.DEFAULT_HTTP_CLIENT_MAX_REQUESTS_PER_HOST,
            ClientsModule.DEFAULT_HTTP_CLIENT_ASYNC_POOL_SIZE
        ));
        ModuleManager.setNetworkModule(sslNetworkModule());

        LxSecretStoreInt secretManager = ModuleManager.getSecretManager();
        assertNotNull(secretManager);
        assertTrue(secretManager.put("TRUST_STORE_PWD", STORE_PASSWORD).getSuccess());

        // clear ambient slots through the non-shutdown setter path so the
        // build cannot displace another fixture's client
        ModuleManager.setCustomHttpClient(null);
        ModuleManager.setDefaultHttpClient(null);
        ModuleManager.setTrustEveryOneHttpClient(null);

        HttpClient builtCustom = null;
        HttpClient builtDefault = null;
        HttpClient builtTrustEveryOne = null;

        try {
            ProcessingResult<Boolean> buildResult = new ModuleBuilderControllerModule().buildHttpClientsWithResult();

            assertTrue(buildResult.getSuccess(), buildResult.getMessage());

            builtCustom = ModuleManager.getCustomHttpClient();
            builtDefault = ModuleManager.getDefaultHttpClient();
            builtTrustEveryOne = ModuleManager.getTrustEveryOneHttpClient();

            assertNotNull(builtCustom);
            assertNotNull(builtDefault);
            assertNotNull(builtTrustEveryOne);
            assertTrue(builtCustom instanceof OkHttpHttpClientImpl, "CUSTOM must be OkHttp-backed, got " + builtCustom.getClass());
            assertTrue(builtDefault instanceof OkHttpHttpClientImpl, "DEFAULT must be OkHttp-backed, got " + builtDefault.getClass());
            assertTrue(builtTrustEveryOne instanceof TrustEveryOneHttpClientImpl, "TEO must be the trust-all impl, got " + builtTrustEveryOne.getClass());

            // preferred order CUSTOM -> DEFAULT -> TEO -> null on the
            // builder-produced OkHttp instances
            assertSame(builtCustom, ModuleManager.getPreferredHttpClient());

            ModuleManager.setCustomHttpClient(null);
            assertSame(builtDefault, ModuleManager.getPreferredHttpClient());

            ModuleManager.setDefaultHttpClient(null);
            assertSame(builtTrustEveryOne, ModuleManager.getPreferredHttpClient());

            ModuleManager.setTrustEveryOneHttpClient(null);
            assertNull(ModuleManager.getPreferredHttpClient());
        }
        finally {
            shutdownIfForeign(builtCustom, null);
            shutdownIfForeign(builtDefault, null);
            shutdownIfForeign(builtTrustEveryOne, null);
        }
    }

    // disabled kinds place null AND shut down their predecessors while
    // the enabled kind displaces+terminates its own predecessor — the
    // rebuild path is clean for the whole set in one pass
    @Test
    public void testDisabledKindsPlaceNullAndTerminatePredecessors() throws Exception {
        ModuleManager.setClientsModule(defaultOnlyModule(
            ClientsModule.DEFAULT_HTTP_RESPONSE_MAX_BODY_BYTES,
            ClientsModule.DEFAULT_HTTP_CLIENT_REQUEST_MAX_BODY_BYTES,
            ClientsModule.DEFAULT_HTTP_CLIENT_MAX_REQUESTS,
            ClientsModule.DEFAULT_HTTP_CLIENT_MAX_REQUESTS_PER_HOST,
            ClientsModule.DEFAULT_HTTP_CLIENT_ASYNC_POOL_SIZE
        ));

        HttpClient oldCustom = HttpClient.newHttpClient();
        HttpClient oldDefault = HttpClient.newHttpClient();
        HttpClient oldTrustEveryOne = HttpClient.newHttpClient();
        ModuleManager.setCustomHttpClient(oldCustom);
        ModuleManager.setDefaultHttpClient(oldDefault);
        ModuleManager.setTrustEveryOneHttpClient(oldTrustEveryOne);

        try {
            ProcessingResult<Boolean> buildResult = new ModuleBuilderControllerModule().buildHttpClientsWithResult();

            assertTrue(buildResult.getSuccess(), buildResult.getMessage());

            HttpClient newDefault = ModuleManager.getDefaultHttpClient();
            assertNotNull(newDefault);
            assertTrue(newDefault instanceof OkHttpHttpClientImpl);
            assertNotSame(oldDefault, newDefault);

            assertNull(ModuleManager.getCustomHttpClient(), "the disabled CUSTOM kind must clear its slot");
            assertNull(ModuleManager.getTrustEveryOneHttpClient(), "the disabled TEO kind must clear its slot");

            assertTrue(oldCustom.awaitTermination(Duration.ofSeconds(10)), "the displaced CUSTOM client must be terminated");
            assertTrue(oldDefault.awaitTermination(Duration.ofSeconds(10)), "the displaced DEFAULT client must be terminated");
            assertTrue(oldTrustEveryOne.awaitTermination(Duration.ofSeconds(10)), "the displaced TEO client must be terminated");
        }
        finally {
            shutdownIfForeign(ModuleManager.getDefaultHttpClient(), null);
            oldCustom.shutdownNow();
            oldDefault.shutdownNow();
            oldTrustEveryOne.shutdownNow();
        }
    }

    // sender end-to-end on the builder-produced DEFAULT client: the
    // no-arg sender resolves the preferred shared client per send, so a
    // loopback exchange proves the whole preferred-client -> OkHttp ->
    // sender path
    @Test
    public void testSenderSuccessThroughBuiltDefaultClient() throws Exception {
        ModuleManager.setClientsModule(defaultOnlyModule(
            ClientsModule.DEFAULT_HTTP_RESPONSE_MAX_BODY_BYTES,
            ClientsModule.DEFAULT_HTTP_CLIENT_REQUEST_MAX_BODY_BYTES,
            ClientsModule.DEFAULT_HTTP_CLIENT_MAX_REQUESTS,
            ClientsModule.DEFAULT_HTTP_CLIENT_MAX_REQUESTS_PER_HOST,
            ClientsModule.DEFAULT_HTTP_CLIENT_ASYNC_POOL_SIZE
        ));

        HttpServer server = startOkServer(OK_BODY);

        try {
            ProcessingResult<HttpClient> buildResult = new DefaultHttpClientBuilder().build();
            assertTrue(buildResult.getSuccess(), buildResult.getMessage());
            HttpClient builtClient = buildResult.getData();
            ModuleManager.setDefaultHttpClient(builtClient);

            HttpRequest request = HttpRequest.newBuilder(URI.create(loopbackUri(server, "/ok"))).GET().build();
            ProcessingResult<HttpResponse<String>> sendResult =
                new NetworkRequestSenderModule().trySend(request, HttpResponse.BodyHandlers.ofString(), SEND_TIMEOUT_MS);

            assertTrue(sendResult.getSuccess(), sendResult.getMessage());
            assertEquals(200, sendResult.getData().statusCode());
            assertEquals(OK_BODY, sendResult.getData().body());
        }
        finally {
            server.stop(0);
        }
    }

    // retry on a classified failure through the real OkHttp transport:
    // connect-refused classifies [connect] and the idempotent GET retries
    // to exhaustion — the attempt counter proves every retry went through
    // the same OkHttp client
    @Test
    public void testSenderRetriesClassifiedFailureOnOkHttpTransport() throws Exception {
        ModuleManager.setClientsModule(defaultOnlyModule(
            ClientsModule.DEFAULT_HTTP_RESPONSE_MAX_BODY_BYTES,
            ClientsModule.DEFAULT_HTTP_CLIENT_REQUEST_MAX_BODY_BYTES,
            ClientsModule.DEFAULT_HTTP_CLIENT_MAX_REQUESTS,
            ClientsModule.DEFAULT_HTTP_CLIENT_MAX_REQUESTS_PER_HOST,
            ClientsModule.DEFAULT_HTTP_CLIENT_ASYNC_POOL_SIZE
        ));

        ProcessingResult<HttpClient> buildResult = new DefaultHttpClientBuilder().build();
        assertTrue(buildResult.getSuccess(), buildResult.getMessage());
        HttpClient builtClient = buildResult.getData();

        try {
            int closedPort = reserveThenReleasePort();
            HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + closedPort + "/")).GET().build();
            NetworkRequestSenderModule sender = new NetworkRequestSenderModule(builtClient, 3, 0);

            ProcessingResult<HttpResponse<String>> sendResult = sender.trySend(request, HttpResponse.BodyHandlers.ofString(), SEND_TIMEOUT_MS);

            assertFalse(sendResult.getSuccess());
            String message = sendResult.getMessage();
            assertTrue(message.contains("[connect]"), message);
            assertTrue(message.contains("attempt [3/3]"), message);
            assertTrue(message.contains("No retry will follow"), message);
        }
        finally {
            builtClient.shutdownNow();
        }
    }

    // the non-idempotent gate on the OkHttp transport: a POST to the same
    // classified pre-send failure collapses to a single attempt unless
    // the env opt-in is set (HTTP_REQUESTS_RETRY_NON_IDEMPOTENT_METHODS
    // stays false in fullModule)
    @Test
    public void testNonIdempotentPostDoesNotRetryOnOkHttpTransport() throws Exception {
        ModuleManager.setClientsModule(defaultOnlyModule(
            ClientsModule.DEFAULT_HTTP_RESPONSE_MAX_BODY_BYTES,
            ClientsModule.DEFAULT_HTTP_CLIENT_REQUEST_MAX_BODY_BYTES,
            ClientsModule.DEFAULT_HTTP_CLIENT_MAX_REQUESTS,
            ClientsModule.DEFAULT_HTTP_CLIENT_MAX_REQUESTS_PER_HOST,
            ClientsModule.DEFAULT_HTTP_CLIENT_ASYNC_POOL_SIZE
        ));

        ProcessingResult<HttpClient> buildResult = new DefaultHttpClientBuilder().build();
        assertTrue(buildResult.getSuccess(), buildResult.getMessage());
        HttpClient builtClient = buildResult.getData();

        try {
            int closedPort = reserveThenReleasePort();
            HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + closedPort + "/"))
                .POST(HttpRequest.BodyPublishers.ofString("payload"))
                .build();
            NetworkRequestSenderModule sender = new NetworkRequestSenderModule(builtClient, 3, 0);

            ProcessingResult<HttpResponse<String>> sendResult = sender.trySend(request, HttpResponse.BodyHandlers.ofString(), SEND_TIMEOUT_MS);

            assertFalse(sendResult.getSuccess());
            String message = sendResult.getMessage();
            assertTrue(message.contains("[connect]"), message);
            assertTrue(message.contains("attempt [1/1]"), message);
        }
        finally {
            builtClient.shutdownNow();
        }
    }

    // oversize RESPONSE through the builder-produced DEFAULT client: the
    // adapter's capped body materialization fires BEFORE the sender's
    // second pass — the failure is [body-read] carrying the configured
    // limit, never a truncated success
    @Test
    public void testOversizeResponseFailsAtBodyReadThroughBuiltDefaultClient() throws Exception {
        long capBytes = 1024L;
        ModuleManager.setClientsModule(defaultOnlyModule(
            capBytes,
            ClientsModule.DEFAULT_HTTP_CLIENT_REQUEST_MAX_BODY_BYTES,
            ClientsModule.DEFAULT_HTTP_CLIENT_MAX_REQUESTS,
            ClientsModule.DEFAULT_HTTP_CLIENT_MAX_REQUESTS_PER_HOST,
            ClientsModule.DEFAULT_HTTP_CLIENT_ASYNC_POOL_SIZE
        ));

        ProcessingResult<HttpClient> buildResult = new DefaultHttpClientBuilder().build();
        assertTrue(buildResult.getSuccess(), buildResult.getMessage());
        HttpClient builtClient = buildResult.getData();

        HttpServer server = startOkServer(new String(new char[4096]).replace('\0', 'x'));

        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(loopbackUri(server, "/ok"))).GET().build();
            NetworkRequestSenderModule sender = new NetworkRequestSenderModule(builtClient, 1, 0);

            ProcessingResult<HttpResponse<String>> sendResult = sender.trySend(request, HttpResponse.BodyHandlers.ofString(), SEND_TIMEOUT_MS);

            assertFalse(sendResult.getSuccess());
            String message = sendResult.getMessage();
            assertTrue(message.contains("[body-read]"), message);
            assertTrue(message.contains("[" + capBytes + "]"), message);
        }
        finally {
            server.stop(0);
            builtClient.shutdownNow();
        }
    }

    // oversize REQUEST body under HTTP_CLIENT_REQUEST_MAX_BODY_BYTES:
    // the adapter's bounded drain rejects the body before anything is
    // sent — the configured cap is echoed in the failure
    @Test
    public void testOversizeRequestBodyFailsUnderRequestMaxBodyBytes() throws Exception {
        long requestCapBytes = 64L;
        ModuleManager.setClientsModule(defaultOnlyModule(
            ClientsModule.DEFAULT_HTTP_RESPONSE_MAX_BODY_BYTES,
            requestCapBytes,
            ClientsModule.DEFAULT_HTTP_CLIENT_MAX_REQUESTS,
            ClientsModule.DEFAULT_HTTP_CLIENT_MAX_REQUESTS_PER_HOST,
            ClientsModule.DEFAULT_HTTP_CLIENT_ASYNC_POOL_SIZE
        ));

        ProcessingResult<HttpClient> buildResult = new DefaultHttpClientBuilder().build();
        assertTrue(buildResult.getSuccess(), buildResult.getMessage());
        HttpClient builtClient = buildResult.getData();

        HttpServer server = startOkServer(OK_BODY);

        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(loopbackUri(server, "/ok")))
                .POST(HttpRequest.BodyPublishers.ofString(new String(new char[128]).replace('\0', 'y')))
                .build();
            NetworkRequestSenderModule sender = new NetworkRequestSenderModule(builtClient, 1, 0);

            ProcessingResult<HttpResponse<String>> sendResult = sender.trySend(request, HttpResponse.BodyHandlers.ofString(), SEND_TIMEOUT_MS);

            assertFalse(sendResult.getSuccess());
            String message = sendResult.getMessage();
            assertTrue(message.contains("exceeded the maximum allowed size of [" + requestCapBytes + "]"), message);
        }
        finally {
            server.stop(0);
            builtClient.shutdownNow();
        }
    }

    // remote-secrets fetch path: a loopback Vault-shaped JSON document
    // fetched through the builder-produced DEFAULT client populates the
    // secret store — the fetchSecrets(HttpClient, ...) contract is
    // unchanged and the OkHttp transport carries the X-Vault-Token
    // exchange end to end
    @Test
    public void testSecretsLoaderFetchesVaultJsonThroughBuiltDefaultClient() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0);
        server.createContext("/v1/secret/data/test", new HttpHandler() {
            @Override
            public void handle(
                HttpExchange exchange
            ) throws IOException {
                byte[] body = "{\"data\":{\"data\":{\"KEY_STORE_PWD\":\"key-secret\",\"TRUST_STORE_PWD\":\"trust-secret\"}}}".getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, body.length);
                OutputStream out = exchange.getResponseBody();
                out.write(body);
                out.close();
            }
        });
        server.start();

        try {
            ModuleManager.setClientsModule(defaultOnlyModule(
                ClientsModule.DEFAULT_HTTP_RESPONSE_MAX_BODY_BYTES,
                ClientsModule.DEFAULT_HTTP_CLIENT_REQUEST_MAX_BODY_BYTES,
                ClientsModule.DEFAULT_HTTP_CLIENT_MAX_REQUESTS,
                ClientsModule.DEFAULT_HTTP_CLIENT_MAX_REQUESTS_PER_HOST,
                ClientsModule.DEFAULT_HTTP_CLIENT_ASYNC_POOL_SIZE
            ));
            ModuleManager.setNetworkModule(new NetworkModule(
                8080,
                true,
                "TLS",

                "TLSv1.3",
                false,

                "not-set",
                "JKS",

                "not-set",
                "JKS",

                "not-set"
            ));
            ModuleManager.setVaultModule(new VaultModule(true, "http", "127.0.0.1", server.getAddress().getPort()));
            ModuleManager.setObjectMapper(new ObjectMapper());

            ProcessingResult<HttpClient> buildResult = new DefaultHttpClientBuilder().build();
            assertTrue(buildResult.getSuccess(), buildResult.getMessage());
            HttpClient builtClient = buildResult.getData();
            ModuleManager.setCustomHttpClient(null);
            ModuleManager.setDefaultHttpClient(builtClient);
            ModuleManager.setTrustEveryOneHttpClient(null);

            LxSecretStoreInt secretManager = ModuleManager.getSecretManager();
            assertNotNull(secretManager);
            assertTrue(secretManager.put("NTW_VAULT_SECRET_PATH", "secret/data/test".toCharArray()).getSuccess());
            assertTrue(secretManager.put("NTW_VAULT_SECRET_TOKEN", "token".toCharArray()).getSuccess());

            ProcessingResult<Boolean> loadResult = new NetworkSecretsLoaderModule().execute();

            assertTrue(loadResult.getSuccess(), loadResult.getMessage());
            assertEquals("key-secret", new String(secretManager.get("KEY_STORE_PWD").getData()));
            assertEquals("trust-secret", new String(secretManager.get("TRUST_STORE_PWD").getData()));
            assertFalse(secretManager.exist("NTW_VAULT_SECRET_PATH"), "Vault coordinates must be removed after a successful load");
            assertFalse(secretManager.exist("NTW_VAULT_SECRET_TOKEN"));
        }
        finally {
            server.stop(0);
        }
    }

    // concurrency smoke through the SENDER path: N parallel trySend
    // calls against one builder-produced DEFAULT client capped at
    // HTTP_CLIENT_MAX_REQUESTS=2 — the parked slow endpoint holds both
    // permits, the excess fails fast at [admission] (provably pre-send,
    // maxAttempts=1 so no retry), no thread deadlocks, and the permits
    // are recovered for the follow-up send
    @Test
    public void testConcurrentSendAsyncAdmissionSaturationViaSenderPath() throws Exception {
        int maxRequests = 2;
        int senders = 6;
        ModuleManager.setClientsModule(defaultOnlyModule(
            ClientsModule.DEFAULT_HTTP_RESPONSE_MAX_BODY_BYTES,
            ClientsModule.DEFAULT_HTTP_CLIENT_REQUEST_MAX_BODY_BYTES,
            maxRequests,
            maxRequests,
            4
        ));

        final CountDownLatch releaseSlow = new CountDownLatch(1);
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0);
        server.createContext("/slow", new HttpHandler() {
            @Override
            public void handle(
                HttpExchange exchange
            ) throws IOException {
                try {
                    // park until the test releases the latch — bounded so
                    // a leaked server can never pin the handler thread
                    releaseSlow.await(60L, TimeUnit.SECONDS);
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                finally {
                    byte[] body = "slow-ok".getBytes(StandardCharsets.UTF_8);
                    exchange.sendResponseHeaders(200, body.length);
                    OutputStream out = exchange.getResponseBody();
                    out.write(body);
                    out.close();
                }
            }
        });
        server.createContext("/ok", new HttpHandler() {
            @Override
            public void handle(
                HttpExchange exchange
            ) throws IOException {
                byte[] body = OK_BODY.getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, body.length);
                OutputStream out = exchange.getResponseBody();
                out.write(body);
                out.close();
            }
        });
        server.start();

        ExecutorService pool = Executors.newFixedThreadPool(senders);

        try {
            ProcessingResult<HttpClient> buildResult = new DefaultHttpClientBuilder().build();
            assertTrue(buildResult.getSuccess(), buildResult.getMessage());
            HttpClient builtClient = buildResult.getData();

            NetworkRequestSenderModule sender = new NetworkRequestSenderModule(builtClient, 1, 0);
            final HttpRequest slowRequest = HttpRequest.newBuilder(URI.create(loopbackUri(server, "/slow"))).GET().build();

            List<Future<ProcessingResult<HttpResponse<String>>>> futures = new ArrayList<>();
            for (int i = 0; i < senders; i++) {
                futures.add(pool.submit(new Callable<ProcessingResult<HttpResponse<String>>>() {
                    @Override
                    public ProcessingResult<HttpResponse<String>> call() {
                        return sender.trySend(slowRequest, HttpResponse.BodyHandlers.ofString(), 30000L);
                    }
                }));
            }

            // the two admitted sends park inside the handler holding both
            // permits; every other sendAsync must fail fast at [admission]
            int admissionFailures = 0;
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
            while (admissionFailures < senders - maxRequests && System.nanoTime() < deadline) {
                admissionFailures = 0;
                for (int i = 0; i < futures.size(); i++) {
                    Future<ProcessingResult<HttpResponse<String>>> future = futures.get(i);
                    if (future.isDone()) {
                        ProcessingResult<HttpResponse<String>> result = future.get();
                        if (!result.getSuccess() && result.getMessage() != null && result.getMessage().contains("[admission]"))
                            admissionFailures++;
                    }
                }
                if (admissionFailures < senders - maxRequests)
                    Thread.sleep(50L);
            }

            assertEquals(senders - maxRequests, admissionFailures,
                "the excess sends must fail fast at [admission] while both permits are held");

            // release the parked handlers — the admitted sends complete
            releaseSlow.countDown();

            int successes = 0;
            int admissionFailureCount = 0;
            for (int i = 0; i < futures.size(); i++) {
                ProcessingResult<HttpResponse<String>> result = futures.get(i).get(30000L, TimeUnit.MILLISECONDS);
                if (result.getSuccess()) {
                    successes++;
                    assertEquals("slow-ok", result.getData().body());
                }
                else {
                    assertTrue(result.getMessage().contains("[admission]"), result.getMessage());
                    admissionFailureCount++;
                }
            }

            assertEquals(maxRequests, successes, "only the admitted sends may succeed");
            assertEquals(senders - maxRequests, admissionFailureCount);

            // permits recovered — a follow-up send through the same client
            // and sender succeeds immediately
            HttpRequest fastRequest = HttpRequest.newBuilder(URI.create(loopbackUri(server, "/ok"))).GET().build();
            ProcessingResult<HttpResponse<String>> followUp = sender.trySend(fastRequest, HttpResponse.BodyHandlers.ofString(), SEND_TIMEOUT_MS);
            assertTrue(followUp.getSuccess(), followUp.getMessage());
            assertEquals(OK_BODY, followUp.getData().body());

            builtClient.shutdownNow();
        }
        finally {
            releaseSlow.countDown();
            pool.shutdownNow();
            server.stop(0);
        }
    }

}
