package io.github.dp3510.core.builders;
// java
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.core.BuilderRegistry;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.modules.LxBuildableInt;
import io.github.dp3510.core.modules.ClientsModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.tools.network.NetworkRequestSenderModule;

// okhttp-http-clients s6 — client lifecycle: placeHttpClient must shut
// down the displaced HttpClient on rebuild so OkHttp executors,
// dispatcher queues and connection pools never leak. Covers the
// replace*/setter split (setters never shut down — they serve test and
// runtime fixture swaps), the disabled-build displacement, the
// same-instance guard, and the NetworkRequestSenderModule interaction
// (the no-arg sender resolves the preferred client per send, so it picks
// up the rebuilt client while b-03's stop() stays orthogonal).
public class HttpClientLifecycleTest {

    private final ClientsModule originalClientsModule = ModuleManager.getClientsModule();
    private final HttpClient originalCustomHttpClient = ModuleManager.getCustomHttpClient();
    private final HttpClient originalDefaultHttpClient = ModuleManager.getDefaultHttpClient();
    private final HttpClient originalTrustEveryOneHttpClient = ModuleManager.getTrustEveryOneHttpClient();

    @BeforeEach
    public void clearHttpClientSlots() {
        // plain setters swap without shutdown, so ambient clients are
        // never killed by the clearing itself; each test then starts from
        // empty slots and cannot displace another fixture's client
        ModuleManager.setCustomHttpClient(null);
        ModuleManager.setDefaultHttpClient(null);
        ModuleManager.setTrustEveryOneHttpClient(null);
    }

    @AfterEach
    public void restoreRuntimeState() {
        // release test-built clients still sitting in the slots BEFORE
        // restoring the originals — the restoring setters discard the
        // displaced ref by design and would not shut it down
        shutdownIfForeign(ModuleManager.getCustomHttpClient(), this.originalCustomHttpClient);
        shutdownIfForeign(ModuleManager.getDefaultHttpClient(), this.originalDefaultHttpClient);
        shutdownIfForeign(ModuleManager.getTrustEveryOneHttpClient(), this.originalTrustEveryOneHttpClient);

        ModuleManager.setCustomHttpClient(this.originalCustomHttpClient);
        ModuleManager.setDefaultHttpClient(this.originalDefaultHttpClient);
        ModuleManager.setTrustEveryOneHttpClient(this.originalTrustEveryOneHttpClient);
        ModuleManager.setClientsModule(this.originalClientsModule);

        ModuleManager.getBuilderRegistry().removeBuilder(ModuleBuilderControllerModule.DEFAULT_HTTP_CLIENT_KEY);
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

    // SUPPORT
    private ClientsModule clientsModule(
        boolean buildDefault,
        long defaultConnectTimeoutMs
    ) {
        return new ClientsModule(
            5000,
            "TLSv1.3",
            false,

            defaultConnectTimeoutMs,
            "TLSv1.3",
            buildDefault,

            5000,
            "TLSv1.3",
            false,

            30000
        );
    }

    private HttpServer startOkServer(
        String payload
    ) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0);
        server.createContext("/ping", new HttpHandler() {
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
        HttpServer server
    ) {
        return "http://127.0.0.1:" + server.getAddress().getPort() + "/ping";
    }

    // TESTS
    @Test
    public void testRebuildTerminatesDisplacedDefaultClientAndNewClientWorks() throws Exception {
        ModuleManager.setClientsModule(clientsModule(true, 5000));
        ModuleBuilderControllerModule controller = new ModuleBuilderControllerModule();
        HttpServer server = startOkServer("rebuild-ok-body");

        try {
            assertTrue(controller.buildHttpClientsWithResult().getSuccess());
            HttpClient first = ModuleManager.getDefaultHttpClient();
            assertNotNull(first);

            // rebuild with a different effective config — the displaced
            // client must be shut down and the new one must serve
            ModuleManager.setClientsModule(clientsModule(true, 6000));
            assertTrue(controller.buildHttpClientsWithResult().getSuccess());
            HttpClient second = ModuleManager.getDefaultHttpClient();
            assertNotNull(second);
            assertNotSame(first, second);

            assertTrue(first.awaitTermination(Duration.ofSeconds(10)),
                "The displaced HTTP client was not terminated after rebuild.");

            HttpRequest request = HttpRequest.newBuilder(URI.create(loopbackUri(server))).GET().build();
            HttpResponse<String> response = second.send(request, HttpResponse.BodyHandlers.ofString());
            assertEquals(200, response.statusCode());
            assertEquals("rebuild-ok-body", response.body());

            // the displaced client rejects new work immediately
            assertThrows(IOException.class, () -> first.send(request, HttpResponse.BodyHandlers.ofString()));
        }
        finally {
            server.stop(0);
        }
    }

    @Test
    public void testRebuiltClientIsPickedUpByNetworkRequestSender() throws Exception {
        ModuleManager.setClientsModule(clientsModule(true, 5000));
        ModuleBuilderControllerModule controller = new ModuleBuilderControllerModule();
        HttpServer server = startOkServer("sender-rebuild-ok");

        try {
            assertTrue(controller.buildHttpClientsWithResult().getSuccess());
            HttpClient first = ModuleManager.getDefaultHttpClient();
            assertNotNull(first);

            assertTrue(controller.buildHttpClientsWithResult().getSuccess());
            HttpClient second = ModuleManager.getDefaultHttpClient();
            assertNotNull(second);
            assertNotSame(first, second);
            assertTrue(first.awaitTermination(Duration.ofSeconds(10)));

            // the no-arg sender resolves the preferred shared client per
            // send, so it must transparently use the rebuilt client while
            // the b-03 body-reader executor lifecycle stays untouched
            HttpRequest request = HttpRequest.newBuilder(URI.create(loopbackUri(server))).GET().build();
            ProcessingResult<HttpResponse<String>> sendResult =
                new NetworkRequestSenderModule().trySend(request, HttpResponse.BodyHandlers.ofString(), 5000);

            assertTrue(sendResult.getSuccess(), sendResult.getMessage());
            assertEquals(200, sendResult.getData().statusCode());
            assertEquals("sender-rebuild-ok", sendResult.getData().body());
        }
        finally {
            server.stop(0);
        }
    }

    @Test
    public void testDisabledBuildFlagClearsSlotAndTerminatesClient() throws Exception {
        ModuleManager.setClientsModule(clientsModule(true, 5000));
        ModuleBuilderControllerModule controller = new ModuleBuilderControllerModule();

        assertTrue(controller.buildDefaultHttpClient().getSuccess());
        HttpClient first = ModuleManager.getDefaultHttpClient();
        assertNotNull(first);

        // flag off -> placeHttpClient(kind, null): the slot is cleared AND
        // the displaced client is still shut down
        ModuleManager.setClientsModule(clientsModule(false, 5000));
        assertTrue(controller.buildDefaultHttpClient().getSuccess());

        assertNull(ModuleManager.getDefaultHttpClient());
        assertTrue(first.awaitTermination(Duration.ofSeconds(10)),
            "The displaced HTTP client was not terminated when the build flag was disabled.");
    }

    @Test
    public void testSameInstanceRePlaceDoesNotSelfShutdown() {
        HttpClient fixed = HttpClient.newHttpClient();
        BuilderRegistry builderRegistry = ModuleManager.getBuilderRegistry();
        ModuleManager.setClientsModule(clientsModule(true, 5000));
        ModuleBuilderControllerModule controller = new ModuleBuilderControllerModule();

        try {
            // a foreign builder under the DEFAULT key is preserved by
            // ensureHttpClientBuildersRegistered, so every build returns
            // the SAME client instance
            builderRegistry.removeBuilder(ModuleBuilderControllerModule.DEFAULT_HTTP_CLIENT_KEY);
            assertTrue(builderRegistry.addBuilder(
                ModuleBuilderControllerModule.DEFAULT_HTTP_CLIENT_KEY,
                new FixedHttpClientBuilder(fixed)));

            assertTrue(controller.buildDefaultHttpClient().getSuccess());
            assertSame(fixed, ModuleManager.getDefaultHttpClient());

            assertTrue(controller.buildDefaultHttpClient().getSuccess());
            assertSame(fixed, ModuleManager.getDefaultHttpClient());
            assertFalse(fixed.isTerminated(), "Re-placing the same client instance must not shut it down.");
        }
        finally {
            fixed.shutdownNow();
        }
    }

    @Test
    public void testReplaceReturnsDisplacedClientAndSetterDoesNotShutdown() {
        HttpClient first = HttpClient.newHttpClient();
        HttpClient second = HttpClient.newHttpClient();
        HttpClient third = HttpClient.newHttpClient();

        try {
            assertNull(ModuleManager.replaceDefaultHttpClient(first));
            assertSame(first, ModuleManager.replaceDefaultHttpClient(second));
            assertSame(second, ModuleManager.getDefaultHttpClient());

            // the plain setter delegates to replace* but DISCARDS the
            // displaced client — fixture swaps must never kill the
            // displaced client (this is why setters cannot own shutdown)
            ModuleManager.setDefaultHttpClient(third);
            assertSame(third, ModuleManager.getDefaultHttpClient());
            assertFalse(second.isTerminated(), "The setter path must not shut down the displaced client.");
        }
        finally {
            first.shutdownNow();
            second.shutdownNow();
            third.shutdownNow();
        }
    }

    private static final class FixedHttpClientBuilder implements LxBuildableInt<HttpClient> {

        private final HttpClient client;

        public FixedHttpClientBuilder(
            HttpClient client
        ) {
            this.client = client;
        }

        @Override
        public ProcessingResult<HttpClient> build() {
            return ProcessingResult.success(LogStatus.INFO, "Fixed test client was built.", this.client);
        }

    }

}
