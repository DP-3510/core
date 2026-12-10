package io.github.dp3510.core.builders.env.configurations;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.configs.ClientsConfigurations;
import io.github.dp3510.core.configs.DebuggingConfigurations;
import io.github.dp3510.core.configs.FileLoggingConfigurations;
import io.github.dp3510.core.configs.MainConfigurations;
import io.github.dp3510.core.configs.NetworkConfigurations;
import io.github.dp3510.core.configs.VaultConfigurations;
import io.github.dp3510.core.tools.Environment;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import java.util.HashMap;
import org.junit.jupiter.api.Test;

public class ConfigurationsDefaultsTest {

    @Test
    public void testMainConfigurationsUseDefaults() {

        ProcessingResult<MainConfigurations> result = new MainConfigurationsBuilder(Environment.of(new HashMap<String, String>())).processing();

        assertTrue(result.getSuccess());
        assertFalse(result.getData().CORE_AUTO_START);
        assertFalse(result.getData().IS_APP_ACTIVE);
        assertEquals("not-set", result.getData().APP_NAME);
    }

    @Test
    public void testDebuggingConfigurationsUseDefaults() {

        ProcessingResult<DebuggingConfigurations> result = DebuggingConfigurationsBuilder.processing(Environment.of(new HashMap<String, String>()));

        assertTrue(result.getSuccess());
        assertFalse(result.getData().INFO_OUT_PUT);
        assertTrue(result.getData().MESSAGE_OUT_PUT);
        assertTrue(result.getData().ERROR_OUT_PUT);
    }


    @Test
    public void testFileLoggingConfigurationsUseSafeDefaults() {

        ProcessingResult<FileLoggingConfigurations> result = FileLoggingConfigurationsBuilder.processing(Environment.of(new HashMap<String, String>()));

        assertTrue(result.getSuccess());
        assertFalse(result.getData().FILE_LOGGING_ENABLED);
        assertEquals("not-set", result.getData().FILE_LOGGING_BASE_DIRECTORY);
        assertEquals(FileLoggingConfigurations.MODE_ALL_IN_ONE, result.getData().FILE_LOGGING_MODE);
        assertFalse(result.getData().FILE_LOGGING_INFO_OUT_PUT);
        assertTrue(result.getData().FILE_LOGGING_ERROR_OUT_PUT);
    }

    @Test
    public void testEnabledFileLoggingRequiresExplicitBaseDirectory() {
        HashMap<String, String> values = new HashMap<>();
        values.put("FILE_LOGGING_ENABLED", "true");

        ProcessingResult<FileLoggingConfigurations> result = FileLoggingConfigurationsBuilder.processing(Environment.of(values));

        assertFalse(result.getSuccess());
    }

    @Test
    public void testFileLoggingModeValidation() {
        HashMap<String, String> values = new HashMap<>();
        values.put("FILE_LOGGING_ENABLED", "true");
        values.put("FILE_LOGGING_BASE_DIRECTORY", "logs");
        values.put("FILE_LOGGING_MODE", "wrong");

        ProcessingResult<FileLoggingConfigurations> result = FileLoggingConfigurationsBuilder.processing(Environment.of(values));

        assertFalse(result.getSuccess());
    }

    @Test
    public void testFileLoggingMixedModeIsAccepted() {
        HashMap<String, String> values = new HashMap<>();
        values.put("FILE_LOGGING_ENABLED", "true");
        values.put("FILE_LOGGING_BASE_DIRECTORY", "logs");
        values.put("FILE_LOGGING_MODE", "MIXED");

        ProcessingResult<FileLoggingConfigurations> result = FileLoggingConfigurationsBuilder.processing(Environment.of(values));

        assertTrue(result.getSuccess());
        assertEquals(FileLoggingConfigurations.MODE_MIXED, result.getData().FILE_LOGGING_MODE);
    }

    @Test
    public void testNetworkConfigurationsUseDefaultsWhenSslDisabled() {

        ProcessingResult<NetworkConfigurations> result = new NetworkConfigurationsBuilder(Environment.of(new HashMap<String, String>())).processing();

        assertTrue(result.getSuccess());
        assertEquals(8080, result.getData().APP_PORT);
        assertFalse(result.getData().SSL_ENABLED);
        assertEquals("TLSv1.3", result.getData().TLS_VERSION);
        assertEquals("not-set", result.getData().KEY_STORE_PATH);
    }

    @Test
    public void testVaultConfigurationsUseDefaultsWhenDisabled() {

        ProcessingResult<VaultConfigurations> result = new VaultConfigurationsBuilder(Environment.of(new HashMap<String, String>())).processing();

        assertTrue(result.getSuccess());
        assertFalse(result.getData().VAULT_USE);
        assertEquals("https", result.getData().VAULT_PROTOCOL);
        assertEquals(8200, result.getData().VAULT_PORT);
    }

    @Test
    public void testClientsConfigurationsUseDefaults() {

        ProcessingResult<ClientsConfigurations> result = new ClientsConfigurationsBuilder(Environment.of(new HashMap<String, String>())).processing();

        assertTrue(result.getSuccess());
        assertTrue(result.getData().BUILD_DEFAULT_HTTP_CLIENT);
        assertFalse(result.getData().BUILD_CUSTOM_HTTP_CLIENT);
        assertFalse(result.getData().BUILD_TRUST_EVERY_ONE_HTTP_CLIENT);
        assertEquals(30000, result.getData().HTTP_REQUESTS_TIME_OUT_MS);
        assertEquals("TLSv1.3", result.getData().DEFAULT_HTTP_CLIENT_TLS_VERSION);
    }
}
