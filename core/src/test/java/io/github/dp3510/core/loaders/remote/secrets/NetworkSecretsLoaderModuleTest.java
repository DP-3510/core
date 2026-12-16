package io.github.dp3510.core.loaders.remote.secrets;

import static org.junit.jupiter.api.Assertions.*;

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
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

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
        prepareModules(new FailingHttpClient(), new FailingHttpClient(), HttpClient.newHttpClient());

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

    private void prepareModules(
        HttpClient customClient,
        HttpClient defaultClient,
        HttpClient trustEveryOneClient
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
        ModuleManager.setClientsModule(new ClientsModule(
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
        ));
        ModuleManager.setObjectMapper(new ObjectMapper());
        ModuleManager.setCustomHttpClient(customClient);
        ModuleManager.setDefaultHttpClient(defaultClient);
        ModuleManager.setTrustEveryOneHttpClient(trustEveryOneClient);

        LxSecretStoreInt secretManager = ModuleManager.getSecretManager();
        secretManager.put("NTW_VAULT_SECRET_PATH", "secret/data/test".toCharArray());
        secretManager.put("NTW_VAULT_SECRET_TOKEN", "token".toCharArray());
    }

    private static class FailingHttpClient extends HttpClient {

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
            throw new IOException("simulated TLS failure");
        }

        @Override
        public <T> CompletableFuture<HttpResponse<T>> sendAsync(
            HttpRequest request,
            HttpResponse.BodyHandler<T> responseBodyHandler
        ) {
            return CompletableFuture.failedFuture(new IOException("simulated TLS failure"));
        }

        @Override
        public <T> CompletableFuture<HttpResponse<T>> sendAsync(
            HttpRequest request,
            HttpResponse.BodyHandler<T> responseBodyHandler,
            HttpResponse.PushPromiseHandler<T> pushPromiseHandler
        ) {
            return CompletableFuture.failedFuture(new IOException("simulated TLS failure"));
        }

        @Override
        public WebSocket.Builder newWebSocketBuilder() {
            throw new UnsupportedOperationException();
        }
    }
}
