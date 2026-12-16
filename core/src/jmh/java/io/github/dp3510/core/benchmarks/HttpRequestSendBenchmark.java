package io.github.dp3510.core.benchmarks;
// java
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
// mvn
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.TearDown;
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.network.NetworkRequestSenderModule;

// mat-11 (D26): hot path "HTTP send" — one real loopback GET through
// NetworkRequestSenderModule.trySend covering request rebuild, retry
// policy resolution, async send + body buffering under the stall
// timeout, progress-session finalize and the ProcessingResult wrap.
// A com.sun HttpServer on 127.0.0.1 keeps the measurement off the network.
@State(Scope.Benchmark)
public class HttpRequestSendBenchmark {

    private static final byte[] RESPONSE_BODY = "jmh-benchmark-response".getBytes(StandardCharsets.UTF_8);
    private static final long REQUEST_TIMEOUT_MILLIS = 5000L;

    private HttpServer server;
    private NetworkRequestSenderModule sender;
    private HttpRequest request;

    @Setup
    public void setup(
    ) throws IOException {
        this.server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        this.server.createContext("/bench", new HttpHandler() {
            @Override
            public void handle(
                HttpExchange exchange
            ) throws IOException {
                exchange.sendResponseHeaders(200, RESPONSE_BODY.length);
                exchange.getResponseBody().write(RESPONSE_BODY);
                exchange.close();
            }
        });
        this.server.start();

        int port = this.server.getAddress().getPort();
        this.sender = new NetworkRequestSenderModule(HttpClient.newHttpClient(), 1);
        this.request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/bench"))
        .timeout(Duration.ofMillis(REQUEST_TIMEOUT_MILLIS))
        .GET()
        .build();
    }

    @TearDown
    public void tearDown() {
        this.server.stop(0);
    }

    @Benchmark
    public ProcessingResult<HttpResponse<byte[]>> sendGetRequest() {
        return this.sender.trySend(this.request, HttpResponse.BodyHandlers.ofByteArray(), REQUEST_TIMEOUT_MILLIS);
    }
}
