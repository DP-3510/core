package io.github.dp3510.core;

import static org.junit.jupiter.api.Assertions.*;

import tools.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import io.github.dp3510.core.modules.ClientsModule;
import io.github.dp3510.core.modules.DebuggingModule;
import io.github.dp3510.core.modules.MainModule;
import io.github.dp3510.core.modules.NetworkModule;
import io.github.dp3510.core.modules.VaultModule;
import io.github.dp3510.core.core.CoreBootstrapModule;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.lifecycle.CoreLifecycleStatus;
import io.github.dp3510.core.interfaces.environment.LxSecretStoreInt;
import io.github.dp3510.core.tools.EnvironmentModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import java.io.IOException;
import java.io.OutputStream;
import java.io.FileOutputStream;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("integration")
public class ColdStartBootstrapTest {

    private HttpServer server;

    private final MainModule originalMainModule = ModuleManager.getMainModule();
    private final DebuggingModule originalDebuggingModule = ModuleManager.getDebuggingModule();
    private final NetworkModule originalNetworkModule = ModuleManager.getNetworkModule();
    private final VaultModule originalVaultModule = ModuleManager.getVaultModule();
    private final ClientsModule originalClientsModule = ModuleManager.getClientsModule();
    private final ObjectMapper originalObjectMapper = ModuleManager.getObjectMapper();
    private final HttpClient originalCustomClient = ModuleManager.getCustomHttpClient();
    private final HttpClient originalDefaultClient = ModuleManager.getDefaultHttpClient();
    private final HttpClient originalTrustClient = ModuleManager.getTrustEveryOneHttpClient();

    // the bootstrap writes STARTED into the shared lifecycle status —
    // capture and restore it so later classes see the state they found
    // (audit F45 transition validation makes dirty lifecycle state
    // observable)
    private final CoreLifecycleStatus originalLifecycleStatus = ModuleManager.getCoreLifecycleStatus();

    @AfterEach
    public void restoreModules() {
        ModuleManager.setMainModule(originalMainModule);
        ModuleManager.setDebuggingModule(originalDebuggingModule);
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

        if (this.originalLifecycleStatus != null)
            ModuleManager.setCoreLifecycleStatusForTests(this.originalLifecycleStatus.getState(), this.originalLifecycleStatus.getMessage());
        else
            ModuleManager.removeModule(CoreLifecycleStatus.class);
    }

    @Test
    public void testInjectedSecretsAreUsedDuringFullBootstrap() throws Exception {
        ModuleManager.getSecretManager().remove("KEY_STORE_PWD");
        ModuleManager.getSecretManager().remove("TRUST_STORE_PWD");

        Path keyStorePath = createEmptyStore("injected-key-pass".toCharArray());
        Path trustStorePath = createEmptyStore("injected-trust-pass".toCharArray());

        Map<String, String> values = new HashMap<>();
        values.put("MAIN_MODULE_CORE_AUTO_START", "true");
        values.put("NETWORK_MODULE_SSL_ENABLED", "true");
        values.put("VAULT_MODULE_USE", "false");
        values.put("NETWORK_MODULE_KEY_STORE_PATH", keyStorePath.toString());
        values.put("NETWORK_MODULE_KEY_STORE_TYPE", "PKCS12");
        values.put("NETWORK_MODULE_KEY_STORE_ALIAS", "test-alias");
        values.put("NETWORK_MODULE_TRUST_STORE_PATH", trustStorePath.toString());
        values.put("NETWORK_MODULE_TRUST_STORE_TYPE", "PKCS12");
        values.put("NETWORK_MODULE_KEY_STORE_PWD", "injected-key-pass");
        values.put("NETWORK_MODULE_TRUST_STORE_PWD", "injected-trust-pass");
        values.put("BUILD_DEFAULT_HTTP_CLIENT", "false");
        values.put("BUILD_CUSTOM_HTTP_CLIENT", "false");
        values.put("BUILD_TRUST_EVERY_ONE_HTTP_CLIENT", "false");

        ProcessingResult<Boolean> result = CoreBootstrapModule.builder()
            .appVersion("cold-start-test")
            .environment(EnvironmentModule.of(values))
            .startTerminal(false)
            .build()
            .start();

        assertTrue(result.getSuccess());
        assertEquals("injected-key-pass", new String(ModuleManager.getSecretManager().get("KEY_STORE_PWD").getData()));
        assertEquals("injected-trust-pass", new String(ModuleManager.getSecretManager().get("TRUST_STORE_PWD").getData()));
    }

    @Test
    public void testColdStartWithOnlyCustomHttpClient() throws Exception {
        startVaultStub();

        ModuleManager.getSecretManager().remove("KEY_STORE_PWD");
        ModuleManager.getSecretManager().remove("TRUST_STORE_PWD");
        ModuleManager.getSecretManager().remove("NTW_VAULT_SECRET_PATH");
        ModuleManager.getSecretManager().remove("NTW_VAULT_SECRET_TOKEN");
        ModuleManager.getSecretManager().put("KEY_STORE_PWD", "store-secret".toCharArray());
        ModuleManager.getSecretManager().put("TRUST_STORE_PWD", "store-secret".toCharArray());

        Path keyStorePath = createEmptyStore("store-secret".toCharArray());
        Path trustStorePath = createEmptyStore("store-secret".toCharArray());

        int port = server.getAddress().getPort();

        Map<String, String> values = new HashMap<>();
        values.put("MAIN_MODULE_CORE_AUTO_START", "true");
        values.put("NETWORK_MODULE_SSL_ENABLED", "true");
        values.put("NETWORK_MODULE_MTLS_ENABLED", "false");
        values.put("NETWORK_MODULE_KEY_STORE_PATH", keyStorePath.toString());
        values.put("NETWORK_MODULE_KEY_STORE_TYPE", "PKCS12");
        values.put("NETWORK_MODULE_KEY_STORE_ALIAS", "test-alias");
        values.put("NETWORK_MODULE_TRUST_STORE_PATH", trustStorePath.toString());
        values.put("NETWORK_MODULE_TRUST_STORE_TYPE", "PKCS12");
        values.put("VAULT_MODULE_USE", "true");
        values.put("VAULT_MODULE_PROTOCOL", "http");
        values.put("VAULT_MODULE_HOST", "localhost");
        values.put("VAULT_MODULE_PORT", String.valueOf(port));
        values.put("VAULT_MODULE_SECRET_PATH", "secret/data/test");
        values.put("VAULT_MODULE_SECRET_TOKEN", "test-token");
        values.put("BUILD_CUSTOM_HTTP_CLIENT", "true");
        values.put("BUILD_DEFAULT_HTTP_CLIENT", "false");
        values.put("BUILD_TRUST_EVERY_ONE_HTTP_CLIENT", "false");

        ProcessingResult<Boolean> result = CoreBootstrapModule.builder()
            .appVersion("cold-start-test")
            .environment(EnvironmentModule.of(values))
            .startTerminal(false)
            .build()
            .start();

        assertTrue(result.getSuccess());
        assertNotNull(ModuleManager.getCustomHttpClient());
        assertNull(ModuleManager.getDefaultHttpClient());
        assertEquals("store-secret", new String(ModuleManager.getSecretManager().get("KEY_STORE_PWD").getData()));
        assertEquals("store-secret", new String(ModuleManager.getSecretManager().get("TRUST_STORE_PWD").getData()));
        assertFalse(ModuleManager.getSecretManager().exist("NTW_VAULT_SECRET_PATH"));
        assertFalse(ModuleManager.getSecretManager().exist("NTW_VAULT_SECRET_TOKEN"));
    }

    private Path createEmptyStore(
        char[] password
    ) throws Exception {
        KeyStore keyStore = KeyStore.getInstance("PKCS12");
        keyStore.load(null, password);

        Path path = Files.createTempFile("cold-start-store", ".p12");
        try (FileOutputStream outputStream = new FileOutputStream(path.toFile())) {
            keyStore.store(outputStream, password);
        }
        return path;
    }

    private void startVaultStub() throws Exception {
        server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/v1/secret/data/test", new HttpHandler() {
            @Override
            public void handle(HttpExchange exchange) throws IOException {
                byte[] body = "{\"data\":{\"data\":{\"KEY_STORE_PWD\":\"store-secret\",\"TRUST_STORE_PWD\":\"store-secret\"}}}".getBytes("UTF-8");
                exchange.sendResponseHeaders(200, body.length);
                OutputStream outputStream = exchange.getResponseBody();
                outputStream.write(body);
                outputStream.close();
            }
        });
        server.start();
    }
}
