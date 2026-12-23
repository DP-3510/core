package io.github.dp3510.core.loaders;

import static org.junit.jupiter.api.Assertions.*;

import tools.jackson.databind.ObjectMapper;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.environment.LxSecretStoreInt;
import io.github.dp3510.core.modules.ClientsModule;
import io.github.dp3510.core.modules.NetworkModule;
import io.github.dp3510.core.modules.VaultModule;
import io.github.dp3510.core.tools.EnvironmentModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

// mat-09b: behavioral coverage for MOD-LDR-01 — the controller is a thin
// dispatch layer over the env/remote secret loaders, so the tests target
// the missing-seed and downstream-failure legs plus a happy-path smoke
public class DataLoadControllerModuleTest {

    @BeforeEach
    public void resetRegistryBefore() {
        ModuleManager.resetForTests();
    }

    @AfterEach
    public void resetRegistryAfter() {
        ModuleManager.resetForTests();
    }

    // TESTS
    @Test
    public void testLoadEnvDataAndLoadRemoteDataAreCoreNoOpSuccesses() {
        DataLoadControllerModule controller = new DataLoadControllerModule();

        ProcessingResult<Boolean> envDataResult = controller.loadEnvData();
        ProcessingResult<Boolean> remoteDataResult = controller.loadRemoteData();

        assertTrue(envDataResult.getSuccess());
        assertTrue(envDataResult.getData());
        assertTrue(remoteDataResult.getSuccess());
        assertTrue(remoteDataResult.getData());
    }

    @Test
    public void testLoadEnvSecretsFailsWhenNetworkModuleIsNotBuilt() {
        // post-reset state has no NETWORK_MODULE seeded: the env loader must
        // surface the missing dependency instead of reporting a false success
        ProcessingResult<Boolean> result = new DataLoadControllerModule().loadEnvSecrets();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testLoadEnvSecretsFailsWhenSecretManagerIsMissing() {
        ModuleManager.setNetworkModule(sslEnabledNetworkModule());
        ModuleManager.removeModule(LxSecretStoreInt.class);

        ProcessingResult<Boolean> result = new DataLoadControllerModule().loadEnvSecrets();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testLoadEnvSecretsFailsWhenEnvSecretsCannotBeParsed() {
        ModuleManager.setNetworkModule(sslEnabledNetworkModule());
        // environment carries neither KEY_STORE_PWD nor TRUST_STORE_PWD
        ModuleManager.setEnvironment(EnvironmentModule.of(new HashMap<>()));

        ProcessingResult<Boolean> result = new DataLoadControllerModule().loadEnvSecrets();

        assertFalse(result.getSuccess());
        assertFalse(ModuleManager.getSecretManager().exist("KEY_STORE_PWD"));
        assertFalse(ModuleManager.getSecretManager().exist("TRUST_STORE_PWD"));
    }

    @Test
    public void testLoadEnvSecretsSucceedsWhenSslIsDisabled() {
        // a present but SSL-disabled NETWORK_MODULE makes the env loader skip
        ModuleManager.setNetworkModule(new NetworkModule());

        ProcessingResult<Boolean> result = new DataLoadControllerModule().loadEnvSecrets();

        assertTrue(result.getSuccess(), result.getMessage());
    }

    @Test
    public void testLoadRemoteSecretsSucceedsWhenVaultAndSslAreDisabled() {
        // post-reset state: no VAULT_MODULE and no NETWORK_MODULE — both
        // remote loaders take their documented skip paths
        ProcessingResult<Boolean> result = new DataLoadControllerModule().loadRemoteSecrets();

        assertTrue(result.getSuccess(), result.getMessage());
    }

    @Test
    public void testLoadRemoteSecretsFailsWhenVaultCoordinatesCannotBeLoaded() {
        ModuleManager.setNetworkModule(sslEnabledNetworkModule());
        ModuleManager.setVaultModule(new VaultModule(true, "http", "vault.test", 8200));
        // environment lacks NTW_VAULT_SECRET_PATH / NTW_VAULT_SECRET_TOKEN
        ModuleManager.setEnvironment(EnvironmentModule.of(new HashMap<>()));

        ProcessingResult<Boolean> result = new DataLoadControllerModule().loadRemoteSecrets();

        assertFalse(result.getSuccess());
        assertFalse(ModuleManager.getSecretManager().exist("NTW_VAULT_SECRET_PATH"));
        assertFalse(ModuleManager.getSecretManager().exist("NTW_VAULT_SECRET_TOKEN"));
    }

    @Test
    public void testLoadRemoteSecretsFailsWhenEveryHttpClientFallbackIsDisabled() {
        // ki-01: with every CLIENTS_MODULE fallback flag off the remote loader
        // has no client to try and must fail the whole remote-secrets leg
        installRemoteSecretsPrerequisites();
        ModuleManager.setClientsModule(new ClientsModule(
            5000, "TLSv1.3", false,
            5000, "TLSv1.3", false,
            5000, "TLSv1.3", false,
            30000,
            ClientsModule.DEFAULT_HTTP_RESPONSE_MAX_BODY_BYTES,
            false, false, false));
        ModuleManager.setCustomHttpClient(null);
        ModuleManager.setDefaultHttpClient(null);
        ModuleManager.setTrustEveryOneHttpClient(null);

        ProcessingResult<Boolean> result = new DataLoadControllerModule().loadRemoteSecrets();

        assertFalse(result.getSuccess());
        assertFalse(ModuleManager.getSecretManager().exist("KEY_STORE_PWD"));
        assertFalse(ModuleManager.getSecretManager().exist("TRUST_STORE_PWD"));
    }

    @Test
    public void testLoadRemoteSecretsFetchesAndStoresSecretsThroughFallbackChain() {
        // ki-01 happy leg: only the custom fallback is enabled; the scripted
        // stub answers the Vault request and the controller stores the secrets
        installRemoteSecretsPrerequisites();
        CountingStubHttpClient customClient = new CountingStubHttpClient(
            "{\"data\":{\"data\":{\"KEY_STORE_PWD\":\"key-secret\",\"TRUST_STORE_PWD\":\"trust-secret\"}}}");
        ModuleManager.setClientsModule(new ClientsModule(
            5000, "TLSv1.3", false,
            5000, "TLSv1.3", false,
            5000, "TLSv1.3", false,
            30000,
            ClientsModule.DEFAULT_HTTP_RESPONSE_MAX_BODY_BYTES,
            true, false, false));
        ModuleManager.setCustomHttpClient(customClient);
        ModuleManager.setDefaultHttpClient(null);
        ModuleManager.setTrustEveryOneHttpClient(null);
        ModuleManager.setObjectMapper(new ObjectMapper());

        ProcessingResult<Boolean> result = new DataLoadControllerModule().loadRemoteSecrets();

        assertTrue(result.getSuccess(), result.getMessage());
        assertTrue(customClient.getSendCount() > 0, "the custom fallback client must have been used.");
        assertEquals("key-secret", new String(ModuleManager.getSecretManager().get("KEY_STORE_PWD").getData()));
        assertEquals("trust-secret", new String(ModuleManager.getSecretManager().get("TRUST_STORE_PWD").getData()));
        // coordinates are consumed by the remote loader once secrets are stored
        assertFalse(ModuleManager.getSecretManager().exist("NTW_VAULT_SECRET_PATH"));
        assertFalse(ModuleManager.getSecretManager().exist("NTW_VAULT_SECRET_TOKEN"));
    }

    // SUPPORT
    private NetworkModule sslEnabledNetworkModule() {
        return new NetworkModule(
            8080,
            true,
            "TLS",
            "TLSv1.3",
            false,
            "not-set",
            "JKS",
            "not-set",
            "JKS",
            "not-set");
    }

    // seeds the state the remote-secrets chain needs before the fetch leg:
    // SSL-enabled network, enabled Vault, parseable coordinates in the
    // environment and an empty registered secret store
    private void installRemoteSecretsPrerequisites() {
        ModuleManager.setNetworkModule(sslEnabledNetworkModule());
        ModuleManager.setVaultModule(new VaultModule(true, "http", "vault.test", 8200));

        Map<String, String> values = new HashMap<>();
        values.put("VAULT_MODULE_SECRET_PATH", "secret/data/test");
        values.put("VAULT_MODULE_SECRET_TOKEN", "token");
        ModuleManager.setEnvironment(EnvironmentModule.of(values));

        // with VAULT_USE the env-secrets loader skips by design, so the
        // Vault coordinates must already sit in the secret store
        LxSecretStoreInt secretManager = ModuleManager.getSecretManager();
        secretManager.put("NTW_VAULT_SECRET_PATH", "secret/data/test".toCharArray());
        secretManager.put("NTW_VAULT_SECRET_TOKEN", "token".toCharArray());
    }

    // minimal HttpClient stub returning one canned 200 JSON body per send;
    // counts invocations so the fallback-chain legs can prove which client ran.
    // The body is served as byte[] because the Vault fetch contract
    // (secret-zero s1) sends with BodyHandlers.ofByteArray() — the handler
    // argument is intentionally ignored: this stub only ever answers that
    // one request shape
    private static class CountingStubHttpClient extends java.net.http.HttpClient {

        private final byte[] body;
        private int sendCount;

        CountingStubHttpClient(
            String body
        ) {
            this.body = body.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        }

        public int getSendCount() {
            return this.sendCount;
        }

        @Override
        @SuppressWarnings("unchecked")
        public <T> java.util.concurrent.CompletableFuture<java.net.http.HttpResponse<T>> sendAsync(
            java.net.http.HttpRequest request,
            java.net.http.HttpResponse.BodyHandler<T> responseBodyHandler
        ) {
            this.sendCount++;
            return java.util.concurrent.CompletableFuture.completedFuture(
                (java.net.http.HttpResponse<T>) new StubHttpResponse(this.body));
        }

        @Override
        public <T> java.util.concurrent.CompletableFuture<java.net.http.HttpResponse<T>> sendAsync(
            java.net.http.HttpRequest request,
            java.net.http.HttpResponse.BodyHandler<T> responseBodyHandler,
            java.net.http.HttpResponse.PushPromiseHandler<T> pushPromiseHandler
        ) {
            return sendAsync(request, responseBodyHandler);
        }

        @Override
        public <T> java.net.http.HttpResponse<T> send(
            java.net.http.HttpRequest request,
            java.net.http.HttpResponse.BodyHandler<T> responseBodyHandler
        ) {
            throw new UnsupportedOperationException();
        }

        @Override
        public java.util.Optional<java.net.CookieHandler> cookieHandler() { return java.util.Optional.empty(); }
        @Override
        public java.util.Optional<java.time.Duration> connectTimeout() { return java.util.Optional.empty(); }
        @Override
        public Redirect followRedirects() { return Redirect.NEVER; }
        @Override
        public java.util.Optional<java.net.ProxySelector> proxy() { return java.util.Optional.empty(); }
        @Override
        public javax.net.ssl.SSLContext sslContext() { return null; }
        @Override
        public javax.net.ssl.SSLParameters sslParameters() { return null; }
        @Override
        public java.util.Optional<java.net.Authenticator> authenticator() { return java.util.Optional.empty(); }
        @Override
        public Version version() { return Version.HTTP_1_1; }
        @Override
        public java.util.Optional<java.util.concurrent.Executor> executor() { return java.util.Optional.empty(); }
        @Override
        public java.net.http.WebSocket.Builder newWebSocketBuilder() { throw new UnsupportedOperationException(); }
    }

    private static class StubHttpResponse implements java.net.http.HttpResponse<byte[]> {

        private final byte[] body;

        StubHttpResponse(
            byte[] body
        ) {
            this.body = body;
        }

        @Override
        public int statusCode() { return 200; }
        @Override
        public java.net.http.HttpRequest request() { return null; }
        @Override
        public java.util.Optional<java.net.http.HttpResponse<byte[]>> previousResponse() { return java.util.Optional.empty(); }
        @Override
        public java.net.http.HttpHeaders headers() { return java.net.http.HttpHeaders.of(java.util.Map.of(), (a, b) -> true); }
        @Override
        public byte[] body() { return this.body; }
        @Override
        public java.util.Optional<javax.net.ssl.SSLSession> sslSession() { return java.util.Optional.empty(); }
        @Override
        public java.net.URI uri() { return java.net.URI.create("http://vault.test:8200/"); }
        @Override
        public java.net.http.HttpClient.Version version() { return java.net.http.HttpClient.Version.HTTP_1_1; }
    }
}
