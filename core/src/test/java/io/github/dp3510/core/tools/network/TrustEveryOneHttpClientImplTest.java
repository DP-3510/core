package io.github.dp3510.core.tools.network;
// java
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsParameters;
import com.sun.net.httpserver.HttpsServer;
import java.io.IOException;
import java.io.InputStream;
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
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLHandshakeException;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
// own

// core-survivable-liveness S1 — the OkHttp-backed trust-all client must
// genuinely bypass BOTH chain and hostname verification (Bug 1), honor the
// configured TLS version and connect timeout, and drive every JDK
// BodyHandler type through the reactive BodySubscriber contract. The TLS
// legs use a real com.sun.net.httpserver.HttpsServer with a self-signed
// certificate generated in-test via the JDK-bundled keytool (no SAN
// extension, so hostname verification must fail for any JDK-style client).
public class TrustEveryOneHttpClientImplTest {

    // VARIABLES
    private static final char[] STORE_PASSWORD = "trust-all-test-store-pass".toCharArray();
    private static final long REQUEST_TIMEOUT_MS = 15000L;
    private static final String TLS_1_2 = "TLSv1.2";
    private static final String TLS_1_3 = "TLSv1.3";

    private static Path keyStorePath;

    private HttpServer plainServer;
    private HttpsServer tlsServer;
    private final CountDownLatch slowHandlerRelease = new CountDownLatch(1);

    // CONSTRUCTORS
    public TrustEveryOneHttpClientImplTest(

    ) {
    }

    // LIFECYCLE
    @BeforeAll
    public static void generateSelfSignedKeyStore() throws Exception {
        // PKCS12 keystore with a self-signed RSA cert and NO subjectAlternativeName
        // extension — JDK hostname verification fails for every host name,
        // which is exactly the infra-plane cert shape that broke Bug 1
        Path directory = Files.createTempDirectory("trust-every-one-tls-test");
        directory.toFile().deleteOnExit();
        keyStorePath = directory.resolve("keystore.p12");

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
            "-keystore", keyStorePath.toString(),
            "-storetype", "PKCS12",
            "-storepass", new String(STORE_PASSWORD),
            "-keypass", new String(STORE_PASSWORD)
        ).redirectErrorStream(true).start();

        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        boolean finished = process.waitFor(60L, TimeUnit.SECONDS);
        assertTrue(finished && process.exitValue() == 0, "keytool failed: " + output);
    }

    @AfterEach
    public void stopServers() throws Exception {
        // release the parked slow handler BEFORE stopping servers so no
        // handler thread can outlive the test
        this.slowHandlerRelease.countDown();

        if (this.plainServer != null)
            this.plainServer.stop(0);

        if (this.tlsServer != null)
            this.tlsServer.stop(0);
    }

    // TESTS — Bug 1 core assertion: wrong-SAN TLS server
    @Test
    public void testTrustAllClientSucceedsWhereJdkClientFailsOnMissingSan() throws Exception {
        byte[] payload = "tls-trust-all-ok".getBytes(StandardCharsets.UTF_8);
        this.tlsServer = startTlsServer(payload, serverSslContext(), (String[]) null);
        int port = this.tlsServer.getAddress().getPort();

        TrustEveryOneHttpClientImpl trustAllClient = newClient(TLS_1_3, 5000L);
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create("https://127.0.0.1:" + port + "/secure")).GET().build();
            HttpResponse<String> response = trustAllClient.send(request, HttpResponse.BodyHandlers.ofString());

            assertEquals(200, response.statusCode());
            assertEquals("tls-trust-all-ok", response.body());
        }
        finally {
            trustAllClient.close();
        }

        // control: the OLD configuration — JDK HttpClient + trust-all
        // X509TrustManager + empty endpoint-identification — must still fail
        // because the JDK always enforces SAN/hostname verification
        HttpClient jdkClient = jdkClientWithTrustAllContext(TLS_1_3);
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create("https://127.0.0.1:" + port + "/secure")).GET().build();
            IOException thrown = assertThrows(IOException.class, () -> jdkClient.send(request, HttpResponse.BodyHandlers.ofString()));
            assertTrue(hasCause(thrown, SSLHandshakeException.class), "expected SSLHandshakeException in chain, got: " + thrown);
        }
        finally {
            jdkClient.shutdownNow();
        }
    }

    @Test
    public void testTlsVersionIsEnforcedByConnectionSpec() throws Exception {
        byte[] payload = "tls-version-ok".getBytes(StandardCharsets.UTF_8);
        // server accepts TLSv1.3 ONLY via explicit SSLParameters on the
        // per-connection HttpsParameters (SSLContext "TLSv1.3" alone still
        // enables TLSv1.2 on the server socket — verified empirically)
        this.tlsServer = startTlsServer(payload, serverSslContext(), new String[] {TLS_1_3});
        int port = this.tlsServer.getAddress().getPort();

        // client pinned to TLSv1.2 cannot complete the handshake
        TrustEveryOneHttpClientImpl tls12Client = newClient(TLS_1_2, 5000L);
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create("https://127.0.0.1:" + port + "/secure")).GET().build();
            IOException thrown = assertThrows(IOException.class, () -> tls12Client.send(request, HttpResponse.BodyHandlers.ofString()));
            assertTrue(hasCause(thrown, SSLHandshakeException.class), "expected SSLHandshakeException in chain, got: " + thrown);
        }
        finally {
            tls12Client.close();
        }

        // client pinned to TLSv1.3 succeeds against the same server
        TrustEveryOneHttpClientImpl tls13Client = newClient(TLS_1_3, 5000L);
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create("https://127.0.0.1:" + port + "/secure")).GET().build();
            HttpResponse<String> response = tls13Client.send(request, HttpResponse.BodyHandlers.ofString());
            assertEquals(200, response.statusCode());
            assertEquals("tls-version-ok", response.body());
        }
        finally {
            tls13Client.close();
        }
    }

    @Test
    public void testConnectTimeoutIsPropagatedToAccessorAndTransport() throws Exception {
        TrustEveryOneHttpClientImpl client = newClient(TLS_1_3, 800L);
        try {
            assertEquals(java.time.Duration.ofMillis(800L), client.connectTimeout().orElse(null));

            // TEST-NET-1 (RFC 5737) never routes: connect() either fails fast
            // or hits the configured timeout — either way the exchange must
            // complete well inside a generous bound, proving the timeout is
            // wired into the transport and not silently ignored
            HttpRequest request = HttpRequest.newBuilder(URI.create("https://192.0.2.1:443/")).GET().build();
            long started = System.nanoTime();
            try {
                client.send(request, HttpResponse.BodyHandlers.ofString());
                fail("connect to a non-routable TEST-NET address must not succeed");
            }
            catch (IOException expected) {
                // expected — unreachable host
            }
            long elapsedMillis = (System.nanoTime() - started) / 1000000L;
            assertTrue(elapsedMillis < 30000L, "exchange took too long [" + elapsedMillis + " ms], connect timeout not applied.");
        }
        finally {
            client.close();
        }
    }

    // TESTS — plain-HTTP round-trips and BodyHandler coverage
    @Test
    public void testGetNoBodyWithStringHandler() throws Exception {
        byte[] payload = "{\"status\":\"ok\"}".getBytes(StandardCharsets.UTF_8);
        this.plainServer = startPlainServer(new PlainHandler() {
            @Override
            public void handle(
                HttpExchange exchange
            ) throws IOException {
                exchange.getResponseHeaders().add("X-Reply", "present");
                exchange.sendResponseHeaders(200, payload.length);
                OutputStream body = exchange.getResponseBody();
                body.write(payload);
                body.flush();
                exchange.close();
            }
        });

        TrustEveryOneHttpClientImpl client = newClient(TLS_1_3, 5000L);
        try {
            int port = this.plainServer.getAddress().getPort();
            HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/data")).GET().build();
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());

            assertEquals(200, response.statusCode());
            assertEquals("{\"status\":\"ok\"}", response.body());
            assertEquals("present", response.headers().firstValue("X-Reply").orElse(null));
            assertEquals(request.uri(), response.uri());
            assertEquals(request, response.request());
            assertEquals(HttpClient.Version.HTTP_1_1, response.version());
        }
        finally {
            client.close();
        }
    }

    @Test
    public void testPostStringBodyRoundTrip() throws Exception {
        this.plainServer = startPlainServer(new PlainHandler() {
            @Override
            public void handle(
                HttpExchange exchange
            ) throws IOException {
                byte[] echoed = exchange.getRequestBody().readAllBytes();
                String contentType = exchange.getRequestHeaders().getFirst("Content-Type");
                byte[] payload = (new String(echoed, StandardCharsets.UTF_8) + "|" + contentType).getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, payload.length);
                OutputStream body = exchange.getResponseBody();
                body.write(payload);
                body.flush();
                exchange.close();
            }
        });

        TrustEveryOneHttpClientImpl client = newClient(TLS_1_3, 5000L);
        try {
            int port = this.plainServer.getAddress().getPort();
            HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/echo"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"a\":1}"))
                .build();

            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            assertEquals(200, response.statusCode());
            assertEquals("{\"a\":1}|application/json", response.body());
        }
        finally {
            client.close();
        }
    }

    @Test
    public void testRequestAndResponseMultiValueHeadersRoundTrip() throws Exception {
        this.plainServer = startPlainServer(new PlainHandler() {
            @Override
            public void handle(
                HttpExchange exchange
            ) throws IOException {
                int requestValues = exchange.getRequestHeaders().get("X-Multi-Req") == null
                    ? 0
                    : exchange.getRequestHeaders().get("X-Multi-Req").size();
                exchange.getResponseHeaders().add("X-Multi-Res", "one");
                exchange.getResponseHeaders().add("X-Multi-Res", "two");
                byte[] payload = ("req=" + requestValues).getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, payload.length);
                OutputStream body = exchange.getResponseBody();
                body.write(payload);
                body.flush();
                exchange.close();
            }
        });

        TrustEveryOneHttpClientImpl client = newClient(TLS_1_3, 5000L);
        try {
            int port = this.plainServer.getAddress().getPort();
            HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/headers"))
                .header("X-Multi-Req", "alpha")
                .header("X-Multi-Req", "beta")
                .GET()
                .build();

            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            assertEquals(200, response.statusCode());
            assertEquals("req=2", response.body());
            List<String> responseValues = response.headers().allValues("x-multi-res");
            assertEquals(2, responseValues.size());
            assertTrue(responseValues.contains("one") && responseValues.contains("two"), responseValues.toString());
        }
        finally {
            client.close();
        }
    }

    @Test
    public void testByteArrayAndInputStreamHandlers() throws Exception {
        byte[] payload = "streamed-body-payload".getBytes(StandardCharsets.UTF_8);
        this.plainServer = startPlainServer(new PlainHandler() {
            @Override
            public void handle(
                HttpExchange exchange
            ) throws IOException {
                exchange.sendResponseHeaders(200, payload.length);
                OutputStream body = exchange.getResponseBody();
                body.write(payload);
                body.flush();
                exchange.close();
            }
        });

        TrustEveryOneHttpClientImpl client = newClient(TLS_1_3, 5000L);
        try {
            int port = this.plainServer.getAddress().getPort();
            HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/stream")).GET().build();

            HttpResponse<byte[]> byteArrayResponse = client.send(request, HttpResponse.BodyHandlers.ofByteArray());
            assertArrayEquals(payload, byteArrayResponse.body());

            HttpResponse<InputStream> streamResponse = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
            assertArrayEquals(payload, streamResponse.body().readAllBytes());
        }
        finally {
            client.close();
        }
    }

    @Test
    public void testSendAsyncCompletesAndThreeArgOverloadWorks() throws Exception {
        byte[] payload = "async-ok".getBytes(StandardCharsets.UTF_8);
        this.plainServer = startPlainServer(new PlainHandler() {
            @Override
            public void handle(
                HttpExchange exchange
            ) throws IOException {
                exchange.sendResponseHeaders(200, payload.length);
                OutputStream body = exchange.getResponseBody();
                body.write(payload);
                body.flush();
                exchange.close();
            }
        });

        TrustEveryOneHttpClientImpl client = newClient(TLS_1_3, 5000L);
        try {
            int port = this.plainServer.getAddress().getPort();
            HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/async")).GET().build();

            CompletableFuture<HttpResponse<String>> future = client.sendAsync(request, HttpResponse.BodyHandlers.ofString());
            HttpResponse<String> response = future.get(REQUEST_TIMEOUT_MS, TimeUnit.MILLISECONDS);
            assertEquals(200, response.statusCode());
            assertEquals("async-ok", response.body());

            // the 3-arg overload accepts and ignores the push-promise handler
            CompletableFuture<HttpResponse<String>> pushFuture = client.sendAsync(
                request,
                HttpResponse.BodyHandlers.ofString(),
                HttpResponse.PushPromiseHandler.of(new java.util.function.Function<HttpRequest, HttpResponse.BodyHandler<String>>() {
                    @Override
                    public HttpResponse.BodyHandler<String> apply(
                        HttpRequest pushRequest
                    ) {
                        return HttpResponse.BodyHandlers.ofString();
                    }
                }, new java.util.concurrent.ConcurrentHashMap<>())
            );
            HttpResponse<String> pushResponse = pushFuture.get(REQUEST_TIMEOUT_MS, TimeUnit.MILLISECONDS);
            assertEquals("async-ok", pushResponse.body());
        }
        finally {
            client.close();
        }
    }

    @Test
    public void testSendAsyncCancellationIsBestEffort() throws Exception {
        this.plainServer = startPlainServer(new PlainHandler() {
            @Override
            public void handle(
                HttpExchange exchange
            ) throws IOException {
                try {
                    TrustEveryOneHttpClientImplTest.this.slowHandlerRelease.await(60L, TimeUnit.SECONDS);
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                finally {
                    exchange.close();
                }
            }
        });

        TrustEveryOneHttpClientImpl client = newClient(TLS_1_3, 5000L);
        try {
            int port = this.plainServer.getAddress().getPort();
            HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/slow")).GET().build();

            CompletableFuture<HttpResponse<String>> future = client.sendAsync(request, HttpResponse.BodyHandlers.ofString());
            future.cancel(true);
            assertTrue(future.isCancelled());
        }
        finally {
            client.close();
        }
    }

    @Test
    public void testClientAccessorsReportConfiguredValues() throws Exception {
        TrustEveryOneHttpClientImpl client = newClient(TLS_1_2, 4321L);
        try {
            assertEquals(HttpClient.Redirect.NEVER, client.followRedirects());
            assertEquals(HttpClient.Version.HTTP_2, client.version());
            assertTrue(client.connectTimeout().isPresent());
            assertEquals(4321L, client.connectTimeout().get().toMillis());
            assertTrue(client.cookieHandler().isPresent());
            assertTrue(client.proxy().isEmpty());
            assertTrue(client.authenticator().isEmpty());
            assertTrue(client.executor().isPresent());
            assertNotNull(client.sslContext());
            assertNotNull(client.sslParameters());
            assertArrayEquals(new String[] {TLS_1_2}, client.sslParameters().getProtocols());
        }
        finally {
            client.close();
        }
    }

    @Test
    public void testPostByteArrayBodyPublisher() throws Exception {
        this.plainServer = startPlainServer(new PlainHandler() {
            @Override
            public void handle(
                HttpExchange exchange
            ) throws IOException {
                byte[] echoed = exchange.getRequestBody().readAllBytes();
                exchange.sendResponseHeaders(200, echoed.length);
                OutputStream body = exchange.getResponseBody();
                body.write(echoed);
                body.flush();
                exchange.close();
            }
        });

        TrustEveryOneHttpClientImpl client = newClient(TLS_1_3, 5000L);
        try {
            int port = this.plainServer.getAddress().getPort();
            byte[] payload = new byte[] {0x01, 0x02, 0x03, 0x04};
            HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/bin"))
                .POST(HttpRequest.BodyPublishers.ofByteArray(payload))
                .build();

            HttpResponse<byte[]> response = client.send(request, HttpResponse.BodyHandlers.ofByteArray());
            assertArrayEquals(payload, response.body());
        }
        finally {
            client.close();
        }
    }

    // LIVE INTROSPECTION — fetchAdmissionStats delegates to the wrapped
    // OkHttpHttpClientImpl so `$ cli-stats` reads the same counters through
    // the trust-all client
    @Test
    public void testFetchAdmissionStatsDelegatesToOkHttpDelegate() throws Exception {
        TrustEveryOneHttpClientImpl client = newClient(TLS_1_3, 5000L);
        try {
            OkHttpAdmissionStats stats = client.fetchAdmissionStats();

            assertNotNull(stats);
            assertTrue(stats.MAX_REQUESTS > 0, "the delegate must report the configured admission cap");
            assertEquals(0, stats.IN_FLIGHT_REQUESTS);
            assertEquals(0L, stats.REJECTED_REQUESTS);
        }
        finally {
            client.close();
        }
    }

    // HELPERS — private
    private TrustEveryOneHttpClientImpl newClient(
        String tlsVersion,
        long connectTimeoutMillis
    ) throws Exception {
        X509TrustManager trustManager = trustAllTrustManager();
        SSLContext sslContext = SSLContext.getInstance(tlsVersion);
        sslContext.init(null, new TrustManager[] {trustManager}, new SecureRandom());

        return new TrustEveryOneHttpClientImpl(sslContext, trustManager, tlsVersion, connectTimeoutMillis);
    }

    private static X509TrustManager trustAllTrustManager() {
        return new X509TrustManager() {
            @Override
            public X509Certificate[] getAcceptedIssuers() {
                return new X509Certificate[0];
            }

            @Override
            public void checkClientTrusted(
                X509Certificate[] certs,
                String authType
            ) {
            }

            @Override
            public void checkServerTrusted(
                X509Certificate[] certs,
                String authType
            ) {
            }
        };
    }

    // replicates the OLD TrustEveryOneHttpClientBuilder configuration —
    // JDK HttpClient + trust-all context + empty endpoint identification —
    // to prove the control still fails on missing SAN (Bug 1 regression pin)
    private static HttpClient jdkClientWithTrustAllContext(
        String tlsVersion
    ) throws Exception {
        SSLContext sslContext = SSLContext.getInstance(tlsVersion);
        sslContext.init(null, new TrustManager[] {trustAllTrustManager()}, new SecureRandom());

        SSLParameters sslParameters = new SSLParameters();
        sslParameters.setProtocols(new String[] {tlsVersion});
        sslParameters.setEndpointIdentificationAlgorithm("");

        return HttpClient.newBuilder()
            .sslContext(sslContext)
            .sslParameters(sslParameters)
            .build();
    }

    private static SSLContext serverSslContext() throws Exception {
        KeyStore keyStore = KeyStore.getInstance("PKCS12");
        try (InputStream input = Files.newInputStream(keyStorePath)) {
            keyStore.load(input, STORE_PASSWORD);
        }

        KeyManagerFactory keyManagerFactory = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        keyManagerFactory.init(keyStore, STORE_PASSWORD);

        SSLContext sslContext = SSLContext.getInstance("TLS");
        sslContext.init(keyManagerFactory.getKeyManagers(), null, new SecureRandom());
        return sslContext;
    }

    private static HttpsServer startTlsServer(
        byte[] payload,
        SSLContext sslContext,
        String[] serverProtocols
    ) throws IOException {
        HttpsServer server = HttpsServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0);
        server.setHttpsConfigurator(new HttpsConfigurator(sslContext) {
            @Override
            public void configure(
                HttpsParameters parameters
            ) {
                super.configure(parameters);
                if (serverProtocols != null) {
                    SSLParameters sslParameters = new SSLParameters();
                    sslParameters.setProtocols(serverProtocols);
                    parameters.setSSLParameters(sslParameters);
                }
            }
        });
        server.createContext("/secure", new HttpHandler() {
            @Override
            public void handle(
                HttpExchange exchange
            ) throws IOException {
                try {
                    exchange.sendResponseHeaders(200, payload.length);
                    OutputStream body = exchange.getResponseBody();
                    body.write(payload);
                    body.flush();
                }
                finally {
                    exchange.close();
                }
            }
        });
        server.start();
        return server;
    }

    private interface PlainHandler {
        void handle(HttpExchange exchange) throws IOException;
    }

    private HttpServer startPlainServer(
        PlainHandler handler
    ) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0);
        server.createContext("/", new HttpHandler() {
            @Override
            public void handle(
                HttpExchange exchange
            ) throws IOException {
                handler.handle(exchange);
            }
        });
        server.start();
        return server;
    }

    private static boolean hasCause(
        Throwable throwable,
        Class<? extends Throwable> type
    ) {
        Throwable current = throwable;
        while (current != null) {
            if (type.isInstance(current))
                return true;

            current = current.getCause();
        }

        return false;
    }
}
