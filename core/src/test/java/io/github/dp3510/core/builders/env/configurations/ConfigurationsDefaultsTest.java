package io.github.dp3510.core.builders.env.configurations;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import io.github.dp3510.core.configs.ClientsConfigurations;
import io.github.dp3510.core.configs.DebuggingConfigurations;
import io.github.dp3510.core.configs.MainConfigurations;
import io.github.dp3510.core.configs.NetworkConfigurations;
import io.github.dp3510.core.configs.VaultConfigurations;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import org.junit.jupiter.api.Test;

public class ConfigurationsDefaultsTest {

    @Test
    public void testMainConfigurationsUseDefaults() {
        assumeTrue(System.getenv("CORE_AUTO_START") == null);
        assumeTrue(System.getenv("IS_APP_ACTIVE") == null);
        assumeTrue(System.getenv("APP_NAME") == null);

        ProcessingResult<MainConfigurations> result = new MainConfigurationsBuilder().processing();

        assertTrue(result.getSuccess());
        assertFalse(result.getData().CORE_AUTO_START);
        assertFalse(result.getData().IS_APP_ACTIVE);
        assertEquals("not-set", result.getData().APP_NAME);
    }

    @Test
    public void testDebuggingConfigurationsUseDefaults() {
        assumeTrue(System.getenv("INFO_OUT_PUT") == null);
        assumeTrue(System.getenv("MESSAGE_OUT_PUT") == null);

        ProcessingResult<DebuggingConfigurations> result = new DebuggingConfigurationsBuilder().processing();

        assertTrue(result.getSuccess());
        assertFalse(result.getData().INFO_OUT_PUT);
        assertTrue(result.getData().MESSAGE_OUT_PUT);
        assertTrue(result.getData().ERROR_OUT_PUT);
    }

    @Test
    public void testNetworkConfigurationsUseDefaultsWhenSslDisabled() {
        assumeTrue(System.getenv("SSL_ENABLED") == null);
        assumeTrue(System.getenv("APP_PORT") == null);

        ProcessingResult<NetworkConfigurations> result = new NetworkConfigurationsBuilder().processing();

        assertTrue(result.getSuccess());
        assertEquals(8080, result.getData().APP_PORT);
        assertFalse(result.getData().SSL_ENABLED);
        assertEquals("TLSv1.3", result.getData().TLS_VERSION);
        assertEquals("not-set", result.getData().KEY_STORE_PATH);
    }

    @Test
    public void testVaultConfigurationsUseDefaultsWhenDisabled() {
        assumeTrue(System.getenv("VAULT_USE") == null);

        ProcessingResult<VaultConfigurations> result = new VaultConfigurationsBuilder().processing();

        assertTrue(result.getSuccess());
        assertFalse(result.getData().VAULT_USE);
        assertEquals("https", result.getData().VAULT_PROTOCOL);
        assertEquals(8200, result.getData().VAULT_PORT);
    }

    @Test
    public void testClientsConfigurationsUseDefaults() {
        assumeTrue(System.getenv("BUILD_DEFAULT_HTTP_CLIENT") == null);
        assumeTrue(System.getenv("HTTP_REQUESTS_TIME_OUT_MS") == null);

        ProcessingResult<ClientsConfigurations> result = new ClientsConfigurationsBuilder().processing();

        assertTrue(result.getSuccess());
        assertTrue(result.getData().BUILD_DEFAULT_HTTP_CLIENT);
        assertFalse(result.getData().BUILD_CUSTOM_HTTP_CLIENT);
        assertFalse(result.getData().BUILD_TRUST_EVERY_ONE_HTTP_CLIENT);
        assertEquals(30000, result.getData().HTTP_REQUESTS_TIME_OUT_MS);
        assertEquals("TLSv1.3", result.getData().DEFAULT_HTTP_CLIENT_TLS_VERSION);
    }
}
