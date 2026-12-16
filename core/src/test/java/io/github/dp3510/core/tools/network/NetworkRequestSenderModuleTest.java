package io.github.dp3510.core.tools.network;
// java
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.net.Authenticator;
import java.net.CookieHandler;
import java.net.ProxySelector;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSession;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.modules.ClientsModule;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.core.ModuleManagerModule;
import io.github.dp3510.core.interfaces.network.LxNetworkClientInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public class NetworkRequestSenderModuleTest {

    private final ClientsModule originalClientsModule = ModuleManager.getClientsModule();

    @AfterEach
    public void restoreRuntimeState() {
        ModuleManager.setClientsModule(this.originalClientsModule);
    }

    // TESTS
    @Test
    public void testTrySendWithNullRequestReturnsErrorResult() {
        ModuleManager.setClientsModule(new ClientsModule());

        NetworkRequestSenderModule sender = new NetworkRequestSenderModule(HttpClient.newHttpClient());

        ProcessingResult<HttpResponse<String>> sendResult = sender.trySend(null, HttpResponse.BodyHandlers.ofString());

        assertFalse(sendResult.getSuccess());
    }

    @Test
    public void testTrySendWithExplicitTimeoutAndNullRequestReturnsErrorResult() {
        NetworkRequestSenderModule sender = new NetworkRequestSenderModule(HttpClient.newHttpClient());

        ProcessingResult<HttpResponse<String>> sendResult = sender.trySend(null, HttpResponse.BodyHandlers.ofString(), 1000);

        assertFalse(sendResult.getSuccess());
    }

    @Test
    public void testTrySendWithoutClientsModuleReturnsErrorResult() {
        ModuleManager.setClientsModule(null);

        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1/")).GET().build();
        NetworkRequestSenderModule sender = new NetworkRequestSenderModule(HttpClient.newHttpClient());

        ProcessingResult<HttpResponse<String>> sendResult = sender.trySend(request, HttpResponse.BodyHandlers.ofString());

        assertFalse(sendResult.getSuccess());
    }

    @Test
    public void testTrySendWithUnsetRequestsTimeoutReturnsErrorResult() {
        // the no-arg module leaves HTTP_REQUESTS_TIME_OUT_MS at 0
        ModuleManager.setClientsModule(new ClientsModule());

        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1/")).GET().build();
        NetworkRequestSenderModule sender = new NetworkRequestSenderModule(HttpClient.newHttpClient());

        ProcessingResult<HttpResponse<String>> sendResult = sender.trySend(request, HttpResponse.BodyHandlers.ofString());

        assertFalse(sendResult.getSuccess());
    }

    @Test
    public void testFixedRootNetworkClientIsRegisteredAsInterface() {
        LxNetworkClientInt networkClient = ModuleManager.getNetworkClient();

        assertNotNull(networkClient);
        assertTrue(networkClient instanceof NetworkRequestSenderModule);
        assertSame(networkClient, ModuleManager.getNetworkClient());
        assertSame(networkClient, ModuleManager.getModule(LxNetworkClientInt.class));
        assertSame(networkClient, ModuleManager.getAdditionalModules(ModuleManagerModule.NETWORK_REQUEST_SENDER_KEY));
        assertTrue(ModuleManager.existModule(LxNetworkClientInt.class));
        assertTrue(ModuleManager.existAdditionalModules(ModuleManagerModule.NETWORK_REQUEST_SENDER_KEY));
    }

    @Test
    public void testFixedRootNetworkClientRejectsMutation() {
        LxNetworkClientInt networkClient = ModuleManager.getNetworkClient();
        assertNotNull(networkClient);

        assertFalse(ModuleManager.addAdditionalModule(ModuleManagerModule.NETWORK_REQUEST_SENDER_KEY, new Object()));
        assertFalse(ModuleManager.replaceAdditionalModule(ModuleManagerModule.NETWORK_REQUEST_SENDER_KEY, new Object()));
        assertFalse(ModuleManager.removeAdditionalModule(ModuleManagerModule.NETWORK_REQUEST_SENDER_KEY));

        assertFalse(ModuleManager.replaceModule(LxNetworkClientInt.class, new NetworkRequestSenderModule(HttpClient.newHttpClient())));
        assertFalse(ModuleManager.removeModule(LxNetworkClientInt.class));

        assertSame(networkClient, ModuleManager.getNetworkClient());
        assertSame(networkClient, ModuleManager.getAdditionalModules(ModuleManagerModule.NETWORK_REQUEST_SENDER_KEY));
    }

    // fix-05: the response-body size cap (D10) is enforced inside the body-reader
    // thread; exceeding it fails the request at [body-read] and the partial body
    // is discarded — never returned as a truncated success
    @Test
    public void testResponseBodyExceedingConfiguredCapIsRejected() {
        ModuleManager.setClientsModule(new ClientsModule(
            5000, "TLSv1.3", false,
            5000, "TLSv1.3", true,
            5000, "TLSv1.3", false,
            30000, 1024));

        EndlessBodyInputStream bodyStream = new EndlessBodyInputStream();
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1/")).GET().build();
        NetworkRequestSenderModule sender = new NetworkRequestSenderModule(new RespondingHttpClient(bodyStream), 1, 0);

        ProcessingResult<HttpResponse<InputStream>> sendResult = sender.trySend(request, HttpResponse.BodyHandlers.ofInputStream(), 5000);

        assertFalse(sendResult.getSuccess());
        String message = sendResult.getMessage();
        assertTrue(message.contains("[body-read]"), message);
        assertTrue(message.contains("response-body-size-limit"), message);
        assertTrue(message.contains("[1024]"), message);
        assertTrue(message.contains("Local cause"), message);
        assertTrue(bodyStream.isClosed(), "the reader thread must close the body stream on the size-limit path");
    }

    @Test
    public void testResponseBodyWithinConfiguredCapIsBuffered() throws Exception {
        ModuleManager.setClientsModule(new ClientsModule(
            5000, "TLSv1.3", false,
            5000, "TLSv1.3", true,
            5000, "TLSv1.3", false,
            30000, 1024));

        byte[] payload = "hello world".getBytes(StandardCharsets.UTF_8);
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1/")).GET().build();
        NetworkRequestSenderModule sender = new NetworkRequestSenderModule(
            new RespondingHttpClient(new ByteArrayInputStream(payload)), 1, 0);

        ProcessingResult<HttpResponse<InputStream>> sendResult = sender.trySend(request, HttpResponse.BodyHandlers.ofInputStream(), 5000);

        assertTrue(sendResult.getSuccess(), sendResult.getMessage());
        assertArrayEquals(payload, sendResult.getData().body().readAllBytes());
    }

    @Test
    public void testResponseBodyCapDefaultsToOneGiBWhenUnset() throws Exception {
        // the safe default is a named constant: 1 GiB, generous for all realistic responses
        assertEquals(1073741824L, ClientsModule.DEFAULT_HTTP_RESPONSE_MAX_BODY_BYTES);

        // the legacy 10-arg constructor keeps source compatibility and resolves to the default
        ClientsModule legacyModule = new ClientsModule(
            5000, "TLSv1.3", false,
            5000, "TLSv1.3", true,
            5000, "TLSv1.3", false,
            30000);
        assertEquals(ClientsModule.DEFAULT_HTTP_RESPONSE_MAX_BODY_BYTES, legacyModule.HTTP_RESPONSE_MAX_BODY_BYTES);

        // an unset module (cap field 0) falls back to the same default at send time
        ModuleManager.setClientsModule(new ClientsModule());

        byte[] payload = "hello world".getBytes(StandardCharsets.UTF_8);
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1/")).GET().build();
        NetworkRequestSenderModule sender = new NetworkRequestSenderModule(
            new RespondingHttpClient(new ByteArrayInputStream(payload)), 1, 0);

        ProcessingResult<HttpResponse<InputStream>> sendResult = sender.trySend(request, HttpResponse.BodyHandlers.ofInputStream(), 5000);

        assertTrue(sendResult.getSuccess(), sendResult.getMessage());
        assertArrayEquals(payload, sendResult.getData().body().readAllBytes());
    }

    // ki-13/D13: a request carrying the Vault token header addresses a
    // secret-store coordinate — the URI path is redacted from the sanitized
    // log target while scheme, host and port are kept for diagnostics
    @Test
    public void testVaultTokenRequestRedactsPathInLogTarget() {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:8080/v1/secret/data/prod"))
        .header("X-Vault-Token", "vault-token")
        .GET()
        .build();
        NetworkRequestSenderModule sender = new NetworkRequestSenderModule(
            new RespondingHttpClient(new ByteArrayInputStream("ok".getBytes(StandardCharsets.UTF_8))), 1, 0);

        ProcessingResult<HttpResponse<InputStream>> sendResult = sender.trySend(request, HttpResponse.BodyHandlers.ofInputStream(), 5000);

        assertTrue(sendResult.getSuccess(), sendResult.getMessage());
        String message = sendResult.getMessage();
        assertTrue(message.contains("target [http://127.0.0.1:8080/***]"), message);
        assertFalse(message.contains("secret/data"), message);
        assertFalse(message.contains("vault-token"), message);
    }

    @Test
    public void testRequestWithoutVaultTokenKeepsFullPathInLogTarget() {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:8080/v1/secret/data/prod")).GET().build();
        NetworkRequestSenderModule sender = new NetworkRequestSenderModule(
            new RespondingHttpClient(new ByteArrayInputStream("ok".getBytes(StandardCharsets.UTF_8))), 1, 0);

        ProcessingResult<HttpResponse<InputStream>> sendResult = sender.trySend(request, HttpResponse.BodyHandlers.ofInputStream(), 5000);

        assertTrue(sendResult.getSuccess(), sendResult.getMessage());
        assertTrue(sendResult.getMessage().contains("target [http://127.0.0.1:8080/v1/secret/data/prod]"), sendResult.getMessage());
    }

    // HttpClient stub whose sendAsync completes with a canned HttpResponse
    // carrying the given InputStream body, to exercise the body-read window
    private static class RespondingHttpClient extends HttpClient {

        private final HttpResponse<InputStream> response;

        RespondingHttpClient(
            InputStream bodyStream
        ) {
            this.response = new StubHttpResponse(bodyStream);
        }

        @Override
        @SuppressWarnings("unchecked")
        public <T> CompletableFuture<HttpResponse<T>> sendAsync(
            HttpRequest request,
            HttpResponse.BodyHandler<T> responseBodyHandler
        ) {
            return CompletableFuture.completedFuture((HttpResponse<T>) this.response);
        }

        @Override
        public <T> CompletableFuture<HttpResponse<T>> sendAsync(
            HttpRequest request,
            HttpResponse.BodyHandler<T> responseBodyHandler,
            HttpResponse.PushPromiseHandler<T> pushPromiseHandler
        ) {
            return sendAsync(request, responseBodyHandler);
        }

        @Override
        public <T> HttpResponse<T> send(
            HttpRequest request,
            HttpResponse.BodyHandler<T> responseBodyHandler
        ) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<CookieHandler> cookieHandler() { return Optional.empty(); }
        @Override
        public Optional<Duration> connectTimeout() { return Optional.empty(); }
        @Override
        public Redirect followRedirects() { return Redirect.NEVER; }
        @Override
        public Optional<ProxySelector> proxy() { return Optional.empty(); }
        @Override
        public SSLContext sslContext() { return null; }
        @Override
        public SSLParameters sslParameters() { return null; }
        @Override
        public Optional<Authenticator> authenticator() { return Optional.empty(); }
        @Override
        public Version version() { return Version.HTTP_1_1; }
        @Override
        public Optional<Executor> executor() { return Optional.empty(); }
        @Override
        public WebSocket.Builder newWebSocketBuilder() { throw new UnsupportedOperationException(); }
    }

    // minimal HttpResponse<InputStream> for the body-read tests
    private static class StubHttpResponse implements HttpResponse<InputStream> {

        private final InputStream body;
        private final HttpRequest request;

        StubHttpResponse(
            InputStream body
        ) {
            this.body = body;
            this.request = HttpRequest.newBuilder(URI.create("http://127.0.0.1/")).GET().build();
        }

        @Override
        public int statusCode() { return 200; }
        @Override
        public HttpRequest request() { return this.request; }
        @Override
        public Optional<HttpResponse<InputStream>> previousResponse() { return Optional.empty(); }
        @Override
        public HttpHeaders headers() { return HttpHeaders.of(Map.of(), (a, b) -> true); }
        @Override
        public InputStream body() { return this.body; }
        @Override
        public Optional<SSLSession> sslSession() { return Optional.empty(); }
        @Override
        public URI uri() { return URI.create("http://127.0.0.1/"); }
        @Override
        public HttpClient.Version version() { return HttpClient.Version.HTTP_1_1; }
    }

    // InputStream that yields bytes forever until closed, simulating a peer
    // streaming an unbounded response body for the size-cap guard
    private static class EndlessBodyInputStream extends InputStream {

        private volatile boolean closed;

        @Override
        public int read() {
            return this.closed ? -1 : 'a';
        }

        @Override
        public int read(
            byte[] buffer,
            int offset,
            int length
        ) {
            if (this.closed)
                return -1;

            int count = Math.min(length, 8192);
            for (int i = 0; i < count; i++)
                buffer[offset + i] = 'a';

            return count;
        }

        @Override
        public void close() {
            this.closed = true;
        }

        public boolean isClosed() {
            return this.closed;
        }
    }
}
