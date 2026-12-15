package io.github.dp3510.core.builders.env.modules;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.modules.ClientsModule;
import io.github.dp3510.core.modules.DebuggingModule;
import io.github.dp3510.core.modules.FileLoggingModule;
import io.github.dp3510.core.modules.MainModule;
import io.github.dp3510.core.modules.NetworkModule;
import io.github.dp3510.core.modules.VaultModule;
import io.github.dp3510.core.tools.EnvironmentModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import java.util.HashMap;
import org.junit.jupiter.api.Test;

public class ModulesDefaultsTest {

    @Test
    public void testMainModuleUsesDefaults() {

        ProcessingResult<MainModule> result = new MainModuleBuilder(EnvironmentModule.of(new HashMap<String, String>())).build();

        assertTrue(result.getSuccess());
        assertFalse(result.getData().CORE_AUTO_START);
        assertFalse(result.getData().IS_APP_ACTIVE);
        assertEquals("not-set", result.getData().APP_NAME);
    }

    @Test
    public void testDebuggingModuleUsesDefaults() {

        ProcessingResult<DebuggingModule> result = new DebuggingModuleBuilder(EnvironmentModule.of(new HashMap<String, String>())).build();

        assertTrue(result.getSuccess());
        assertFalse(result.getData().INFO_OUT_PUT);
        assertTrue(result.getData().MESSAGE_OUT_PUT);
        assertTrue(result.getData().ERROR_OUT_PUT);
    }


    @Test
    public void testFileLoggingModuleUsesSafeDefaults() {

        ProcessingResult<FileLoggingModule> result = new FileLoggingModuleBuilder(EnvironmentModule.of(new HashMap<String, String>())).build();

        assertTrue(result.getSuccess());
        assertFalse(result.getData().FILE_LOGGING_ENABLED);
        assertEquals("not-set", result.getData().FILE_LOGGING_BASE_DIRECTORY);
        assertEquals(FileLoggingModule.MODE_ALL_IN_ONE, result.getData().FILE_LOGGING_MODE);
        assertFalse(result.getData().FILE_LOGGING_INFO_OUT_PUT);
        assertTrue(result.getData().FILE_LOGGING_ERROR_OUT_PUT);
        assertEquals("tasks", result.getData().FILE_LOGGING_TASKS_DIRECTORY_NAME);
        assertTrue(result.getData().FILE_LOGGING_TASK_LOGS_ENABLED);
    }

    @Test
    public void testEnabledFileLoggingRequiresExplicitBaseDirectory() {
        HashMap<String, String> values = new HashMap<>();
        values.put("FILE_LOGGING_ENABLED", "true");

        ProcessingResult<FileLoggingModule> result = new FileLoggingModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testFileLoggingModeValidation() {
        HashMap<String, String> values = new HashMap<>();
        values.put("FILE_LOGGING_ENABLED", "true");
        values.put("FILE_LOGGING_BASE_DIRECTORY", "logs");
        values.put("FILE_LOGGING_MODE", "wrong");

        ProcessingResult<FileLoggingModule> result = new FileLoggingModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testFileLoggingMixedModeIsAccepted() {
        HashMap<String, String> values = new HashMap<>();
        values.put("FILE_LOGGING_ENABLED", "true");
        values.put("FILE_LOGGING_BASE_DIRECTORY", "logs");
        values.put("FILE_LOGGING_MODE", "MIXED");

        ProcessingResult<FileLoggingModule> result = new FileLoggingModuleBuilder(EnvironmentModule.of(values)).build();

        assertTrue(result.getSuccess());
        assertEquals(FileLoggingModule.MODE_MIXED, result.getData().FILE_LOGGING_MODE);
    }

    @Test
    public void testNetworkModuleUsesDefaultsWhenSslDisabled() {

        ProcessingResult<NetworkModule> result = new NetworkModuleBuilder(EnvironmentModule.of(new HashMap<String, String>())).build();

        assertTrue(result.getSuccess());
        assertEquals(8080, result.getData().APP_PORT);
        assertFalse(result.getData().SSL_ENABLED);
        assertEquals("TLSv1.3", result.getData().TLS_VERSION);
        assertEquals("not-set", result.getData().KEY_STORE_PATH);
    }

    @Test
    public void testVaultModuleUsesDefaultsWhenDisabled() {

        ProcessingResult<VaultModule> result = new VaultModuleBuilder(EnvironmentModule.of(new HashMap<String, String>())).build();

        assertTrue(result.getSuccess());
        assertFalse(result.getData().VAULT_USE);
        assertEquals("https", result.getData().VAULT_PROTOCOL);
        assertEquals(8200, result.getData().VAULT_PORT);
    }

    @Test
    public void testClientsModuleUsesDefaults() {

        ProcessingResult<ClientsModule> result = new ClientsModuleBuilder(EnvironmentModule.of(new HashMap<String, String>())).build();

        assertTrue(result.getSuccess());
        assertTrue(result.getData().BUILD_DEFAULT_HTTP_CLIENT);
        assertFalse(result.getData().BUILD_CUSTOM_HTTP_CLIENT);
        assertFalse(result.getData().BUILD_TRUST_EVERY_ONE_HTTP_CLIENT);
        assertEquals(30000, result.getData().HTTP_REQUESTS_TIME_OUT_MS);
        assertEquals("TLSv1.3", result.getData().DEFAULT_HTTP_CLIENT_TLS_VERSION);
    }
}
