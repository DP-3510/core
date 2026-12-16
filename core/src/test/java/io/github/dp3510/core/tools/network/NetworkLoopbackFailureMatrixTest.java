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
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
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

// mat-09f leg 9f-1 — REAL-LOOPBACK network failure matrix. NET-04 already
// pins the failure taxonomy with stubbed HttpClient subclasses
// (NetworkRequestFailureClassificationTest, 25 cases); this suite is the
// real-socket complement: the production java.net.http stack inside
// NetworkRequestSenderModule must produce the same NetworkRequestStage
// tags end-to-end. Loopback only — com.sun.net.httpserver (JDK
// jdk.httpserver module, no new dependency) bound to 127.0.0.1 ephemeral
// ports, plus one raw ServerSocket for the mid-body close leg; the only
// non-loopback name is the RFC 2606 *.invalid DNS leg which must fail
// fast. The TLS leg is DEFERRED: no test keystore exists under
// core/src/test/resources, so real-TLS stays covered at stub level
// (SSLException injection in NetworkRequestFailureClassificationTest).
// Every send is bounded: maxAttempts=1, explicit timeout argument, and
// generous elapsed-time upper bounds — nothing here can hang CI.
@Tag("integration")
public class NetworkLoopbackFailureMatrixTest {

    // VARIABLES
    private static final long SEND_TIMEOUT_MS = 10000L;
    private static final long HANG_TIMEOUT_MS = 1500L;
    private static final long ELAPSED_BOUND_MS = 30000L;
    private static final String DNS_HOST = "mat09f-unresolvable.invalid";

    private LxProgressControllerInt originalProgressController;
    private HttpServer hangServer;
    private final CountDownLatch hangRelease = new CountDownLatch(1);
    private ServerSocket midBodyServerSocket;
    private Thread midBodyServerThread;

    // CONSTRUCTORS
    public NetworkLoopbackFailureMatrixTest(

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
        byte[] payload = "loopback-ok-body".getBytes(StandardCharsets.UTF_8);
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

    // leg (a) — nothing listens on the port: the real connect path must
    // surface ConnectException classified at the [connect] stage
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

    // leg (b) — RFC 2606 reserved TLD through the REAL java.net.http
    // stack. CHARACTERIZATION FINDING: the async send path resolves
    // hosts inside the selector manager, so an unresolvable name
    // surfaces as ConnectException caused by
    // java.nio.channels.UnresolvedAddressException — classified [connect],
    // NOT [dns-resolve]. The [dns-resolve] stage stays reachable only
    // through stubbed UnknownHostException injection
    // (NetworkRequestFailureClassificationTest); whether inferStage
    // should also map UnresolvedAddressException to DNS_RESOLVE is a
    // production-taxonomy decision flagged for the hardening backlog.
    // The environment assumption is verified first so a
    // wildcard-resolving resolver skips the leg instead of failing
    // spuriously.
    @Test
    public void testUnresolvableHostSurfacesConnectStageOverRealHttpStack() throws Exception {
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
        assertTrue(message.contains("[connect]"), message);
        assertTrue(message.contains("ConnectException"), message);
        assertTrue(sendResult.getStackTrace() != null && sendResult.getStackTrace().contains("UnresolvedAddressException"),
        "the real DNS failure must surface as ConnectException caused by UnresolvedAddressException: " + sendResult.getStackTrace());
        assertTrue(elapsedMillis < ELAPSED_BOUND_MS, "DNS failure must stay bounded, took [" + elapsedMillis + " ms.");
    }

    // leg (c) — the server accepts the request then never answers: the
    // sender timeout must produce the [timeout] stage within the
    // configured bound (request timeout + future.get bound the whole
    // exchange; elapsed is asserted against a generous ceiling, never
    // used as synchronization)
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

    // leg (d) — the peer sends response headers plus a partial body then
    // closes the connection mid-body (declared Content-Length is never
    // satisfied): the stream read inside HttpResponseBodyReaderModule
    // must fail and surface at the [body-read] stage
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
    // real client + single attempt + no retry delay: every leg observes
    // exactly one real exchange, no retry multiplication
    private NetworkRequestSenderModule newSender(

    ) {
        return new NetworkRequestSenderModule(HttpClient.newHttpClient(), 1, 0L);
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
                    NetworkLoopbackFailureMatrixTest.this.hangRelease.await(60L, TimeUnit.SECONDS);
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
    // partial body, then closes (FIN) — the client-side body stream hits
    // a premature EOF inside the body-reader window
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
                        // client body stream must fail on premature EOF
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
