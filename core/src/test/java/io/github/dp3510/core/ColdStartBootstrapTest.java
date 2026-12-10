package io.github.dp3510.core;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import io.github.dp3510.core.configs.ClientsConfigurations;
import io.github.dp3510.core.configs.DebuggingConfigurations;
import io.github.dp3510.core.configs.MainConfigurations;
import io.github.dp3510.core.configs.NetworkConfigurations;
import io.github.dp3510.core.configs.VaultConfigurations;
import io.github.dp3510.core.main.CoreBootstrap;
import io.github.dp3510.core.main.ModuleManager;
import io.github.dp3510.core.secrets.SecretManager;
import io.github.dp3510.core.tools.Environment;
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
import org.junit.jupiter.api.Test;

public class ColdStartBootstrapTest {

    private HttpServer server;

    private final MainConfigurations originalMainConfigurations = ModuleManager.getMainConfigurations();
    private final DebuggingConfigurations originalDebuggingConfigurations = ModuleManager.getDebuggingConfigurations();
    private final NetworkConfigurations originalNetworkConfigurations = ModuleManager.getNetworkConfigurations();
    private final VaultConfigurations originalVaultConfigurations = ModuleManager.getVaultConfigurations();
    private final ClientsConfigurations originalClientsConfigurations = ModuleManager.getClientsConfigurations();
    private final ObjectMapper originalObjectMapper = ModuleManager.getObjectMapper();
    private final HttpClient originalCustomClient = ModuleManager.getCustomHttpClient();
    private final HttpClient originalDefaultClient = ModuleManager.getDefaultHttpClient();
    private final HttpClient originalTrustClient = ModuleManager.getTrustEveryOneHttpClient();

    @AfterEach
    public void restoreModules() {
        ModuleManager.setMainConfigurations(originalMainConfigurations);
        ModuleManager.setDebuggingConfigurations(originalDebuggingConfigurations);
        ModuleManager.setNetworkConfigurations(originalNetworkConfigurations);
        ModuleManager.setVaultConfigurations(originalVaultConfigurations);
        ModuleManager.setClientsConfigurations(originalClientsConfigurations);
        ModuleManager.setObjectMapper(originalObjectMapper);
        ModuleManager.setCustomHttpClient(originalCustomClient);
        ModuleManager.setDefaultHttpClient(originalDefaultClient);
        ModuleManager.setTrustEveryOneHttpClient(originalTrustClient);

        SecretManager secretManager = ModuleManager.getSecretManager();
        secretManager.remove("NTW_VAULT_SECRET_PATH");
        secretManager.remove("NTW_VAULT_SECRET_TOKEN");
        secretManager.remove("KEY_STORE_PWD");
        secretManager.remove("TRUST_STORE_PWD");

        if (server != null)
            server.stop(0);
    }

    @Test
    public void testInjectedSecretsAreUsedDuringFullBootstrap() throws Exception {
        ModuleManager.getSecretManager().remove("KEY_STORE_PWD");
        ModuleManager.getSecretManager().remove("TRUST_STORE_PWD");

        Path keyStorePath = createEmptyStore("injected-key-pass".toCharArray());
        Path trustStorePath = createEmptyStore("injected-trust-pass".toCharArray());

        Map<String, String> values = new HashMap<>();
        values.put("CORE_AUTO_START", "true");
        values.put("SSL_ENABLED", "true");
        values.put("VAULT_USE", "false");
        values.put("KEY_STORE_PATH", keyStorePath.toString());
        values.put("KEY_STORE_TYPE", "PKCS12");
        values.put("KEY_STORE_ALIAS", "test-alias");
        values.put("TRUST_STORE_PATH", trustStorePath.toString());
        values.put("TRUST_STORE_TYPE", "PKCS12");
        values.put("KEY_STORE_PWD", "injected-key-pass");
        values.put("TRUST_STORE_PWD", "injected-trust-pass");
        values.put("BUILD_DEFAULT_HTTP_CLIENT", "false");
        values.put("BUILD_CUSTOM_HTTP_CLIENT", "false");
        values.put("BUILD_TRUST_EVERY_ONE_HTTP_CLIENT", "false");

        ProcessingResult<Boolean> result = CoreBootstrap.builder()
            .appVersion("cold-start-test")
            .environment(Environment.of(values))
            .startTerminal(false)
            .build()
            .start();

        assertTrue(result.getSuccess());
        assertEquals("injected-key-pass", new String(ModuleManager.getSecretManager().get("KEY_STORE_PWD")));
        assertEquals("injected-trust-pass", new String(ModuleManager.getSecretManager().get("TRUST_STORE_PWD")));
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
        values.put("CORE_AUTO_START", "true");
        values.put("SSL_ENABLED", "true");
        values.put("mTLS_ENABLED", "false");
        values.put("KEY_STORE_PATH", keyStorePath.toString());
        values.put("KEY_STORE_TYPE", "PKCS12");
        values.put("KEY_STORE_ALIAS", "test-alias");
        values.put("TRUST_STORE_PATH", trustStorePath.toString());
        values.put("TRUST_STORE_TYPE", "PKCS12");
        values.put("VAULT_USE", "true");
        values.put("VAULT_PROTOCOL", "http");
        values.put("VAULT_HOST", "localhost");
        values.put("VAULT_PORT", String.valueOf(port));
        values.put("NTW_VAULT_SECRET_PATH", "secret/data/test");
        values.put("NTW_VAULT_SECRET_TOKEN", "test-token");
        values.put("BUILD_CUSTOM_HTTP_CLIENT", "true");
        values.put("BUILD_DEFAULT_HTTP_CLIENT", "false");
        values.put("BUILD_TRUST_EVERY_ONE_HTTP_CLIENT", "false");

        ProcessingResult<Boolean> result = CoreBootstrap.builder()
            .appVersion("cold-start-test")
            .environment(Environment.of(values))
            .startTerminal(false)
            .build()
            .start();

        assertTrue(result.getSuccess());
        assertNotNull(ModuleManager.getCustomHttpClient());
        assertNull(ModuleManager.getDefaultHttpClient());
        assertEquals("store-secret", new String(ModuleManager.getSecretManager().get("KEY_STORE_PWD")));
        assertEquals("store-secret", new String(ModuleManager.getSecretManager().get("TRUST_STORE_PWD")));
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
