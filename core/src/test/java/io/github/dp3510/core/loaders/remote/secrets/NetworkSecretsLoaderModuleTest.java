package io.github.dp3510.core.loaders.remote.secrets;

import static org.junit.jupiter.api.Assertions.*;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import io.github.dp3510.core.modules.ClientsModule;
import io.github.dp3510.core.modules.NetworkModule;
import io.github.dp3510.core.modules.VaultModule;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.environment.LxSecretStoreInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import java.io.IOException;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.net.InetSocketAddress;
import java.net.Authenticator;
import java.net.CookieHandler;
import java.net.ProxySelector;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicInteger;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("integration")
public class NetworkSecretsLoaderModuleTest {

    private HttpServer server;

    private final NetworkModule originalNetworkModule = ModuleManager.getNetworkModule();
    private final VaultModule originalVaultModule = ModuleManager.getVaultModule();
    private final ClientsModule originalClientsModule = ModuleManager.getClientsModule();
    private final ObjectMapper originalObjectMapper = ModuleManager.getObjectMapper();
    private final HttpClient originalCustomClient = ModuleManager.getCustomHttpClient();
    private final HttpClient originalDefaultClient = ModuleManager.getDefaultHttpClient();
    private final HttpClient originalTrustClient = ModuleManager.getTrustEveryOneHttpClient();

    @AfterEach
    public void restoreModules() {
        ModuleManager.setNetworkModule(originalNetworkModule);
        ModuleManager.setVaultModule(originalVaultModule);
        ModuleManager.setClientsModule(originalClientsModule);
        ModuleManager.setObjectMapper(originalObjectMapper);
        ModuleManager.setCustomHttpClient(originalCustomClient);
        ModuleManager.setDefaultHttpClient(originalDefaultClient);
        ModuleManager.setTrustEveryOneHttpClient(originalTrustClient);

        LxSecretStoreInt secretManager = ModuleManager.getSecretManager();
        secretManager.remove("NTW_VAULT_SECRET_PATH");
        secretManager.remove("NTW_VAULT_SECRET_TOKEN");
        secretManager.remove("KEY_STORE_PWD");
        secretManager.remove("TRUST_STORE_PWD");

        if (server != null)
            server.stop(0);
    }

    @Test
    public void testTrustEveryOneClientIsUsedAsExplicitFallback() throws Exception {
        startVaultStub();
        // the trust-every-one fallback is opt-in: it must be enabled explicitly
        prepareModules(new FailingHttpClient(), new FailingHttpClient(), HttpClient.newHttpClient(),
            true, true, true);

        ProcessingResult<Boolean> result = new NetworkSecretsLoaderModule().execute();

        assertTrue(result.getSuccess());
        assertEquals("key-secret", new String(ModuleManager.getSecretManager().get("KEY_STORE_PWD").getData()));
        assertEquals("trust-secret", new String(ModuleManager.getSecretManager().get("TRUST_STORE_PWD").getData()));
    }

    @Test
    public void testVaultLoadingFailsWhenNoFallbackIsEnabled() throws Exception {
        startVaultStub();
        prepareModules(new FailingHttpClient(), new FailingHttpClient(), null);

        ProcessingResult<Boolean> result = new NetworkSecretsLoaderModule().execute();

        assertFalse(result.getSuccess());
        assertFalse(ModuleManager.getSecretManager().exist("KEY_STORE_PWD"));
    }

    @Test
    public void testDisabledTrustEveryOneFallbackIsSkipped() throws Exception {
        startVaultStub();
        // the trust-every-one client would succeed if it were attempted, so a
        // failed load proves the fallback flag excluded it from the chain
        prepareModules(new FailingHttpClient(), new FailingHttpClient(), HttpClient.newHttpClient(),
            true, true, false);

        ProcessingResult<Boolean> result = new NetworkSecretsLoaderModule().execute();

        assertFalse(result.getSuccess());
        assertFalse(ModuleManager.getSecretManager().exist("KEY_STORE_PWD"));
        assertFalse(ModuleManager.getSecretManager().exist("TRUST_STORE_PWD"));
    }

    @Test
    public void testDisabledCustomFallbackIsSkipped() throws Exception {
        startVaultStub();
        CountingHttpClient customClient = new CountingHttpClient();
        prepareModules(customClient, new FailingHttpClient(), HttpClient.newHttpClient(),
            false, true, true);

        ProcessingResult<Boolean> result = new NetworkSecretsLoaderModule().execute();

        assertTrue(result.getSuccess());
        assertEquals(0, customClient.getSendCount());
        assertEquals("key-secret", new String(ModuleManager.getSecretManager().get("KEY_STORE_PWD").getData()));
    }

    @Test
    public void testAllFallbacksDisabledFailsCleanly() throws Exception {
        startVaultStub();
        // every client is present and functional, but all fallback flags are off
        prepareModules(HttpClient.newHttpClient(), HttpClient.newHttpClient(), HttpClient.newHttpClient(),
            false, false, false);

        ProcessingResult<Boolean> result = new NetworkSecretsLoaderModule().execute();

        assertFalse(result.getSuccess());
        assertFalse(ModuleManager.getSecretManager().exist("KEY_STORE_PWD"));
        assertFalse(ModuleManager.getSecretManager().exist("TRUST_STORE_PWD"));
    }

    @Test
    public void testUnconfiguredClientsModuleExcludesTrustEveryOneFallback() throws Exception {
        startVaultStub();
        FailingHttpClient customClient = new FailingHttpClient();
        FailingHttpClient defaultClient = new FailingHttpClient();
        CountingHttpClient trustEveryOneClient = new CountingHttpClient();
        // an unconfigured (ARE_SET=false) module applies the secure defaults:
        // custom+default stay enabled, the insecure trust-every-one fallback is excluded
        prepareModules(customClient, defaultClient, trustEveryOneClient, unconfiguredClientsModule());

        ProcessingResult<Boolean> result = new NetworkSecretsLoaderModule().execute();

        assertFalse(result.getSuccess());
        assertTrue(customClient.getSendCount() > 0, "the custom client must still be tried");
        assertTrue(defaultClient.getSendCount() > 0, "the default client must still be tried");
        assertEquals(0, trustEveryOneClient.getSendCount(), "the trust-every-one client must be excluded");
        assertFalse(ModuleManager.getSecretManager().exist("KEY_STORE_PWD"));
        assertFalse(ModuleManager.getSecretManager().exist("TRUST_STORE_PWD"));
    }

    // ki-13/D13: the Vault [/data/data] JsonNode must stay method-local — the
    // loader keeps no field that retains the secret-bearing response beyond
    // execute()
    @Test
    public void testLoaderRetainsNoVaultJsonNode() {
        for (Field field : NetworkSecretsLoaderModule.class.getDeclaredFields()) {
            assertNotEquals(JsonNode.class, field.getType(),
                "NetworkSecretsLoaderModule must not retain the Vault JsonNode in field [" + field.getName() + "].");
        }
    }

    private void startVaultStub() throws Exception {
        server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/v1/secret/data/test", new HttpHandler() {
            @Override
            public void handle(HttpExchange exchange) throws IOException {
                byte[] body = "{\"data\":{\"data\":{\"KEY_STORE_PWD\":\"key-secret\",\"TRUST_STORE_PWD\":\"trust-secret\"}}}".getBytes("UTF-8");
                exchange.sendResponseHeaders(200, body.length);
                OutputStream outputStream = exchange.getResponseBody();
                outputStream.write(body);
                outputStream.close();
            }
        });
        server.start();
    }

    // builds a fully configured ClientsModule, then flips ARE_SET to false via
    // reflection to simulate an unconfigured module for the secure-defaults path
    private ClientsModule unconfiguredClientsModule() throws Exception {
        ClientsModule clientsModule = new ClientsModule(
            5000,
            "TLSv1.3",
            true,
            5000,
            "TLSv1.3",
            true,
            5000,
            "TLSv1.3",
            true,
            30000,
            ClientsModule.DEFAULT_HTTP_RESPONSE_MAX_BODY_BYTES,
            true,
            true,
            true
        );

        Field areSetField = ClientsModule.class.getDeclaredField("ARE_SET");
        areSetField.setAccessible(true);
        areSetField.setBoolean(clientsModule, false);

        return clientsModule;
    }

    private void prepareModules(
        HttpClient customClient,
        HttpClient defaultClient,
        HttpClient trustEveryOneClient
    ) {
        prepareModules(customClient, defaultClient, trustEveryOneClient,
            new ClientsModule(
                5000,
                "TLSv1.3",
                true,
                5000,
                "TLSv1.3",
                true,
                5000,
                "TLSv1.3",
                trustEveryOneClient != null,
                30000
            )
        );
    }

    private void prepareModules(
        HttpClient customClient,
        HttpClient defaultClient,
        HttpClient trustEveryOneClient,
        boolean customFallbackEnabled,
        boolean defaultFallbackEnabled,
        boolean trustEveryOneFallbackEnabled
    ) {
        prepareModules(customClient, defaultClient, trustEveryOneClient,
            new ClientsModule(
                5000,
                "TLSv1.3",
                true,
                5000,
                "TLSv1.3",
                true,
                5000,
                "TLSv1.3",
                trustEveryOneClient != null,
                30000,
                ClientsModule.DEFAULT_HTTP_RESPONSE_MAX_BODY_BYTES,
                customFallbackEnabled,
                defaultFallbackEnabled,
                trustEveryOneFallbackEnabled
            )
        );
    }

    private void prepareModules(
        HttpClient customClient,
        HttpClient defaultClient,
        HttpClient trustEveryOneClient,
        ClientsModule clientsModule
    ) {
        int port = server.getAddress().getPort();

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
        ModuleManager.setVaultModule(new VaultModule(true, "http", "localhost", port));
        ModuleManager.setClientsModule(clientsModule);
        ModuleManager.setObjectMapper(new ObjectMapper());
        ModuleManager.setCustomHttpClient(customClient);
        ModuleManager.setDefaultHttpClient(defaultClient);
        ModuleManager.setTrustEveryOneHttpClient(trustEveryOneClient);

        LxSecretStoreInt secretManager = ModuleManager.getSecretManager();
        secretManager.put("NTW_VAULT_SECRET_PATH", "secret/data/test".toCharArray());
        secretManager.put("NTW_VAULT_SECRET_TOKEN", "token".toCharArray());
    }

    // HttpClient stub delegating to a real client while counting send attempts,
    // used to prove a disabled fallback entry is never tried
    private static class CountingHttpClient extends HttpClient {

        private final HttpClient delegate = HttpClient.newHttpClient();
        private final AtomicInteger sendCount = new AtomicInteger();

        public int getSendCount() {
            return this.sendCount.get();
        }

        @Override
        public Optional<CookieHandler> cookieHandler() { return this.delegate.cookieHandler(); }

        @Override
        public Optional<Duration> connectTimeout() { return this.delegate.connectTimeout(); }

        @Override
        public Redirect followRedirects() { return this.delegate.followRedirects(); }

        @Override
        public Optional<ProxySelector> proxy() { return this.delegate.proxy(); }

        @Override
        public SSLContext sslContext() { return this.delegate.sslContext(); }

        @Override
        public SSLParameters sslParameters() { return this.delegate.sslParameters(); }

        @Override
        public Optional<Authenticator> authenticator() { return this.delegate.authenticator(); }

        @Override
        public Version version() { return this.delegate.version(); }

        @Override
        public Optional<Executor> executor() { return this.delegate.executor(); }

        @Override
        public <T> HttpResponse<T> send(
            HttpRequest request,
            HttpResponse.BodyHandler<T> responseBodyHandler
        ) throws IOException, InterruptedException {
            this.sendCount.incrementAndGet();
            return this.delegate.send(request, responseBodyHandler);
        }

        @Override
        public <T> CompletableFuture<HttpResponse<T>> sendAsync(
            HttpRequest request,
            HttpResponse.BodyHandler<T> responseBodyHandler
        ) {
            this.sendCount.incrementAndGet();
            return this.delegate.sendAsync(request, responseBodyHandler);
        }

        @Override
        public <T> CompletableFuture<HttpResponse<T>> sendAsync(
            HttpRequest request,
            HttpResponse.BodyHandler<T> responseBodyHandler,
            HttpResponse.PushPromiseHandler<T> pushPromiseHandler
        ) {
            this.sendCount.incrementAndGet();
            return this.delegate.sendAsync(request, responseBodyHandler, pushPromiseHandler);
        }

        @Override
        public WebSocket.Builder newWebSocketBuilder() {
            return this.delegate.newWebSocketBuilder();
        }
    }

    private static class FailingHttpClient extends HttpClient {

        private final AtomicInteger sendCount = new AtomicInteger();

        public int getSendCount() {
            return this.sendCount.get();
        }

        @Override
        public Optional<CookieHandler> cookieHandler() { return Optional.empty(); }

        @Override
        public Optional<Duration> connectTimeout() { return Optional.of(Duration.ofMillis(1000)); }

        @Override
        public Redirect followRedirects() { return Redirect.NEVER; }

        @Override
        public Optional<ProxySelector> proxy() { return Optional.empty(); }

        @Override
        public SSLContext sslContext() { return null; }

        @Override
        public SSLParameters sslParameters() { return new SSLParameters(); }

        @Override
        public Optional<Authenticator> authenticator() { return Optional.empty(); }

        @Override
        public Version version() { return Version.HTTP_1_1; }

        @Override
        public Optional<Executor> executor() { return Optional.empty(); }

        @Override
        public <T> HttpResponse<T> send(
            HttpRequest request,
            HttpResponse.BodyHandler<T> responseBodyHandler
        ) throws IOException, InterruptedException {
            this.sendCount.incrementAndGet();
            throw new IOException("simulated TLS failure");
        }

        @Override
        public <T> CompletableFuture<HttpResponse<T>> sendAsync(
            HttpRequest request,
            HttpResponse.BodyHandler<T> responseBodyHandler
        ) {
            this.sendCount.incrementAndGet();
            return CompletableFuture.failedFuture(new IOException("simulated TLS failure"));
        }

        @Override
        public <T> CompletableFuture<HttpResponse<T>> sendAsync(
            HttpRequest request,
            HttpResponse.BodyHandler<T> responseBodyHandler,
            HttpResponse.PushPromiseHandler<T> pushPromiseHandler
        ) {
            this.sendCount.incrementAndGet();
            return CompletableFuture.failedFuture(new IOException("simulated TLS failure"));
        }

        @Override
        public WebSocket.Builder newWebSocketBuilder() {
            throw new UnsupportedOperationException();
        }
    }
}
