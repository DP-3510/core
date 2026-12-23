package io.github.dp3510.core.tools.network;
// java
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.net.UnknownHostException;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.SSLContext;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.fault.ModuleFaultSupport;
import io.github.dp3510.core.fault.modules.RecordingProgressController;
import io.github.dp3510.core.interfaces.progress.LxProgressControllerInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// s5 — REAL-LOOPBACK failure matrix through the OkHttp adapter.
// NetworkLoopbackFailureMatrixTest proves the taxonomy on the JDK
// java.net.http stack; this suite is the parity proof for
// OkHttpHttpClientImpl: the same loopback fixtures must produce the same
// NetworkRequestStage tags end-to-end through NetworkRequestSenderModule.
// Loopback only — com.sun.net.httpserver bound to 127.0.0.1 ephemeral
// ports, plus one raw ServerSocket for the mid-body close leg; the only
// non-loopback name is the RFC 2606 *.invalid DNS leg which must fail
// fast. The TLS leg stays deferred exactly like the JDK matrix (no test
// keystore under core/src/test/resources). Every send is bounded:
// maxAttempts=1, explicit timeout argument, generous elapsed ceilings.
// The key parity leg is mid-body close: the adapter materializes the body
// inside onResponse, so the premature EOF must surface as
// HttpResponseBodyReadException -> [body-read], never [unknown].
@Tag("integration")
public class NetworkOkHttpLoopbackFailureMatrixTest {

    // VARIABLES
    private static final long SEND_TIMEOUT_MS = 10000L;
    private static final long HANG_TIMEOUT_MS = 1500L;
    private static final long ELAPSED_BOUND_MS = 30000L;
    private static final String DNS_HOST = "mat09f-unresolvable.invalid";
    private static final String TLS_1_3 = "TLSv1.3";

    private LxProgressControllerInt originalProgressController;
    private OkHttpHttpClientImpl httpClient;
    private HttpServer hangServer;
    private final CountDownLatch hangRelease = new CountDownLatch(1);
    private ServerSocket midBodyServerSocket;
    private Thread midBodyServerThread;

    // CONSTRUCTORS
    public NetworkOkHttpLoopbackFailureMatrixTest(

    ) {
    }

    // LIFECYCLE
    @BeforeEach
    public void installRecordingProgressController() {
        this.originalProgressController = ModuleFaultSupport.captureProgressController();
        ModuleFaultSupport.installProgressController(new RecordingProgressController());
    }

    @AfterEach
    public void restoreRuntimeState() throws Exception {
        // release parked handlers BEFORE stopping servers so no exchange
        // or handler thread can outlive the test
        this.hangRelease.countDown();

        if (this.httpClient != null)
            this.httpClient.shutdownNow();

        if (this.hangServer != null)
            this.hangServer.stop(0);

        if (this.midBodyServerSocket != null)
            this.midBodyServerSocket.close();

        if (this.midBodyServerThread != null)
            this.midBodyServerThread.join(10000L);

        ModuleFaultSupport.restoreProgressController(this.originalProgressController);
    }

    // TESTS
    // positive control — a healthy loopback exchange must succeed so the
    // failure legs below cannot pass vacuously on a broken harness
    @Test
    public void testLoopbackSuccessBaselineReturnsBody() throws Exception {
        byte[] payload = "okhttp-loopback-ok-body".getBytes(StandardCharsets.UTF_8);
        HttpServer server = startOkServer(payload);

        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/ok")).GET().build();
            NetworkRequestSenderModule sender = newSender();

            ProcessingResult<HttpResponse<InputStream>> sendResult = sender.trySend(request, HttpResponse.BodyHandlers.ofInputStream(), SEND_TIMEOUT_MS);

            assertTrue(sendResult.getSuccess(), sendResult.getMessage());
            assertArrayEquals(payload, sendResult.getData().body().readAllBytes());
        }
        finally {
            server.stop(0);
        }
    }

    // leg (a) — nothing listens on the port: OkHttp surfaces the same
    // ConnectException through onFailure and inferStage must classify it
    // at the [connect] stage
    @Test
    public void testConnectRefusedIsClassifiedAsConnectStage() throws Exception {
        int closedPort = reserveThenReleasePort();
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + closedPort + "/")).GET().build();
        NetworkRequestSenderModule sender = newSender();

        long startNanos = System.nanoTime();
        ProcessingResult<HttpResponse<InputStream>> sendResult = sender.trySend(request, HttpResponse.BodyHandlers.ofInputStream(), SEND_TIMEOUT_MS);
        long elapsedMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);

        assertFalse(sendResult.getSuccess());
        String message = sendResult.getMessage();
        assertTrue(message.contains("[connect]"), message);
        assertTrue(elapsedMillis < ELAPSED_BOUND_MS, "connect-refused must fail fast, took [" + elapsedMillis + "] ms.");
    }

    // leg (b) — RFC 2606 reserved TLD through the REAL OkHttp stack. The
    // environment assumption is verified first so a wildcard-resolving
    // resolver skips the leg instead of failing spuriously; whichever
    // java.net signature OkHttp delivers (UnknownHostException directly or
    // a ConnectException caused by one) must classify [dns-resolve]
    @Test
    public void testUnresolvableHostIsClassifiedAsDnsResolveStageOverRealHttpStack() throws Exception {
        boolean hostResolves = true;

        try {
            InetAddress.getByName(DNS_HOST);
        }
        catch (UnknownHostException e) {
            hostResolves = false;
        }

        Assumptions.assumeTrue(!hostResolves, "the test resolver unexpectedly resolves [" + DNS_HOST + "]; the DNS leg cannot run deterministically.");

        HttpRequest request = HttpRequest.newBuilder(URI.create("http://" + DNS_HOST + "/")).GET().build();
        NetworkRequestSenderModule sender = newSender();

        long startNanos = System.nanoTime();
        ProcessingResult<HttpResponse<InputStream>> sendResult = sender.trySend(request, HttpResponse.BodyHandlers.ofInputStream(), SEND_TIMEOUT_MS);
        long elapsedMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);

        assertFalse(sendResult.getSuccess());
        String message = sendResult.getMessage();
        assertTrue(message.contains("[dns-resolve]"), message);
        assertTrue(elapsedMillis < ELAPSED_BOUND_MS, "DNS failure must stay bounded, took [" + elapsedMillis + " ms.");
    }

    // leg (c) — the server accepts the request then never answers: the
    // sender timeout must produce the [timeout] stage within the
    // configured bound. OkHttp's per-request call timeout surfaces as
    // InterruptedIOException("timeout") through onFailure — the s5
    // isOkHttpTimeoutSignal clause — while the future.get bound is the
    // java.util.concurrent.TimeoutException backstop; either way the tag
    // is [timeout]
    @Test
    public void testHangingServerIsClassifiedAsTimeoutStage() throws Exception {
        this.hangServer = startHangServer();
        int port = this.hangServer.getAddress().getPort();

        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/hang")).GET().build();
        NetworkRequestSenderModule sender = newSender();

        long startNanos = System.nanoTime();
        ProcessingResult<HttpResponse<InputStream>> sendResult = sender.trySend(request, HttpResponse.BodyHandlers.ofInputStream(), HANG_TIMEOUT_MS);
        long elapsedMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);

        assertFalse(sendResult.getSuccess());
        String message = sendResult.getMessage();
        assertTrue(message.contains("[timeout]"), message);
        assertTrue(elapsedMillis < ELAPSED_BOUND_MS, "the hanging exchange must hit the sender timeout, took [" + elapsedMillis + "] ms.");
    }

    // leg (d) — THE KEY PARITY PROOF: the peer sends response headers plus
    // a partial body then closes mid-body. The adapter materializes the
    // body inside onResponse through the capped reader, so the premature
    // EOF must surface as HttpResponseBodyReadException and classify at
    // the [body-read] stage — identical to the JDK streaming path
    @Test
    public void testMidBodyCloseIsClassifiedAsBodyReadStage() throws Exception {
        startMidBodyCloseServer();
        int port = this.midBodyServerSocket.getLocalPort();

        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/")).GET().build();
        NetworkRequestSenderModule sender = newSender();

        ProcessingResult<HttpResponse<InputStream>> sendResult = sender.trySend(request, HttpResponse.BodyHandlers.ofInputStream(), SEND_TIMEOUT_MS);

        assertFalse(sendResult.getSuccess());
        String message = sendResult.getMessage();
        assertTrue(message.contains("[body-read]"), message);
    }

    // HELPERS — private
    // real OkHttp-backed client + single attempt + no retry delay: every
    // leg observes exactly one real exchange, no retry multiplication.
    // retryOnConnectionFailure stays at the builder default (false) so a
    // failed exchange can never be silently retried inside OkHttp and
    // mask the stage under test
    private NetworkRequestSenderModule newSender(

    ) throws Exception {
        if (this.httpClient == null) {
            OkHttpHttpClientConfig config = OkHttpHttpClientConfig.builder()
            .sslContext(SSLContext.getDefault())
            .tlsVersion(TLS_1_3)
            .build();
            this.httpClient = new OkHttpHttpClientImpl(config);
        }

        return new NetworkRequestSenderModule(this.httpClient, 1, 0L);
    }

    private HttpServer startOkServer(
        byte[] payload
    ) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0);
        server.createContext("/ok", new HttpHandler() {
            @Override
            public void handle(
                HttpExchange exchange
            ) throws IOException {
                try {
                    exchange.sendResponseHeaders(200, payload.length);
                    OutputStream responseBody = exchange.getResponseBody();
                    responseBody.write(payload);
                    responseBody.flush();
                }
                finally {
                    exchange.close();
                }
            }
        });
        server.start();
        return server;
    }

    private HttpServer startHangServer(

    ) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0);
        server.createContext("/hang", new HttpHandler() {
            @Override
            public void handle(
                HttpExchange exchange
            ) throws IOException {
                try {
                    // park until the test releases the latch; bounded so a
                    // leaked server can never pin the handler thread
                    NetworkOkHttpLoopbackFailureMatrixTest.this.hangRelease.await(60L, TimeUnit.SECONDS);
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                finally {
                    exchange.close();
                }
            }
        });
        server.start();
        return server;
    }

    // binds then immediately releases an ephemeral loopback port — the
    // standard deterministic connect-refused fixture (the tiny re-bind
    // race is accepted practice for loopback failure tests)
    private int reserveThenReleasePort(

    ) throws IOException {
        ServerSocket socket = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"));
        int port = socket.getLocalPort();
        socket.close();
        return port;
    }

    // raw socket peer: answers 200 with a fixed Content-Length, writes a
    // partial body, then closes (FIN) — the client-side body materialization
    // inside the adapter must hit a premature EOF in the body-read window
    private void startMidBodyCloseServer(

    ) throws IOException {
        this.midBodyServerSocket = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"));
        this.midBodyServerSocket.setSoTimeout(15000);

        this.midBodyServerThread = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    Socket socket = midBodyServerSocket.accept();
                    socket.setSoTimeout(15000);

                    try {
                        readHttpRequestHead(socket.getInputStream());

                        OutputStream response = socket.getOutputStream();
                        response.write(("HTTP/1.1 200 OK\r\n"
                        + "Content-Length: 65536\r\n"
                        + "Connection: close\r\n"
                        + "\r\n").getBytes(StandardCharsets.US_ASCII));
                        response.write(new byte[256]);
                        response.flush();
                        // clean close with 65280 bytes still owed — the
                        // client body materialization must fail on
                        // premature EOF
                    }
                    finally {
                        socket.close();
                    }
                }
                catch (Exception e) {
                    // fixture teardown noise only — the client-side
                    // assertion is the contract under test
                }
            }
        });
        this.midBodyServerThread.setDaemon(true);
        this.midBodyServerThread.start();
    }

    private void readHttpRequestHead(
        InputStream input
    ) throws IOException {
        int matched = 0;
        int guard = 0;
        byte[] terminator = {'\r', '\n', '\r', '\n'};

        while (matched < terminator.length && guard < 65536) {
            int value = input.read();

            if (value < 0)
                return;

            guard++;

            if (value == terminator[matched])
                matched++;
            else
                matched = value == '\r' ? 1 : 0;
        }
    }
}
