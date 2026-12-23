package io.github.dp3510.core.tools.network;
// java
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import javax.net.ssl.SSLContext;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import okhttp3.ConnectionPool;
import okhttp3.Protocol;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.interfaces.logging.LxLogInterceptorInt;
import io.github.dp3510.core.tools.debugging.LogEvent;
import io.github.dp3510.core.tools.debugging.LogOutputModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// s1 — OkHttpHttpClientImpl + OkHttpHttpClientConfig coverage: JDK-contract
// accessors, loopback round-trips for every BodyHandler shape, capped
// response/request materialization (the critic-2 findings), redirect
// policies, timeouts, bounded async admission with all four permit-release
// paths, the MUST-VERIFY ConnectionPool keepAlive=0 verdict, lifecycle, and
// Accept-Encoding parity. TLS legs are deferred to the s2/s4 suites.
public class OkHttpHttpClientImplTest {

    // VARIABLES
    private static final long REQUEST_TIMEOUT_MS = 15000L;
    private static final String TLS_1_2 = "TLSv1.2";

    private HttpServer plainServer;
    private HttpServer admissionServer;
    private final CountDownLatch slowHandlerRelease = new CountDownLatch(1);

    // CONSTRUCTORS
    public OkHttpHttpClientImplTest(

    ) {
    }

    // LIFECYCLE
    @AfterEach
    public void stopServers() {
        this.slowHandlerRelease.countDown();

        if (this.plainServer != null)
            this.plainServer.stop(0);

        if (this.admissionServer != null)
            this.admissionServer.stop(0);
    }

    // TESTS — config builder contract
    @Test
    public void testBuilderDefaultsDedupAndNormalization() throws Exception {
        OkHttpHttpClientConfig config = OkHttpHttpClientConfig.builder()
            .sslContext(SSLContext.getDefault())
            .tlsVersion(TLS_1_2)
            .protocols(Arrays.asList(Protocol.HTTP_1_1, Protocol.HTTP_2, Protocol.HTTP_1_1))
            .maxResponseBodyBytes(0)
            .aggregateMaxResponseBodyBytes(-5)
            .maxRequestBodyBytes(0)
            .build();

        // duplicates removed keeping first-seen order, immutable copy stored
        assertEquals(2, config.protocols.size());
        assertEquals(Protocol.HTTP_1_1, config.protocols.get(0));
        assertEquals(Protocol.HTTP_2, config.protocols.get(1));
        assertThrows(UnsupportedOperationException.class, () -> config.protocols.add(Protocol.HTTP_2));

        // <=0 caps normalize to the ClientsModule defaults
        assertEquals(io.github.dp3510.core.modules.ClientsModule.DEFAULT_HTTP_RESPONSE_MAX_BODY_BYTES, config.maxResponseBodyBytes);
        assertEquals(io.github.dp3510.core.modules.ClientsModule.DEFAULT_HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES, config.aggregateMaxResponseBodyBytes);
        assertEquals(io.github.dp3510.core.modules.ClientsModule.DEFAULT_HTTP_RESPONSE_MAX_BODY_BYTES, config.maxRequestBodyBytes);

        // JDK-parity defaults
        assertEquals(5, config.connectionPoolMaxIdleConnections);
        assertEquals(300000L, config.connectionPoolKeepAliveDurationMillis);
        assertEquals(64, config.maxRequests);
        assertEquals(5, config.maxRequestsPerHost);
        assertEquals(16, config.asyncPoolSize);
        assertEquals(0L, config.readTimeoutMillis);
        assertEquals(HttpClient.Redirect.NEVER, config.redirectPolicy);
        assertFalse(config.bypassHostnameVerification);
        assertFalse(config.exposeCookieHandler);
        assertFalse(config.exposeExecutor);
        assertEquals("HTTPS", config.endpointIdentificationAlgorithm);
        assertEquals("okhttp-http-client-async", config.threadNamePrefix);
    }

    @Test
    public void testBuilderValidationRejectsInvalidSpecs() throws Exception {
        // required fields
        assertThrows(IllegalArgumentException.class, () -> OkHttpHttpClientConfig.builder().tlsVersion(TLS_1_2).build());
        assertThrows(IllegalArgumentException.class, () -> OkHttpHttpClientConfig.builder().sslContext(SSLContext.getDefault()).build());
        assertThrows(IllegalArgumentException.class, () -> OkHttpHttpClientConfig.builder().sslContext(SSLContext.getDefault()).tlsVersion("  ").build());

        // half a TLS pair is rejected — the pair is all-or-nothing
        assertThrows(IllegalArgumentException.class, () -> OkHttpHttpClientConfig.builder()
            .sslContext(SSLContext.getDefault())
            .tlsVersion(TLS_1_2)
            .sslSocketFactory(SSLContext.getDefault().getSocketFactory())
            .build());
        assertThrows(IllegalArgumentException.class, () -> OkHttpHttpClientConfig.builder()
            .sslContext(SSLContext.getDefault())
            .tlsVersion(TLS_1_2)
            .trustManager(new javax.net.ssl.X509TrustManager() {
                @Override
                public java.security.cert.X509Certificate[] getAcceptedIssuers() {
                    return new java.security.cert.X509Certificate[0];
                }

                @Override
                public void checkClientTrusted(
                    java.security.cert.X509Certificate[] certs,
                    String authType
                ) {
                }

                @Override
                public void checkServerTrusted(
                    java.security.cert.X509Certificate[] certs,
                    String authType
                ) {
                }
            })
            .build());

        // keepAliveDuration is positive-only: OkHttp's ConnectionPool
        // rejects <= 0 (verified below on okhttp-jvm 5.5.1)
        assertThrows(IllegalArgumentException.class, () -> OkHttpHttpClientConfig.builder()
            .sslContext(SSLContext.getDefault())
            .tlsVersion(TLS_1_2)
            .connectionPoolKeepAliveDurationMillis(0)
            .build());

        // positive ints / non-negative longs
        assertThrows(IllegalArgumentException.class, () -> OkHttpHttpClientConfig.builder()
            .sslContext(SSLContext.getDefault())
            .tlsVersion(TLS_1_2)
            .maxRequests(0)
            .build());
        assertThrows(IllegalArgumentException.class, () -> OkHttpHttpClientConfig.builder()
            .sslContext(SSLContext.getDefault())
            .tlsVersion(TLS_1_2)
            .asyncPoolSize(-1)
            .build());
        assertThrows(IllegalArgumentException.class, () -> OkHttpHttpClientConfig.builder()
            .sslContext(SSLContext.getDefault())
            .tlsVersion(TLS_1_2)
            .readTimeoutMillis(-1)
            .build());
        assertThrows(IllegalArgumentException.class, () -> OkHttpHttpClientConfig.builder()
            .sslContext(SSLContext.getDefault())
            .tlsVersion(TLS_1_2)
            .connectionPoolMaxIdleConnections(-1)
            .build());

        // empty protocol list falls back to the h2+http/1.1 default
        OkHttpHttpClientConfig emptyProtocols = OkHttpHttpClientConfig.builder()
            .sslContext(SSLContext.getDefault())
            .tlsVersion(TLS_1_2)
            .protocols(new ArrayList<>())
            .build();
        assertEquals(2, emptyProtocols.protocols.size());
    }

    // MUST-VERIFY (spec s1): whether new ConnectionPool(maxIdle, 0,
    // MILLISECONDS) throws on okhttp-jvm 5.5.1 — VERDICT: it DOES throw
    // IllegalArgumentException("keepAliveDuration <= 0"), so the config
    // validates keepAlive as positive-only and disabling idle reuse is
    // done via connectionPoolMaxIdleConnections=0 instead
    @Test
    public void testConnectionPoolKeepAliveZeroIsRejectedByOkHttp() {
        IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class, () -> new ConnectionPool(5, 0L, TimeUnit.MILLISECONDS));
        assertTrue(thrown.getMessage() != null && thrown.getMessage().contains("keepAliveDuration"), thrown.getMessage());

        // sanity: the documented fallback knob is accepted
        assertDoesNotThrow(() -> new ConnectionPool(0, 300000L, TimeUnit.MILLISECONDS));
    }

    // TESTS — accessors
    @Test
    public void testAccessorsReportConfiguredValues() throws Exception {
        OkHttpHttpClientConfig config = OkHttpHttpClientConfig.builder()
            .sslContext(SSLContext.getDefault())
            .tlsVersion(TLS_1_2)
            .connectTimeoutMillis(4321L)
            .redirectPolicy(HttpClient.Redirect.ALWAYS)
            .exposeCookieHandler(true)
            .exposeExecutor(true)
            .build();

        OkHttpHttpClientImpl client = new OkHttpHttpClientImpl(config);
        try {
            assertEquals(HttpClient.Redirect.ALWAYS, client.followRedirects());
            assertEquals(HttpClient.Version.HTTP_2, client.version());
            assertTrue(client.connectTimeout().isPresent());
            assertEquals(4321L, client.connectTimeout().get().toMillis());
            assertTrue(client.cookieHandler().isPresent());
            assertTrue(client.executor().isPresent());
            assertTrue(client.proxy().isEmpty());
            assertTrue(client.authenticator().isEmpty());
            assertSame(config.sslContext, client.sslContext());
            assertArrayEquals(new String[] {TLS_1_2}, client.sslParameters().getProtocols());
            assertEquals("HTTPS", client.sslParameters().getEndpointIdentificationAlgorithm());
        }
        finally {
            client.shutdownNow();
        }
    }

    @Test
    public void testAccessorsHiddenByDefaultAndHttp1OnlyVersion() throws Exception {
        OkHttpHttpClientConfig config = OkHttpHttpClientConfig.builder()
            .sslContext(SSLContext.getDefault())
            .tlsVersion(TLS_1_2)
            .endpointIdentificationAlgorithm("")
            .bypassHostnameVerification(true)
            .protocols(Arrays.asList(Protocol.HTTP_1_1))
            .build();

        OkHttpHttpClientImpl client = new OkHttpHttpClientImpl(config);
        try {
            assertEquals(HttpClient.Version.HTTP_1_1, client.version());
            assertEquals(HttpClient.Redirect.NEVER, client.followRedirects());
            assertTrue(client.connectTimeout().isEmpty());
            assertTrue(client.cookieHandler().isEmpty());
            assertTrue(client.executor().isEmpty());
            assertTrue(client.proxy().isEmpty());
            assertTrue(client.authenticator().isEmpty());
            assertEquals("", client.sslParameters().getEndpointIdentificationAlgorithm());
        }
        finally {
            client.shutdownNow();
        }
    }

    // TESTS — loopback round-trips
    @Test
    public void testGetRoundTripWithHeadersAndStatus() throws Exception {
        byte[] payload = "{\"status\":\"ok\"}".getBytes(StandardCharsets.UTF_8);
        this.plainServer = startPlainServer(new PlainHandler() {
            @Override
            public void handle(
                HttpExchange exchange
            ) throws IOException {
                exchange.getResponseHeaders().add("X-Reply", "present");
                exchange.sendResponseHeaders(201, payload.length);
                OutputStream body = exchange.getResponseBody();
                body.write(payload);
                body.flush();
                exchange.close();
            }
        });

        OkHttpHttpClientImpl client = newClient(OkHttpHttpClientConfig.builder()
            .sslContext(SSLContext.getDefault())
            .tlsVersion(TLS_1_2)
            .build());
        try {
            int port = this.plainServer.getAddress().getPort();
            HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/data")).GET().build();
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());

            assertEquals(201, response.statusCode());
            assertEquals("{\"status\":\"ok\"}", response.body());
            assertEquals("present", response.headers().firstValue("X-Reply").orElse(null));
            assertEquals(request.uri(), response.uri());
            assertEquals(HttpClient.Version.HTTP_1_1, response.version());
        }
        finally {
            client.shutdownNow();
        }
    }

    @Test
    public void testPostEchoAndBodyHandlers() throws Exception {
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

        OkHttpHttpClientImpl client = newClient(OkHttpHttpClientConfig.builder()
            .sslContext(SSLContext.getDefault())
            .tlsVersion(TLS_1_2)
            .build());
        try {
            int port = this.plainServer.getAddress().getPort();
            HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/echo"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"a\":1}"))
                .build();

            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            assertEquals(200, response.statusCode());
            assertEquals("{\"a\":1}|application/json", response.body());

            // byte[] and InputStream handlers over the same capped
            // materialization path
            HttpResponse<byte[]> byteArrayResponse = client.send(request, HttpResponse.BodyHandlers.ofByteArray());
            assertTrue(new String(byteArrayResponse.body(), StandardCharsets.UTF_8).startsWith("{\"a\":1}|"));

            HttpResponse<InputStream> streamResponse = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
            assertTrue(new String(streamResponse.body().readAllBytes(), StandardCharsets.UTF_8).startsWith("{\"a\":1}|"));
        }
        finally {
            client.shutdownNow();
        }
    }

    @Test
    public void testSendAsyncRoundTripAndPushPromiseOverload() throws Exception {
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

        OkHttpHttpClientImpl client = newClient(OkHttpHttpClientConfig.builder()
            .sslContext(SSLContext.getDefault())
            .tlsVersion(TLS_1_2)
            .build());
        try {
            int port = this.plainServer.getAddress().getPort();
            HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/async")).GET().build();

            CompletableFuture<HttpResponse<String>> future = client.sendAsync(request, HttpResponse.BodyHandlers.ofString());
            HttpResponse<String> response = future.get(REQUEST_TIMEOUT_MS, TimeUnit.MILLISECONDS);
            assertEquals(200, response.statusCode());
            assertEquals("async-ok", response.body());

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
            assertEquals("async-ok", pushFuture.get(REQUEST_TIMEOUT_MS, TimeUnit.MILLISECONDS).body());
        }
        finally {
            client.shutdownNow();
        }
    }

    // TESTS — capped response materialization (critic-2 finding 1)
    @Test
    public void testResponseBodyCapFailsAndStopsConsumption() throws Exception {
        long capBytes = 1024L;
        AtomicLong serverBytesWritten = new AtomicLong(0);
        // the server keeps offering ~128 MiB in 32 KiB paced chunks; a
        // healthy uncapped client would consume all of it, a capped client
        // aborts after the first reader buffer (~8 KiB) plus kernel slack
        this.plainServer = startCountingServer(serverBytesWritten, 4096);

        OkHttpHttpClientImpl client = newClient(OkHttpHttpClientConfig.builder()
            .sslContext(SSLContext.getDefault())
            .tlsVersion(TLS_1_2)
            .maxResponseBodyBytes(capBytes)
            .build());
        try {
            int port = this.plainServer.getAddress().getPort();

            // ofInputStream leg — failure classifies as a body-read
            HttpRequest streamRequest = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/big")).GET().build();
            HttpResponseBodyReadException streamThrown = assertThrows(HttpResponseBodyReadException.class,
                () -> client.send(streamRequest, HttpResponse.BodyHandlers.ofInputStream()));
            assertTrue(streamThrown.getMessage() != null && streamThrown.getMessage().contains("maximum allowed size"), streamThrown.getMessage());

            // ofString leg — the cap newly bounds string/byte[] handlers too
            HttpResponseBodyReadException stringThrown = assertThrows(HttpResponseBodyReadException.class,
                () -> client.send(streamRequest, HttpResponse.BodyHandlers.ofString()));
            assertTrue(stringThrown.getMessage() != null && stringThrown.getMessage().contains("maximum allowed size"), stringThrown.getMessage());

            // heap-bound proof: the server-side byte counter proves the
            // client stopped consuming after ~cap + transport slack, not
            // after draining the offered body. Kernel buffers on loopback
            // may hold a few hundred KiB, so the bound is generous but far
            // below the 128 MiB offered
            Thread.sleep(500L);
            long consumed = serverBytesWritten.get();
            assertTrue(consumed < 8L * 1024 * 1024, "client consumed [" + consumed + "] bytes — cap did not stop the read.");
        }
        finally {
            client.shutdownNow();
        }
    }

    @Test
    public void testAggregateBodyBudgetRejectsSecondConcurrentBody() throws Exception {
        HttpResponseBodyBudgetModule.getInstance().resetForTests();

        long bodyBytes = 96L * 1024;
        CountDownLatch bothArrived = new CountDownLatch(2);
        this.plainServer = startPlainServer(new PlainHandler() {
            @Override
            public void handle(
                HttpExchange exchange
            ) throws IOException {
                bothArrived.countDown();
                try {
                    bothArrived.await(30L, TimeUnit.SECONDS);
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }

                byte[] payload = new byte[(int) bodyBytes];
                exchange.sendResponseHeaders(200, payload.length);
                OutputStream body = exchange.getResponseBody();
                // stream the body in delayed slices: the aggregate budget
                // only binds while BOTH reads are in flight, and a single
                // burst write lets one response finish (and release its
                // reservation) before the other starts under suite load —
                // the ~200 ms stream window makes the overlap deterministic
                int chunk = (int) (payload.length / 8L);
                for (int offset = 0; offset < payload.length; offset += chunk) {
                    int length = Math.min(chunk, payload.length - offset);
                    body.write(payload, offset, length);
                    body.flush();
                    try {
                        Thread.sleep(25L);
                    }
                    catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return;
                    }
                }
                exchange.close();
            }
        });

        // per-response cap is generous; the AGGREGATE in-flight budget is
        // the binding constraint — two 96 KiB bodies cannot both fit in
        // 128 KiB of aggregate reservations
        OkHttpHttpClientImpl client = newClient(OkHttpHttpClientConfig.builder()
            .sslContext(SSLContext.getDefault())
            .tlsVersion(TLS_1_2)
            .asyncPoolSize(4)
            .maxRequests(8)
            .maxResponseBodyBytes(1024L * 1024)
            .aggregateMaxResponseBodyBytes(128L * 1024)
            .build());
        try {
            int port = this.plainServer.getAddress().getPort();
            HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/big")).GET().build();

            CompletableFuture<HttpResponse<byte[]>> first = client.sendAsync(request, HttpResponse.BodyHandlers.ofByteArray());
            CompletableFuture<HttpResponse<byte[]>> second = client.sendAsync(request, HttpResponse.BodyHandlers.ofByteArray());

            int bodyReadFailures = 0;
            int otherFailures = 0;
            int successes = 0;
            for (CompletableFuture<HttpResponse<byte[]>> future : Arrays.asList(first, second)) {
                try {
                    HttpResponse<byte[]> response = future.get(REQUEST_TIMEOUT_MS, TimeUnit.MILLISECONDS);
                    assertEquals(bodyBytes, response.body().length);
                    successes++;
                }
                catch (ExecutionException e) {
                    if (e.getCause() instanceof HttpResponseBodyReadException
                        && e.getCause().getMessage() != null
                        && e.getCause().getMessage().contains("aggregate in-flight body budget")) {
                        bodyReadFailures++;
                    }
                    else {
                        otherFailures++;
                    }
                }
            }

            assertTrue(bodyReadFailures >= 1, "expected at least one aggregate-budget body-read rejection; successes [" + successes + "], otherFailures [" + otherFailures + "].");
            assertEquals(0, otherFailures, "unexpected non-budget failure.");
        }
        finally {
            client.shutdownNow();
        }
    }

    // TESTS — capped request materialization (critic-2 finding 2)
    @Test
    public void testRequestBodyCapFailsOverLimitAndAllowsExactCap() throws Exception {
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

        long capBytes = 4096L;
        OkHttpHttpClientImpl client = newClient(OkHttpHttpClientConfig.builder()
            .sslContext(SSLContext.getDefault())
            .tlsVersion(TLS_1_2)
            .maxRequestBodyBytes(capBytes)
            .build());
        try {
            int port = this.plainServer.getAddress().getPort();
            URI uri = URI.create("http://127.0.0.1:" + port + "/upload");

            // exactly-at-cap succeeds (boundary is exclusive-greater)
            byte[] exact = new byte[(int) capBytes];
            HttpRequest exactRequest = HttpRequest.newBuilder(uri)
                .POST(HttpRequest.BodyPublishers.ofByteArray(exact))
                .build();
            HttpResponse<byte[]> exactResponse = client.send(exactRequest, HttpResponse.BodyHandlers.ofByteArray());
            assertEquals(200, exactResponse.statusCode());
            assertEquals(capBytes, exactResponse.body().length);

            // one byte over the cap fails the send
            byte[] over = new byte[(int) capBytes + 1];
            HttpRequest overRequest = HttpRequest.newBuilder(uri)
                .POST(HttpRequest.BodyPublishers.ofByteArray(over))
                .build();
            IOException thrown = assertThrows(IOException.class, () -> client.send(overRequest, HttpResponse.BodyHandlers.ofByteArray()));
            assertTrue(thrown.getMessage() != null && thrown.getMessage().contains("maximum allowed size"), thrown.getMessage());

            // the same breach surfaces as an exceptional async future and
            // does NOT leak the admission permit (proven by the next test)
            CompletableFuture<HttpResponse<byte[]>> asyncFuture = client.sendAsync(overRequest, HttpResponse.BodyHandlers.ofByteArray());
            ExecutionException asyncThrown = assertThrows(ExecutionException.class, () -> asyncFuture.get(REQUEST_TIMEOUT_MS, TimeUnit.MILLISECONDS));
            assertTrue(asyncThrown.getCause() instanceof IOException, asyncThrown.getCause().toString());
            assertTrue(asyncThrown.getCause().getMessage() != null && asyncThrown.getCause().getMessage().contains("maximum allowed size"), asyncThrown.getCause().getMessage());
        }
        finally {
            client.shutdownNow();
        }
    }

    // TESTS — redirects
    @Test
    public void testRedirectPolicies() throws Exception {
        this.plainServer = startPlainServer(new PlainHandler() {
            @Override
            public void handle(
                HttpExchange exchange
            ) throws IOException {
                String path = exchange.getRequestURI().getPath();
                if ("/redirect".equals(path)) {
                    exchange.getResponseHeaders().add("Location", "/target");
                    exchange.sendResponseHeaders(302, -1);
                    exchange.close();
                    return;
                }

                byte[] payload = "landed".getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, payload.length);
                OutputStream body = exchange.getResponseBody();
                body.write(payload);
                body.flush();
                exchange.close();
            }
        });

        int port = this.plainServer.getAddress().getPort();
        URI redirectUri = URI.create("http://127.0.0.1:" + port + "/redirect");
        HttpRequest request = HttpRequest.newBuilder(redirectUri).GET().build();

        OkHttpHttpClientImpl neverClient = newClient(OkHttpHttpClientConfig.builder()
            .sslContext(SSLContext.getDefault())
            .tlsVersion(TLS_1_2)
            .redirectPolicy(HttpClient.Redirect.NEVER)
            .build());
        try {
            assertEquals(302, neverClient.send(request, HttpResponse.BodyHandlers.ofString()).statusCode());
        }
        finally {
            neverClient.shutdownNow();
        }

        OkHttpHttpClientImpl normalClient = newClient(OkHttpHttpClientConfig.builder()
            .sslContext(SSLContext.getDefault())
            .tlsVersion(TLS_1_2)
            .redirectPolicy(HttpClient.Redirect.NORMAL)
            .build());
        try {
            HttpResponse<String> response = normalClient.send(request, HttpResponse.BodyHandlers.ofString());
            assertEquals(200, response.statusCode());
            assertEquals("landed", response.body());
        }
        finally {
            normalClient.shutdownNow();
        }

        OkHttpHttpClientImpl alwaysClient = newClient(OkHttpHttpClientConfig.builder()
            .sslContext(SSLContext.getDefault())
            .tlsVersion(TLS_1_2)
            .redirectPolicy(HttpClient.Redirect.ALWAYS)
            .build());
        try {
            HttpResponse<String> response = alwaysClient.send(request, HttpResponse.BodyHandlers.ofString());
            assertEquals(200, response.statusCode());
            assertEquals("landed", response.body());
        }
        finally {
            alwaysClient.shutdownNow();
        }
    }

    // TESTS — timeouts
    @Test
    public void testReadAndCallTimeoutsFireOnHangingServer() throws Exception {
        this.plainServer = startPlainServer(new SlowHandler());

        OkHttpHttpClientImpl readTimeoutClient = newClient(OkHttpHttpClientConfig.builder()
            .sslContext(SSLContext.getDefault())
            .tlsVersion(TLS_1_2)
            .readTimeoutMillis(400L)
            .build());
        try {
            int port = this.plainServer.getAddress().getPort();
            HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/slow")).GET().build();

            long started = System.nanoTime();
            IOException thrown = assertThrows(IOException.class, () -> readTimeoutClient.send(request, HttpResponse.BodyHandlers.ofString()));
            long elapsedMillis = (System.nanoTime() - started) / 1000000L;
            assertTrue(messageChainContains("timeout", thrown), "expected a timeout-typed failure, got: " + thrown);
            assertTrue(elapsedMillis < 10000L, "read timeout did not fire promptly [" + elapsedMillis + " ms].");
        }
        finally {
            readTimeoutClient.shutdownNow();
        }

        OkHttpHttpClientImpl callTimeoutClient = newClient(OkHttpHttpClientConfig.builder()
            .sslContext(SSLContext.getDefault())
            .tlsVersion(TLS_1_2)
            .callTimeoutMillis(400L)
            .build());
        try {
            int port = this.plainServer.getAddress().getPort();
            HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/slow")).GET().build();

            CompletableFuture<HttpResponse<String>> future = callTimeoutClient.sendAsync(request, HttpResponse.BodyHandlers.ofString());
            ExecutionException thrown = assertThrows(ExecutionException.class, () -> future.get(REQUEST_TIMEOUT_MS, TimeUnit.MILLISECONDS));
            assertTrue(thrown.getCause() instanceof IOException, thrown.getCause().toString());
            assertTrue(messageChainContains("timeout", thrown.getCause()), "expected a timeout-typed failure, got: " + thrown.getCause());
        }
        finally {
            callTimeoutClient.shutdownNow();
        }
    }

    @Test
    public void testPerRequestTimeoutWinsWhenShorter() throws Exception {
        this.plainServer = startPlainServer(new SlowHandler());

        // client-level timeouts are generous; the per-request timeout must
        // still fire first
        OkHttpHttpClientImpl client = newClient(OkHttpHttpClientConfig.builder()
            .sslContext(SSLContext.getDefault())
            .tlsVersion(TLS_1_2)
            .callTimeoutMillis(60000L)
            .build());
        try {
            int port = this.plainServer.getAddress().getPort();
            HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/slow"))
                .timeout(Duration.ofMillis(400L))
                .GET()
                .build();

            long started = System.nanoTime();
            CompletableFuture<HttpResponse<String>> future = client.sendAsync(request, HttpResponse.BodyHandlers.ofString());
            ExecutionException thrown = assertThrows(ExecutionException.class, () -> future.get(REQUEST_TIMEOUT_MS, TimeUnit.MILLISECONDS));
            long elapsedMillis = (System.nanoTime() - started) / 1000000L;
            assertTrue(thrown.getCause() instanceof IOException, thrown.getCause().toString());
            assertTrue(elapsedMillis < 10000L, "per-request timeout did not win [" + elapsedMillis + " ms].");
        }
        finally {
            client.shutdownNow();
        }
    }

    // TESTS — bounded async admission (all four permit-release paths)
    @Test
    public void testAdmissionSaturationFailsFastWarnsAndReleasesPermits() throws Exception {
        final AtomicReference<LogEvent<?>> captured = new AtomicReference<>();
        CaptureInterceptor interceptor = new CaptureInterceptor(captured);
        LogOutputModule.getInstance().registerLogInterceptor(interceptor);

        // maxRequests=2 permits, asyncPoolSize=1 thread: one hanging
        // exchange occupies the thread, a second queued hop task holds the
        // second permit, so a third sendAsync must be rejected pre-send
        OkHttpHttpClientImpl client = newClient(OkHttpHttpClientConfig.builder()
            .sslContext(SSLContext.getDefault())
            .tlsVersion(TLS_1_2)
            .maxRequests(2)
            .maxRequestsPerHost(2)
            .asyncPoolSize(1)
            .build());
        try {
            int port = startAdmissionServer().getAddress().getPort();
            HttpRequest hangRequest = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/hang")).GET().build();
            HttpRequest okRequest = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/ok")).GET().build();

            CompletableFuture<HttpResponse<String>> hanging = client.sendAsync(hangRequest, HttpResponse.BodyHandlers.ofString());
            CompletableFuture<HttpResponse<String>> queued = client.sendAsync(okRequest, HttpResponse.BodyHandlers.ofString());

            // give both admitted calls a moment to take their permits
            Thread.sleep(300L);

            CompletableFuture<HttpResponse<String>> rejected = client.sendAsync(okRequest, HttpResponse.BodyHandlers.ofString());
            ExecutionException saturation = assertThrows(ExecutionException.class, () -> rejected.get(REQUEST_TIMEOUT_MS, TimeUnit.MILLISECONDS));
            assertTrue(saturation.getCause() instanceof HttpClientAdmissionSaturatedException, saturation.getCause().toString());
            assertEquals("HTTP client async admission is saturated.", saturation.getCause().getMessage());
            assertTrue(saturation.getCause().getCause() instanceof java.util.concurrent.RejectedExecutionException, "expected RejectedExecutionException cause.");

            // the saturation rejection emitted a rate-limited WARNING
            assertTrue(captured.get() != null, "no WARNING log event was captured for the admission rejection.");
            assertEquals(LogStatus.WARNING, captured.get().getLogStatus());
            assertTrue(captured.get().getMessage() != null && captured.get().getMessage().contains("async admission is saturated"), captured.get().getMessage());

            // path (b): cancel the queued call BEFORE its hop task reaches
            // enqueue — the permit must be released without enqueueing
            queued.cancel(true);
            assertTrue(queued.isCancelled());

            // release the hanging exchange; permits drain back
            this.slowHandlerRelease.countDown();
            assertEquals("hang-done", hanging.get(REQUEST_TIMEOUT_MS, TimeUnit.MILLISECONDS).body());

            // path (d): the cancelled queued call never enqueued — its
            // future stays cancelled — and a fresh call is admitted
            CompletableFuture<HttpResponse<String>> afterRelease = client.sendAsync(okRequest, HttpResponse.BodyHandlers.ofString());
            assertEquals("ok", afterRelease.get(REQUEST_TIMEOUT_MS, TimeUnit.MILLISECONDS).body());
        }
        finally {
            LogOutputModule.getInstance().unregisterLogInterceptor(interceptor);
            client.shutdownNow();
        }
    }

    // LIVE INTROSPECTION — fetchAdmissionStats reports the configured cap,
    // the acquired-but-unreleased permit count (running + queued hop
    // tasks), the cumulative rejection counter and the dispatcher pool
    // readings; drained permits return IN_FLIGHT to zero
    @Test
    public void testFetchAdmissionStatsReportsLiveCounters() throws Exception {
        OkHttpHttpClientImpl client = newClient(OkHttpHttpClientConfig.builder()
            .sslContext(SSLContext.getDefault())
            .tlsVersion(TLS_1_2)
            .maxRequests(2)
            .maxRequestsPerHost(2)
            .asyncPoolSize(1)
            .build());
        try {
            OkHttpAdmissionStats idle = client.fetchAdmissionStats();
            assertEquals(2, idle.MAX_REQUESTS);
            assertEquals(0, idle.IN_FLIGHT_REQUESTS);
            assertEquals(0L, idle.REJECTED_REQUESTS);
            assertEquals(1, idle.ASYNC_POOL_SIZE);

            int port = startAdmissionServer().getAddress().getPort();
            HttpRequest hangRequest = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/hang")).GET().build();
            HttpRequest okRequest = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/ok")).GET().build();

            CompletableFuture<HttpResponse<String>> hanging = client.sendAsync(hangRequest, HttpResponse.BodyHandlers.ofString());
            CompletableFuture<HttpResponse<String>> queued = client.sendAsync(okRequest, HttpResponse.BodyHandlers.ofString());

            Thread.sleep(300L);

            CompletableFuture<HttpResponse<String>> rejected = client.sendAsync(okRequest, HttpResponse.BodyHandlers.ofString());
            assertThrows(ExecutionException.class, () -> rejected.get(REQUEST_TIMEOUT_MS, TimeUnit.MILLISECONDS));

            OkHttpAdmissionStats saturated = client.fetchAdmissionStats();
            assertEquals(2, saturated.IN_FLIGHT_REQUESTS, "both acquired permits must count as in-flight");
            assertEquals(1L, saturated.REJECTED_REQUESTS);

            this.slowHandlerRelease.countDown();
            assertEquals("hang-done", hanging.get(REQUEST_TIMEOUT_MS, TimeUnit.MILLISECONDS).body());
            assertEquals("ok", queued.get(REQUEST_TIMEOUT_MS, TimeUnit.MILLISECONDS).body());

            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10L);
            while (System.nanoTime() < deadline) {
                if (client.fetchAdmissionStats().IN_FLIGHT_REQUESTS == 0)
                    break;

                Thread.sleep(50L);
            }

            OkHttpAdmissionStats drained = client.fetchAdmissionStats();
            assertEquals(0, drained.IN_FLIGHT_REQUESTS, "released permits must return the in-flight count to zero");
            assertEquals(1L, drained.REJECTED_REQUESTS, "the rejection counter is cumulative, not reset on drain");
        }
        finally {
            client.shutdownNow();
        }
    }

    @Test
    public void testAdmissionPermitReleasedOnNewCallFailure() throws Exception {
        OkHttpHttpClientImpl client = newClient(OkHttpHttpClientConfig.builder()
            .sslContext(SSLContext.getDefault())
            .tlsVersion(TLS_1_2)
            .maxRequests(1)
            .maxRequestsPerHost(1)
            .asyncPoolSize(2)
            .maxRequestBodyBytes(64L)
            .build());
        try {
            int port = startFastServer().getAddress().getPort();
            URI uri = URI.create("http://127.0.0.1:" + port + "/echo");

            // path (a) IOException leg: the capped request drain fails
            // inside newCall on the hop task — permit must be released
            HttpRequest oversized = HttpRequest.newBuilder(uri)
                .POST(HttpRequest.BodyPublishers.ofByteArray(new byte[128]))
                .build();
            CompletableFuture<HttpResponse<byte[]>> failed = client.sendAsync(oversized, HttpResponse.BodyHandlers.ofByteArray());
            ExecutionException drained = assertThrows(ExecutionException.class, () -> failed.get(REQUEST_TIMEOUT_MS, TimeUnit.MILLISECONDS));
            assertTrue(drained.getCause() instanceof IOException, drained.getCause().toString());
            assertTrue(drained.getCause().getMessage() != null && drained.getCause().getMessage().contains("maximum allowed size"), drained.getCause().getMessage());

            // a subsequent sendAsync is admitted — the permit was not leaked
            HttpRequest okRequest = HttpRequest.newBuilder(uri).GET().build();
            CompletableFuture<HttpResponse<String>> admitted = client.sendAsync(okRequest, HttpResponse.BodyHandlers.ofString());
            assertEquals(200, admitted.get(REQUEST_TIMEOUT_MS, TimeUnit.MILLISECONDS).statusCode());
        }
        finally {
            client.shutdownNow();
        }
    }

    @Test
    public void testAdmissionPermitReleasedOnUncheckedNewCallFailure() throws Exception {
        OkHttpHttpClientImpl client = newClient(OkHttpHttpClientConfig.builder()
            .sslContext(SSLContext.getDefault())
            .tlsVersion(TLS_1_2)
            .maxRequests(1)
            .maxRequestsPerHost(1)
            .asyncPoolSize(2)
            .build());
        try {
            int port = startFastServer().getAddress().getPort();
            URI uri = URI.create("http://127.0.0.1:" + port + "/echo");

            // path (a) UNCHECKED leg: a BodyPublisher whose subscribe()
            // throws RuntimeException makes newCall fail with an unchecked
            // type — catch (Throwable) must still release the permit and
            // complete the future with the throwable AS-IS
            HttpRequest.BodyPublisher explodingPublisher = new HttpRequest.BodyPublisher() {
                @Override
                public long contentLength() {
                    return 4L;
                }

                @Override
                public void subscribe(
                    Flow.Subscriber<? super ByteBuffer> subscriber
                ) {
                    throw new IllegalStateException("simulated publisher failure.");
                }
            };

            HttpRequest badRequest = HttpRequest.newBuilder(uri)
                .POST(explodingPublisher)
                .build();
            CompletableFuture<HttpResponse<byte[]>> failed = client.sendAsync(badRequest, HttpResponse.BodyHandlers.ofByteArray());
            ExecutionException unchecked = assertThrows(ExecutionException.class, () -> failed.get(REQUEST_TIMEOUT_MS, TimeUnit.MILLISECONDS));
            assertTrue(unchecked.getCause() instanceof IllegalStateException, unchecked.getCause().toString());
            assertEquals("simulated publisher failure.", unchecked.getCause().getMessage());

            // permit released: a subsequent sendAsync is admitted
            HttpRequest okRequest = HttpRequest.newBuilder(uri).GET().build();
            CompletableFuture<HttpResponse<String>> admitted = client.sendAsync(okRequest, HttpResponse.BodyHandlers.ofString());
            assertEquals(200, admitted.get(REQUEST_TIMEOUT_MS, TimeUnit.MILLISECONDS).statusCode());
        }
        finally {
            client.shutdownNow();
        }
    }

    @Test
    public void testAdmissionPermitReleasedOnTimeoutAndCancel() throws Exception {
        this.plainServer = startMixedServer();

        OkHttpHttpClientImpl client = newClient(OkHttpHttpClientConfig.builder()
            .sslContext(SSLContext.getDefault())
            .tlsVersion(TLS_1_2)
            .maxRequests(1)
            .maxRequestsPerHost(1)
            .asyncPoolSize(2)
            .callTimeoutMillis(400L)
            .build());
        try {
            int port = this.plainServer.getAddress().getPort();
            HttpRequest slowRequest = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/slow")).GET().build();
            HttpRequest okRequest = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/ok")).GET().build();

            // path (d): the exchange times out inside the OkHttp callback —
            // onFailure releases the permit; a follow-up call is admitted
            // (it fails with the same timeout, NOT with admission saturation)
            CompletableFuture<HttpResponse<String>> timedOut = client.sendAsync(slowRequest, HttpResponse.BodyHandlers.ofString());
            ExecutionException timeout = assertThrows(ExecutionException.class, () -> timedOut.get(REQUEST_TIMEOUT_MS, TimeUnit.MILLISECONDS));
            assertTrue(timeout.getCause() instanceof IOException, timeout.getCause().toString());

            CompletableFuture<HttpResponse<String>> afterTimeout = client.sendAsync(slowRequest, HttpResponse.BodyHandlers.ofString());
            ExecutionException secondTimeout = assertThrows(ExecutionException.class, () -> afterTimeout.get(REQUEST_TIMEOUT_MS, TimeUnit.MILLISECONDS));
            assertFalse(secondTimeout.getCause() instanceof HttpClientAdmissionSaturatedException,
                "permit leaked after timeout: " + secondTimeout.getCause());

            // and a fast call completes successfully — the permit is
            // genuinely back in the admission pool
            CompletableFuture<HttpResponse<String>> fastProbe = client.sendAsync(okRequest, HttpResponse.BodyHandlers.ofString());
            assertEquals("ok", fastProbe.get(REQUEST_TIMEOUT_MS, TimeUnit.MILLISECONDS).body());

            // path (d) cancel mid-flight: cancel() drives call.cancel() ->
            // onFailure -> permit release; poll a fast endpoint until a
            // call is admitted again (rejected futures complete instantly)
            OkHttpHttpClientImpl cancelClient = newClient(OkHttpHttpClientConfig.builder()
                .sslContext(SSLContext.getDefault())
                .tlsVersion(TLS_1_2)
                .maxRequests(1)
                .maxRequestsPerHost(1)
                .asyncPoolSize(2)
                .build());
            try {
                CompletableFuture<HttpResponse<String>> cancelled = cancelClient.sendAsync(slowRequest, HttpResponse.BodyHandlers.ofString());
                Thread.sleep(300L);
                cancelled.cancel(true);
                assertTrue(cancelled.isCancelled());

                assertTrue(awaitAdmission(cancelClient, okRequest), "permit was not released after mid-flight cancel.");
            }
            finally {
                cancelClient.shutdownNow();
            }
        }
        finally {
            client.shutdownNow();
        }
    }

    // TESTS — Accept-Encoding parity
    @Test
    public void testAcceptEncodingIdentityInjectedAndCallerValuePassesThrough() throws Exception {
        final AtomicReference<String> observedDefault = new AtomicReference<>();
        final AtomicReference<String> observedCaller = new AtomicReference<>();
        this.plainServer = startPlainServer(new PlainHandler() {
            @Override
            public void handle(
                HttpExchange exchange
            ) throws IOException {
                String acceptEncoding = exchange.getRequestHeaders().getFirst("Accept-Encoding");
                String path = exchange.getRequestURI().getPath();
                if ("/default".equals(path))
                    observedDefault.set(acceptEncoding);
                else
                    observedCaller.set(acceptEncoding);

                exchange.sendResponseHeaders(200, -1);
                exchange.close();
            }
        });

        OkHttpHttpClientImpl client = newClient(OkHttpHttpClientConfig.builder()
            .sslContext(SSLContext.getDefault())
            .tlsVersion(TLS_1_2)
            .build());
        try {
            int port = this.plainServer.getAddress().getPort();

            HttpRequest defaultRequest = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/default")).GET().build();
            client.send(defaultRequest, HttpResponse.BodyHandlers.discarding());
            assertEquals("identity", observedDefault.get());

            HttpRequest gzipRequest = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/gzip"))
                .header("Accept-Encoding", "gzip")
                .GET()
                .build();
            client.send(gzipRequest, HttpResponse.BodyHandlers.discarding());
            assertEquals("gzip", observedCaller.get());
        }
        finally {
            client.shutdownNow();
        }
    }

    // TESTS — lifecycle
    @Test
    public void testShutdownFailsFastAndTerminates() throws Exception {
        OkHttpHttpClientImpl client = newClient(OkHttpHttpClientConfig.builder()
            .sslContext(SSLContext.getDefault())
            .tlsVersion(TLS_1_2)
            .build());

        int port = startFastServer().getAddress().getPort();
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/echo")).GET().build();

        // warm the client so shutdown has real state to drain
        assertEquals(200, client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode());

        client.shutdown();

        IOException syncThrown = assertThrows(IOException.class, () -> client.send(request, HttpResponse.BodyHandlers.ofString()));
        assertEquals("closed", syncThrown.getMessage());

        CompletableFuture<HttpResponse<String>> asyncFuture = client.sendAsync(request, HttpResponse.BodyHandlers.ofString());
        ExecutionException asyncThrown = assertThrows(ExecutionException.class, () -> asyncFuture.get(REQUEST_TIMEOUT_MS, TimeUnit.MILLISECONDS));
        assertTrue(asyncThrown.getCause() instanceof IOException, asyncThrown.getCause().toString());

        assertTrue(client.awaitTermination(Duration.ofSeconds(10L)), "executor did not terminate within 10 s.");
        assertTrue(client.isTerminated());
    }

    // TESTS — prod-audit regressions
    // C-1 + M-2: an undeclared-length publisher that stops SILENTLY after
    // cancel (never signals onComplete/onError — the JDK ofInputStream /
    // ofFile / ofIterable / custom shape) must not park the drain latch:
    // the cap breach itself releases await() so send/sendAsync fail fast
    // instead of hanging forever and exhausting the bounded async pool.
    // The cap is also checked BEFORE the chunk is copied into the drain
    // buffer, so an oversized chunk is never fully buffered.
    @Test
    public void testRequestBodyCapFailsFastForSilentMultiChunkPublisher() throws Exception {
        long capBytes = 4096L;
        int chunkBytes = 1024;
        int chunkCount = 64; // far beyond the cap — the breach hits at chunk 5

        // undeclared-length publisher that goes silent once cancelled:
        // delivers fixed chunks synchronously inside request() and simply
        // stops after subscription.cancel() with no terminal signal
        HttpRequest.BodyPublisher silentPublisher = new HttpRequest.BodyPublisher() {
            @Override
            public long contentLength() {
                return -1L;
            }

            @Override
            public void subscribe(
                Flow.Subscriber<? super ByteBuffer> subscriber
            ) {
                // cancelled is PER-SUBSCRIPTION state: each subscribe() must
                // deliver a fresh stream that goes silent only after ITS
                // subscription is cancelled (a publisher-level flag would
                // poison every later send with a pre-cancelled subscription
                // that never signals, hanging the drain latch forever)
                subscriber.onSubscribe(new Flow.Subscription() {
                    private volatile boolean cancelled;

                    @Override
                    public void request(
                        long n
                    ) {
                        byte[] chunk = new byte[chunkBytes];
                        for (int i = 0; i < chunkCount && !cancelled; i++) {
                            subscriber.onNext(ByteBuffer.wrap(chunk));
                            if (cancelled)
                                return;
                        }
                        // never calls onComplete/onError — silent stop
                    }

                    @Override
                    public void cancel() {
                        cancelled = true;
                    }
                });
            }
        };

        OkHttpHttpClientImpl client = newClient(OkHttpHttpClientConfig.builder()
            .sslContext(SSLContext.getDefault())
            .tlsVersion(TLS_1_2)
            .maxRequestBodyBytes(capBytes)
            .asyncPoolSize(2)
            .build());
        try {
            // no server needed: the capped drain fails inside newCall
            // before any network I/O
            HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:1/upload"))
                .POST(silentPublisher)
                .build();

            long started = System.nanoTime();
            IOException thrown = assertThrows(IOException.class,
                () -> client.send(request, HttpResponse.BodyHandlers.ofByteArray()));
            long elapsedMillis = (System.nanoTime() - started) / 1000000L;
            assertTrue(thrown.getMessage() != null && thrown.getMessage().contains("maximum allowed size"), thrown.getMessage());
            assertTrue(elapsedMillis < REQUEST_TIMEOUT_MS, "cap breach did not fail fast [" + elapsedMillis + " ms].");

            // async leg: pre-fix this parked an asyncPool thread in
            // await() forever; the future must now complete exceptionally
            CompletableFuture<HttpResponse<byte[]>> asyncFuture = client.sendAsync(request, HttpResponse.BodyHandlers.ofByteArray());
            ExecutionException asyncThrown = assertThrows(ExecutionException.class,
                () -> asyncFuture.get(REQUEST_TIMEOUT_MS, TimeUnit.MILLISECONDS));
            assertTrue(asyncThrown.getCause() instanceof IOException, asyncThrown.getCause().toString());
            assertTrue(asyncThrown.getCause().getMessage() != null && asyncThrown.getCause().getMessage().contains("maximum allowed size"), asyncThrown.getCause().getMessage());
        }
        finally {
            client.shutdownNow();
        }
    }

    // C-1/M-2 single-chunk leg: one undeclared-length chunk far beyond the
    // cap is rejected BEFORE it is copied into the drain buffer — the send
    // fails fast and heap stays bounded by maxRequestBodyBytes
    @Test
    public void testRequestBodyCapRejectsSingleOversizedChunk() throws Exception {
        long capBytes = 1024L;
        byte[] oversizedChunk = new byte[(int) capBytes * 64]; // 64 KiB vs 1 KiB cap

        HttpRequest.BodyPublisher singleChunkPublisher = new HttpRequest.BodyPublisher() {
            private volatile boolean cancelled;

            @Override
            public long contentLength() {
                return -1L;
            }

            @Override
            public void subscribe(
                Flow.Subscriber<? super ByteBuffer> subscriber
            ) {
                subscriber.onSubscribe(new Flow.Subscription() {
                    @Override
                    public void request(
                        long n
                    ) {
                        if (cancelled)
                            return;

                        subscriber.onNext(ByteBuffer.wrap(oversizedChunk));
                        // silent stop after cancel — no onComplete/onError
                    }

                    @Override
                    public void cancel() {
                        cancelled = true;
                    }
                });
            }
        };

        OkHttpHttpClientImpl client = newClient(OkHttpHttpClientConfig.builder()
            .sslContext(SSLContext.getDefault())
            .tlsVersion(TLS_1_2)
            .maxRequestBodyBytes(capBytes)
            .build());
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:1/upload"))
                .POST(singleChunkPublisher)
                .build();

            long started = System.nanoTime();
            IOException thrown = assertThrows(IOException.class,
                () -> client.send(request, HttpResponse.BodyHandlers.ofByteArray()));
            long elapsedMillis = (System.nanoTime() - started) / 1000000L;
            assertTrue(thrown.getMessage() != null && thrown.getMessage().contains("maximum allowed size"), thrown.getMessage());
            assertTrue(elapsedMillis < REQUEST_TIMEOUT_MS, "oversized chunk did not fail fast [" + elapsedMillis + " ms].");
        }
        finally {
            client.shutdownNow();
        }
    }

    // M-1: shutdownNow() drains the bounded executor queue; every queued
    // sendAsync hop task must complete its future exceptionally (and
    // release its admission permit) instead of leaving callers hanging.
    // A blocker task occupies the single dispatcher thread so both hop
    // tasks are guaranteed to still be QUEUED when shutdownNow runs —
    // no server is needed because aborted hop tasks never reach newCall.
    @Test
    public void testShutdownNowCompletesQueuedSendAsyncFuturesExceptionally() throws Exception {
        CountDownLatch blockerRelease = new CountDownLatch(1);

        OkHttpHttpClientImpl client = newClient(OkHttpHttpClientConfig.builder()
            .sslContext(SSLContext.getDefault())
            .tlsVersion(TLS_1_2)
            .maxRequests(4)
            .maxRequestsPerHost(4)
            .asyncPoolSize(1)
            .exposeExecutor(true)
            .build());
        try {
            // occupy the only async thread so subsequent hop tasks queue
            assertTrue(client.executor().isPresent());
            client.executor().get().execute(new Runnable() {
                @Override
                public void run() {
                    try {
                        blockerRelease.await();
                    }
                    catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }
            });
            Thread.sleep(300L);

            HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:1/ping")).GET().build();
            CompletableFuture<HttpResponse<String>> first = client.sendAsync(request, HttpResponse.BodyHandlers.ofString());
            CompletableFuture<HttpResponse<String>> second = client.sendAsync(request, HttpResponse.BodyHandlers.ofString());

            // let both admitted hop tasks settle into the executor queue
            Thread.sleep(300L);

            client.shutdownNow();

            // both queued hop tasks were aborted (or failed ensureOpen on
            // the way out) — each future completes exceptionally with
            // IOException("closed") and no caller hangs
            for (CompletableFuture<HttpResponse<String>> future : Arrays.asList(first, second)) {
                ExecutionException thrown = assertThrows(ExecutionException.class,
                    () -> future.get(REQUEST_TIMEOUT_MS, TimeUnit.MILLISECONDS));
                assertTrue(thrown.getCause() instanceof IOException, thrown.getCause().toString());
                assertEquals("closed", thrown.getCause().getMessage());
            }

            blockerRelease.countDown();
            assertTrue(client.awaitTermination(Duration.ofSeconds(10L)), "executor did not terminate within 10 s.");
        }
        finally {
            blockerRelease.countDown();
            client.shutdownNow();
        }
    }

    // M-4: a BodySubscriber that requests one buffer at a time from inside
    // onNext exercises the re-entrant request -> drain path; the replay
    // must be iterative (no recursion depth = chunk count) and deliver
    // every chunk plus onComplete
    @Test
    public void testIncrementalBodySubscriberDrainsAllChunks() throws Exception {
        // ~1.2 MB -> 19 chunks of BODY_CHUNK_SIZE (65536); pre-fix each
        // re-entrant request() nested one drain() frame per chunk
        byte[] payload = new byte[1200123];
        for (int i = 0; i < payload.length; i++)
            payload[i] = (byte) (i % 251);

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

        // demand-exact subscriber: request(1) on subscribe, request(1)
        // re-entrantly inside every onNext
        HttpResponse.BodyHandler<byte[]> incrementalHandler = new HttpResponse.BodyHandler<byte[]>() {
            @Override
            public HttpResponse.BodySubscriber<byte[]> apply(
                HttpResponse.ResponseInfo responseInfo
            ) {
                return new HttpResponse.BodySubscriber<byte[]>() {
                    private final ByteArrayOutputStream collected = new ByteArrayOutputStream();
                    private final CompletableFuture<byte[]> result = new CompletableFuture<>();
                    private Flow.Subscription subscription;

                    @Override
                    public void onSubscribe(
                        Flow.Subscription subscription
                    ) {
                        this.subscription = subscription;
                        subscription.request(1L);
                    }

                    @Override
                    public void onNext(
                        List<ByteBuffer> item
                    ) {
                        for (ByteBuffer buffer : item) {
                            byte[] bytes = new byte[buffer.remaining()];
                            buffer.get(bytes);
                            this.collected.write(bytes, 0, bytes.length);
                        }

                        // re-entrant demand — served by the outer drain
                        // loop, not a nested drain() call
                        this.subscription.request(1L);
                    }

                    @Override
                    public void onError(
                        Throwable throwable
                    ) {
                        this.result.completeExceptionally(throwable);
                    }

                    @Override
                    public void onComplete() {
                        this.result.complete(this.collected.toByteArray());
                    }

                    @Override
                    public CompletionStage<byte[]> getBody() {
                        return this.result;
                    }
                };
            }
        };

        OkHttpHttpClientImpl client = newClient(OkHttpHttpClientConfig.builder()
            .sslContext(SSLContext.getDefault())
            .tlsVersion(TLS_1_2)
            .build());
        try {
            int port = this.plainServer.getAddress().getPort();
            HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/big")).GET().build();

            HttpResponse<byte[]> response = client.send(request, incrementalHandler);
            assertEquals(200, response.statusCode());
            assertArrayEquals(payload, response.body());
        }
        finally {
            client.shutdownNow();
        }
    }

    // HELPERS — private
    private OkHttpHttpClientImpl newClient(
        OkHttpHttpClientConfig config
    ) {
        return new OkHttpHttpClientImpl(config);
    }

    // /slow parks on the release latch; /ok answers immediately — used by
    // the permit-release proofs that need a fast probe endpoint
    private HttpServer startMixedServer() throws IOException {
        this.plainServer = newTestServer();
        this.plainServer.createContext("/slow", new SlowHandler());
        this.plainServer.createContext("/ok", new PlainHandler() {
            @Override
            public void handle(
                HttpExchange exchange
            ) throws IOException {
                byte[] payload = "ok".getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, payload.length);
                OutputStream body = exchange.getResponseBody();
                body.write(payload);
                body.flush();
                exchange.close();
            }
        });
        this.plainServer.start();
        return this.plainServer;
    }

    // polls the fast endpoint until a sendAsync is ADMITTED (completes 200)
    // rather than rejected pre-send; returns false if saturation persists
    private boolean awaitAdmission(
        OkHttpHttpClientImpl client,
        HttpRequest okRequest
    ) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10L);
        while (System.nanoTime() < deadline) {
            try {
                HttpResponse<String> response = client.sendAsync(okRequest, HttpResponse.BodyHandlers.ofString())
                    .get(REQUEST_TIMEOUT_MS, TimeUnit.MILLISECONDS);
                if (response.statusCode() == 200)
                    return true;
            }
            catch (ExecutionException e) {
                if (e.getCause() instanceof HttpClientAdmissionSaturatedException) {
                    Thread.sleep(100L);
                    continue;
                }

                throw e;
            }
        }

        return false;
    }

    private HttpServer startFastServer() throws IOException {
        if (this.plainServer == null) {
            this.plainServer = newTestServer();
            this.plainServer.createContext("/echo", new PlainHandler() {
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
            this.plainServer.start();
        }

        return this.plainServer;
    }

    private HttpServer startAdmissionServer() throws IOException {
        HttpServer server = newTestServer();
        server.createContext("/hang", new SlowHandler());
        server.createContext("/ok", new PlainHandler() {
            @Override
            public void handle(
                HttpExchange exchange
            ) throws IOException {
                byte[] payload = "ok".getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, payload.length);
                OutputStream body = exchange.getResponseBody();
                body.write(payload);
                body.flush();
                exchange.close();
            }
        });
        server.start();
        this.admissionServer = server;
        return server;
    }

    private HttpServer newTestServer() throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        // the default dispatcher can serialize exchanges; tests that need
        // concurrent in-flight requests (aggregate budget, admission)
        // require a real pool — daemon threads so stop(0) is enough
        server.setExecutor(java.util.concurrent.Executors.newCachedThreadPool(new java.util.concurrent.ThreadFactory() {
            @Override
            public Thread newThread(
                Runnable runnable
            ) {
                Thread thread = new Thread(runnable, "okhttp-test-http-server");
                thread.setDaemon(true);
                return thread;
            }
        }));
        return server;
    }

    private HttpServer startPlainServer(
        PlainHandler handler
    ) throws IOException {
        this.plainServer = newTestServer();
        this.plainServer.createContext("/", handler);
        this.plainServer.start();
        return this.plainServer;
    }

    private HttpServer startCountingServer(
        AtomicLong byteCounter,
        int maxChunks
    ) throws IOException {
        this.plainServer = newTestServer();
        this.plainServer.createContext("/big", new PlainHandler() {
            @Override
            public void handle(
                HttpExchange exchange
            ) throws IOException {
                exchange.sendResponseHeaders(200, 0);
                OutputStream body = exchange.getResponseBody();
                byte[] chunk = new byte[32768];
                try {
                    for (int i = 0; i < maxChunks; i++) {
                        body.write(chunk);
                        body.flush();
                        byteCounter.addAndGet(chunk.length);
                        Thread.sleep(2L);
                    }
                }
                catch (IOException | InterruptedException e) {
                    if (e instanceof InterruptedException)
                        Thread.currentThread().interrupt();
                }
                finally {
                    exchange.close();
                }
            }
        });
        this.plainServer.start();
        return this.plainServer;
    }

    private static boolean messageChainContains(
        String needle,
        Throwable throwable
    ) {
        Throwable current = throwable;
        while (current != null) {
            String message = current.getMessage();
            if (message != null && message.toLowerCase().contains(needle.toLowerCase()))
                return true;

            current = current.getCause();
        }

        return false;
    }

    private interface PlainHandler extends HttpHandler {

        void handle(
            HttpExchange exchange
        ) throws IOException;
    }

    // parks every request on the release latch, then answers "hang-done";
    // client timeouts/cancels are what normally end the exchange first
    private final class SlowHandler implements PlainHandler {

        @Override
        public void handle(
            HttpExchange exchange
        ) throws IOException {
            try {
                OkHttpHttpClientImplTest.this.slowHandlerRelease.await(60L, TimeUnit.SECONDS);
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }

            byte[] payload = "hang-done".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, payload.length);
            OutputStream body = exchange.getResponseBody();
            body.write(payload);
            body.flush();
            exchange.close();
        }
    }

    private static final class CaptureInterceptor implements LxLogInterceptorInt {

        private final AtomicReference<LogEvent<?>> captured;

        private CaptureInterceptor(
            AtomicReference<LogEvent<?>> captured
        ) {
            this.captured = captured;
        }

        @Override
        public String getInterceptorId() {
            return "okhttp-admission-capture";
        }

        @Override
        public ProcessingResult<LogEvent<?>> intercept(
            LogEvent<?> event
        ) {
            if (event.getLogStatus() == LogStatus.WARNING
                && event.getMessage() != null
                && event.getMessage().contains("async admission is saturated"))
                this.captured.set(event);

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "event intercepted.", event);
        }
    }
}
