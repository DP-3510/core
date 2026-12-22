package io.github.dp3510.core.builders.env.modules;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.modules.ClientsModule;
import io.github.dp3510.core.modules.DebuggingModule;
import io.github.dp3510.core.modules.FileLoggingModule;
import io.github.dp3510.core.modules.MainModule;
import io.github.dp3510.core.modules.NetworkModule;
import io.github.dp3510.core.modules.PerformanceModule;
import io.github.dp3510.core.modules.VaultModule;
import io.github.dp3510.core.tools.EnvironmentModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import java.util.HashMap;
import org.junit.jupiter.api.Test;

// mat-08: negative-path sweep — every builders/env/*ModuleBuilder must
// turn an invalid or unusable env value into a failed ProcessingResult
// instead of a partially built module.
public class ModulesNegativePathsTest {

    @Test
    public void testMainModuleRejectsUnparsableBoolean() {

        HashMap<String, String> values = new HashMap<>();
        values.put("MAIN_MODULE_CORE_AUTO_START", "not-a-boolean");

        ProcessingResult<MainModule> result = new MainModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testMainModuleRejectsUnparsableFailsafeMode() {

        HashMap<String, String> values = new HashMap<>();
        values.put("MAIN_MODULE_FAILSAFE_MODE", "not-a-boolean");

        ProcessingResult<MainModule> result = new MainModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testDebuggingModuleRejectsUnparsableLong() {

        HashMap<String, String> values = new HashMap<>();
        values.put("DEBUGGING_MODULE_TOGGLE_TIME_HOURS", "abc");

        ProcessingResult<DebuggingModule> result = new DebuggingModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testDebuggingModuleRejectsUnparsableBoolean() {

        HashMap<String, String> values = new HashMap<>();
        values.put("DEBUGGING_MODULE_ERROR_OUT_PUT", "maybe");

        ProcessingResult<DebuggingModule> result = new DebuggingModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testDebuggingModuleRejectsUnparsableCoreOutPut() {

        HashMap<String, String> values = new HashMap<>();
        values.put("DEBUGGING_MODULE_CORE_OUT_PUT", "maybe");

        ProcessingResult<DebuggingModule> result = new DebuggingModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testFileLoggingModuleRejectsUnparsableCoreOutPut() {

        HashMap<String, String> values = new HashMap<>();
        values.put("FILE_LOGGING_CORE_OUT_PUT", "maybe");

        ProcessingResult<FileLoggingModule> result = new FileLoggingModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testFileLoggingModuleRejectsUnparsableBoolean() {

        HashMap<String, String> values = new HashMap<>();
        values.put("FILE_LOGGING_ENABLED", "yes-please");

        ProcessingResult<FileLoggingModule> result = new FileLoggingModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testNetworkModuleRejectsUnparsablePort() {

        HashMap<String, String> values = new HashMap<>();
        values.put("MAIN_MODULE_APP_PORT", "abc");

        ProcessingResult<NetworkModule> result = new NetworkModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testNetworkModuleRejectsOutOfRangePort() {

        HashMap<String, String> values = new HashMap<>();
        values.put("MAIN_MODULE_APP_PORT", "70000");

        ProcessingResult<NetworkModule> result = new NetworkModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testNetworkModuleRejectsUnsupportedTlsVersion() {

        HashMap<String, String> values = new HashMap<>();
        values.put("NETWORK_MODULE_TLS_VERSION", "TLSv1.1");

        ProcessingResult<NetworkModule> result = new NetworkModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testNetworkModuleRejectsSslEnabledWithoutKeystore() {

        HashMap<String, String> values = new HashMap<>();
        values.put("NETWORK_MODULE_SSL_ENABLED", "true");

        ProcessingResult<NetworkModule> result = new NetworkModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testVaultModuleRejectsUnparsablePort() {

        HashMap<String, String> values = new HashMap<>();
        values.put("VAULT_MODULE_PORT", "not-a-port");

        ProcessingResult<VaultModule> result = new VaultModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testVaultModuleRejectsUnsupportedProtocol() {

        HashMap<String, String> values = new HashMap<>();
        values.put("VAULT_MODULE_PROTOCOL", "ftp");

        ProcessingResult<VaultModule> result = new VaultModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testVaultModuleRejectsEnabledWithoutHost() {

        HashMap<String, String> values = new HashMap<>();
        values.put("VAULT_MODULE_USE", "true");

        ProcessingResult<VaultModule> result = new VaultModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testClientsModuleRejectsUnparsableBoolean() {

        HashMap<String, String> values = new HashMap<>();
        values.put("BUILD_DEFAULT_HTTP_CLIENT", "not-a-boolean");

        ProcessingResult<ClientsModule> result = new ClientsModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testPerformanceModuleRejectsUnparsableBoolean() {

        HashMap<String, String> values = new HashMap<>();
        values.put("PERFORMANCE_MODULE_STATS_LOG_ENABLED", "not-a-boolean");

        ProcessingResult<PerformanceModule> result = new PerformanceModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }
}
